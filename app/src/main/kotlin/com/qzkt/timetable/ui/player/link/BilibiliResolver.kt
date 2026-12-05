package com.qzkt.timetable.ui.player.link

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * B站：先用 view（番剧用 pgc）接口换到 cid，再用 playurl 接口换播放地址。
 *
 * 优先走 DASH：1080P+ / 60 帧 / 4K 只有音视频分离的 DASH 流才提供，
 * 播放服务会用 MergingMediaSource 合并；DASH 不可用时才退回 MP4 直链。
 *
 * 画质受登录状态限制：不登录一般只给到 720P；想上 1080P 就在「请求头」里填
 * `Cookie: SESSDATA=…`，这个 Cookie 会一起带给接口和 CDN。
 *
 * 播放地址在 B站自己的 CDN 上，必须带 `Referer: https://www.bilibili.com/`，
 * 否则 403 —— 返回的请求头里已经带上了。
 */
class BilibiliResolver(
    private val client: OkHttpClient = defaultLinkClient(),
    private val apiBase: String = "https://api.bilibili.com",
    private val webBase: String = "https://www.bilibili.com",
) {

    /** buvid 只取一次：解析器活着的这段时间里 Cookie 一直有效。 */
    private var buvidChecked = false

    /** 探测用的短超时客户端（只是探个字节，不该让人等 10 秒）。 */
    private val probeClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /**
     * @param quality 指定要的 qn（80=1080P、64=720P…）；0 表示按登录状态自动挑
     *   （登录 1080P、未登录 720P），也就是以前的行为。
     */
    suspend fun resolve(
        link: MediaLink.Bilibili,
        userHeaders: Map<String, String> = emptyMap(),
        quality: Int = 0,
    ): ResolvedMedia = withContext(Dispatchers.IO) { resolveBlocking(link, userHeaders, quality) }

    private fun resolveBlocking(
        link: MediaLink.Bilibili,
        userHeaders: Map<String, String>,
        quality: Int,
    ): ResolvedMedia {
        // 平台要求的头盖过用户填的同名头（上一路流留下的旧 Referer 不该带进来），
        // 其余头照旧，尤其是 SESSDATA 这种 Cookie —— 画质全靠它。
        val headers = userHeaders.cookiesIntoJar() + mapOf(
            "User-Agent" to BROWSER_UA,
            "Referer" to "$webBase/",
            // 少这两个头，接口也更容易被当成脚本（真机实测：只缺 Cookie 时就已经回 HTML 了）
            "Accept" to "application/json, text/plain, */*",
            "Accept-Language" to "zh-CN,zh;q=0.9",
        )
        ensureBuvid(headers)
        val target = if (link.hasId()) link else followShortLink(link, headers)
        return when {
            target.epId != null || target.ssId != null -> resolveBangumi(target, headers, quality)
            target.opusId != null -> resolveOpus(target.opusId, headers)
            target.cvId != null -> resolveArticle(target.cvId, headers)
            else -> resolveVideo(target, headers, quality)
        }
    }

    /**
     * 图文动态（图集）：走 `x/polymer/web-dynamic/v1/detail`，图片在
     * `major.draw.items[].src`（新版是 `major.opus.pics[].url`）。
     * 「转发专栏」型动态本身没有图片，图片在链接的专栏里 —— 拿到 [BiliImagePost.articleId]
     * 后再去专栏接口捞一次。
     */
    private fun resolveOpus(opusId: Long, headers: Map<String, String>): ResolvedMedia {
        val post = parseDynamicPost(client.fetch("$apiBase/x/polymer/web-dynamic/v1/detail?id=$opusId", headers).body)
        if (post.images.isEmpty() && post.articleId != null) {
            return resolveArticle(post.articleId, headers, fallbackTitle = post.title)
        }
        if (post.images.isEmpty()) {
            throw LinkResolveException("这条 B站动态里没有图片" + (post.title?.let { "（$it）" } ?: ""))
        }
        return ResolvedMedia(
            url = "",   // 图集不放播放地址，界面按图集展示
            title = post.title ?: "B站图集",
            headers = emptyMap(),
            platform = MediaPlatform.BILIBILI,
            description = post.description,
            publishTime = post.publishTime,
            author = post.author,
            cover = post.images.first(),
            images = post.images,
        )
    }

    /** 专栏（`read/cv{id}`）：图片在 `x/article/view` 的 `image_urls` 里。 */
    private fun resolveArticle(cvId: Long, headers: Map<String, String>, fallbackTitle: String? = null): ResolvedMedia {
        val post = parseArticle(client.fetch("$apiBase/x/article/view?id=$cvId", headers).body)
        if (post.images.isEmpty()) {
            throw LinkResolveException("这篇专栏里没有图片" + (post.title?.let { "（$it）" } ?: ""))
        }
        return ResolvedMedia(
            url = "",
            title = post.title ?: fallbackTitle ?: "B站专栏",
            headers = emptyMap(),
            platform = MediaPlatform.BILIBILI,
            description = post.description,
            publishTime = post.publishTime,
            author = post.author,
            cover = post.images.first(),
            images = post.images,
        )
    }

    /**
     * B站风控认 `buvid3`：没有这个 Cookie 时 `x/web-interface/view` 会回一页 HTML，
     * 用户看到的就是「解析失败」，跟链接对不对没有任何关系（真机踩过）。
     *
     * 先像浏览器一样访问一次首页收 Set-Cookie；首页没给就问 finger/spi 接口直接要。
     * 两种都失败也不拦着 —— 后面的请求会给出真正的错因。
     */
    private fun ensureBuvid(headers: Map<String, String>) {
        if (buvidChecked) return
        buvidChecked = true
        val jar = client.cookieJar as? LinkCookieJar ?: return
        runCatching { client.fetch("$webBase/", headers) }
        if (jar.has("buvid3")) return
        runCatching {
            val data = jsonOf(client.fetch("$apiBase/x/frontend/finger/spi", headers).body, "B站指纹接口")
                .optJSONObject("data")
            // 按接口域名存，子域才能带上（测试里 apiBase 是 127.0.0.1，也一样成立）
            val host = hostOf(apiBase) ?: "bilibili.com"
            jar.put(host, "buvid3", data?.optString("b_3").orEmpty())
            jar.put(host, "buvid4", data?.optString("b_4").orEmpty())
        }
    }

    /**
     * 用户填的 `Cookie: SESSDATA=…` 不能当普通请求头用：
     * OkHttp 见到显式的 Cookie 头就**不再用 CookieJar 里的**，buvid3 会一起丢掉，风控立刻回来。
     * 所以把它拆进 jar，由 jar 统一发。
     */
    private fun Map<String, String>.cookiesIntoJar(): Map<String, String> {
        val raw = this["Cookie"] ?: this["cookie"] ?: return this
        val jar = client.cookieJar as? LinkCookieJar ?: return this
        val host = hostOf(apiBase) ?: "bilibili.com"
        raw.split(';').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) jar.put(host, pair.substring(0, eq).trim(), pair.substring(eq + 1).trim())
        }
        return this - "Cookie" - "cookie"
    }

    /** 给播放/下载那侧显式带上 Cookie（CDN 认 buvid3 / SESSDATA）。 */
    private fun Map<String, String>.withCookies(): Map<String, String> {
        val value = (client.cookieJar as? LinkCookieJar)?.header().orEmpty()
        return if (value.isBlank()) this else this + ("Cookie" to value)
    }

    /** b23.tv 这种短链跟一次跳转，跳到的地址里才有 BV / av / ep / opus / cv。 */
    private fun followShortLink(link: MediaLink.Bilibili, headers: Map<String, String>): MediaLink.Bilibili {
        val response = client.fetch(link.url, headers)
        val jumped = parseBilibiliUrl(response.finalUrl)
        if (jumped.hasId()) return jumped
        throw LinkResolveException(
            "这个 B站链接里没有视频（BV/av）、番剧（ep/ss）、图文动态（opus）或专栏（cv）信息（HTTP " + response.code + "）",
        )
    }

    private fun resolveVideo(
        link: MediaLink.Bilibili,
        headers: Map<String, String>,
        quality: Int,
    ): ResolvedMedia {
        val query = buildString {
            link.bvid?.let { append("bvid=").append(it) }
            link.aid?.let {
                if (isNotEmpty()) append('&')
                append("aid=").append(it)
            }
        }
        val view = parseVideoInfo(client.fetch("$apiBase/x/web-interface/view?$query", headers).body)
        val page = view.pages.getOrNull((link.page - 1).coerceAtLeast(0))
            ?: throw LinkResolveException("这个视频只有 " + view.pages.size + " 个分P，没有第 " + link.page + " 个")
        val bvid = view.bvid.ifBlank { link.bvid.orEmpty() }
        val streams = fetchStreams(bvid, page.cid, headers, quality)
        return ResolvedMedia(
            url = streams.url,
            title = listOfNotNull(view.title.ifBlank { null }, page.label(view.pages.size), streams.qualityLabel)
                .joinToString(" · ")
                .ifBlank { null },
            headers = streams.headers.withCookies(),
            platform = MediaPlatform.BILIBILI,
            warning = streams.warning,
            playCount = view.playCount,
            description = view.description,
            publishTime = view.publishTime,
            author = view.author,
            cover = view.cover,
            qualities = streams.qualities,
            qualityKey = streams.qualityKey,
            videoUrl = streams.videoUrl,
            audioUrl = streams.audioUrl,
            // 多分P才带选集：只有一个分P时播放页不需要选集按钮
            parts = if (view.pages.size > 1) {
                view.pages.map { p ->
                    MediaPart(
                        label = p.label(view.pages.size) ?: ("P" + p.page),
                        page = p.page,
                        // 直接指向这一分P的链接，换集时拿它重新解析
                        link = "https://www.bilibili.com/video/" + bvid + "?p=" + p.page,
                        // 当前这一P已经是直链，其余切集时按 page 重新解析
                        resolvedUrl = if (p.cid == page.cid) streams.url else null,
                        videoUrl = if (p.cid == page.cid) streams.videoUrl else null,
                        audioUrl = if (p.cid == page.cid) streams.audioUrl else null,
                    )
                }
            } else {
                emptyList()
            },
            partIndex = (link.page - 1).coerceAtLeast(0),
        )
    }

    /** 番剧 / 影视：pgc 接口按 ep 或 ss 拿剧集，再用同一套取流逻辑拿地址。 */
    private fun resolveBangumi(
        link: MediaLink.Bilibili,
        headers: Map<String, String>,
        quality: Int,
    ): ResolvedMedia {
        val query = link.epId?.let { "ep_id=$it" } ?: ("season_id=" + link.ssId)
        val season = parseBangumiSeason(client.fetch("$apiBase/pgc/view/web/season?$query", headers).body)
        val episode = season.episodes.firstOrNull { it.epId == link.epId } ?: season.episodes.first()
        val streams = fetchStreams(episode.bvid, episode.cid, headers, quality)
        return ResolvedMedia(
            url = streams.url,
            title = listOfNotNull(episode.title.ifBlank { null }, streams.qualityLabel)
                .joinToString(" · ")
                .ifBlank { null },
            headers = streams.headers.withCookies(),
            platform = MediaPlatform.BILIBILI,
            warning = streams.warning,
            playCount = null,   // 番剧接口不公开播放量
            description = season.description,
            publishTime = season.publishTime,
            author = season.author,
            cover = season.cover,
            qualities = streams.qualities,
            qualityKey = streams.qualityKey,
            videoUrl = streams.videoUrl,
            audioUrl = streams.audioUrl,
            // 番剧整季的剧集列表 —— 播放页「选集」用它
            parts = if (season.episodes.size > 1) {
                season.episodes.mapIndexed { index, e ->
                    MediaPart(
                        label = e.title.ifBlank { "第 " + (index + 1) + " 集" },
                        page = 0,
                        // 番剧按 ep 链接重新解析（resolver 内部会认出 epId）
                        link = "https://www.bilibili.com/bangumi/play/ep" + e.epId,
                        resolvedUrl = if (e.epId == episode.epId) streams.url else null,
                        videoUrl = if (e.epId == episode.epId) streams.videoUrl else null,
                        audioUrl = if (e.epId == episode.epId) streams.audioUrl else null,
                    )
                }
            } else {
                emptyList()
            },
            partIndex = season.episodes.indexOfFirst { it.epId == episode.epId }.coerceAtLeast(0),
        )
    }

    /** 一条取流结果：兜底地址 + 可选的 DASH 音视频分离流 + 可选档位。 */
    private data class BiliStreams(
        val url: String,
        val headers: Map<String, String>,
        val videoUrl: String? = null,
        val audioUrl: String? = null,
        val qualityLabel: String?,
        val qualityKey: String?,
        val qualities: List<MediaQuality>,
        val warning: String?,
    )

    /**
     * 取流：先走 DASH，拿不到再退回 MP4 直链。
     *
     * 为什么要分两条道（真机 + 接口实测）：
     * - **MP4 直链（durl）的画质档位被大幅裁剪**，常常只给 720P 一档，同一个视频
     *   1080P 在 DASH 里有、MP4 里根本没有，要 1080P 会被静默降级；
     *   1080P+ / 60 帧 / 4K 更是只有 DASH 才提供。
     * - DASH 是音视频分离的两路流，播放器侧用 MergingMediaSource 合并（见播放页），
     *   所以才把 [ResolvedMedia.videoUrl] / [ResolvedMedia.audioUrl] 一起带出去。
     * - 兜底仍然留 MP4：DASH 只回 dash 时老逻辑会直接报错，现在有它就不会整个失败。
     */
    private fun fetchStreams(
        bvid: String,
        cid: Long,
        headers: Map<String, String>,
        quality: Int,
    ): BiliStreams {
        val dash = runCatching { dashPlayUrl(bvid, cid, headers, quality) }.getOrNull()
        val dashStreams = dash?.let { buildDashStreams(it, headers) }

        // DASH 拿到成对的音视频就直接用（这才是能上 1080P / 4K 的那条路）
        if (dashStreams != null) return dashStreams

        // 退路：MP4 直链
        val play = playUrl(bvid, cid, headers, quality)
        val usable = pickPlayable(play, headers, bvid)
        return BiliStreams(
            url = usable.first,
            headers = usable.second,
            qualityLabel = play.qualityLabel,
            qualityKey = qnKey(play.quality),
            qualities = qualitiesOf(play, usable),
            warning = listOfNotNull(play.warning, downgradeWarning(play, quality)).joinToString("；").ifBlank { null },
        )
    }

    /**
     * 把 DASH 返回整理成一条可播的结果。
     *
     * 视频挑用户要的那一档（不给就用接口默认的最高档），音频挑码率最高的一条 ——
     * 画质由档位决定，声音当然是越好越好。缺任何一路就返回 null，让调用方退回 MP4。
     */
    private fun buildDashStreams(dash: BiliDash, headers: Map<String, String>): BiliStreams? {
        val video = dash.selectVideo() ?: return null
        val audio = dash.audios.maxByOrNull { it.bandwidth } ?: return null
        val videoHeaders = baseHeaders(headers) + mapOf("User-Agent" to DESKTOP_UA)
        val audioHeaders = baseHeaders(headers) + mapOf("User-Agent" to DESKTOP_UA)
        val label = dashTrackLabel(video)
        val loggedIn = (client.cookieJar as? LinkCookieJar)?.header().orEmpty().contains("SESSDATA=")
        val qualities = dash.videos
            // 同一档位（同一 id）B站常给 avc1 / hev1 / av01 三条，先按编码兼容性
            // 留下最好的一条，再按画质从高到低排 —— 否则换档会选中 HEVC，部分机型解不了。
            .groupBy { it.id }
            .mapNotNull { (_, sameLevel) -> sameLevel.minByOrNull { dash.codecRankOf(it.codecs) } }
            .sortedWith(compareByDescending<BiliDashTrack> { biliQualityHeight(it.id) }.thenByDescending { it.bandwidth })
            .map { track ->
                MediaQuality(
                    key = "qn" + track.id,
                    label = dashTrackLabel(track),
                    // DASH 各档地址解析时都拿到了，换档不用再问接口
                    url = track.url,
                    headers = videoHeaders,
                    height = biliQualityHeight(track.id),
                    bandwidth = track.bandwidth,
                    note = if (!loggedIn && track.id >= 80) "需登录" else null,
                )
            }
        return BiliStreams(
            // 兜底地址用视频流：万一合并失败，至少画面还在（没有声音好过整页报错）
            url = video.url,
            headers = videoHeaders,
            videoUrl = video.url,
            audioUrl = audio.url,
            qualityLabel = label,
            qualityKey = qnKey(video.id),
            qualities = qualities,
            warning = downgradeWarningOf(dash.requestedQuality, video.id),
        )
    }

    private fun baseHeaders(headers: Map<String, String>): Map<String, String> =
        headers - "Accept" - "Accept-Language"

    /** DASH 要的档位没给到（登录 / 大会员限制）时说清楚。 */
    private fun downgradeWarningOf(requested: Int, actual: Int): String? {
        if (requested <= 0 || actual <= 0 || requested == actual) return null
        return "想要 " + (qualityLabel(requested) ?: requested.toString()) +
            "，B站实际给到 " + (qualityLabel(actual) ?: actual.toString()) +
            "（更高画质需要登录或大会员）"
    }

    /**
     * 把接口给的 accept_quality 列成可选档位（MP4 直链通道用）。
     *
     * 只有当前这一档的地址是现成的（[usable]），其余档要再问一次 playurl 才有 ——
     * 所以它们的 url 留空，用户点的时候由 [MediaLinkResolver.resolve] 带着 qn 现换。
     * 接口没给 accept_quality 时不瞎猜档位，只留当前这一档（界面就不显示选择器）。
     */
    private fun qualitiesOf(play: BiliPlayUrl, usable: Pair<String, Map<String, String>>): List<MediaQuality> {
        val loggedIn = (client.cookieJar as? LinkCookieJar)?.header().orEmpty().contains("SESSDATA=")
        val options = play.accept.ifEmpty {
            listOf(BiliQualityOption(play.quality, play.qualityLabel))
        }
        return options.filter { it.qn > 0 }
            .map { option ->
                val current = option.qn == play.quality
                MediaQuality(
                    key = "qn" + option.qn,
                    label = qualityLabel(option.qn) ?: option.label ?: ("qn" + option.qn),
                    url = if (current) usable.first else "",
                    headers = if (current) usable.second.withCookies() else emptyMap(),
                    height = biliQualityHeight(option.qn),
                    note = if (!loggedIn && option.qn >= 80) "需登录" else null,
                )
            }
            .distinctBy { it.key }
            .sortedWith(compareByDescending<MediaQuality> { it.height }.thenByDescending { it.key })
    }

    /** 要的档位没给到（登录 / 大会员限制）时说清楚，别让人以为选了就生效。 */
    private fun downgradeWarning(play: BiliPlayUrl, requested: Int): String? {
        if (requested <= 0 || play.quality == requested || play.quality <= 0) return null
        return "想要 " + (qualityLabel(requested) ?: requested.toString()) +
            "，B站实际给到 " + (play.qualityLabel ?: play.quality.toString()) +
            "（更高画质需要登录或大会员）"
    }

    private fun qnKey(qn: Int): String? = if (qn > 0) "qn$qn" else null

    /**
     * B站 CDN 对请求头挑得很：Referer / UA / Accept 的组合稍微不对就是 403，
     * 而且**同一台手机上 ExoPlayer 和 OkHttp 都会 403**（真机实测），所以不能等播的时候才发现。
     *
     * 这里用 `Range: bytes=0-1` 探一次，主地址 + 备用镜像 × 几组请求头，谁先通就用谁；
     * 全都不通就按原样返回，并把探测到的状态码写进日志，便于定位是头的问题还是地址本身的问题。
     */
    private fun pickPlayable(play: BiliPlayUrl, headers: Map<String, String>, bvid: String): Pair<String, Map<String, String>> {
        // 真机实测的顺序：
        //  ① 桌面 UA + 不带 Accept —— B站 CDN 不认安卓 UA，这组才回 206；
        //  ② 原样（个别镜像反过来只认安卓 UA）。
        //
        // 先用第一组把所有地址挨个试完，都不行再换第二组 —— 以前是「同一个地址
        // 把两组头试完」，碰上连不上的 P2P 域名，8 秒超时要白吃两次。
        val known = (headers - "Accept" - "Accept-Language") + ("User-Agent" to DESKTOP_UA)
        val variants = listOf(known, headers).distinct()

        variants.forEach { variant ->
            play.candidates().forEach { url ->
                val code = probe(url, variant)
                Log.w(TAG, "播放地址探测 HTTP " + code + "（" + hostOf(url) + "）")
                if (code in 200..299) return url to variant
                // -1 是这个域名根本没连上（边缘节点在手机上不可达），换下一个候选地址，
                // 别在它身上把 7 组请求头挨个超时一遍 —— 那样解析要卡一分钟。
                if (code == -1) return@forEach
            }
        }
        Log.e(TAG, "所有镜像都没探通，按第一个候选 + 实测可用的请求头继续")
        return play.candidates().first() to known
    }

    /**
     * `Range: bytes=0-1` 只取一个字节，代价很小；超时单独收短，免得探一个不可达的
     * 边缘节点就卡 10 秒。
     */
    private fun probe(url: String, headers: Map<String, String>): Int = runCatching {
        val builder = Request.Builder().url(url).header("Range", "bytes=0-1")
        headers.forEach { (name, value) -> if (name.isNotBlank() && value.isNotBlank()) builder.header(name, value) }
        probeClient.newCall(builder.build()).execute().use { it.code }
    }.getOrDefault(-1)

    /**
     * 走 DASH 通道要地址。
     *
     * `fnval=16` 要 DASH，`fourk=1` 才把 4K 档放出来，`qn` 是想要的画质
     * （接口可能给更低档，以实际返回为准）。和 MP4 那条路比，这边的画质档位是完整的
     * （含 1080P+ / 60 帧 / 4K），也是用户能选全档位的原因。
     */
    private fun dashPlayUrl(bvid: String, cid: Long, headers: Map<String, String>, requested: Int): BiliDash {
        val cookieHeader = (client.cookieJar as? LinkCookieJar)?.header().orEmpty()
        val loggedIn = cookieHeader.contains("SESSDATA=")
        val qn = if (requested > 0) requested else if (loggedIn) 80 else 64
        val url = "$apiBase/x/player/playurl?bvid=$bvid&cid=$cid&qn=$qn&fnval=16&fnver=0&fourk=1"
        return parseDashPlayUrl(client.fetch(url, headers).body, qn)
    }

    private fun playUrl(bvid: String, cid: Long, headers: Map<String, String>, requested: Int): BiliPlayUrl {
        // platform=html5&high_quality=1 要 MP4 直链（durl）。
        // 以前用 fnval=1，但它给的 durl 主地址经常是 edge/P2P 域名（实测
        // `*.edge.mountaintoys.cn:4483` 手机上 connect 超时），得靠备用镜像救；
        // html5 直接给 `upos-*.bilivideo.com` 的干净地址，探测一次就过。
        // 画质：用户在清晰度菜单里选了档就按那一档要（requested>0）；没选时按登录状态
        // 自动挑 —— 带 SESSDATA（设置里存的账号 / 手填 Cookie）按 qn=80 要 1080P
        // （high_quality=1 配合登录才给），未登录明确按 qn=64 要 720P。
        // 1080P+ / 60帧 / 4K 只有 DASH 流才有，MP4 直链最高就是 1080P。
        // 注意：用户 Cookie 在入口就被 cookiesIntoJar 收进会话了，headers 里没有 Cookie 键，
        // 登录态要从 jar 拼出来的完整 Cookie 里看。
        val cookieHeader = (client.cookieJar as? LinkCookieJar)?.header().orEmpty()
        val loggedIn = cookieHeader.contains("SESSDATA=")
        val qn = if (requested > 0) requested else if (loggedIn) 80 else 64
        val url = "$apiBase/x/player/playurl?bvid=$bvid&cid=$cid&qn=$qn&platform=html5&high_quality=1"
        return parsePlayUrl(client.fetch(url, headers).body)
    }

    private fun MediaLink.Bilibili.hasId(): Boolean =
        bvid != null || aid != null || epId != null || ssId != null || opusId != null || cvId != null

    private companion object {
        /**
         * 用安卓 Chrome 的 UA，而不是桌面 Chrome：真机上验证过，同一张网里
         * 手机浏览器（安卓 UA）能正常拿到 JSON，所以照着它写最不容易被风控挑出来。
         */
        const val TAG = "QzLink"

        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}

