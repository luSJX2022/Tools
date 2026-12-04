package com.qzkt.timetable.ui.player.link

/**
 * 解析结果里的一档清晰度。
 *
 * 同一条作品往往有好几路流（B站按 qn 分档、抖音按 bit_rate 分档、HLS 按变体分档），
 * 以前解析器只挑一路给用户，想换个清晰度只能重新找链接。这里把「能选的档」都带出来，
 * 界面列成菜单，选哪档就用哪档的地址去播放 / 下载。
 *
 * [url] 只有**已经换到手**的那一档才有值：B站换档要再问一次 playurl，抖音 / HLS 的
 * 各档地址解析时就一起拿到了。没换到手的档 url 为空，界面不会把它当直链展示 ——
 * 用户点它时走 [MediaLinkResolver.switchQuality] 现换。
 */
data class MediaQuality(
    /** 档位的稳定标识（B站 `qn80`、抖音 `dy0`、HLS `hls0`），切档时回传给解析器。 */
    val key: String,
    /** 给人看的档位名：1080P / 720P60 / 4K。 */
    val label: String,
    /** 这一档的播放地址；还没换到手时为空。 */
    val url: String,
    /** 这一档地址要带的请求头（CDN 校验 Referer / UA，换档后可能不同）。 */
    val headers: Map<String, String>,
    /** 分辨率高（1080 / 720）；平台没给时为 0，用来排序和「限高」选档。 */
    val height: Int = 0,
    /** 码率（HLS 变体给 BANDWIDTH）；没有时为 0。 */
    val bandwidth: Long = 0L,
    /** 这一档的文件大小（字节）；平台没给时为 null。 */
    val size: Long? = null,
    /** 选这一档的前提（例如「需登录」）；没有前提时为 null。 */
    val note: String? = null,
) {
    /** 菜单里的一行：档位名 + 体积（拿得到时）+ 前提说明。 */
    val menuLabel: String
        get() = buildString {
            append(label)
            size?.takeIf { it > 0 }?.let { append(" · ").append(readableSize(it)) }
            note?.takeIf { it.isNotBlank() }?.let { append("（").append(it).append("）") }
        }
}

/**
 * 按「不超过 [maxHeight] 的最高一档」挑清晰度，给批量下载 / 设置里的默认画质用。
 *
 * [maxHeight] <= 0 表示不限高，直接取最高一档；一档都认不出高度时退回第一档
 * （解析器给的顺序就是平台自己的优先级）。
 */
fun pickQuality(qualities: List<MediaQuality>, maxHeight: Int): MediaQuality? {
    if (qualities.isEmpty()) return null
    if (maxHeight <= 0) return qualities.maxByOrNull { it.height } ?: qualities.first()
    return qualities.filter { it.height in 1..maxHeight }.maxByOrNull { it.height }
        ?: qualities.minByOrNull { it.height }
        ?: qualities.first()
}

/** B站 qn → 分辨率高；认不出的档按 0 处理（不参与限高比较）。 */
internal fun biliQualityHeight(qn: Int): Int = when (qn) {
    6 -> 240
    16 -> 360
    32 -> 480
    64, 74 -> 720
    80, 112, 116 -> 1080
    120 -> 2160
    125, 126 -> 2160
    127 -> 4320
    else -> 0
}
