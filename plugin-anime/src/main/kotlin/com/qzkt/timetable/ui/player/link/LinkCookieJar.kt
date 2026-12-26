package com.qzkt.timetable.ui.player.link

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * 解析链接时的内存 Cookie（一次解析用完就扔，不落盘）。
 *
 * 为什么需要它：B站接口会看 `buvid3` 这个 Cookie，没有就当成机器人，
 * `x/web-interface/view` 直接回一页 `<!DOCTYPE html>` 的风控页 ——
 * 现象是「解析失败」，但真实原因跟链接本身毫无关系（真机实测踩到）。
 * 所以第一次请求之前先像浏览器一样访问一次首页，把 Set-Cookie 收下来。
 *
 * 按域名匹配（[Cookie.matches]）而不是按 host 精确取：首页种在
 * `www.bilibili.com` 上的 Cookie，请求 `api.bilibili.com` 时也得带上。
 */
internal class LinkCookieJar(
    /**
     * 要不要让 OkHttp 自动把 jar 里的 cookie 附到请求上。
     *
     * 默认 true（B站要这个：首页种的 buvid3 得自动发给 api 子域）。
     *
     * **false 时必须由调用方自己把 cookie 显式写进请求头**，否则一个都发不出去。
     *
     * 为什么抖音要关掉：OkHttp 的 `BridgeInterceptor` 会用 `loadForRequest` 的结果
     * **覆盖**请求上已有的 `Cookie` 头 —— 我们显式拼好的那一份会被冲掉，换成
     * 「jar 里按域名匹配到的全部 cookie」，同名 cookie 会重复出现（比如两份 ttwid），
     * 服务端取到哪一份不确定，有时就被当成没带 ttwid，分享页回空壳、作品解析不出来。
     */
    private val autoAttach: Boolean = true,
) : CookieJar {

    private val jar = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(jar) {
            cookies.forEach { cookie ->
                jar.removeAll { it.name == cookie.name && it.domain == cookie.domain }
                jar += cookie
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!autoAttach) return emptyList()
        return synchronized(jar) { jar.filter { it.matches(url) } }
    }

    /**
     * 接口直接把值给出来时（finger/spi 的 buvid3/4、抖音的 ttwid）手工塞一个。
     *
     * 域名要写**具体的主机名**（如 `iesdouyin.com`、`api.bilibili.com`），
     * **不要写 `.douyin.com` 这种带前导点的写法**：OkHttp 的 `Cookie.Builder.domain`
     * 遇到前导点直接抛 IllegalArgumentException（unexpected domain），
     * 一个 cookie 就能让整次解析崩掉 —— 抖音那边就踩过：用户登录 Cookie 收进 jar 时
     * 第一个 cookie 就炸，解析直接失败。
     *
     * 这里统一去掉前导点保命，但**去完点不等于能匹配所有子域**：OkHttp 匹配时看的是
     * host 是不是以该域结尾，想要覆盖子域，调用方要自己给对域名。
     * 域名实在不合法时这个 cookie 会被跳过 —— 不能让一个 cookie 拖垮整次解析。
     */
    fun put(host: String, name: String, value: String) {
        if (value.isBlank()) return
        val domain = host.trim().trimStart('.').trimEnd('.')
        if (domain.isBlank()) return
        synchronized(jar) {
            jar.removeAll { it.name == name && it.domain == domain }
            val cookie = runCatching {
                Cookie.Builder().domain(domain).path("/").name(name).value(value).build()
            }.getOrNull() ?: return
            jar += cookie
        }
    }

    fun has(name: String): Boolean = synchronized(jar) { jar.any { it.name == name && it.value.isNotBlank() } }

    /**
     * 拼成一个 `Cookie` 请求头的值。
     *
     * 播放/下载那一侧不走 CookieJar（ExoPlayer 用的是 HttpURLConnection，Media3 也不认 OkHttp 的 jar），
     * 所以视频 CDN 要用到的 Cookie 必须显式放进请求头里。
     */
    fun header(): String = synchronized(jar) {
        jar.filter { it.value.isNotBlank() }.joinToString("; ") { it.name + "=" + it.value }
    }

    /**
     * 按**名字**去重后的 cookie 对（同名的后一个覆盖前一个）。
     *
     * 为什么按名去重而不是照 [header] 原样拼：同一个 ttwid 可能同时以两个域存着 ——
     * 注册接口下发的 `bytedance.com` 一份，代码又手动挂了一份到 `.douyin.com` ——
     * 原样拼出去就是 `ttwid=A; ttwid=B`，服务端取到哪个不确定，有时就当成没带 ttwid，
     * 于是分享页回空壳、作品解析不出来。
     */
    fun headerPairs(): Map<String, String> = synchronized(jar) {
        val out = LinkedHashMap<String, String>()
        for (cookie in jar) {
            if (cookie.value.isBlank()) continue
            out[cookie.name] = cookie.value
        }
        out
    }
}
