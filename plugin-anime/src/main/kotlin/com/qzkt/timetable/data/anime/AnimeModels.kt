package com.qzkt.timetable.data.anime

import com.qzkt.timetable.ui.player.link.MediaQuality
import com.qzkt.timetable.ui.player.link.MediaPart
import kotlinx.serialization.Transient
import kotlinx.serialization.Serializable

/** 列表 / 搜索结果里的一部番。 */
@Serializable
data class AnimeItem(
    /** 所属源的唯一名（bfzy / liangzi …），收藏和进度都挂在「源 + id」上。 */
    val source: String,
    val id: String,
    val name: String,
    val pic: String = "",
    /** 备注，一般是「更新至第 N 集」「已完结」这类。 */
    val remark: String = "",
    /** 分类、标签、简介等用于本地内容筛选的资源站元数据。 */
    val filterMetadata: String = "",
    /**
     * 资源站给的分类 / 标签（type_name、vod_type_name、vod_class、vod_tag）。
     *
     * 单独拆出来是因为 AI 过滤要靠「资源站自己标的分类」判定（AI漫剧、漫剧这些），
     * 而 [filterMetadata] 里混着剧情简介 —— 简介是剧情文本，
     * 正常剧里也会出现「AI诊断」「女扮男装」这种词，拿它判 AI 会大面积误伤真人剧。
     */
    val categoryMeta: String = "",
    /**
     * 资源站给的剧情简介（vod_content）。
     *
     * 单独存一份是因为 AI 过滤要认资源站打在简介尾部的 AIGC 声明
     * （"本片为AIGC作品"），而 [filterMetadata] 里的 vod_blurb 是被截断过的前 100 字，
     * 尾注不在里面。简介是剧情文本，所以只用非常窄的规则去扫它。
     */
    val contentMeta: String = "",
)

/** 一集可播放的内容。 */
@Serializable
data class Episode(
    val label: String,
    val url: String,
)

enum class AnimeSynopsisSource {
    DOUBAN,
    SOURCE_FALLBACK,
}

/** 详情页完整数据（含剧集列表）。 */
data class AnimeDetail(
    val source: String,
    val id: String,
    val name: String,
    val pic: String = "",
    val remark: String = "",
    val year: String = "",
    val area: String = "",
    val genre: String = "",
    /** 简介（已去掉 HTML 标签）。 */
    val content: String = "",
    val synopsisSource: AnimeSynopsisSource = AnimeSynopsisSource.SOURCE_FALLBACK,
    val episodes: List<Episode> = emptyList(),
    /** 选中的播放源名（vod_play_from 里那一栏），历史页副标题显示用。 */
    val playFrom: String = "",
)

/** 本地收藏的一条追番。 */
@Serializable
data class AnimeFavorite(
    val source: String,
    val id: String,
    val name: String,
    val pic: String = "",
    val remark: String = "",
    val addedAt: Long,
)

/** 观看进度：看到第几集。 */
@Serializable
data class AnimeProgress(
    val source: String,
    val id: String,
    val name: String = "",
    val pic: String = "",
    /** 0 起的集数下标（剧集列表里的位置）。 */
    val episodeIndex: Int,
    val episodeLabel: String,
    val episodeCount: Int = 0,
    val updatedAt: Long,
    /**
     * 看到第几毫秒 / 这一集总长（毫秒）。
     *
     * 历史页要显示「00:42 / 23:40」并显示断点进度条，光有集数不够。
     * 旧数据没有这两个字段，默认 0 —— 界面在两者都为 0 时不显示进度。
     */
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** 播放源名（「稀饭」「奇优」这类），历史页副标题用；没有就留空。 */
    val playFrom: String = "",
)

/** 交给播放器页的播放请求。带上整部番的上下文，播放器页里才能直接选集换集。 */
@Serializable
data class AnimePlayRequest(
    /** 当前要播的那集地址。 */
    val url: String,
    /** 显示在播放器标题上的，形如「番名 · 第 N 集」。 */
    val title: String,
    val source: String = "",
    val id: String = "",
    val name: String = "",
    val episodes: List<Episode> = emptyList(),
    /** 当前集的下标（0 起）。 */
    val currentIndex: Int = 0,
    /** 作品简介（B站 desc / 抖音文案）；链接解析时带过来显示在播放页底部。 */
    val description: String? = null,
    /** 封面图地址（影视海报 / 解析封面）；简介顶部的封面行用。 */
    val pic: String? = null,
    /**
     * DASH 视频流地址（B站高清）。非空时播放器把它和 [audioUrl] 合并播放，
     * 这时 [url] 只是兜底（合并失败 / 播放器不支持时回退用它）。
     */
    val videoUrl: String? = null,
    /** DASH 音频流地址，与 [videoUrl] 成对出现。 */
    val audioUrl: String? = null,
    /**
     * 可切换的清晰度档位（B站按 qn / 抖音按 bit_rate）。
     *
     * 从「链接解析」进来的 B 站视频靠它在播放页切清晰度 —— 换档要带 qn 重新解析，
     * 光靠 ExoPlayer 的轨道限高只能在**当前这一路流内**选，拿不到更高画质。
     */
    @Transient
    val qualities: List<MediaQuality> = emptyList(),
    /** 当前档位标识（[MediaQuality.key]）。 */
    val qualityKey: String? = null,
    /**
     * 原始解析输入（分享文案 / 链接）。换清晰度、换集时要靠它重新解析。
     * 影视页进来的没有这个值（那种情况用 [episodes]）。
     */
    val resolveInput: String? = null,
    /**
     * 这部剧的可播条目（B站分P / 番剧剧集），与 [episodes] 不同：
     * [episodes] 是影视站的选集（换了要重新取影视源地址），
     * [parts] 是链接解析出来的分集（换了要带 qn/page 重新解析）。
     */
    @Transient
    val parts: List<com.qzkt.timetable.ui.player.link.MediaPart> = emptyList(),
    /** 当前播的是 [parts] 里的第几个（0 起）。 */
    val partIndex: Int = 0,
    /**
     * 播放源名（「稀饭」「奇优」「播放源1」这类），历史页副标题显示用。
     * 影视站的源一般会给（vod_play_from 里的那一栏），链接解析的没有。
     */
    val playFrom: String? = null,
)
