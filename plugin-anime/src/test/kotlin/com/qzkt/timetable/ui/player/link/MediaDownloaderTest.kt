package com.qzkt.timetable.ui.player.link

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 下载这一半是纯 HTTP（落盘在 Android 那边），所以能用假服务器直接测：
 * 字节有没有写全、进度对不对、请求头有没有带上。
 */
class MediaDownloaderTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val seenHeaders = CopyOnWriteArrayList<String>()

    private val payload = ByteArray(200_000) { index -> (index % 251).toByte() }

    /** 加密分片解密后应该得到的明文。 */
    private val encryptedPlain = byteArrayOf(1, 2, 3, 4)

    /** 用分片序号当 IV 的那一片的明文。 */
    private val seqPlain = byteArrayOf(5, 6)

    /** AES-128 的密钥固定 16 字节。 */
    private val aesKey = ByteArray(16) { index -> (index + 1).toByte() }

    /** 播放列表里显式给的 IV。 */
    private val explicitIv = ByteArray(16) { index -> index.toByte() }

    /** 加密后的密文（测试里现算，和播放列表里的 IV 对得上）。 */
    private fun encrypt(data: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    /** media sequence 号当 IV：128 位大端整数（和下载器里的实现一致）。 */
    private fun sequenceIv(mediaSequence: Long): ByteArray {
        val iv = ByteArray(16)
        var value = mediaSequence
        for (index in iv.indices.reversed()) {
            iv[index] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        return iv
    }

    /** true 时故意不发 Content-Length（分块传输），进度条只能是不确定态。 */
    private var chunked = false

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    @Test
    fun `把整段字节写进输出流并按总长度报进度`() = runBlocking {
        val sink = ByteArrayOutputStream()
        val progress = mutableListOf<Pair<Long, Long?>>()

        val written = MediaDownloader().download(
            url = "$base/media/video.mp4",
            headers = mapOf("Referer" to "https://www.bilibili.com/", "User-Agent" to "test-ua"),
            sink = sink,
            onProgress = { done, total -> progress += done to total },
        )

        assertEquals(payload.size.toLong(), written)
        assertArrayEquals(payload, sink.toByteArray())
        // 请求头必须原样带上，否则 CDN 403
        // （JDK 的 HttpServer 会把头名归一成「首字母大写」，所以这里统一按小写比对）
        assertTrue(seenHeaders.any { it.equals("referer: https://www.bilibili.com/", ignoreCase = true) })
        assertTrue(seenHeaders.any { it.equals("user-agent: test-ua", ignoreCase = true) })
        // 最后一次回调就是完整长度，进度不会永远停在 97%
        assertEquals(payload.size.toLong(), progress.last().first)
        assertEquals(payload.size.toLong(), progress.last().second)
    }

    @Test
    fun `服务端不给长度时总长度是null`() = runBlocking {
        chunked = true
        val sink = ByteArrayOutputStream()
        val progress = mutableListOf<Pair<Long, Long?>>()

        val written = MediaDownloader().download("$base/media/video.mp4", emptyMap(), sink) { done, total ->
            progress += done to total
        }

        assertEquals(payload.size.toLong(), written)
        assertTrue(progress.all { it.second == null })
        assertArrayEquals(payload, sink.toByteArray())
    }

    @Test
    fun `HLS主列表选择最高码率并合并相对地址分片`() = runBlocking {
        val sink = ByteArrayOutputStream()
        val headers = mapOf("Referer" to "https://video.example/")

        val written = MediaDownloader().downloadHls("$base/master.m3u8", headers, sink)

        assertArrayEquals(byteArrayOf(1, 2, 3, 4), sink.toByteArray())
        assertEquals(4L, written)
        assertTrue(seenHeaders.any { it.equals("referer: https://video.example/", ignoreCase = true) })
    }

    /** 主列表带 RESOLUTION 时要列出各档清晰度，供界面选。 */
    @Test
    fun `HLS主列表列出各档清晰度`() = runBlocking {
        val qualities = MediaDownloader().hlsQualities("$base/master.m3u8", emptyMap())
        assertEquals(listOf("1080P", "540P"), qualities.map { it.label })
        assertEquals(listOf(1080, 540), qualities.map { it.height })
        assertTrue(qualities.first().url.endsWith("/stream/high/index.m3u8"))
        // 不是主列表（只有分片）时没有可选档
        assertTrue(MediaDownloader().hlsQualities("$base/stream/low.m3u8", emptyMap()).isEmpty())
    }

    /** 限高选档：取不超过上限的最高一档；不限高取最高；一档都不满足时退回最低档。 */
    @Test
    fun `按限高挑清晰度`() {
        val q1080 = MediaQuality("a", "1080P", "u1", emptyMap(), height = 1080)
        val q720 = MediaQuality("b", "720P", "u2", emptyMap(), height = 720)
        val q480 = MediaQuality("c", "480P", "u3", emptyMap(), height = 480)
        val all = listOf(q1080, q720, q480)
        assertEquals(q1080, pickQuality(all, 0))
        assertEquals(q720, pickQuality(all, 720))
        assertEquals(q720, pickQuality(all, 1000))
        assertEquals(q480, pickQuality(all, 360))
        assertNull(pickQuality(emptyList(), 720))
    }

    /**
     * 加密的 HLS 现在能下了：取密钥 → 逐片解密 → 合并。
     *
     * 这是主流影视站的常见形态，以前这里直接抛「暂不支持加密的 HLS 视频下载」，
     * 用户在播放页点下载必然失败。
     */
    @Test
    fun `HLS加密分片取密钥解密后合并`() = runBlocking {
        val sink = ByteArrayOutputStream()

        val written = MediaDownloader().downloadHls(
            "$base/encrypted.m3u8",
            mapOf("Referer" to "https://www.bilibili.com/"),
            sink,
        )

        assertArrayEquals(encryptedPlain, sink.toByteArray())
        assertEquals(encryptedPlain.size.toLong(), written)
        // 取密钥和取分片都要带上播放时的请求头，CDN 少了 Referer 会 403
        assertTrue(seenHeaders.any { it.equals("referer: https://www.bilibili.com/", ignoreCase = true) })
    }

    /** 播放列表没给 IV 时，用分片的 media sequence 号当 IV（规范里的默认行为）。 */
    @Test
    fun `HLS加密分片没写IV时用分片序号当IV`() = runBlocking {
        val sink = ByteArrayOutputStream()

        MediaDownloader().downloadHls("$base/encrypted-seq.m3u8", emptyMap(), sink)

        assertArrayEquals(seqPlain, sink.toByteArray())
    }

    /** 字节范围分片：按 Range 只取那一段。 */
    @Test
    fun `HLS字节范围分片按Range取那一段`() = runBlocking {
        val sink = ByteArrayOutputStream()

        MediaDownloader().downloadHls("$base/range.m3u8", emptyMap(), sink)

        assertArrayEquals(byteArrayOf(7, 8, 9), sink.toByteArray())
        assertTrue(seenHeaders.any { it.equals("range: bytes=2-4", ignoreCase = true) })
    }

    /** fMP4：初始化段先写，再写分片；容器要认成 MP4（文件名的扩展名靠它）。 */
    @Test
    fun `HLS的fMP4先写初始化段再写分片`() = runBlocking {
        val sink = ByteArrayOutputStream()

        MediaDownloader().downloadHls("$base/fmp4.m3u8", emptyMap(), sink)

        assertArrayEquals(byteArrayOf(9, 9) + byteArrayOf(1, 2), sink.toByteArray())
        assertEquals(HlsContainer.MP4, MediaDownloader().hlsContainer("$base/fmp4.m3u8", emptyMap()))
        assertEquals(HlsContainer.TS, MediaDownloader().hlsContainer("$base/encrypted.m3u8", emptyMap()))
    }

    /** 明文里写着别的加密方式时要明确报错，别下出一堆乱码。 */
    @Test
    fun `HLS不支持的加密方式明确报错`() = runBlocking {
        val error = runCatching {
            MediaDownloader().downloadHls("$base/sample-aes.m3u8", emptyMap(), ByteArrayOutputStream())
        }.exceptionOrNull() as LinkResolveException

        assertTrue(error.message!!.contains("SAMPLE-AES"))
    }

    @Test
    fun `HLS重定向后按最终播放列表地址解析分片`() = runBlocking {
        val sink = ByteArrayOutputStream()

        MediaDownloader().downloadHls("$base/redirect.m3u8", emptyMap(), sink)

        assertArrayEquals(byteArrayOf(1, 2, 3, 4), sink.toByteArray())
    }

    @Test
    fun `媒体下载客户端不限制整次下载时长`() {
        assertEquals(0, mediaDownloadClient().callTimeoutMillis)
    }

    @Test
    fun `服务器报错时抛出带状态码的异常`() = runBlocking {
        val error = runCatching {
            MediaDownloader().download("$base/missing.mp4", emptyMap(), ByteArrayOutputStream())
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("404"))
    }

    @Test
    fun `文件名去掉非法字符并补上扩展名`() {
        // 标题里的 "/" 是非法文件名字符，会被换成下划线
        assertEquals("【标题】一半_一半.mp4", downloadableFileName("【标题】一半/一半", "$base/a.mp4"))
        assertEquals("video.mp4", downloadableFileName("", "$base/a.mp4"))
        // 标题已经是 movie.mp4 时不该拼成 movie.mp4.mp4
        assertEquals("movie.mp4", downloadableFileName("movie.mp4", "$base/movie.mp4"))
        assertEquals("video.mp4", downloadableFileName(null, "$base/play/?video_id=v1"))
        assertEquals("x.mkv", downloadableFileName("x", "$base/v.mkv"))
        assertEquals("剧名.ts", downloadableFileName("剧名", "$base/video.m3u8"))
        assertEquals("很长".repeat(30).take(60) + ".mp4", downloadableFileName("很长".repeat(30), "$base/v.mp4"))
        assertEquals("video.mp4", downloadableFileName("   ", "$base/v.mp4"))
        assertEquals("movie.mp4", downloadableDashFileName("movie.m4s", "$base/video.m4s"))
        assertEquals("video.mp4", downloadableDashFileName(null, "$base/stream.mpd"))
    }

    @Test
    fun `HLS和DASH不当作可下载文件`() {
        assertTrue(canDownloadDirectly("$base/media/video.mp4"))
        assertTrue(canDownloadDirectly("https://cdn.example.com/play/?video_id=v1"))
        assertTrue(!canDownloadDirectly("$base/live/index.m3u8"))
        assertTrue(!canDownloadDirectly("$base/stream.mpd"))
    }

    @Test
    fun `mime和可读大小`() {
        assertEquals("video/mp4", mimeTypeOf("a.mp4"))
        assertEquals("video/x-matroska", mimeTypeOf("a.mkv"))
        assertEquals("audio/mpeg", mimeTypeOf("a.mp3"))
        assertEquals("video/mp2t", mimeTypeOf("a.ts"))
        assertEquals("video/mp4", mimeTypeOf("没有扩展名"))
        assertEquals("1 KB", readableSize(1024))
        assertEquals("1.0 MB", readableSize(1024 * 1024))
        assertNull(extensionOf("$base/play/?video_id=1"))
    }

    private fun handle(exchange: HttpExchange) {
        exchange.requestHeaders.forEach { (name, values) -> values.forEach { seenHeaders += name + ": " + it } }
        when (exchange.requestURI.path) {
            "/master.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000,RESOLUTION=960x540\nstream/low.m3u8\n" +
                    "#EXT-X-STREAM-INF:BANDWIDTH=2000,RESOLUTION=1920x1080\nstream/high/index.m3u8\n",
                "application/vnd.apple.mpegurl",
            )
            "/redirect.m3u8" -> {
                exchange.responseHeaders.add("Location", "$base/stream/high/index.m3u8")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
                return
            }
            "/stream/low.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXTINF:2,\nlow.ts\n#EXT-X-ENDLIST\n",
                "application/vnd.apple.mpegurl",
            )
            "/stream/high/index.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXTINF:2,\npart-1.ts\n#EXTINF:2,\npart-2.ts\n#EXT-X-ENDLIST\n",
                "application/vnd.apple.mpegurl",
            )
            "/stream/high/part-1.ts" -> return respond(exchange, byteArrayOf(1, 2), "video/mp2t")
            "/stream/high/part-2.ts" -> return respond(exchange, byteArrayOf(3, 4), "video/mp2t")
            "/encrypted.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\",IV=0x000102030405060708090a0b0c0d0e0f\n" +
                    "#EXTINF:2,\nenc-1.ts\n",
                "application/vnd.apple.mpegurl",
            )
            "/encrypted-seq.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:7\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\n" +
                    "#EXTINF:2,\nenc-seq.ts\n",
                "application/vnd.apple.mpegurl",
            )
            "/sample-aes.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://key\"\n#EXTINF:2,\npart.ts\n",
                "application/vnd.apple.mpegurl",
            )
            "/key.bin" -> return respond(exchange, aesKey, "application/octet-stream")
            "/enc-1.ts" -> return respond(exchange, encrypt(encryptedPlain, explicitIv), "video/mp2t")
            "/enc-seq.ts" -> return respond(exchange, encrypt(seqPlain, sequenceIv(7)), "video/mp2t")
            "/range.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXTINF:2,\n#EXT-X-BYTERANGE:3@2\nrange.bin\n",
                "application/vnd.apple.mpegurl",
            )
            "/range.bin" -> {
                // JDK 的 HttpServer 不自动处理 Range，这里按请求头切一段
                val whole = byteArrayOf(5, 6, 7, 8, 9)
                val range = exchange.requestHeaders.getFirst("Range")
                val body = if (range == null) {
                    whole
                } else {
                    val parts = range.removePrefix("bytes=").split("-")
                    val start = parts[0].toIntOrNull() ?: 0
                    val end = parts.getOrNull(1)?.toIntOrNull() ?: (whole.size - 1)
                    whole.copyOfRange(start, (end + 1).coerceAtMost(whole.size))
                }
                return respond(exchange, body, "video/mp2t")
            }
            "/fmp4.m3u8" -> return respond(
                exchange,
                "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:2,\nfrag.mp4\n",
                "application/vnd.apple.mpegurl",
            )
            "/init.mp4" -> return respond(exchange, byteArrayOf(9, 9), "video/mp4")
            "/frag.mp4" -> return respond(exchange, byteArrayOf(1, 2), "video/mp4")
        }
        if (exchange.requestURI.path != "/media/video.mp4") {
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
            return
        }
        exchange.responseHeaders.add("Content-Type", "video/mp4")
        exchange.sendResponseHeaders(200, if (chunked) 0 else payload.size.toLong())
        exchange.responseBody.use { it.write(payload) }
    }

    private fun respond(exchange: HttpExchange, body: String, contentType: String) =
        respond(exchange, body.toByteArray(Charsets.UTF_8), contentType)

    private fun respond(exchange: HttpExchange, body: ByteArray, contentType: String) {
        exchange.responseHeaders.add("Content-Type", contentType)
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }
}
