package com.qzkt.timetable.ui.player.link

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 假一个抖音分享页：验证短链跳转、`_ROUTER_DATA` 解析、去水印改写和兜底接口。
 */
class DouyinResolverTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val seenPaths = CopyOnWriteArrayList<String>()
    private val seenHeaders = CopyOnWriteArrayList<String>()

    /** 分享页里有没有 `_ROUTER_DATA`（模拟改版）。 */
    private var routerDataPresent = true

    /** 分享页里放的是图文作品（带 images）还是普通视频。 */
    private var noteItem = false

    private val awemeId = "7123456789012345678"

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    private fun resolver() = DouyinResolver(
        webBase = base,
        apiBase = base,
        // 单测里把换 ttwid 和补 BGM 的接口都指到假服务器，别去打真实网络
        ttwidUrl = "$base/ttwid/union/register/",
        musicApiBase = base,
    )

    /** 分享页给 bit_rate 时要把各档都列出来，地址一律去水印。 */
    @Test
    fun `多码率作品列出各档清晰度`() {
        val json = """{"desc":"多档作品","video":{""" +
            """"play_addr":{"url_list":["https://cdn.example.com/playwm/?video_id=v1&ratio=720p"]},""" +
            """"bit_rate":[""" +
            """{"gear_name":"adapt_low_540_0","bit_rate":800000,"height":540,""" +
            """"play_addr":{"url_list":["https://cdn.example.com/playwm/?video_id=v1&ratio=540p"],"data_size":2048}},""" +
            """{"gear_name":"normal_1080_0","bit_rate":2500000,"height":1080,""" +
            """"play_addr":{"url_list":["https://cdn.example.com/playwm/?video_id=v1&ratio=1080p"],"data_size":8192}}""" +
            """]}}"""
        val item = itemOf(org.json.JSONObject(json))!!
        assertEquals(listOf("1080P", "540P"), item.qualities.map { it.label })
        assertEquals(listOf(1080, 540), item.qualities.map { it.height })
        // 各档都要去水印（playwm → play）
        assertTrue(item.qualities.all { it.url.contains("/play/") && !it.url.contains("/playwm/") })
        assertEquals(8192L, item.qualities.first().size)
    }

    /** 没有 bit_rate 时不瞎造档位，界面就不显示选择器。 */
    @Test
    fun `没有多码率时清晰度列表为空`() {
        val json = """{"desc":"单档作品","video":{"play_addr":{"url_list":["https://cdn.example.com/x.mp4"]}}}"""
        val item = itemOf(org.json.JSONObject(json))!!
        assertTrue(item.qualities.isEmpty())
    }

    /** 选中的档要真的换掉播放地址和请求头。 */
    @Test
    fun `换清晰度时改用那一档的地址`() {
        val low = MediaQuality("dy1", "540P", "https://cdn.example.com/low.mp4", mapOf("User-Agent" to "ua"))
        val high = MediaQuality("dy0", "1080P", "https://cdn.example.com/high.mp4", mapOf("User-Agent" to "ua"))
        val media = ResolvedMedia(
            url = low.url,
            title = "作品",
            headers = low.headers,
            platform = MediaPlatform.DOUYIN,
            qualities = listOf(high, low),
            qualityKey = low.key,
        )
        val switched = media.withQuality("dy0")
        assertEquals(high.url, switched.url)
        assertEquals("dy0", switched.qualityKey)
        // 不认识的档位 / 地址没拿到手时原样返回，不能把直链清空
        assertEquals(media, media.withQuality("不存在"))
        assertEquals(media, media.withQuality(null))
    }

    @Test
    fun `先换到 ttwid 再抓分享页`() = runBlocking {
        resolver().resolve(MediaLink.Douyin(url = "$base/s/xyz"))
        assertTrue(seenPaths.contains("/ttwid/union/register/"))
        // 没有 ttwid 时抖音会回空壳页（item_list=0），所以这个 Cookie 必须带上
        assertTrue(seenHeaders.any { it.startsWith("Cookie", ignoreCase = true) && it.contains("ttwid=TESTTTWID") })
    }

    @Test
    fun `短链跳转后从分享页拿到无水印地址`() = runBlocking {
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/s/xyz"))

        assertEquals("https://cdn.example.com/aweme/v1/play/?video_id=v123&ratio=720p", media.url)
        assertEquals("测试抖音作品", media.title)
        // 分享页按 UA 给不同布局，哪一组命中就用哪一组去播放；
        // 抖音的 CDN 只认 UA，带网页 Referer 反而容易被 403
        assertTrue(media.headers["User-Agent"]!!.startsWith("Mozilla"))
        assertNull(media.headers["Referer"])
        assertTrue(seenPaths.contains("/s/xyz"))
        assertTrue(seenPaths.contains("/share/video/$awemeId/"))
    }

    @Test
    fun `直接给作品号时不再抓一次短链`() = runBlocking {
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/video/$awemeId", awemeId = awemeId))
        assertEquals("https://cdn.example.com/aweme/v1/play/?video_id=v123&ratio=720p", media.url)
        assertTrue(!seenPaths.contains("/s/xyz"))
    }

    @Test
    fun `分享页改版时退回老接口`() = runBlocking {
        routerDataPresent = false
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/video/$awemeId", awemeId = awemeId))
        assertEquals("https://cdn.example.com/x/play/?v=1", media.url)
        assertEquals("兜底作品", media.title)
        assertTrue(seenPaths.contains("/web/api/v2/aweme/iteminfo/"))
    }

    @Test
    fun `两边都拿不到地址时报人话`() = runBlocking {
        routerDataPresent = false
        emptyItemInfo = true
        val error = runCatching {
            resolver().resolve(MediaLink.Douyin(url = "$base/video/$awemeId", awemeId = awemeId))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("抖音没有返回可看的内容"))
    }

    /**
     * 图文（note）作品里除了 images 还带一段自动生成的幻灯片视频（play_addr）。
     * 以前「有播放地址就按视频返回」，结果图文被当成视频、图集反而丢了；
     * 现在图集优先：按图集返回，且不放那段幻灯片地址（播放按钮不该出现）。
     */
    @Test
    fun `图文作品按图集返回而不是幻灯片视频`() = runBlocking {
        noteItem = true
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/video/$awemeId", awemeId = awemeId))

        assertEquals(
            listOf("https://cdn.example.com/p1.jpg", "https://cdn.example.com/p2.jpg"),
            media.images,
        )
        assertEquals("", media.url)     // 图集不放幻灯片播放地址
        assertEquals("图文作品", media.title)
        assertEquals("千寻", media.author)
        // 图文作品的 BGM 也要带出来：music.play_url 和 video.play_addr 同形状
        assertEquals("https://cdn.example.com/music/bgm.mp3", media.musicUrl)
        assertEquals("原声 · 千与千寻", media.musicTitle)
    }

    @Test
    fun `视频作品也带 BGM`() = runBlocking {
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/s/xyz"))
        assertEquals("https://cdn.example.com/music/bgm.mp3", media.musicUrl)
        assertEquals("原声 · 千与千寻", media.musicTitle)
    }

    @Test
    fun `作品没有音乐字段时 BGM 为空`() {
        // 纯原创声等作品没有 music.play_url，BGM 区块整体不该出现
        val html = "<script>window._ROUTER_DATA = " +
            "{\"loaderData\":{\"video_(id)/page\":{\"videoInfoRes\":{\"item_list\":[{" +
            "\"desc\":\"无声作品\",\"music\":{\"title\":\"原创\"}," +
            "\"video\":{\"play_addr\":{\"url_list\":[\"https://cdn.example.com/aweme/v1/playwm/?video_id=n8\"]}}}]}}}};</script>"
        val item = parseRouterData(html)
        assertEquals("无声作品", item?.title)
        assertNull(item?.musicUrl)
        assertEquals("原创", item?.musicTitle)
    }

    @Test
    fun `分享页 SSR 直接带 play_url 时直接采用`() {
        // 有的页面布局里音乐地址就在 SSR 数据里，这种情况不用再去补
        val html = "<script>window._ROUTER_DATA = " +
            "{\"loaderData\":{\"video_(id)/page\":{\"videoInfoRes\":{\"item_list\":[{" +
            "\"desc\":\"带音乐的作品\"," +
            "\"music\":{\"mid\":\"m9\",\"title\":\" inline \"," +
            "\"play_url\":{\"url_list\":[\"https://cdn.example.com/inline.mp3\"]}}," +
            "\"video\":{\"play_addr\":{\"url_list\":[\"https://cdn.example.com/aweme/v1/playwm/?video_id=n7\"]}}}]}}}};</script>"
        val item = parseRouterData(html)
        assertEquals("https://cdn.example.com/inline.mp3", item?.musicUrl)
    }

    @Test
    fun `music_detail 接口挂了不影响正文解析`() = runBlocking {
        musicDetailBroken = true
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/s/xyz"))
        // 视频地址照常拿到，BGM 只是没有
        assertEquals("https://cdn.example.com/aweme/v1/play/?video_id=v123&ratio=720p", media.url)
        assertNull(media.musicUrl)
    }

    @Test
    fun `音乐页链接直接按音乐解析`() = runBlocking {
        val media = resolver().resolve(MediaLink.Douyin(url = "$base/music/m123", musicId = "m123"))

        assertEquals("https://cdn.example.com/music/bgm.mp3", media.url)
        assertEquals("原声 · 千与千寻", media.title)
        assertEquals(MediaPlatform.DOUYIN, media.platform)
        // 不抓作品分享页，只问 music/detail
        assertTrue(seenPaths.any { it.startsWith("/aweme/v1/music/detail/") })
        assertTrue(seenPaths.none { it.startsWith("/share/") })
    }

    @Test
    fun `音乐详情拿不到地址时报人话`() = runBlocking {
        musicDetailBroken = true
        val error = runCatching {
            resolver().resolve(MediaLink.Douyin(url = "$base/music/m123", musicId = "m123"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("抖音没有返回这首音乐的播放地址"))
    }

    /** 结构变过好几版：只要树里有带播放地址的 item，就得认得出来。 */
    @Test
    fun `结构换了位置也能找到播放地址`() {
        val html = "<script>window._ROUTER_DATA = " +
            "{\"loaderData\":{\"note_(id)/page\":{\"awemeDetail\":{\"aweme_detail\":{\"desc\":\"新结构作品\"," +
            "\"video\":{\"play_addr\":{\"url_list\":[\"https://cdn.example.com/aweme/v1/playwm/?video_id=n9\"]}}}}}}};</script>"
        val item = parseRouterData(html)
        assertEquals("新结构作品", item?.title)
        assertEquals("https://cdn.example.com/aweme/v1/play/?video_id=n9", item?.playUrl)
    }

    /** 页面被风控 / 作品被过滤时，错误信息里要带上页面自己给的原因。 */
    @Test
    fun `被过滤时把页面提示带出来`() {
        val html = "<script>window._ROUTER_DATA = " +
            "{\"loaderData\":{\"video_(id)/page\":{\"videoInfoRes\":{\"item_list\":[]," +
            "\"filter_list\":[{\"detail_msg\":\"作品不存在或已删除\"}]}}}};</script>"
        assertNull(parseRouterData(html))
        val summary = routerDataSummary(html)
        assertTrue(summary!!.contains("item_list=0"))
        assertTrue(summary.contains("作品不存在或已删除"))
    }

    /** 分享页里那串 HTML 实体转义不影响 jsonObjectAt 的括号配对。 */
    @Test
    fun `字符串里的花括号不算配对`() {
        val html = "window._ROUTER_DATA = {\"a\":\"}{ 不是结构 \",\"b\":1}</script>"
        val start = html.indexOf('{')
        assertEquals("{\"a\":\"}{ 不是结构 \",\"b\":1}", jsonObjectAt(html, start))
    }

    // ------------------------------------------------------------------ 假服务端

    private var emptyItemInfo = false

    private fun handle(exchange: HttpExchange) {
        seenPaths += exchange.requestURI.path
        exchange.requestHeaders.forEach { (name, values) -> values.forEach { seenHeaders += name + ": " + it } }
        when {
            exchange.requestURI.path == "/ttwid/union/register/" -> {
                exchange.responseHeaders.add("Set-Cookie", "ttwid=TESTTTWID; Path=/")
                json(exchange, """{"status_code":0}""")
            }
            exchange.requestURI.path == "/s/xyz" -> redirect(exchange, "$base/share/video/$awemeId/")
            exchange.requestURI.path.startsWith("/share/video/") -> html(exchange, sharePage())
            exchange.requestURI.path.startsWith("/web/api/v2/aweme/iteminfo") ->
                json(exchange, if (emptyItemInfo) """{"item_list":[]}""" else itemInfoBody())
            exchange.requestURI.path.startsWith("/aweme/v1/music/detail/") ->
                json(exchange, musicDetailBody())
            else -> json(exchange, """{"status_code":-1}""")
        }
    }

    private fun sharePage(): String {
        if (!routerDataPresent) return "<html><head><title>抖音</title></head><body>改版了</body></html>"
        val item = if (noteItem) {
            "{\"desc\":\"图文作品\",\"author\":{\"nickname\":\"千寻\"},\"images\":[" +
                "{\"url_list\":[\"https://cdn.example.com/p1.jpg\"]}," +
                "{\"url_list\":[\"https://cdn.example.com/p2.jpg\"]}]," +
                "\"video\":{\"play_addr\":{\"uri\":\"https://v.example.com/slides.mp4\",\"url_list\":[]}}," +
                // 真实分享页 SSR 的音乐只有 mid/歌名，没有 play_url —— 地址要走 music/detail 补
                "\"music\":{\"mid\":\"m123\",\"title\":\"原声 · 千与千寻\"}}"
        } else {
            "{\"desc\":\"测试抖音作品\"," +
                "\"video\":{\"play_addr\":{\"uri\":\"v123\",\"url_list\":[" +
                "\"https://cdn.example.com/aweme/v1/playwm/?video_id=v123&ratio=720p\"]}}," +
                "\"music\":{\"mid\":\"m123\",\"title\":\"原声 · 千与千寻\"}}"
        }
        return "<html><head><title>抖音分享</title></head><body><script>window._ROUTER_DATA = " +
            "{\"loaderData\":{\"video_(id)/page\":{\"videoInfoRes\":{\"item_list\":[$item]}}},\"errors\":{}};</script></body></html>"
    }

    private fun itemInfoBody(): String =
        """{"item_list":[{"desc":"兜底作品","video":{"play_addr":{"url_list":["http://cdn.example.com/x/playwm/?v=1"]}}}]}"""

    private var musicDetailBroken = false

    private fun musicDetailBody(): String = if (musicDetailBroken) {
        """{"status_code":1,"msg":"no"}"""
    } else {
        """{"status_code":0,"music_info":{"title":"原声 · 千与千寻","mid":"m123",""" +
            """"play_url":{"url_list":["https://cdn.example.com/music/bgm.mp3"]}}}"""
    }

    private fun redirect(exchange: HttpExchange, location: String) {
        exchange.responseHeaders.add("Location", location)
        exchange.sendResponseHeaders(302, -1)
        exchange.close()
    }

    private fun html(exchange: HttpExchange, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun json(exchange: HttpExchange, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
