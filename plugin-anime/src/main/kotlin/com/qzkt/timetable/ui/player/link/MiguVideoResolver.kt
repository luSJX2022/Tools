package com.qzkt.timetable.ui.player.link

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 咪咕视频（咪咕视讯）解析器。
 *
 * **为什么不走 PC 站那条链路**：PC 站现在的取链接口（`gateway/playurl/secret/v2`）
 * 要用官方 wasm 加密请求体、加密响应，播放地址还要官方 wasm 算 `ddCalcu`；
 * 那套 wasm 是混淆过的 C 编译产物，跟着它走等于把整个播放器搬进 App。
 *
 * 这里走咪咕**安卓端**的公开取链接口：MD5 签名，返回明文 JSON，
 * 播放地址按咪咕 CDN 仍然认的旧版签名（`sv=10004&ct=android`）拼出来。
 * 实测 2026-12 仍然能取到可播放的 m3u8 —— 地址少了 `ddCalcu` 会直接返回 661。
 *
 * **登录凭据是「用户id + 用户token」这一对**，网页端在 www.miguvideo.com 域下下发：
 *  - `UserInfo` Cookie：值就是 `用户id|用户token`，最省事；
 *  - `userInfo` Cookie：JSON，里面有 userId / userToken / clientId / sign。
 *
 * 以前只挑通行证会话（pacmtoken / mgpt_session_id / mg_uem_user_id_*），
 * 那些是 passport.migu.cn 域下的会话，取链接口**根本不认** —— 请求过去照样
 * 按游客处理（`auth.logined=false`），无论 rateType 传几都只放 540P。
 * 这就是「会员账号登录后仍然只有 540P」的原因。
 */
