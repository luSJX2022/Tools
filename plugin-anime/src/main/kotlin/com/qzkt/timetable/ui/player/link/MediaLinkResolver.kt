package com.qzkt.timetable.ui.player.link

/**
 * 播放器那一栏的入口：给一段用户粘贴的内容，判断是不是 B站 / 抖音 / 芒果 TV / 咪咕视频 分享链接，
 * 是就解析成一条能直接播的地址。
 *
 * 不是分享链接（比如 `.m3u8` 直链）时 [detectShareLink] 返回 null，
 * 调用方按原来的方式当普通流地址处理。
 */
import com.qzkt.timetable.data.anime.animeLog

class MediaLinkResolver(
    private val bilibili: BilibiliResolver = BilibiliResolver(),
    private val douyin: DouyinResolver = DouyinResolver(),
    private val mango: MangoTvResolver = MangoTvResolver(),
    private val migu: MiguVideoResolver = MiguVideoResolver(),
) {

    /**
     * @param qualityKey 用户在清晰度菜单里选的档位（[MediaQuality.key]）。
     *   B站要按这个 qn 再问一次 playurl；抖音各档地址解析时就拿到了，直接挑。
     *   null = 按平台默认（B站登录 1080P / 未登录 720P，抖音分享页给的那一路）。
     */
    suspend fun resolve(
        text: String,
        userHeaders: Map<String, String> = emptyMap(),
        qualityKey: String? = null,
    ): ResolvedMedia {
        val link = detectShareLink(text)
            ?: throw LinkResolveException("这既不是 B站/抖音/芒果 TV/咪咕视频 分享链接，也不是常规的流媒体地址")
        val platform = when (link) {
            is MediaLink.Bilibili -> "B站"
            is MediaLink.Douyin -> "抖音"
            is MediaLink.MangoTv -> "芒果TV"
            is MediaLink.MiguVideo -> "咪咕视频"
        }
        animeLog("INFO", "识别到「" + platform + "」分享链接，开始解析" + (qualityKey?.let { "（指定清晰度 $it）" } ?: ""), null)
        return try {
            when (link) {
                is MediaLink.Bilibili -> bilibili.resolve(link, userHeaders, qnOfKey(qualityKey))
                is MediaLink.Douyin -> douyin.resolve(link, userHeaders).withQuality(qualityKey)
                is MediaLink.MangoTv -> mango.resolve(link, userHeaders, qualityKey)
                is MediaLink.MiguVideo -> migu.resolve(link, userHeaders, qualityKey)
            }
        } catch (e: Exception) {
            animeLog("ERROR", platform + " 链接解析失败", e)
            throw e
        }
    }

    /** `qn80` → 80；不是 B站档位标识（或没选）时返回 0，让解析器自己按登录状态挑。 */
    private fun qnOfKey(key: String?): Int =
        key?.takeIf { it.startsWith("qn") }?.removePrefix("qn")?.toIntOrNull() ?: 0
}

/**
 * 在已解析的结果里换一档清晰度（不联网）。
 *
 * 只有那一档的地址已经拿到手才换得动（抖音各档、HLS 变体、B站 DASH 各档）；
 * 地址为空时原样返回，调用方要带着 key 重新 [MediaLinkResolver.resolve] 一次。
 *
 * 走 DASH 的结果（[videoUrl] 非空）换档时，视频流跟着换，音频流保持不动 ——
 * 音频只有一路，换来换去没意义。兜底地址 [url] 也一起更新。
 */
fun ResolvedMedia.withQuality(key: String?): ResolvedMedia {
    if (key == null || key == qualityKey) return this
    val picked = qualities.firstOrNull { it.key == key } ?: return this
    if (picked.url.isBlank()) return this
    return if (videoUrl != null) {
        copy(url = picked.url, videoUrl = picked.url, headers = picked.headers, qualityKey = picked.key)
    } else {
        copy(url = picked.url, headers = picked.headers, qualityKey = picked.key)
    }
}
