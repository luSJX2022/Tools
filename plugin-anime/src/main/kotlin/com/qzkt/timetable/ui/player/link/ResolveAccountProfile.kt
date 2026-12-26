package com.qzkt.timetable.ui.player.link

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/**
 * 登录保存账号后，拿 Cookie 去官方接口换昵称和头像，设置页账号列表直接显示。
 *
 * - B站：`x/web-interface/nav`（登录态接口，isLogin / uname / face 都在里面），
 *   走和解析器同一套客户端（自带 buvid3 风控 Cookie 处理）。
 * - 抖音：没有稳定的公开资料接口，从主站页面里嵌的用户 JSON 抠 nickname / avatar；
 *   页面改版拿不到就返回 null，界面退回备注名，不算失败。
 * - 芒果 TV：用 Cookie 里的 HDCN/ticket 请求 GetUserInfo，取 nickname / avatar。
 *
 * 接口地址可注入，单测里指到假服务器，不打真实网络。
 */
class ResolveAccountProfile(
    private val client: OkHttpClient = defaultLinkClient(),
    private val biliApiBase: String = "https://api.bilibili.com",
    private val douyinWebBase: String = "https://www.douyin.com",
    private val mangoApiBase: String = "https://nuc.api.mgtv.com",
) {

    data class Profile(val username: String?, val avatar: String?)

    /**
     * 拿不到（未登录 / 接口挂了 / 页面改版）返回 null，调用方保持原样即可。
     *
     * @param pageUserJson 站点自己在页面里缓存的用户信息 JSON（芒果 TV 的
     *   `localStorage.userInfo`）。接口没换到数据时用它在本地兜一层。
     */
    suspend fun fetch(platform: MediaPlatform, cookie: String, pageUserJson: String? = null): Profile? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val fromApi = runCatching {
                when (platform) {
                    MediaPlatform.BILIBILI -> fetchBilibili(cookie)
                    MediaPlatform.DOUYIN -> fetchDouyin(cookie)
                    MediaPlatform.MANGOTV -> fetchMangoTv(cookie)
                    // 咪咕的昵称头像暂时取不到，界面退回用备注名
                    MediaPlatform.MIGUVIDEO -> null
                }
            }.getOrNull()
            // 接口没拿到（网络失败 / 返回结构不认识）时，退回用登录页缓存的用户信息
            fromApi ?: pageUserJson?.let { runCatching { parseMangoUserJson(it) }.getOrNull() }
        }

    private fun fetchBilibili(cookie: String): Profile? {
        val headers = mapOf(
            "Cookie" to cookie,
            "Referer" to "https://www.bilibili.com/",
            "User-Agent" to BILI_UA,
        )
        val body = client.fetch("$biliApiBase/x/web-interface/nav", headers).body
        val data = JSONObject(body).optJSONObject("data") ?: return null
        if (!data.optBoolean("isLogin")) return null
        val name = data.optString("uname").ifBlank { null }
        val face = data.optString("face").ifBlank { null }
        if (name == null && face == null) return null
        return Profile(name, face)
    }

    private fun fetchDouyin(cookie: String): Profile? {
        val headers = mapOf(
            "Cookie" to cookie,
            "User-Agent" to DOUYIN_UA,
        )
        val html = client.fetch("$douyinWebBase/", headers).body
        return parseDouyinProfile(html)
    }

    private fun fetchMangoTv(cookie: String): Profile? {
        val values = cookie.split(';').mapNotNull { part ->
            val item = part.trim()
            val eq = item.indexOf('=')
            if (eq <= 0) null else item.substring(0, eq).trim() to item.substring(eq + 1).trim()
        }.toMap()
        // 键名大小写不敏感：芒果 TV 有的下发 HDCN、有的下发 hdcn，硬对全大写会漏
        fun cookieValue(vararg names: String): String? =
            names.firstNotNullOfOrNull { name -> values.entries.firstOrNull { it.key.equals(name, true) }?.value }
        val ticket = mangotvTicket(cookieValue("HDCN", "ticket").orEmpty()) ?: return null
        val url = "${mangoApiBase.trimEnd('/')}/GetUserInfo".toHttpUrl().newBuilder()
            .addQueryParameter("invoker", "pcweb")
            .addQueryParameter("ticket", ticket)
            .apply { cookieValue("uuid", "PUUID")?.takeIf { it.isNotBlank() }?.let { addQueryParameter("uuid", it) } }
            .build()
        val headers = mapOf(
            "Cookie" to cookie,
            "Referer" to "https://www.mgtv.com/",
            // 登录走的是电脑页 UA（HDCN 由 PC 链路下发），资料接口用同一套 UA 更稳
            "User-Agent" to MANGO_UA,
        )
        val response = client.fetch(url.toString(), headers)
        if (response.code !in 200..299) return null
        val root = runCatching { JSONObject(response.body) }.getOrNull() ?: return null
        // 不硬对成功码：nuc.api 这套无效 ticket 回的是 code=6424，成功时到底是 0 还是 200
        // 没在真账号上验证过，写死任一个都可能把成功响应误判成失败（表现为抓不到昵称头像）。
        // 所以只看有没有真拿到用户数据 —— 有就用，没有再走页面缓存那条路。
        return parseMangoProfile(root)
    }

    private companion object {
        const val BILI_UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        const val DOUYIN_UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        const val MANGO_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}

/**
 * 从抖音主站 HTML 里抠登录用户的昵称 / 头像。
 *
 * 页面把用户信息嵌在 JSON 里（`"nickname":"…"` / `"avatarThumb":{"urlList":["…"]}` 等），
 * 结构随版本变，这里只按最常见的几种形状找，找不到就 null —— 不猜、不编。
 */