internal data class BiliPage(val cid: Long, val page: Int, val part: String) {
    /**
     * 多分P时才值得在标题里写出是第几个。
     *
     * B站的分P名经常本身就带 `P2` 前缀（默认名就是 `P1`、`P2`），
     * 直接拼会把标题写成「P2 P2 结尾」，所以先看看是不是已经带了。
     */
    fun label(total: Int): String? {
        if (total <= 1) return null
        val name = part.trim()
        val prefix = "P" + page
        return when {
            name.isEmpty() -> prefix
            name.startsWith(prefix, ignoreCase = true) -> name
            else -> prefix + " " + name
        }
    }
}

internal data class BiliVideo(
    val bvid: String,
    val title: String,
    val pages: List<BiliPage>,
    val cover: String? = null,
    val description: String? = null,
    val author: String? = null,
    /** 发布时间（epoch 秒）。 */
    val publishTime: Long? = null,
    val playCount: Long? = null,
)

internal data class BiliEpisode(val bvid: String, val cid: Long, val epId: Long, val title: String)

internal data class BiliSeason(
    val episodes: List<BiliEpisode>,
    val cover: String? = null,
    val description: String? = null,
    val author: String? = null,
    val publishTime: Long? = null,
)

/** 接口 accept_quality / accept_description 里的一档可选画质。 */
internal data class BiliQualityOption(val qn: Int, val label: String?)

