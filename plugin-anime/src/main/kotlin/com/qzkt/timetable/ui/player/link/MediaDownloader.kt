package com.qzkt.timetable.ui.player.link

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

/**
 * 下载解析出来的视频。
 *
 * 这里只管「把地址写进一个输出流」，落盘交给调用方（Android 那边要区分
 * MediaStore 和应用私有目录，见 [com.qzkt.timetable.ui.player.VideoDownloadStore]）——
 * 这样这一半是纯 HTTP，能直接用假服务器测。
 *
 * 请求头必须和播放时**完全一样**：B站 / 抖音的 CDN 都校验 Referer / UA，
 * 少了就是 403，被截断的文件还特别难查。
 */
class MediaDownloader(private val client: OkHttpClient = mediaDownloadClient()) {

    /**
     * @param onProgress 已写字节数 / 总字节数（服务端没给 Content-Length 时为 null）。
     * @return 实际写入的字节数。
     */
    suspend fun download(
        url: String,
        headers: Map<String, String>,
        sink: OutputStream,
        onProgress: (written: Long, total: Long?) -> Unit = { _, _ -> },
    ): Long = downloadResource(url, headers, sink, 0L, onProgress)

    /**
     * 列出 HLS 主列表里的各档清晰度（变体），供界面做清晰度选择。
     *
     * 不是主列表（只有分片）、请求失败或格式不认识时返回空列表 —— 这时按单档处理，
     * 不影响原来的下载流程。各档地址就是子播放列表，选中后照常走 [downloadHls]。
     */
    suspend fun hlsQualities(url: String, headers: Map<String, String>): List<MediaQuality> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (effectiveUrl, lines) = fetchPlaylist(url, headers)
                parseVariants(lines, effectiveUrl).mapIndexed { index, variant ->
                    MediaQuality(
                        key = "hls$index",
                        label = if (variant.height > 0) variant.height.toString() + "P"
                        else String.format(java.util.Locale.US, "%.1f Mbps", variant.bandwidth / 1_000_000.0),
                        url = variant.url,
                        headers = headers,
                        height = variant.height,
                        bandwidth = variant.bandwidth,
                    )
                }.sortedWith(compareByDescending<MediaQuality> { it.height }.thenByDescending { it.bandwidth })
            }.getOrDefault(emptyList())
        }

    /**
     * 下载普通 HLS 播放列表，把分片合并成一个能播的文件。
     *
     * 支持三种以前直接报错的形态：
     * - **AES-128 加密**（`#EXT-X-KEY`）：取密钥、逐片解密后再合并；
     * - **字节范围**（`#EXT-X-BYTERANGE`）：按 Range 请求那一段；
     * - **fMP4**（`#EXT-X-MAP`）：先把初始化段写进去，再写各分片。
     *
     * 加密是主流影视站（HLS + AES-128）的常见做法，以前这里直接抛「暂不支持加密的
     * HLS 视频下载」，用户在播放页点下载必然失败。
     */
    suspend fun downloadHls(
        url: String,
        headers: Map<String, String>,
        sink: OutputStream,
        onProgress: (written: Long, total: Long?) -> Unit = { _, _ -> },
    ): Long = withContext(Dispatchers.IO) {
        val playlist = resolveMediaPlaylist(url, headers)
        if (playlist.segments.isEmpty()) throw LinkResolveException("HLS 播放列表没有可下载的视频分片")

        var written = 0L
        // fMP4：初始化段（moov）必须排在最前面，否则文件解不开
        playlist.initSegment?.let { init ->
            val bytes = fetchSegmentBytes(init.url, headers, init.byteRange)
            written += writeBytes(bytes, sink, written, onProgress)
        }
        // 密钥按地址缓存：一份播放列表里通常所有分片共用同一个 key
        val keys = mutableMapOf<String, ByteArray>()
        playlist.segments.forEach { segment ->
            val raw = fetchSegmentBytes(segment.url, headers, segment.byteRange)
            val plain = segment.key?.let { decryptSegment(it, raw, segment.mediaSequence, headers, keys) } ?: raw
            written += writeBytes(plain, sink, written, onProgress)
        }
        sink.flush()
        onProgress(written, null)
        written
    }

    /**
     * 这个 HLS 合并出来的是什么容器。
     *
     * 普通分片是 MPEG-TS（存成 .ts），带 `#EXT-X-MAP` 的 fMP4 是 MP4（存成 .mp4）——
     * 扩展名写错的话系统相册认不出来，播放器也可能挑错解封装器。
     */
    suspend fun hlsContainer(url: String, headers: Map<String, String>): HlsContainer =
        withContext(Dispatchers.IO) {
            runCatching {
                val playlist = resolveMediaPlaylist(url, headers)
                if (playlist.initSegment != null) HlsContainer.MP4 else HlsContainer.TS
            }.getOrDefault(HlsContainer.TS)
        }

    /** 把一段字节写进 sink，并按写出的量报进度。 */
    private fun writeBytes(
        bytes: ByteArray,
        sink: OutputStream,
        offset: Long,
        onProgress: (written: Long, total: Long?) -> Unit,
    ): Long {
        var written = 0L
        var lastReport = 0L
        val step = (bytes.size / 20).coerceAtLeast(64 * 1024)
        var index = 0
        while (index < bytes.size) {
            val size = minOf(64 * 1024, bytes.size - index)
            sink.write(bytes, index, size)
            index += size
            written += size
            if (written - lastReport >= step) {
                lastReport = written
                onProgress(offset + written, null)
            }
        }
        onProgress(offset + written, null)
        return written
    }

    private suspend fun downloadResource(
        url: String,
        headers: Map<String, String>,
        sink: OutputStream,
        offset: Long,
        onProgress: (written: Long, total: Long?) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) builder.header(name, value)
        }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw LinkResolveException("下载失败：服务器返回 HTTP " + response.code)
            }
            val body = response.body
            val total = body.contentLength().takeIf { it > 0 }
            // 进度回调太密会一直刷界面，按 1% 或 256KB 节流一次
            var written = 0L
            var lastReport = 0L
            val step = total?.let { (it / 100).coerceAtLeast(1L) } ?: (256L * 1024)
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    // 页面退出时协程被取消，这里主动中断，别一直下到磁盘满
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                    written += read
                    if (written - lastReport >= step) {
                        lastReport = written
                        onProgress(offset + written, total?.plus(offset))
                    }
                }
            }
            sink.flush()
            onProgress(offset + written, total?.plus(offset))
            written
        }
    }

    /**
     * 取一个分片（或密钥）的字节；给了字节范围就用 Range 只取那一段。
     */
    private suspend fun fetchSegmentBytes(
        url: String,
        headers: Map<String, String>,
        byteRange: HlsByteRange?,
    ): ByteArray = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) builder.header(name, value)
        }
        if (byteRange != null) {
            val end = byteRange.offset + byteRange.length - 1
            builder.header("Range", "bytes=" + byteRange.offset + "-" + end)
        }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw LinkResolveException("下载失败：分片请求返回 HTTP " + response.code)
            }
            response.body.bytes()
        }
    }

    /**
     * 解密一个分片。
     *
     * HLS 的 AES-128 是 CBC + PKCS7 填充；IV 要么播放列表里给了（`IV=0x…`），
     * 要么用这个分片的 media sequence 号当 128 位大端整数 —— 后者是规范里的默认行为。
     */
    private suspend fun decryptSegment(
        key: HlsKey,
        data: ByteArray,
        mediaSequence: Long,
        headers: Map<String, String>,
        cache: MutableMap<String, ByteArray>,
    ): ByteArray {
        val keyBytes = cache.getOrPut(key.uri) { fetchKey(key.uri, headers) }
        val iv = key.iv ?: sequenceIv(mediaSequence)
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
            cipher.doFinal(data)
        } catch (e: Exception) {
            throw LinkResolveException("HLS 分片解密失败：" + (e.message ?: e.javaClass.simpleName), e)
        }
    }

    /** 取 AES-128 密钥（固定 16 字节）。 */
    private suspend fun fetchKey(uri: String, headers: Map<String, String>): ByteArray {
        val bytes = fetchSegmentBytes(uri, headers, null)
        if (bytes.size != AES_KEY_LENGTH) {
            throw LinkResolveException("HLS 密钥长度不对（" + bytes.size + " 字节，应为 " + AES_KEY_LENGTH + " 字节）")
        }
        return bytes
    }

    /** media sequence 号当 IV：128 位大端整数。 */
    private fun sequenceIv(mediaSequence: Long): ByteArray {
        val iv = ByteArray(AES_KEY_LENGTH)
        var value = mediaSequence
        for (index in iv.indices.reversed()) {
            iv[index] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        return iv
    }

    private fun fetchPlaylist(url: String, headers: Map<String, String>): Pair<String, List<String>> {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) builder.header(name, value)
        }
        return client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw LinkResolveException("HLS 播放列表请求失败：服务器返回 HTTP " + response.code)
            }
            val body = response.body
            if (body.contentLength() > MAX_PLAYLIST_BYTES) {
                throw LinkResolveException("HLS 播放列表过大，已停止下载")
            }
            val lines = mutableListOf<String>()
            var size = 0
            body.charStream().buffered().useLines { source ->
                source.forEach { line ->
                    size += line.length + 1
                    if (size > MAX_PLAYLIST_BYTES) {
                        throw LinkResolveException("HLS 播放列表过大，已停止下载")
                    }
                    lines += line.trim()
                }
            }
            response.request.url.toString() to lines
        }
    }

    /**
     * 找到真正装着分片的播放列表：主列表只是变体列表，逐层往下走。
     */
    private suspend fun resolveMediaPlaylist(
        url: String,
        headers: Map<String, String>,
    ): HlsMediaPlaylist {
        var playlistUrl = url
        var playlist: HlsMediaPlaylist? = null
        for (depth in 0 until MAX_PLAYLIST_DEPTH) {
            val (effectiveUrl, lines) = fetchPlaylist(playlistUrl, headers)
            val variants = parseVariants(lines, effectiveUrl)
            if (variants.isNotEmpty()) {
                playlistUrl = variants.maxBy { it.bandwidth }.url
            } else {
                playlist = parseMediaPlaylist(lines, effectiveUrl)
                break
            }
        }
        return playlist ?: throw LinkResolveException("HLS 播放列表嵌套过深或格式不受支持")
    }

    private fun parseVariants(lines: List<String>, playlistUrl: String): List<HlsVariant> {
        val variants = mutableListOf<HlsVariant>()
        var bandwidth = -1L
        var height = 0
        lines.forEach { line ->
            when {
                line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true) -> {
                    bandwidth = BANDWIDTH_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    height = RESOLUTION_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                }
                line.isNotBlank() && !line.startsWith("#") && bandwidth >= 0L -> {
                    variants += HlsVariant(bandwidth, height, resolvePlaylistUrl(playlistUrl, line))
                    bandwidth = -1L
                    height = 0
                }
            }
        }
        return variants
    }

    /**
     * 解析媒体播放列表：分片 + 加密方式 + 字节范围 + fMP4 初始化段。
     */
    private fun parseMediaPlaylist(lines: List<String>, playlistUrl: String): HlsMediaPlaylist {
        val segments = mutableListOf<HlsSegment>()
        var key: HlsKey? = null
        var mediaSequence = 0L
        var nextSequence = 0L
        var byteRange: HlsByteRange? = null
        var rangeEnd = 0L
        var init: HlsInitSegment? = null
        lines.forEach { line ->
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:", ignoreCase = true) -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                    nextSequence = mediaSequence
                }
                line.startsWith("#EXT-X-KEY:", ignoreCase = true) ->
                    key = parseKey(line, playlistUrl)
                line.startsWith("#EXT-X-MAP:", ignoreCase = true) ->
                    init = parseInitSegment(line, playlistUrl)
                line.startsWith("#EXT-X-BYTERANGE:", ignoreCase = true) -> {
                    val range = parseByteRange(line.substringAfter(':'), rangeEnd)
                    byteRange = range
                    rangeEnd = range.offset + range.length
                }
                line.isNotBlank() && !line.startsWith("#") -> {
                    segments += HlsSegment(
                        url = resolvePlaylistUrl(playlistUrl, line),
                        key = key,
                        byteRange = byteRange,
                        mediaSequence = nextSequence,
                    )
                    nextSequence++
                    byteRange = null
                }
            }
        }
        return HlsMediaPlaylist(segments, init)
    }

    /**
     * 解析 `#EXT-X-KEY`。`METHOD=NONE` 表示「这一段之后的分片不加密」，返回 null 即可。
     */
    private fun parseKey(line: String, playlistUrl: String): HlsKey? {
        val attributes = parseAttributes(line.substringAfter(':'))
        val method = attributes["METHOD"].orEmpty().trim('"').uppercase()
        if (method.isEmpty() || method == "NONE") return null
        if (method != "AES-128") {
            throw LinkResolveException("暂不支持 " + method + " 加密的 HLS 视频下载")
        }
        val format = attributes["KEYFORMAT"]?.trim('"')
        if (!format.isNullOrBlank() && !format.equals("identity", ignoreCase = true)) {
            throw LinkResolveException("暂不支持 KEYFORMAT=" + format + " 的 HLS 视频下载")
        }
        val uri = attributes["URI"]?.trim('"')?.takeIf { it.isNotBlank() }
            ?: throw LinkResolveException("HLS 加密播放列表里没有密钥地址")
        val iv = attributes["IV"]?.takeIf { it.isNotBlank() }?.let { parseIv(it) }
        return HlsKey(method, resolvePlaylistUrl(playlistUrl, uri), iv)
    }

    /** 解析 `#EXT-X-MAP`（fMP4 的初始化段）。 */
    private fun parseInitSegment(line: String, playlistUrl: String): HlsInitSegment {
        val attributes = parseAttributes(line.substringAfter(':'))
        val uri = attributes["URI"]?.trim('"')?.takeIf { it.isNotBlank() }
            ?: throw LinkResolveException("HLS 播放列表里的初始化段缺少地址")
        val range = attributes["BYTERANGE"]?.takeIf { it.isNotBlank() }?.let { parseByteRange(it, 0L) }
        return HlsInitSegment(resolvePlaylistUrl(playlistUrl, uri), range)
    }

    /**
     * 解析 `#EXT-X-BYTERANGE`：`长度[@起始]`；不写起始就是接着上一段往后排。
     */
    private fun parseByteRange(spec: String, previousEnd: Long): HlsByteRange {
        val trimmed = spec.trim()
        val length = trimmed.substringBefore('@').trim().toLongOrNull()
            ?: throw LinkResolveException("HLS 字节范围格式不正确")
        val offset = trimmed.substringAfter('@', "").trim().toLongOrNull() ?: previousEnd
        return HlsByteRange(length, offset)
    }

    /**
     * 解析播放列表标签里的属性：`KEY=VALUE,URI="…"`。
     *
     * 值里可能有逗号（密钥地址带查询参数时很常见），所以要按引号切，不能直接 split(",")。
     */
    private fun parseAttributes(raw: String): Map<String, String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        raw.forEach { ch ->
            when {
                ch == '"' -> {
                    inQuotes = !inQuotes
                    current.append(ch)
                }
                ch == ',' && !inQuotes -> {
                    parts += current.toString()
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) parts += current.toString()
        val result = mutableMapOf<String, String>()
        parts.forEach { part ->
            val key = part.substringBefore('=').trim()
            if (key.isNotEmpty()) {
                result[key.uppercase()] = part.substringAfter('=', "").trim().trim('"')
            }
        }
        return result
    }

    /** 解析 `IV=0x…`（十六进制，不足 16 字节左补零）。 */
    private fun parseIv(raw: String): ByteArray {
        val hex = raw.trim().removePrefix("0x").removePrefix("0X")
        if (hex.isEmpty() || hex.length % 2 != 0) {
            throw LinkResolveException("HLS 加密播放列表里的 IV 格式不正确")
        }
        val bytes = ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= AES_KEY_LENGTH) {
            bytes.copyOfRange(bytes.size - AES_KEY_LENGTH, bytes.size)
        } else {
            ByteArray(AES_KEY_LENGTH - bytes.size) + bytes
        }
    }

    private fun resolvePlaylistUrl(base: String, reference: String): String {
        val resolved = runCatching { URI(base).resolve(reference).toURL() }
            .getOrElse { throw LinkResolveException("HLS 分片地址无效", it) }
        if (resolved.protocol != "http" && resolved.protocol != "https") {
            throw LinkResolveException("HLS 分片只支持 HTTP 或 HTTPS 地址")
        }
        return resolved.toString()
    }

    private companion object {
        const val MAX_PLAYLIST_DEPTH = 3
        const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
        /** AES-128 的密钥固定 16 字节。 */
        const val AES_KEY_LENGTH = 16
        val BANDWIDTH_REGEX = Regex("""(?:^|[:,])BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
        /** RESOLUTION=1920x1080 → 取后面那个数当分辨率高。 */
        val RESOLUTION_REGEX = Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE)
    }
}

/** HLS 主列表里的一档变体：码率、分辨率高和子播放列表地址。 */
internal data class HlsVariant(val bandwidth: Long, val height: Int, val url: String)

/** 媒体播放列表解析出来的结果。 */
internal class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    /** fMP4 的初始化段；普通 TS 播放列表没有。 */
    val initSegment: HlsInitSegment?,
)

/** 一个分片：地址、加密方式、字节范围和它的 media sequence 号（算 IV 用）。 */
internal class HlsSegment(
    val url: String,
    val key: HlsKey?,
    val byteRange: HlsByteRange?,
    val mediaSequence: Long,
)

/** fMP4 的初始化段（`#EXT-X-MAP`）。 */
internal class HlsInitSegment(val url: String, val byteRange: HlsByteRange?)

/** `#EXT-X-KEY` 描述的加密方式。 */
internal class HlsKey(
    val method: String,
    val uri: String,
    /** 播放列表里显式给的 IV；没给就用 media sequence 号推。 */
    val iv: ByteArray?,
)

/** `#EXT-X-BYTERANGE`：从 offset 开始取 length 个字节。 */
internal data class HlsByteRange(val length: Long, val offset: Long)

/** HLS 合并出来的容器。 */
enum class HlsContainer(val extension: String) {
    /** 普通分片：MPEG-TS。 */
    TS("ts"),

    /** 带 `#EXT-X-MAP` 的 fMP4：MP4。 */
    MP4("mp4"),
}

/** 解析链接使用短超时；大文件下载使用独立客户端，不设置整次请求超时。 */
internal fun mediaDownloadClient(): OkHttpClient =
    defaultLinkClient().newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

/** 文件名的扩展名白名单：认得出才用，认不出按 mp4 处理。 */
private val KNOWN_EXTENSIONS = listOf("mp4", "mkv", "flv", "webm", "mov", "m4v", "ts", "m4a", "mp3", "aac")

private val ILLEGAL_NAME_CHARS = Regex("""[\\/:*?"<>|\r\n\t]""")

/** HLS / DASH 是播放列表不是媒体文件，直接下回来放不了，得合并分片。 */
fun canDownloadDirectly(url: String): Boolean = rawExtensionOf(url) !in setOf("m3u8", "mpd")

fun isHlsPlaylist(url: String): Boolean = rawExtensionOf(url) == "m3u8"

fun isDashManifest(url: String): Boolean = rawExtensionOf(url) == "mpd"

/** 地址里认得出的**媒体**扩展名；`.m3u8` 这类播放列表故意不算。 */
fun extensionOf(url: String): String? = rawExtensionOf(url)?.takeIf { it in KNOWN_EXTENSIONS }

private fun rawExtensionOf(url: String): String? {
    val path = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault("")
    val dot = path.lastIndexOf('.')
    if (dot <= 0 || dot == path.length - 1) return null
    return path.substring(dot + 1).lowercase()
}

/**
 * 用标题当文件名：去掉不能做文件名的字符，太长就截断，认不出扩展名时按 .mp4。
 *
 * 标题本身常常已经带扩展名（直链的标题就是地址最后一段的 `movie.mp4`），
 * 先把这个后缀去掉，免得存成 `movie.mp4.mp4`。
 *
 * @param hlsContainer HLS 合并出来的容器；普通 TS 是 .ts，fMP4 是 .mp4。
 */
fun downloadableFileName(
    title: String?,
    url: String,
    fallback: String = "video",
    hlsContainer: HlsContainer? = null,
): String {
    val ext = when {
        isHlsPlaylist(url) -> (hlsContainer ?: HlsContainer.TS).extension
        else -> extensionOf(url) ?: "mp4"
    }
    val cleaned = (title ?: "").replace(ILLEGAL_NAME_CHARS, "_").trim().trimEnd('.', ' ')
    val base = cleaned.removeSuffix("." + ext).take(60).ifBlank { fallback }
    return base + "." + ext
}

/** DASH 双流最终由 MediaMuxer 封装为 MP4，文件名固定使用 .mp4。 */
fun downloadableDashFileName(title: String?, url: String, fallback: String = "video"): String {
    val generated = downloadableFileName(title, url, fallback)
    val base = generated.substringBeforeLast('.', generated)
        .removeSuffix(".m4s")
        .removeSuffix(".mpd")
    return base.ifBlank { fallback } + ".mp4"
}

/** 给 MediaStore 用的 MIME；认不出就当视频。 */
fun mimeTypeOf(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
    "mp4", "m4v" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "flv" -> "video/x-flv"
    "mov" -> "video/quicktime"
    "ts" -> "video/mp2t"
    "m4a" -> "audio/mp4"
    "mp3" -> "audio/mpeg"
    "aac" -> "audio/aac"
    else -> "video/mp4"
}

/** 「12.3 MB」这种给人看的大小。 */
fun readableSize(bytes: Long): String = when {
    // 固定用 Locale.US：逗号小数点的地区会把「1.5 MB」写成「1,5 MB」
    bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024)
    bytes >= 1024 -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    else -> bytes.toString() + " B"
}