internal fun parseDouyinProfile(html: String): ResolveAccountProfile.Profile? {
    val nickname = Regex(""""nickname"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        .find(html)?.groupValues?.get(1)?.let { unescapeJson(it) }?.ifBlank { null }
    val avatar = Regex(""""avatar(?:Thumb|Medium|Larger|Uri)?"\s*:\s*(?:\{\s*"urlList"\s*:\s*\[\s*)?"((?:[^"\\]|\\.)*)"""")
        .find(html)?.groupValues?.get(1)?.let { unescapeJson(it) }?.ifBlank { null }
    if (nickname == null && avatar == null) return null
    return ResolveAccountProfile.Profile(nickname, avatar)
}

/** 芒果 TV GetUserInfo 的 data 可能直接是用户对象，也可能再包一层 user。 */
internal fun parseMangoProfile(root: JSONObject): ResolveAccountProfile.Profile? {
    val data = root.optJSONObject("data") ?: return scanMangoUser(root)
    return scanMangoUser(data.optJSONObject("user") ?: data.optJSONObject("userinfo") ?: data)
}

/**
 * 从站点自己缓存的用户信息 JSON 里抠昵称 / 头像。
 *
 * 芒果 TV 登录成功后会把用户对象写进页面 localStorage（前端源码里有
 * `localStorage.getItem("userInfo")`），字段名和套几层都随版本变，
 * 这里递归按名字找，比硬对某一层结构稳得多。
 *
 * 也接受登录页一次性抓回来的候选集合（`[{"key":"userInfo","value":"{...}"}]`），
 * 逐个试，第一个认出来的就用。
 */
internal fun parseMangoUserJson(raw: String): ResolveAccountProfile.Profile? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    if (text.startsWith("[")) {
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return null
        for (index in 0 until array.length()) {
            val entry = array.optJSONObject(index) ?: continue
            val key = entry.optString("key")
            // 只认键名像用户信息的：否则 theme 缓存里的 "name":"dark" 会被当成昵称
            if (!key.contains(Regex("(user|info|profile|account|member|nick)", RegexOption.IGNORE_CASE))) continue
            val value = entry.optString("value")
            if (value.isBlank()) continue
            parseMangoUserJson(value)?.let { return it }
        }
        return null
    }
    val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
    return scanMangoUser(root)
}

private val MANGO_NAME_KEYS = setOf("nickname", "shortnickname", "user_nickname", "nick", "name", "username")
private val MANGO_AVATAR_KEYS = setOf("avatar", "avatarurl", "head", "headimg", "face", "icon", "pic")

/** 按层级从浅到深找第一个像昵称 / 头像的字段（同层优先，避免深层无关值抢先）。 */
internal fun scanMangoUser(root: JSONObject): ResolveAccountProfile.Profile? {
    val nickname = walkJson(root) { key, value -> key.lowercase() in MANGO_NAME_KEYS && value.isNotBlank() }
    // 头像值可能是直接的 http 地址，也可能是一串 JSON（["http…"] 或 {"urlList":[…]}），
    // 后者交给 parseMangoAvatar 展开，所以这里三种开头都要收。
    val avatar = walkJson(root) { key, value ->
        key.lowercase() in MANGO_AVATAR_KEYS &&
            (value.startsWith("http", ignoreCase = true) || value.startsWith("[") || value.startsWith("{"))
    }?.let(::parseMangoAvatar)
    if (nickname == null && avatar == null) return null
    return ResolveAccountProfile.Profile(nickname, avatar)
}

/** 广度优先走 JSON，字段名 + 字符串值逐个交给 accept 判断。 */
private fun walkJson(root: JSONObject, accept: (key: String, value: String) -> Boolean): String? {
    val queue = ArrayDeque<Any?>()
    queue.add(root)
    while (queue.isNotEmpty()) {
        when (val node = queue.removeFirst()) {
            is JSONObject -> {
                node.keys().forEach { key ->
                    val value = node.opt(key)
                    if (value is String && accept(key, value.trim())) return value.trim()
                }
                node.keys().forEach { key -> queue.add(node.opt(key)) }
            }
            is JSONArray -> for (index in 0 until node.length()) queue.add(node.opt(index))
        }
    }
    return null
}

/** HDCN 里通常第一段是 ticket；也兼容直接给 ticket=…。 */
internal fun mangotvTicket(raw: String): String? {
    val decoded = runCatching { URLDecoder.decode(raw.trim(), "UTF-8") }.getOrDefault(raw.trim())
    return decoded.split(Regex("[\\s|]+")).firstOrNull()?.takeIf { it.isNotBlank() }
}

private fun parseMangoAvatar(raw: String): String? {
    val value = raw.trim()
    if (value.startsWith("[")) {
        val array = runCatching { JSONArray(value) }.getOrNull() ?: return null
        return (0 until array.length()).firstNotNullOfOrNull { index ->
            array.optString(index).takeIf { it.startsWith("http", true) }
        }
    }
    if (value.startsWith("{")) {
        val obj = runCatching { JSONObject(value) }.getOrNull() ?: return null
        obj.optString("url").takeIf { it.startsWith("http", true) }?.let { return it }
        val list = obj.optJSONArray("urlList") ?: return null
        return (0 until list.length()).firstNotNullOfOrNull { index ->
            list.optString(index).takeIf { it.startsWith("http", true) }
        }
    }
    return value.takeIf { it.startsWith("http", true) }
}

/** JSON 字符串里的转义还原（昵称可能带引号 / unicode 转义）。 */
private fun unescapeJson(raw: String): String =
    runCatching { JSONObject("""{"v":"$raw"}""").optString("v") }.getOrDefault(raw)