internal data class BiliPlayUrl(
    val url: String,
    /** 同一路流的备用镜像；主地址被 CDN 拒了可以换一个再试。 */
    val backups: List<String>,
    val qualityLabel: String?,
    val warning: String?,
    /** 接口实际给到的档位（data.quality）。 */
    val quality: Int = 0,
    /** 这条视频能选的所有档位（data.accept_quality，高→低）；接口没给时为空。 */
    val accept: List<BiliQualityOption> = emptyList(),
) {
    /**
     * 候选地址：常规镜像排前面。
     *
     * B站有时会把主地址给到一个边缘 / P2P 节点（例如 `xxxx.edge.mountaintoys.cn`），
     * 那个域名在手机上压根连不上（真机实测：connect 超时），而 backup_url 里的
     * `upos-*.bilivideo.com` 是通的 —— 所以先把常规镜像试掉。
     */
    fun candidates(): List<String> = (listOf(url) + backups).distinct()
        .sortedBy { if (isRegularCdn(it)) 0 else 1 }
}

private fun isRegularCdn(url: String): Boolean {
    val host = hostOf(url) ?: return false
    return host.endsWith("bilivideo.com") || host.endsWith("bilivideo.cn") ||
        host.endsWith("bilivideo.net") || host.endsWith("akamaized.net")
}