class MiguVideoResolver(
    private val client: OkHttpClient = defaultLinkClient(),
    private val playApiBase: String = "https://play.miguvideo.com",
    private val infoApiBase: String = "https://v3-sc.miguvideo.com",
    private val webBase: String = "https://www.miguvideo.com",
) {

    suspend fun resolve(
        link: MediaLink.MiguVideo,
        userHeaders: Map<String, String> = emptyMap(),
        qualityKey: String? = null,
    ): ResolvedMedia = withContext(Dispatchers.IO) {
        // 播放器要带的请求头（防盗链）：桌面 UA + 咪咕站点 Referer
        val headers = userHeaders + mapOf(
            "User-Agent" to MIGU_UA,
            "Referer" to "$webBase/",
        )
        val contentId = link.contentId?.takeIf { it.isNotBlank() }
            ?: resolveContentIdFromLink(link, headers)
            ?: throw LinkResolveException("这个咪咕视频链接里没有作品 ID（认不出 cid）")
        // 设置里登录过咪咕时，Cookie 会被带进来；挑出接口认的凭据一起发
        val credentials = miguCredentials(headers["Cookie"])

        val requestedRate = qualityKey?.removePrefix("migu")?.toIntOrNull()?.takeIf { it in 2..9 }
            ?: DEFAULT_RATE_TYPE
        // 会员不够时接口回 TIPS_NEED_MEMBER，这时按「蓝光 → 高清 → 标清」降档重试，
        // 最后拿到的那一档就是账号真能看的最高档（不静默降级，界面上如实写出来）。
        val candidates = buildList {
            add(requestedRate)
            if (requestedRate > 3) add(3)
            if (requestedRate > 2) add(2)
        }
        var memberDenied = false
        var response: MiguPlayResponse? = null
        for (candidate in candidates) {
            // 咪咕安卓端只有非标清档才带账号（标清本来就人人能看）
            val authHeaders = if (candidate == 2) emptyMap() else miguAuthHeaders(headers["Cookie"])
            val attempt = requestPlayUrl(contentId, candidate, headers + authHeaders)
            if (attempt.needsMember) {
                memberDenied = true
                continue
            }
            response = attempt
            break
        }
        val body = response?.body
            ?: throw LinkResolveException("咪咕没有给这个账号放行任何画质（会员 / 钻石会员才放高清）")
        val urlInfo = body.optJSONObject("urlInfo")
        val baseUrl = urlInfo?.optString("url").orEmpty()
        if (baseUrl.isBlank()) {
            throw LinkResolveException(
                body.optString("message").ifBlank { "咪咕没有返回可播放的地址（这个作品可能已下架）" },
            )
        }
        val info = urlInfo ?: throw LinkResolveException("咪咕没有返回可播放的地址")
        val content = body.optJSONObject("content") ?: JSONObject()
        if (content.optBoolean("drm")) {
            throw LinkResolveException("该咪咕视频受 DRM 保护，暂不支持解析")
        }

        val grantedRate = info.optInt("rateType", 2)
        val puData = queryParam(queryOf(baseUrl), "puData").orEmpty()
        if (puData.isBlank()) {
            throw LinkResolveException("咪咕返回的播放地址里没有 puData，算不了播放签名")
        }
        // 签名里的节目号用地址里的 ProgramID（专辑链接进来时它和 contId 不是一回事）
        val programId = queryParam(queryOf(baseUrl), "ProgramID").orEmpty().ifBlank { contentId }
        // 签名认的是「发这个请求用的那个用户id」：地址里回显的 userid 最准，
        // 地址没带就退回网页端凭据里那个（和请求头 UserId 一致）。
        // 顺序和咪咕官方取链实现一致（urlUserId || userId），别反过来 ——
        // 用户位算错，CDN 直接返回 661。
        val urlUserId = queryParam(queryOf(baseUrl), "userid").orEmpty().takeIf { it.isNotBlank() }
        val signUserId = urlUserId
            ?: credentials?.takeIf { it.fromWebCookie }?.userId
        // 签名按**请求的那一档**算（和咪咕安卓端一致），不是按降档后拿到的那一档
        val playUrl = "$baseUrl&ddCalcu=" +
            miguDdCalcu(puData, programId, requestedRate, signUserId) +
            "&sv=10004&ct=android"

        // 专辑 / 剧集信息（封面、每集的名字）：拿不到也不影响播放
        val album = content.optString("epsId").takeIf { it.isNotBlank() }
            ?.let { requestContentInfo(it, headers) }
        val episodes = album?.optJSONArray("datas")
        val currentPid = programId
        val parts = if (episodes != null && episodes.length() > 1) {
            (0 until episodes.length()).mapNotNull { index ->
                val item = episodes.optJSONObject(index) ?: return@mapNotNull null
                val pid = item.optString("pID").ifBlank { return@mapNotNull null }
                MediaPart(
                    label = item.optString("name").ifBlank { "第 " + (index + 1) + " 集" },
                    page = index + 1,
                    link = "$webBase/p/detail/$pid",
                    resolvedUrl = if (pid == currentPid) playUrl else null,
                )
            }
        } else {
            emptyList()
        }
        val partIndex = parts.indexOfFirst { it.link.endsWith("/" + currentPid) }.coerceAtLeast(0)
        val currentEpisode = episodes?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                .firstOrNull { it.optString("pID") == currentPid }
        }

        val rateLabel = info.optString("rateDesc").ifBlank {
            val height = info.optInt("mediaHeight")
            if (height > 0) height.toString() + "P" else "默认画质"
        }
        val grantedHeight = info.optInt("mediaHeight")
        val auth = body.optJSONObject("auth")
        // 接口自己认不认这个账号：有登录态却只给了一档，多半是凭据过期了
        val apiLoggedIn = auth?.optBoolean("logined", false) == true
        // 接口把这一部片子所有档位都列在 mediaFiles 里：登录后能选的档都摆出来，
        // 选中别的档时会带着 key 再问一次接口（换档要重新取链，地址不是通用的）。
        // 没登录时只摆拿到手的那一档 —— 游客看不见「高清/蓝光」这些选不了的东西。
        val qualities = buildMiguQualities(
            body = body,
            grantedRate = grantedRate,
            grantedLabel = rateLabel,
            grantedHeight = grantedHeight,
            grantedUrl = playUrl,
            headers = headers,
            showAllTiers = apiLoggedIn,
        )
        val quality = qualities.firstOrNull { it.key == "migu" + grantedRate }
            ?: MediaQuality(
                key = "migu" + grantedRate,
                label = rateLabel,
                url = playUrl,
                headers = headers,
                height = grantedHeight,
                bandwidth = info.optInt("codeRate").toLong() * 1000,
                size = info.optLong("mediaSize").takeIf { it > 0 },
            )

        ResolvedMedia(
            url = playUrl,
            title = content.optString("contName").ifBlank { album?.optString("name") },
            headers = headers,
            platform = MediaPlatform.MIGUVIDEO,
            description = album?.optString("detail")?.ifBlank { null },
            publishTime = album?.optString("publishTime")?.let { parseMiguTime(it) },
            cover = currentEpisode?.let { pickMiguCover(it) },
            qualities = qualities,
            qualityKey = quality.key,
            parts = parts,
            partIndex = partIndex,
            warning = buildMiguWarning(
                requestedRate = requestedRate,
                grantedRate = grantedRate,
                rateLabel = rateLabel,
                credentials = credentials,
                auth = auth,
                memberDenied = memberDenied,
            ),
        )
    }

    /**
     * 取播放地址（咪咕安卓端接口，返回明文 JSON）。
     *
     * 签名：`md5(md5(timestamp + contId + appVersion) + 固定后缀)`。
     */
    private suspend fun requestPlayUrl(
        contentId: String,
        rateType: Int,
        headers: Map<String, String>,
    ): MiguPlayResponse {
        val timestamp = System.currentTimeMillis()
        val url = "$playApiBase/playurl/v1/play/playurl".toHttpUrl().newBuilder().apply {
            addQueryParameter("sign", miguPlaySign(timestamp, contentId))
            addQueryParameter("rateType", rateType.toString())
            addQueryParameter("contId", contentId)
            addQueryParameter("timestamp", timestamp.toString())
            addQueryParameter("salt", MIGU_SALT)
            addQueryParameter("flvEnable", "true")
            addQueryParameter("super4k", "true")
            addQueryParameter("h265N", "true")
            addQueryParameter("4kvivid", "true")
            addQueryParameter("2Kvivid", "true")
            addQueryParameter("vivid", "2")
        }.build()
        val response = client.fetch(url.toString(), headers + mapOf(
            "AppVersion" to MIGU_APP_VERSION,
            "TerminalId" to "android",
            "X-UP-CLIENT-CHANNEL-ID" to MIGU_CHANNEL_ID,
            "appCode" to "miguvideo_default_android",
        ))
        if (response.code !in 200..299) {
            throw LinkResolveException("咪咕取链接口请求失败：HTTP " + response.code)
        }
        val root = jsonOf(response.body, "咪咕取链接口")
        val rid = root.optString("rid")
        // TIPS_NEED_MEMBER = 这个账号没有这一档的会员权限，让上层降档重试。
        // 这个 rid 是接口专门用来提示会员权益的，必须先认它再谈成功与否。
        if (rid == "TIPS_NEED_MEMBER") {
            return MiguPlayResponse(body = null, needsMember = true)
        }
        if (root.optString("code") != "200" || (rid.isNotBlank() && rid != "SUCCESS")) {
            throw LinkResolveException(
                root.optString("message").ifBlank { "咪咕取链接口返回异常（" + rid + "）" },
            )
        }
        return MiguPlayResponse(
            body = root.optJSONObject("body") ?: throw LinkResolveException("咪咕取链接口没有返回数据"),
            needsMember = false,
        )
    }

    /**
     * 分享链接里没直接带 id 时，跟一次跳转再看页面里有没有 cid。
     *
     * 咪咕的分享文案有时只给一个短地址，id 藏在跳转后的地址里。
     */
    private suspend fun resolveContentIdFromLink(
        link: MediaLink.MiguVideo,
        headers: Map<String, String>,
    ): String? {
        val response = runCatching { client.fetch(link.url, headers) }.getOrNull() ?: return null
        parseMiguVideoUrl(response.finalUrl).contentId?.let { return it }
        return Regex("""cid["'\s:=]+(\d{6,})""").find(response.body)?.groupValues?.get(1)
    }

    /** 专辑信息：每集的名字、封面、发布时间都在这里（明文 JSON）。 */
    private suspend fun requestContentInfo(
        epsId: String,
        headers: Map<String, String>,
    ): JSONObject? {
        val response = client.fetch("$infoApiBase/program/v4/cont/content-info/$epsId/1", headers)
        if (response.code !in 200..299) return null
        val root = runCatching { jsonOf(response.body, "咪咕内容接口") }.getOrNull() ?: return null
        return root.optJSONObject("body")?.optJSONObject("data")
    }

    private companion object {
        const val DEFAULT_RATE_TYPE = 4
        const val MIGU_SALT = "1230024"
        const val MIGU_APP_VERSION = "2600037000"
        const val MIGU_CHANNEL_ID = "2600037000-99000-200300220100002"
        const val MIGU_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}

