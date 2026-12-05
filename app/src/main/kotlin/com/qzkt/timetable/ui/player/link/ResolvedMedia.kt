package com.qzkt.timetable.ui.player.link

/**
 * 解析结果：一条能直接交给播放器的地址，外加它需要的请求头和作品信息。
 *
 * [headers] 是「用户填的 + 平台要求的」合并结果，调用方直接塞给
 * [com.qzkt.timetable.ui.player.StreamHeaders] 就行。
 * 作品信息（播放量 / 简介 / 发布时间 / 作者 / 封面）解析器能拿到多少给多少，
 * 拿不到的字段是 null —— 界面上跳过不显示。
 */
data class ResolvedMedia(
    val url: String,
    val title: String?,
    val headers: Map<String, String>,
    /** 来源平台；普通流地址（直链）不走平台解析，为 null。 */
    val platform: MediaPlatform?,
    /** 需要提醒用户、但不算失败的情况（例如视频被切成多段，只取了第一段）。 */
    val warning: String? = null,
    /** 播放量（次数）；平台不公开时为 null。 */
    val playCount: Long? = null,
    /** 简介 / 作品描述。 */
    val description: String? = null,
    /** 发布时间（epoch 秒）。 */
    val publishTime: Long? = null,
    /** 作者 / UP主。 */
    val author: String? = null,
    /** 封面图地址。 */
    val cover: String? = null,
    /** 图集作品的原图直链（普通视频为空）。 */
    val images: List<String> = emptyList(),
    /** 作品带的背景音乐直链（抖音图文 / 视频作品可能有；没有 BGM 时为 null）。 */
    val musicUrl: String? = null,
    /** 背景音乐名（[musicUrl] 为空时无意义）。 */
    val musicTitle: String? = null,
    /**
     * 可选的清晰度档位（B站按 qn、抖音按 bit_rate）。只有一档或拿不到分档时为空，
     * 界面就不显示清晰度选择器。[url] 对应当前选中的那一档（见 [qualityKey]）。
     */
    val qualities: List<MediaQuality> = emptyList(),
    /** 当前选中的档位标识（[MediaQuality.key]）；没有分档时为 null。 */
    val qualityKey: String? = null,
    /**
     * DASH 视频流地址。非空时播放器把它和 [audioUrl] 合并播放（B站高清靠这条路，
     * MP4 直链拿不到 1080P+ / 4K）；[url] 这时只是兜底地址。
     */
    val videoUrl: String? = null,
    /** DASH 音频流地址，与 [videoUrl] 成对出现。 */
    val audioUrl: String? = null,
    /**
     * 这部作品的**全部可播条目**（B站分P / 番剧剧集）。
     *
     * 播放页的「选集」用它 —— 以前只有从影视页进来才带集列表，
     * 从「链接解析」进来的 B 站视频拿不到分P，播放页就没有选集按钮。
     *
     * 为空表示这是一条独立的视频（或解析结果里没有多集信息），不显示选集。
     */
    val parts: List<MediaPart> = emptyList(),
    /** 当前播的是 [parts] 里的第几个（0 起）。 */
    val partIndex: Int = 0,
)

/**
 * 一条可播条目：B站的一个分P，或番剧的一集。
 *
 * [resolvedUrl] 非空表示这一条已经拿到直链（切换时直接用，不再请求接口）；
 * 为空表示要带 [page] 重新解析（B站分P需要 cid，番剧需要 epId）。
 */
data class MediaPart(
    val label: String,
    /** B站分P序号（1 起）；番剧用 0。 */
    val page: Int = 0,
    /**
     * 直接指向**这一集**的链接，重新解析时用它。
     *
     * 为什么需要：换集不能拿"原链接"再解析一次 —— 原链接指向的还是原来那一集，
     * 解析回来一模一样，「换集」等于没换（踩过）。
     * 分P 要带 `?p=N`，番剧要换成 `/bangumi/play/ep{epId}`。
     */
    val link: String = "",
    /** 已解析好的直链；没有就是 null。 */
    val resolvedUrl: String? = null,
    /** 这一集的 DASH 视频流（有就复用，省一次接口）。 */
    val videoUrl: String? = null,
    /** 这一集的 DASH 音频流。 */
    val audioUrl: String? = null,
)

/**
 * 解析失败。message 会原样显示给用户，所以写成人话，并带上接口报的原因。
 */
class LinkResolveException(message: String, cause: Throwable? = null) : Exception(message, cause)