/**
 * DASH 档位的显示名。
 *
 * B站的档位编号（80=「1080P」）是**权益上限**，不是这一路的真实像素：
 * 片源只有 804 高时，1080P 档实际也是 804×…，播放器那里就显示 804P。
 * 接口给了真实高度且明显低于名义值时，标签写成「1080P · 原片804」，
 * 让用户明白选到的是最高档，而不是「1080P 没生效」。
 */
private fun dashTrackLabel(track: BiliDashTrack): String {
    val nominal = qualityLabel(track.id) ?: track.label ?: ("qn" + track.id)
    val real = track.realHeight
    // 只差一两行（如 1080 vs 1078）属于取整误差，不必标注
    if (real <= 0 || nominal == real.toString() + "P") return nominal
    val ceiling = biliQualityHeight(track.id)
    return if (ceiling > 0 && real < ceiling - 4) "$nominal · 原片${real}" else nominal
}

/** DASH 里的一条流（视频或音频）。id 是 B站的画质编号（80=1080P、116=1080P60…）。 */
internal data class BiliDashTrack(
    val id: Int,
    val url: String,
    val backups: List<String> = emptyList(),
    val bandwidth: Long = 0L,
    /** codecs 串（avc1 / hev1 / av01），用来判断编码兼容性。 */
    val codecs: String = "",
    val label: String? = null,
    /**
     * 接口给的**真实**分辨率高（dash.video[].height）。
     *
     * 档位编号只是权益上限：片源只有 804 高时，「1080P」档实际也是 804。
     * 0 表示接口没给，按档位名义值处理。
     */
    val realHeight: Int = 0,
)