/** 取链接口的一次结果。[needsMember] 为 true 表示账号没有这一档的权限，可以降档重试。 */
private data class MiguPlayResponse(
    val body: JSONObject?,
    val needsMember: Boolean,
)

/**
 * 咪咕的登录凭据：接口认的是「用户id + 用户token」这一对。
 *
 * @param fromWebCookie true = 网页端正式凭据（`UserInfo` / `userInfo` Cookie）；
 *   false = 只有通行证会话（`pacmtoken` 等），取链接口不认，只能当游客。
 */
internal data class MiguCredentials(
    val userId: String,
    val token: String,
    val fromWebCookie: Boolean,
)

/**
 * 从账号 Cookie 里挑出咪咕取链接口认的凭据。
 *
 * 网页端在 www.miguvideo.com 域下会下发两个 Cookie：
 *  - `UserInfo`：值是 `用户id|用户token`（最常见，也最省事）；
 *  - `userInfo`：JSON，里面有 userId / userToken / clientId / sign。
 *
 * 通行证会话（pacmtoken / mgpt_session_id / mg_uem_user_id_*）只在最后兜底 ——
 * 取链接口不认它们，带上去也还是游客态。
 */
internal fun miguCredentials(cookie: String?): MiguCredentials? {
    val entries = parseCookieList(cookie.orEmpty())

    // `UserInfo`（大写 U/I，值形如「用户id|用户token」）和 `userInfo`（小写 u，JSON）
    // 两个 Cookie **只差大小写**，所以先按原样精确取，取不到再退回「按值的形状认」。
    fun exact(name: String): String? =
        entries.firstOrNull { it.first == name }?.second

    // 1) UserInfo = 用户id|用户token
    fun fromPipe(raw: String?): MiguCredentials? {
        val value = decodeCookieValue(raw.orEmpty())
        if (!value.contains('|')) return null
        val parts = value.split('|')
        val userId = parts[0].trim()
        val token = parts.getOrNull(1)?.trim().orEmpty()
        if (userId.isEmpty() || token.isEmpty()) return null
        return MiguCredentials(userId, token, fromWebCookie = true)
    }

    // 2) userInfo = {"userId":…,"userToken":…}
    fun fromJson(raw: String?): MiguCredentials? {
        val value = decodeCookieValue(raw.orEmpty()).trim()
        if (!value.startsWith("{")) return null
        val obj = runCatching { JSONObject(value) }.getOrNull() ?: return null
        val userId = obj.optString("userId").trim()
        val token = obj.optString("userToken").trim()
        if (userId.isEmpty() || token.isEmpty()) return null
        return MiguCredentials(userId, token, fromWebCookie = true)
    }

    fromPipe(exact("UserInfo"))?.let { return it }
    fromJson(exact("userInfo"))?.let { return it }
    // 名字大小写对不上时，按值的形状兜底认（先找像「id|token」的，再找像 JSON 的）
    entries.forEach { (_, raw) ->
        fromPipe(raw)?.let { return it }
    }
    entries.forEach { (_, raw) ->
        fromJson(raw)?.let { return it }
    }

    // 3) 兜底：通行证会话（接口不认，只是别把已有信息丢掉）
    val legacyUserId = entries.firstOrNull { it.first.equals("mg_auth_uid", true) }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull { it.first.equals("uid", true) }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull { it.first.equals("userid", true) }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull {
            it.first.startsWith("mg_uem_user_id", ignoreCase = true) && it.second.isNotBlank()
        }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull {
            it.first.startsWith("mg_uem_user_id_", ignoreCase = true)
        }?.first?.substringAfter("mg_uem_user_id_", "")?.takeIf { it.isNotBlank() }
    val legacyToken = entries.firstOrNull { it.first.equals("pacmtoken", true) }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull { it.first.equals("mg_auth_pacmtoken", true) }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull { it.first.equals("mgpt_session_id", true) }?.second?.takeIf { it.isNotBlank() }
        ?: entries.firstOrNull { it.first.equals("idmpauth", true) }?.second?.takeIf { it.isNotBlank() }
    if (legacyUserId != null && legacyToken != null) {
        return MiguCredentials(legacyUserId, legacyToken, fromWebCookie = false)
    }
    return null
}

