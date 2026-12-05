package com.qzkt.timetable.ui.player.link

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

/** 芒果 TV PC Web 播放接口解析器。 */
class MangoTvResolver(
    private val client: OkHttpClient = defaultLinkClient(),
    private val apiBase: String = "https://pcweb.api.mgtv.com",
    private val webBase: String = "https://www.mgtv.com",
    private val deviceId: String = UUID.randomUUID().toString().replace("-", "").take(16),
) {

    suspend fun resolve(
        link: MediaLink.MangoTv,
        userHeaders: Map<String, String> = emptyMap(),
        qualityKey: String? = null,
    ): ResolvedMedia = withContext(Dispatchers.IO) {
        val headers = userHeaders + mapOf(
            "User-Agent" to MANGO_UA,
            "Referer" to "$webBase/",
        )
        val videoId = resolveVideoId(link, headers)
        val timestamp = System.currentTimeMillis() / 1000
        val common = linkedMapOf(
            "video_id" to videoId,
            "did" to deviceId,
            "suuid" to deviceId,
            "cxid" to "pc2",
            "entranceType" to "0",
            "tk2" to mangotvTk2(deviceId, timestamp),
            "type" to "pch5",
            "pno" to "1030",
            "timestamp" to timestamp.toString(),
            "auth_mode" to "1",
            "_support" to "10000000",
            "src" to "",
            "abroad" to "0",
            "allowedRC" to "1",
        )

        val videoData = requestData("/player/video", common, headers)
        val drmType = videoData.optJSONObject("drm")?.optString("drmType").orEmpty()
        if (drmType.isNotBlank() && !drmType.equals("0", true) && !drmType.equals("none", true)) {
            throw LinkResolveException("该芒果 TV 视频受 DRM 保护，暂不支持解析")
        }
        val info = videoData.optJSONObject("info") ?: JSONObject()

        val requestedDefinition = qualityKey?.removePrefix("mgtv")?.toIntOrNull()
        val streamParams = common + mapOf(
            "playType" to "1",
            "definitionType" to "2",
            "definition" to (requestedDefinition ?: 0).toString(),
            "fileSourceType" to "",
            "vf" to "",
        )
        val streamData = requestData("/video/streamList", streamParams, headers)
        val streams = parseMangoStreams(streamData)
            .sortedWith(compareByDescending<MangoStream> { it.height }.thenByDescending { it.bitrate })
        // 把接口实际给了哪些档、有没有给地址、标没标付费打出来：会员档拿不到时，
        // 一眼能分清是「接口没给地址（登录态/签名问题）」还是「我们判错了」。
        if (streams.isNotEmpty()) {
            android.util.Log.i(
                "QzLink",
                "芒果TV 档位：" + streams.joinToString(" ") {
                    "${it.label}(def=${it.definition} needPay=${it.needPay} url=${if (it.url.isBlank()) "空" else "有"})"
                },
            )
        }
        // 权限判定以「接口有没有给地址」为准：账号是会员时，1080P / 4K 那几档会带回
        // 真实 url；不是会员时这些档 url 是空的。needPay 只是「这一档要付费身份」的标记，
        // 之前拿它当「不可播」直接丢掉，等于会员账号也永远只能看免费档。
        val playable = streams.filter { it.url.isNotBlank() }
        if (playable.isEmpty()) {
            throw LinkResolveException(
                if (streams.any { it.needPay }) {
                    "芒果 TV 只返回了需要会员的视频流：请到「解析设置 → 账号」登录会员账号" +
                        "（登录页右上角切到「电脑浏览器」）后重新解析"
                } else {
                    "芒果 TV 没有返回可播放的视频流（可能需要登录，或这个视频不支持网页播放）"
                },
            )
        }

        val selected = playable.firstOrNull { it.definition == requestedDefinition } ?: playable.first()
        val selectedUrl = resolveStreamUrl(selected, streamData, headers)
        val qualities = streams.map { stream ->
            val chosen = stream.fileId == selected.fileId && stream.definition == selected.definition
            MediaQuality(
                key = "mgtv${stream.definition}",
                label = stream.label,
                url = if (chosen) selectedUrl else "",
                headers = headers,
                height = stream.height,
                bandwidth = stream.bitrate,
                size = stream.size.takeIf { it > 0 },
                // 接口给了地址说明这一档当前账号能播（会员已生效），不再标「需要会员」；
                // 没给地址又标了付费的，才提示需要会员。
                note = if (stream.url.isBlank() && stream.needPay) "需要会员" else null,
            )
        }
        val title = listOfNotNull(
            info.optString("title").ifBlank { null },
            info.optString("partName").ifBlank { null },
        ).joinToString(" · ").ifBlank { null }

        // 分集：芒果的影视 / 综艺都是「一集一个 video_id」。
        // 拿不到就返回空列表，播放页不显示选集按钮（不硬塞一个只有一条的列表）。
        val parts = runCatching { fetchParts(videoId, selectedUrl, headers) }.getOrDefault(emptyList())
        val currentPart = parts.indexOfFirst { it.link.contains(videoId) }.coerceAtLeast(0)

        ResolvedMedia(
            url = selectedUrl,
            title = title,
            headers = headers,
            platform = MediaPlatform.MANGOTV,
            description = info.optString("desc").ifBlank { null },
            cover = info.optString("thumb").ifBlank { null },
            qualities = qualities,
            qualityKey = "mgtv${selected.definition}",
            parts = parts,
            partIndex = currentPart,
            warning = if (requestedDefinition != null && requestedDefinition != selected.definition) {
                "想要的清晰度没有可播放流，已改用 ${selected.label}"
            } else {
                null
            },
        )
    }

    /**
     * 拉整部剧的分集列表。
     *
     * 芒果的形态是「一集一个 video_id」，所以换集就是换 video_id 重新解析一遍。
     * 接口 `/episode/list` 里 `list` 是正片（t1 是集号），`short` 是花絮片段 ——
     * 只取正片，花絮混进选集里会很乱。
     *
     * 当前这一集的直链直接用现有的（不再多请求一次），其余留给切换时解析。
     */
    private suspend fun fetchParts(
        currentVideoId: String,
        currentUrl: String,
        headers: Map<String, String>,
    ): List<MediaPart> {
        val data = requestData("/episode/list", mapOf("video_id" to currentVideoId), headers)
        val array = data.optJSONArray("list")?.takeIf { it.length() > 0 }
            ?: data.optJSONArray("short")?.takeIf { it.length() > 0 }
            ?: return emptyList()
        // 只有一集就没有「选集」这回事，不占按钮
        if (array.length() <= 1) return emptyList()

        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val vid = item.optString("video_id").ifBlank { return@mapNotNull null }
            val label = item.optString("t1").ifBlank { item.optString("t3") }
                .ifBlank { "第 " + (index + 1) + " 集" }
            MediaPart(
                label = label,
                page = 0,
                // 指向这一集自己的链接：换集时拿它重新解析
                link = webBase + "/s/" + vid + ".html",
                resolvedUrl = if (vid == currentVideoId) currentUrl else null,
            )
        }
    }

    private suspend fun resolveVideoId(link: MediaLink.MangoTv, headers: Map<String, String>): String {
        link.videoId?.takeIf { it.isNotBlank() }?.let { return it }
        val response = client.fetch(link.url, headers)
        if (response.code !in 200..299) throw LinkResolveException("芒果 TV 页面请求失败：HTTP ${response.code}")
        parseMangoTvUrl(response.finalUrl).videoId?.let { return it }
        val fromHtml = Regex("""(?:videoId|video_id|vid)["']?\s*[:=]\s*["']?(\d{5,})""").find(response.body)?.groupValues?.get(1)
        return fromHtml ?: throw LinkResolveException("这个芒果 TV 链接里没有视频 ID")
    }

    private suspend fun requestData(
        path: String,
        params: Map<String, String>,
        headers: Map<String, String>,
    ): JSONObject {
        val url = "${apiBase.trimEnd('/')}$path".toHttpUrl().newBuilder().apply {
            params.forEach { (name, value) -> addQueryParameter(name, value) }
        }.build()
        val response = client.fetch(url.toString(), headers)
        if (response.code !in 200..299) throw LinkResolveException("芒果 TV 接口请求失败：HTTP ${response.code}")
        val root = jsonOf(response.body, "芒果 TV 接口")
        if (root.optInt("code") != 200) {
            throw LinkResolveException(root.optString("err_msg").ifBlank { root.optString("msg").ifBlank { "芒果 TV 接口返回异常" } })
        }
        return root.optJSONObject("data") ?: throw LinkResolveException("芒果 TV 接口没有返回数据")
    }

    private suspend fun resolveStreamUrl(
        stream: MangoStream,
        streamData: JSONObject,
        headers: Map<String, String>,
    ): String {
        val raw = stream.url
        if (raw.startsWith("http", true) && raw.contains(".m3u8", true)) return raw
        val domain = streamData.optJSONArray("stream_domain")?.optString(0).orEmpty()
            .ifBlank { "https://web-disp.titan.mgtv.com" }
        val dispatchUrl = domain.toHttpUrl().resolve(raw)
            ?: throw LinkResolveException("芒果 TV 播放地址无效")
        val response = client.fetch(dispatchUrl.toString(), headers)
        if (response.code !in 200..299) throw LinkResolveException("芒果 TV 取流失败：HTTP ${response.code}")
        if (response.body.trimStart().startsWith("#EXTM3U")) return response.finalUrl
        val actual = runCatching { JSONObject(response.body).optString("info") }.getOrDefault("")
        if (actual.isBlank()) throw LinkResolveException("芒果 TV 没有返回可播放的 HLS 地址")
        return actual
    }

    private companion object {
        const val MANGO_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}