/** DASH 取流结果：视频多档 + 音频列表 + 本次请求的档位。 */
internal data class BiliDash(
    val videos: List<BiliDashTrack>,
    val audios: List<BiliDashTrack>,
    /** 本次请求的 qn（判断有没有被降档）。 */
    val requestedQuality: Int = 0,
) {
    /**
     * 挑要播的那一路视频。
     *
     * 要的档位在就给它；不在就取最高档（B站会按登录状态裁剪列表）。
     *
     * **编码优先级很重要**：B站同一档位（同一个 id）常常同时给 `avc1`(H.264)、
     * `hev1`(H.265)、`av01`(AV1) 三条，必须优先 AVC —— H.264 兼容性最好，
     * 不少机型硬解不了 HEVC / AV1，选错就是「播放失败：Source error」。
     */
    fun selectVideo(): BiliDashTrack? {
        if (videos.isEmpty()) return null
        val sameLevel = videos.filter { it.id == requestedQuality }
        if (sameLevel.isNotEmpty()) return sameLevel.minByOrNull { codecRankOf(it.codecs) }
        // 没有指定档位：先按画质取最高，同档再按编码兼容性取最好
        return videos.maxWithOrNull(
            compareBy<BiliDashTrack> { biliQualityHeight(it.id) }
                // 注意方向：maxWith 取「最大」，所以兼容性好（rank 小）的要翻转成更大的值
                .thenByDescending { -codecRankOf(it.codecs) },
        )
    }

    /** 编码兼容性排序：AVC(0) 最好，其它(1) 靠后。 */
    fun codecRankOf(codecs: String): Int =
        if (codecs.contains("avc1", ignoreCase = true)) 0 else 1
}

