package com.qzkt.timetable.ui.player.link

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cookie 的域名匹配：B站的 buvid3 种在 www 上，请求 api 子域时也必须带上，
 * 否则风控照样回 HTML。
 */
class LinkCookieJarTest {

    /** 不能用 Cookie.parse：JVM 单测里没有 Android 那份 public suffix 资源，会直接抛异常。 */
    private fun cookie(domain: String, name: String, value: String): Cookie =
        Cookie.Builder().domain(domain).path("/").name(name).value(value).build()

    @Test
    fun `www 上种的 cookie 也会发给 api 子域`() {
        val jar = LinkCookieJar()
        val www = "https://www.bilibili.com/".toHttpUrl()
        jar.saveFromResponse(www, listOf(cookie("bilibili.com", "buvid3", "abc")))

        val api = "https://api.bilibili.com/x/web-interface/view?bvid=BV1".toHttpUrl()
        assertEquals(listOf("buvid3"), jar.loadForRequest(api).map { it.name })
        assertTrue(jar.has("buvid3"))
        // 别的站不该拿到
        assertTrue(jar.loadForRequest("https://example.com/".toHttpUrl()).isEmpty())
    }

    @Test
    fun `指纹接口塞进来的 cookie 会发给子域`() {
        val jar = LinkCookieJar()
        jar.put("bilibili.com", "buvid3", "SPI3")
        jar.put("bilibili.com", "buvid4", "SPI4")

        val api = "https://api.bilibili.com/x/frontend/finger/spi".toHttpUrl()
        assertEquals(listOf("buvid3", "buvid4"), jar.loadForRequest(api).map { it.name }.sorted())
        assertFalse(jar.has("buvid5"))
    }

    /**
     * 按名去重：同一个 cookie 以两个域存在时只留一份。
     *
     * 抖音的 ttwid 就是这样（注册接口下发的 + 手动挂到 .douyin.com 的），
     * 原样拼出去是 `ttwid=A; ttwid=B`，服务端取到哪个不确定。
     */
    @Test
    fun `同名 cookie 按名字去重只留一份`() {
        val jar = LinkCookieJar()
        jar.put("iesdouyin.com", "ttwid", "FIRST")
        jar.put("bytedance.com", "ttwid", "SECOND")
        jar.put("iesdouyin.com", "foo", "bar")

        val pairs = jar.headerPairs()
        assertEquals(setOf("ttwid", "foo"), pairs.keys)
        // 后写的覆盖先写的
        assertEquals("SECOND", pairs["ttwid"])
        assertEquals("bar", pairs["foo"])
    }

    /** 空值的 cookie 不该进请求头。 */
    @Test
    fun `空值 cookie 不进请求头`() {
        val jar = LinkCookieJar()
        jar.put("iesdouyin.com", "ttwid", "")
        assertTrue(jar.headerPairs().isEmpty())
        assertFalse(jar.has("ttwid"))
    }

    /**
     * 域名带前导点不能炸掉整次解析。
     *
     * OkHttp 的 `Cookie.Builder.domain` 遇到 `.douyin.com` 直接抛 IllegalArgumentException，
     * 抖音以前就是这么写的 —— 用户登录 Cookie 收进 jar 时第一个就炸，解析直接失败。
     * 现在前导点会被去掉，cookie 照常进 jar。
     */
    @Test
    fun `域名带前导点时不会抛异常`() {
        val jar = LinkCookieJar()
        jar.put(".douyin.com", "ttwid", "V")

        assertTrue(jar.has("ttwid"))
        assertEquals("V", jar.headerPairs()["ttwid"])
    }

    /** 具体主机名的 cookie 能发给对应子域。 */
    @Test
    fun `写具体主机名才能匹配子域`() {
        val jar = LinkCookieJar()
        jar.put("iesdouyin.com", "ttwid", "V")

        assertTrue(jar.loadForRequest("https://www.iesdouyin.com/share/video/1/".toHttpUrl()).isNotEmpty())
    }

    /**
     * 关掉自动附加后，OkHttp 不会再用 jar 里的 cookie 覆盖请求头。
     *
     * 抖音靠这个：否则 OkHttp 的 BridgeInterceptor 会用「按域名匹配到的全部 cookie」
     * 顶掉我们显式拼好的 Cookie 头，同名 cookie（两份 ttwid）重复出现。
     */
    @Test
    fun `关掉自动附加后 jar 不再往请求上附加 cookie`() {
        val jar = LinkCookieJar(autoAttach = false)
        jar.put("iesdouyin.com", "ttwid", "V")
        jar.saveFromResponse(
            "https://www.iesdouyin.com/share/video/1/".toHttpUrl(),
            listOf(cookie("iesdouyin.com", "foo", "bar")),
        )

        assertTrue(jar.loadForRequest("https://www.iesdouyin.com/share/video/1/".toHttpUrl()).isEmpty())
        // 值还在，只是不由 OkHttp 自动附上
        assertEquals("V", jar.headerPairs()["ttwid"])
    }
}