/**
 * 把账号 Cookie 里的咪咕登录凭据挑出来，按取链接口认的形式带上。
 *
 * 接口认的就是 `UserId` / `UserToken` 这两个头（值是网页端的用户id / 用户token）。
 *
 * **只有网页端凭据才带**：通行证会话（pacmtoken 等）接口不认，硬带上去也还是
 * 游客态，还会把「地址里回显的 userid」搅乱（签名要用同一个用户id）。
 * 宁可老实地按游客走，也别发一个半真半假的登录态。
 */
internal fun miguAuthHeaders(cookie: String?): Map<String, String> {
    val credentials = miguCredentials(cookie) ?: return emptyMap()
    if (!credentials.fromWebCookie) return emptyMap()
    return linkedMapOf(
        "UserId" to credentials.userId,
        "UserToken" to credentials.token,
    )
}

/**
 * 咪咕的档位：2 标清 / 3 高清 / 4 蓝光 / 7 原画 / 9 4K。
 *
 * 接口的 mediaFiles 里带 rateDesc（「蓝光 1080P」这种），优先从里面读高度，
 * 读不到再按档位推一个。
 */
private fun miguRateHeight(rateType: Int, rateDesc: String): Int {
    Regex("""(\d{3,4})P""").find(rateDesc)?.groupValues?.get(1)?.toIntOrNull()
        ?.takeIf { it > 0 }?.let { return it }
    return when (rateType) {
        2 -> 540
        3 -> 720
        4 -> 1080
        7 -> 2160
        9 -> 4320
        else -> 0
    }
}