/**
 * 解析 DASH 的 playurl 返回。
 *
 * 结构：`data.dash.video[]` / `data.dash.audio[]`，每条有 `id`（画质编号）、
 * `baseUrl`（新版叫 base_url）、`backupUrl`、`bandwidth`、`codecs`。
 * 没有 dash 段（老接口 / 精简返回）时返回空列表，调用方据此退回 MP4 直链。
 */
internal fun parseDashPlayUrl(json: String, requestedQuality: Int = 0): BiliDash {
    val root = jsonOf(json, "B站播放地址接口")
    checkBiliCode(root)
    val data = root.optJSONObject("data") ?: throw LinkResolveException("B站没有返回播放地址")
    val dash = data.optJSONObject("dash") ?: return BiliDash(emptyList(), emptyList(), requestedQuality)
    fun tracks(name: String): List<BiliDashTrack> {
        val array = dash.optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("baseUrl").ifBlank { item.optString("base_url") }
            if (url.isBlank()) return@mapNotNull null
            val backups = (item.optJSONArray("backupUrl") ?: item.optJSONArray("backup_url"))?.let { list ->
                (0 until list.length()).map { list.optString(it) }
            }.orEmpty()
            BiliDashTrack(
                id = item.optInt("id", 0),
                url = url,
                backups = backups.filter { it.isNotBlank() && it != url },
                bandwidth = item.optLong("bandwidth", 0L),
                codecs = item.optString("codecs"),
                label = null,
                // 真实分辨率：B站的 id 只是权益档位（80=1080P），片源不够高时
                // 这一档实际 height 就只有 804 —— 菜单按真实值标注，和播放界面一致
                realHeight = item.optInt("height", 0).takeIf { it > 0 } ?: 0,
            )
        }
    }
    return BiliDash(tracks("video"), tracks("audio"), requestedQuality)
}