internal data class MangoStream(
    val definition: Int,
    val label: String,
    val url: String,
    val height: Int,
    val bitrate: Long,
    val size: Long,
    val fileId: String,
    val needPay: Boolean,
)

internal fun parseMangoStreams(data: JSONObject): List<MangoStream> {
    val array = data.optJSONArray("stream")
        ?: data.optJSONArray("stream_h265")
        ?: data.optJSONArray("stream_av01")
        ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val definition = item.optInt("definition")
        if (definition <= 0) return@mapNotNull null
        val height = item.optInt("videoHeight")
        MangoStream(
            definition = definition,
            label = item.optString("standardName").ifBlank { item.optString("barName").ifBlank { "${height}P" } },
            url = item.optString("url"),
            height = height,
            bitrate = item.optLong("filebitrate") * 1000,
            size = item.optLong("fileSize"),
            fileId = item.optString("fileId"),
            needPay = item.optInt("needPay") != 0,
        )
    }.distinctBy { it.definition to it.fileId }
}

/** 与芒果 TV PC Web 播放器一致的 tk2：Base64 URL-safe 后反转。 */
internal fun mangotvTk2(deviceId: String, timestampSeconds: Long): String {
    val raw = "did=$deviceId|pno=1030|ver=0.3.0301|clit=$timestampSeconds"
    return Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))
        .replace('+', '_')
        .replace('/', '~')
        .replace('=', '-')
        .reversed()
}