/**
 * 把接口给的档位列表整理成可选的清晰度。
 *
 * 只有拿到手的那一档有地址（换别的档要带着 key 再问一次接口）。
 */
private fun buildMiguQualities(
    body: JSONObject,
    grantedRate: Int,
    grantedLabel: String,
    grantedHeight: Int,
    grantedUrl: String,
    headers: Map<String, String>,
    showAllTiers: Boolean,
): List<MediaQuality> {
    val files = body.optJSONArray("mediaFiles")
    val tiers = files?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val rateType = item.optInt("rateType")
            if (rateType !in 2..9) return@mapNotNull null
            val label = item.optString("rateDesc").ifBlank { "画质 " + rateType }
            MediaQuality(
                key = "migu" + rateType,
                label = label,
                url = "",
                headers = headers,
                height = miguRateHeight(rateType, label),
                bandwidth = item.optInt("codeRate").toLong() * 1000,
                size = item.optString("fileSize").toLongOrNull()?.takeIf { it > 0 },
                note = if (item.optBoolean("needAuth")) "需要会员" else null,
            )
        }
    }?.distinctBy { it.key } ?: emptyList()

    val picked = tiers.map { tier ->
        if (tier.key == "migu" + grantedRate) {
            // 拿到手的那一档当然能播，不能再标「需要会员」
            tier.copy(url = grantedUrl, label = grantedLabel, height = grantedHeight, note = null)
        } else {
            tier
        }
    }
    // 没登录时只摆拿到手的那一档：游客看不见选不了的档
    if (!showAllTiers) {
        return listOf(
            MediaQuality(
                key = "migu" + grantedRate,
                label = grantedLabel,
                url = grantedUrl,
                headers = headers,
                height = grantedHeight,
            ),
        )
    }
    // 接口没列档位（老接口 / 结构变了）时至少把拿到手的那一档摆出来
    if (picked.none { it.key == "migu" + grantedRate }) {
        return listOf(
            MediaQuality(
                key = "migu" + grantedRate,
                label = grantedLabel,
                url = grantedUrl,
                headers = headers,
                height = grantedHeight,
            ),
        )
    }
    return picked.sortedByDescending { it.height }
}