/** 解析 view 接口。code 不是 0 时把服务端的话原样带出来，别让用户猜。 */
internal fun parseVideoInfo(json: String): BiliVideo {
    val root = jsonOf(json, "B站视频信息接口")
    checkBiliCode(root)
    val data = root.optJSONObject("data") ?: throw LinkResolveException("B站没有返回视频信息")
    val pages = data.optJSONArray("pages")?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            val page = array.optJSONObject(index) ?: return@mapNotNull null
            val cid = page.optLong("cid", 0L)
            if (cid == 0L) null else BiliPage(cid, page.optInt("page", index + 1), page.optString("part"))
        }
    }.orEmpty()
    if (pages.isEmpty()) throw LinkResolveException("B站没有返回可播放的分P")
    return BiliVideo(
        bvid = data.optString("bvid"),
        title = data.optString("title"),
        pages = pages,
        cover = data.optString("pic").ifBlank { null },
        description = data.optString("desc").ifBlank { null },
        author = data.optJSONObject("owner")?.optString("name")?.ifBlank { null },
        publishTime = data.optLong("pubdate", 0L).takeIf { it > 0 },
        playCount = data.optJSONObject("stat")?.optLong("view", 0L)?.takeIf { it > 0 },
    )
}

/** 解析 pgc 番剧接口：剧集列表 + 作品信息（简介 / 封面 / 出品方 / 发布日期）。 */
internal fun parseBangumiSeason(json: String): BiliSeason {
    val root = jsonOf(json, "B站番剧接口")
    checkBiliCode(root)
    val result = root.optJSONObject("result") ?: root.optJSONObject("data")
        ?: throw LinkResolveException("B站没有返回番剧信息")
    val array = result.optJSONArray("episodes") ?: throw LinkResolveException("B站没有返回番剧剧集")
    val episodes = (0 until array.length()).mapNotNull { index ->
        val ep = array.optJSONObject(index) ?: return@mapNotNull null
        val cid = ep.optLong("cid", 0L)
        val bvid = ep.optString("bvid")
        if (cid == 0L || bvid.isBlank()) return@mapNotNull null
        val label = ep.optString("share_copy")
            .ifBlank { ep.optString("long_title") }
            .ifBlank { ep.optString("title") }
        BiliEpisode(bvid, cid, ep.optLong("id", 0L), label)
    }
    if (episodes.isEmpty()) throw LinkResolveException("B站没有返回可播放的剧集")
    // 发布时间：publish.pub_time 是 "2023-01-01" 这类日期串，转成 epoch 秒；解析不出来就空着
    val publishTime = result.optJSONObject("publish")?.optString("pub_time")
        ?.takeIf { it.isNotBlank() }
        ?.let {
            runCatching {
                java.time.LocalDate.parse(it).atStartOfDay().toEpochSecond(java.time.ZoneOffset.UTC)
            }.getOrNull()
        }
    return BiliSeason(
        episodes = episodes,
        cover = result.optString("cover").ifBlank { null },
        description = result.optString("evaluate").ifBlank { null },
        author = result.optJSONObject("up_info")?.optString("uname")?.ifBlank { null },
        publishTime = publishTime,
    )
}

/**
 * 解析 playurl 接口。
 *
 * 只有 durl（MP4 直链）能直接播；接口在某些情况下只回 dash，这时明确报错，
 * 而不是丢一条没声音的 video 流给播放器。
 */
internal fun parsePlayUrl(json: String): BiliPlayUrl {
    val root = jsonOf(json, "B站播放地址接口")
    checkBiliCode(root)
    val data = root.optJSONObject("data") ?: throw LinkResolveException("B站没有返回播放地址")
    val durl = data.optJSONArray("durl")
    if (durl == null || durl.length() == 0) {
        throw LinkResolveException(
            if (data.optJSONObject("dash") != null) "B站只返回了音视频分离的 DASH 流，当前播放器放不了"
            else "B站没有返回播放地址",
        )
    }
    val first = durl.optJSONObject(0) ?: throw LinkResolveException("B站返回的播放地址格式不对")
    val url = first.optString("url")
    if (url.isBlank()) throw LinkResolveException("B站返回的播放地址是空的")
    val backups = first.optJSONArray("backup_url")?.let { array ->
        (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() && it != url }
    }.orEmpty()
    val warning = if (durl.length() > 1) "视频被切成 " + durl.length() + " 段，这里只能播第 1 段" else null
    // accept_quality 是「这条视频能选哪些档」，accept_description 是同序的中文名；
    // 老接口 / 精简返回里没有这两个字段，那就只认当前这一档。
    val accept = data.optJSONArray("accept_quality")?.let { array ->
        val names = data.optJSONArray("accept_description")
        (0 until array.length()).mapNotNull { index ->
            val qn = array.optInt(index, 0)
            if (qn <= 0) null
            else BiliQualityOption(qn, names?.optString(index)?.ifBlank { null } ?: qualityLabel(qn))
        }
    }.orEmpty()
    val quality = data.optInt("quality", 0)
    return BiliPlayUrl(url, backups, qualityLabel(quality), warning, quality, accept)
}

private fun checkBiliCode(root: JSONObject) {
    val code = root.optInt("code", 0)
    if (code == 0) return
    val message = root.optString("message").ifBlank { "code=" + code }
    throw LinkResolveException(
        when (code) {
            -404 -> "B站：视频不存在或已失效（$message）"
            -403 -> "B站：接口拒绝访问，可能需要登录后再试（$message）"
            -400 -> "B站：请求不对（$message）"
            -412 -> "B站：请求被风控拦了，稍后再试（$message）"
            -509 -> "B站：请求过于频繁，过一会儿再试（$message）"
            4101152 -> "B站：这条动态不存在或已被删除"
            else -> "B站接口返回错误：$message"
        },
    )
}

/** B站图片地址可能是 http（实测有的图文动态给的就是 http://）或协议相对，统一补成 https。 */
internal fun normalizeBiliImageUrl(raw: String): String {
    val text = raw.trim()
    return when {
        text.startsWith("//") -> "https:$text"
        text.startsWith("http://", ignoreCase = true) -> "https://" + text.substring(7)
        else -> text
    }
}

/** 一条带图的 B站内容（图文动态 / 专栏）。 */
internal data class BiliImagePost(
    val title: String?,
    val images: List<String>,
    val author: String? = null,
    val publishTime: Long? = null,
    val description: String? = null,
    /** 转发专栏型动态：图片在专栏里，需要再拉一次专栏接口。 */
    val articleId: Long? = null,
)

/**
 * 解析图文动态（`x/polymer/web-dynamic/v1/detail`）。
 *
 * 图片位置随类型不同：图文动态在 `major.draw.items[].src`，
 * 新版 opus 样式的在 `major.opus.pics[].url`；
 * 「转发专栏」型（major.article）没有图片，把专栏 id 带出去让调用方再拉。
 */
internal fun parseDynamicPost(json: String): BiliImagePost {
    val root = jsonOf(json, "B站动态接口")
    checkBiliCode(root)
    val item = root.optJSONObject("data")?.optJSONObject("item")
        ?: throw LinkResolveException("B站没有返回动态内容")
    val modules = item.optJSONObject("modules")
    val dynamic = modules?.optJSONObject("module_dynamic")
    val major = dynamic?.optJSONObject("major")
    val article = major?.optJSONObject("article")

    val images = buildList {
        major?.optJSONObject("draw")?.optJSONArray("items")?.let { array ->
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.optString("src")?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        if (isEmpty()) {
            major?.optJSONObject("opus")?.optJSONArray("pics")?.let { array ->
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.optString("url")?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
    }.map(::normalizeBiliImageUrl)

    val descText = dynamic?.optJSONObject("desc")?.optString("text")?.trim().orEmpty()
    val title = major?.optJSONObject("opus")?.optString("title")?.trim()?.ifBlank { null }
        ?: article?.optString("title")?.trim()?.ifBlank { null }
        ?: descText.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(50)?.ifBlank { null }

    return BiliImagePost(
        title = title,
        images = images,
        author = modules?.optJSONObject("module_author")?.optString("name")?.trim()?.ifBlank { null },
        publishTime = modules?.optJSONObject("module_author")?.optLong("pub_ts", 0L)?.takeIf { it > 0 },
        description = descText.ifBlank {
            article?.optString("desc")?.trim().orEmpty()
        }.ifBlank { null },
        articleId = article?.optLong("id", 0L)?.takeIf { it > 0 },
    )
}

/** 解析专栏（`x/article/view`）：图片就是 `image_urls` 列表。 */
internal fun parseArticle(json: String): BiliImagePost {
    val root = jsonOf(json, "B站专栏接口")
    checkBiliCode(root)
    val data = root.optJSONObject("data") ?: throw LinkResolveException("B站没有返回专栏内容")
    val images = (data.optJSONArray("image_urls") ?: data.optJSONArray("origin_image_urls"))?.let { array ->
        (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
    }.orEmpty().map(::normalizeBiliImageUrl)

    return BiliImagePost(
        title = data.optString("title").trim().ifBlank { null },
        images = images,
        author = data.optJSONObject("author")?.optString("name")?.trim()?.ifBlank { null },
        publishTime = data.optLong("publish_time", 0L).takeIf { it > 0 },
        description = data.optString("summary").trim().ifBlank { null },
    )
}

private fun qualityLabel(quality: Int): String? = when (quality) {
    6 -> "240P"
    16 -> "360P"
    32 -> "480P"
    64 -> "720P"
    74 -> "720P60"
    80 -> "1080P"
    112 -> "1080P+"
    116 -> "1080P60"
    120 -> "4K"
    125 -> "HDR"
    126 -> "杜比视界"
    127 -> "8K"
    else -> null
}