/**
 * 如实说明「为什么只拿到这一档」。
 *
 * 几种情况要分清楚：
 *  - 没带凭据 → 游客态，最高 540P；
 *  - 带了凭据但接口说没登录 → 凭据过期 / 没取到（提示重新登录）；
 *  - 接口认了登录态但仍降档 → 账号权益不够（会员等级 / 内容单独收费）。
 */
private fun buildMiguWarning(
    requestedRate: Int,
    grantedRate: Int,
    rateLabel: String,
    credentials: MiguCredentials?,
    auth: JSONObject?,
    memberDenied: Boolean,
): String? {
    val apiLoggedIn = auth?.optBoolean("logined", false) == true
    // authResult = FAIL 表示内容不完整（多半是这一档要更高级的会员）
    val authFailed = auth?.optString("authResult").orEmpty().equals("FAIL", ignoreCase = true)
    val authDesc = auth?.optString("resultDesc").orEmpty().trim()
    val hasMember = auth?.opt("member") != null && auth.opt("member") != JSONObject.NULL
    if (requestedRate == grantedRate) {
        // 档位给到了，但接口明说这一档要会员权限（例如内容单独收费）
        return when {
            memberDenied -> "咪咕说这个账号没有这一档的权限，已按账号权益放行 " + rateLabel
            apiLoggedIn && authFailed ->
                "咪咕说这个账号看不了这一档的完整内容（" + (authDesc.ifBlank { "会员等级不够" }) + "）"
            else -> null
        }
    }
    return when {
        credentials == null -> "咪咕只放出了 " + rateLabel + "（未登录最高 540P）"
        !credentials.fromWebCookie ->
            "咪咕只放出了 " + rateLabel + "（抓到的只是通行证会话，取链接口不认，" +
                "请在「解析设置 → 账号 → 咪咕视频」重新登录）"
        !apiLoggedIn ->
            "咪咕没有认到这个登录态（凭据可能已过期），只放出了 " + rateLabel +
                "；请重新登录后重试"
        memberDenied ->
            "咪咕只放出了 " + rateLabel + "（账号没有更高档的会员权限）"
        apiLoggedIn && !hasMember ->
            "咪咕只放出了 " + rateLabel + "（这个账号还不是会员）"
        else -> "咪咕只放出了 " + rateLabel + "（已按账号权益下发，咪咕没给更高档）"
    }
}

/** Cookie 串 → 键值表（**保留原始大小写**：咪咕的 UserInfo / userInfo 只差大小写）。 */
internal fun parseCookieList(cookie: String): List<Pair<String, String>> =
    cookie.split(';').mapNotNull { part ->
        val item = part.trim()
        val eq = item.indexOf('=')
        if (eq <= 0) null else item.substring(0, eq).trim() to item.substring(eq + 1).trim()
    }

/**
 * Cookie 值可能是 URL 编码过的（站点用 encodeURIComponent 写值）。
 *
 * 不用 URLDecoder：它会把 `+` 当成空格，而 Cookie 里的 `+` 是普通字符。
 * 这里只解百分号编码。
 */
private fun decodeCookieValue(value: String): String {
    if (!value.contains('%')) return value
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '%' && i + 2 < value.length) {
            val hex = value.substring(i + 1, i + 3)
            val code = hex.toIntOrNull(16)
            if (code != null) {
                out.append(code.toChar())
                i += 3
                continue
            }
        }
        out.append(c)
        i++
    }
    return out.toString()
}

/** 取链接口的签名：两次 MD5，和咪咕安卓端一致。 */
internal fun miguPlaySign(timestamp: Long, contentId: String): String {
    val first = md5Hex(timestamp.toString() + contentId + "26000370")
    return md5Hex(first + "3ce941cc3cbc40528bfd1c64f9fdf6c0migu0123")
}

/**
 * 咪咕播放地址的旧版签名（`ddCalcu`）。
 *
 * 咪咕现在网页端换成了 wasm 算的 64 位签名，但 CDN 对**安卓端**的旧算法
 * 仍然认（`sv=10004&ct=android`），这里照旧算法算一遍就行 ——
 * 少了这个参数，地址直接返回 661。
 *
 * 算法：把 puData 首尾交错取出来，中间按位置掺几个固定字符。
 * 掺进去的字符跟「用户id」「档位」有关，所以登录态和游客态的签名不一样。
 */
internal fun miguDdCalcu(
    puData: String,
    programId: String,
    rateType: Int,
    userId: String? = null,
): String {
    val keys = "cdabyzwxkl"
    // words[0]：掺进签名的那一位；words[3]：另一处固定位
    var word0 = "v"
    val word3 = "a"
    val id = userId.orEmpty()
    // 登录用户取 id 的第 8 位当下标（咪咕的用户 id 是数字串）
    if (id.isNotEmpty()) {
        val seventh = id.getOrNull(7)
        // 对齐咪咕原版：下标不是数字时这一位留空（JS 里是 undefined）
        word0 = if (seventh != null && seventh.isDigit()) keys[seventh - '0'].toString() else ""
    }
    if (rateType == 2) word0 = "v"
    if (id.length > 3 && id.length <= 8) word0 = "e"
    // 咪咕取的是「年」的第一位（2026 → 2）当下标
    val dateKey = LocalDate.now().year.toString().first().digitToInt()
    val sixth = programId.getOrNull(6)
    val third = if (sixth != null && sixth.isDigit()) keys[sixth - '0'].toString() else ""

    val out = StringBuilder()
    var i = 0
    while (i < puData.length / 2) {
        out.append(puData[puData.length - i - 1]).append(puData[i])
        when (i) {
            1 -> out.append(word0)
            2 -> out.append(keys[dateKey])
            3 -> out.append(third)
            4 -> out.append(word3)
        }
        i++
    }
    return out.toString()
}

/** 咪咕时间字段："2022-01-27 16:37:29" → epoch 秒。 */
internal fun parseMiguTime(text: String): Long? = runCatching {
    LocalDateTime.parse(text.trim(), java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        .atZone(ZoneId.systemDefault())
        .toEpochSecond()
}.getOrNull()

/** 封面：优先 jpg（h5pics），再 webp（pics）。 */
private fun pickMiguCover(episode: JSONObject): String? {
    val h5 = episode.optJSONObject("h5pics")
    val pics = episode.optJSONObject("pics")
    return listOfNotNull(
        h5?.optString("highResolutionH"),
        h5?.optString("lowResolutionH"),
        pics?.optString("highResolutionH"),
        pics?.optString("lowResolutionH"),
    ).firstOrNull { it.isNotBlank() }
}

private fun md5Hex(text: String): String {
    val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte) }
}
