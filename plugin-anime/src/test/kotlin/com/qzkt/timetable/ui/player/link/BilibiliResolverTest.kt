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
 * 用 JDK 自带的 HTTP 服务器假一个 B站：走真实的 OkHttp 请求、真实的跳转和 JSON 解析。
 */
class BilibiliResolverTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val seenHeaders = CopyOnWriteArrayList<String>()
    private val seenPaths = CopyOnWriteArrayList<String>()
    private val seenUris = CopyOnWriteArrayList<String>()

    /** 让 playurl 回多条 durl（长视频被切段）或者只回 dash。 */
    private var playUrlMode = "single"

    /** 动态详情接口回哪种内容：draw（图文）/ article（转发专栏）/ empty（纯文字）。 */
    private var opusMode = "draw"

    /** 是否让 playurl 的 DASH 请求回 dash 数据（默认关，老用例仍走 MP4 直链）。 */
    private var dashMode = false

    /** 让 view 接口回一页 HTML —— 风控 / 需要验证时真机上就是这个表现。 */
    private var htmlInsteadOfJson = false

    /** 首页会不会种 buvid3（B站风控认这个 Cookie，真机上就是缺它才回 HTML）。 */
    private var homepageSetsBuvid = true

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    private fun resolver() = BilibiliResolver(apiBase = base, webBase = base)

    @Test
    fun `短链跟跳转后拿到BV号和分P`() = runBlocking {
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/b23"))

        assertEquals("$base/media/video.mp4", media.url)
        assertEquals("测试视频 · P2 结尾 · 720P", media.title)
        assertNull(media.warning)
        // 播放地址必须带 Referer 和 UA，否则 B站 CDN 直接 403
        assertEquals("$base/", media.headers["Referer"])
        assertTrue(media.headers["User-Agent"]!!.contains("Mozilla"))
        assertTrue(seenPaths.contains("/x/web-interface/view"))
        assertTrue(seenPaths.contains("/x/player/playurl"))
        assertTrue(seenHeaders.any { it == "Referer: $base/" })
        // 短链要真的跟了跳转：请求过 /b23，也用上了跳转后的 p=2
        assertTrue(seenPaths.contains("/b23"))
    }

    @Test
    fun `直接给BV号时不再请求短链`() = runBlocking {
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        assertEquals("$base/media/video.mp4", media.url)
        assertTrue(!seenPaths.contains("/b23"))
    }

    @Test
    fun `番剧走pgc接口`() = runBlocking {
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/bangumi/play/ep555", epId = 555L))
        assertEquals("$base/media/video.mp4", media.url)
        assertEquals("《测试番剧》第2话 · 720P", media.title)
        assertTrue(seenPaths.contains("/pgc/view/web/season"))
    }

    @Test
    fun `视频不存在时把接口的话带出来`() = runBlocking {
        val error = runCatching {
            resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV0000000000", bvid = "BV0000000000"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("视频不存在"))
    }

    @Test
    fun `先拿到 buvid3 再请求接口`() = runBlocking {
        resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        assertTrue(seenPaths.contains("/"))
        assertTrue(seenHeaders.any { it.startsWith("Cookie", ignoreCase = true) && it.contains("buvid3=HOMEPAGE3") })
    }

    @Test
    fun `首页没种cookie时退回指纹接口`() = runBlocking {
        homepageSetsBuvid = false
        resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        assertTrue(seenPaths.contains("/x/frontend/finger/spi"))
        assertTrue(seenHeaders.any { it.startsWith("Cookie", ignoreCase = true) && it.contains("buvid3=SPI3") })
    }

    @Test
    fun `带账号Cookie时按1080P申请画质`() = runBlocking {
        playUrlMode = "hd"
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            userHeaders = mapOf("Cookie" to "SESSDATA=test%2C123"),
        )
        assertEquals("测试视频 · P1 开头 · 1080P", media.title)
        assertTrue(seenUris.any { it.startsWith("/x/player/playurl") && it.contains("qn=80") })
    }

    @Test
    fun `未登录时明确按720P申请`() = runBlocking {
        resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        assertTrue(seenUris.any { it.startsWith("/x/player/playurl") && it.contains("qn=64") })
    }

    /** 解析结果要带出接口给的可选档位，当前档有地址、其余档留空等用户点的时候现换。 */
    @Test
    fun `解析结果带出可选清晰度档位`() = runBlocking {
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        assertEquals(listOf("qn80", "qn64", "qn32", "qn16"), media.qualities.map { it.key })
        assertEquals(listOf("1080P", "720P", "480P", "360P"), media.qualities.map { it.label })
        assertEquals("qn64", media.qualityKey)
        // 当前这一档（未登录 720P）地址在手，别的档要再问接口
        assertEquals("$base/media/video.mp4", media.qualities.first { it.key == "qn64" }.url)
        assertEquals("", media.qualities.first { it.key == "qn80" }.url)
        // 未登录时 1080P 要标明前提
        assertEquals("需登录", media.qualities.first { it.key == "qn80" }.note)
        assertNull(media.qualities.first { it.key == "qn64" }.note)
    }

    /** 用户选了某一档就按那个 qn 去要，不再固定 720P / 1080P。 */
    @Test
    fun `指定清晰度时按对应qn申请`() = runBlocking {
        playUrlMode = "hd"
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            quality = 80,
        )
        assertTrue(seenUris.any { it.startsWith("/x/player/playurl") && it.contains("qn=80") })
        assertEquals("qn80", media.qualityKey)
        assertEquals("$base/media/video.mp4", media.qualities.first { it.key == "qn80" }.url)
    }

    /** 要的档位平台没给到时要说清楚，别让人以为选了就生效。 */
    @Test
    fun `要的清晰度没给到时提示实际档位`() = runBlocking {
        // 未登录按 qn=80 要，假服务端只给 64
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            quality = 80,
        )
        assertEquals("qn64", media.qualityKey)
        val warning = media.warning.orEmpty()
        assertTrue(warning.contains("1080P"))
        assertTrue(warning.contains("720P"))
    }

    /**
     * 未指定档位时取最高画质（不是列表第一条），并且同一档位内优先 AVC。
     *
     * 这条是真机踩出来的：同档位 B站会同时给 hev1 和 avc1，选到 HEVC 在部分机型上
     * 解不了，表现就是「播放失败：Source error」。
     */
    @Test
    fun `未指定档位取最高画质且同档优先AVC`() = runBlocking {
        dashMode = true
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))

        assertTrue("应走 DASH 拿到分离流", media.videoUrl != null && media.audioUrl != null)
        // 列表里 80 才是最高画质，不能被 32 抢先
        assertTrue("应取最高画质 1080P：" + media.videoUrl, media.videoUrl!!.endsWith("80-avc.mp4"))
        // 音频挑码率最高的那条
        assertTrue(media.audioUrl!!.endsWith("audio-hi.m4a"))
        assertEquals(media.videoUrl, media.url)
    }

    /** 指定 480P 时必须命中同档里的 avc1 那条，而不是 hev1。 */
    @Test
    fun `指定档位时同档内优先AVC`() = runBlocking {
        dashMode = true
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            quality = 32,
        )
        assertTrue("480P 档必须选 avc 那条：" + media.videoUrl, media.videoUrl!!.endsWith("32-avc.mp4"))
        assertEquals("qn32", media.qualityKey)
    }

    /** 档位列表里同一画质不能出现两条（一条 avc 一条 hevc），否则换档会选到解不了的编码。 */
    @Test
    fun `清晰度列表同档只保留一条`() = runBlocking {
        dashMode = true
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))

        assertEquals(listOf("qn80", "qn32"), media.qualities.map { it.key })
        val q32 = media.qualities.first { it.key == "qn32" }
        assertTrue("480P 档必须是 avc 地址：" + q32.url, q32.url.endsWith("32-avc.mp4"))
    }

    /** 指定 1080P 时直接拿到 1080P 的 DASH 流，不再被 MP4 直链的档位上限卡住。 */
    @Test
    fun `指定1080P时走DASH拿到高清流`() = runBlocking {
        dashMode = true
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            quality = 80,
        )
        assertTrue("应拿到 1080P 视频流：" + media.videoUrl, media.videoUrl!!.endsWith("80-avc.mp4"))
        assertEquals("qn80", media.qualityKey)
        assertEquals("1080P", media.qualities.first { it.key == "qn80" }.label)
    }

    /** 档位是权益上限，片源不够高时标签要带上真实高度，和播放界面的显示对得上。 */
    @Test
    fun `真实分辨率低于档位名义值时标签注明原片高度`() = runBlocking {
        dashMode = true
        dashSourceHeight = 804
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            quality = 80,
        )
        assertEquals("1080P · 原片804", media.qualities.first { it.key == "qn80" }.label)
        assertEquals("480P", media.qualities.first { it.key == "qn32" }.label)
    }

    /** 接口没给真实高度时按名义档位显示，不瞎标。 */
    @Test
    fun `接口没给真实高度时按名义档位显示`() = runBlocking {
        dashMode = true
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"),
            quality = 80,
        )
        assertEquals("1080P", media.qualities.first { it.key == "qn80" }.label)
    }

    /** DASH 拿不到时要静默退回 MP4 直链，不能整个解析失败。 */
    @Test
    fun `DASH不可用时退回MP4直链`() = runBlocking {
        dashMode = false   // DASH 请求也走 playUrlBody（其中没有 dash 段）
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))

        assertNull("没有 DASH 时不该带分离流", media.videoUrl)
        assertEquals("$base/media/video.mp4", media.url)
    }

    @Test
    fun `候选地址优先常规镜像`() {
        val play = BiliPlayUrl(
            url = "https://809al93l.edge.mountaintoys.cn:4483/x.mp4",
            backups = listOf("https://upos-sz-mirrorali.bilivideo.com/x.mp4"),
            qualityLabel = null,
            warning = null,
        )
        assertEquals("https://upos-sz-mirrorali.bilivideo.com/x.mp4", play.candidates().first())
    }

    @Test
    fun `接口回网页时说人话并带上返回内容`() = runBlocking {
        htmlInsteadOfJson = true
        val error = runCatching {
            resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("网页"))
        assertTrue(error.message!!.contains("DOCTYPE"))
    }

    @Test
    fun `多段视频给出提醒`() = runBlocking {
        playUrlMode = "segments"
        val media = resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        assertEquals("$base/media/video-1.mp4", media.url)
        assertTrue(media.warning!!.contains("2 段"))
    }

    @Test
    fun `只有dash时明确报错而不是给一条没声音的流`() = runBlocking {
        playUrlMode = "dash"
        val error = runCatching {
            resolver().resolve(MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7", bvid = "BV1GJ411x7h7"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("DASH"))
    }

    @Test
    fun `图文动态返回图片列表`() = runBlocking {
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/opus/755822555336540166", opusId = 755822555336540166L),
        )
        assertEquals("", media.url)   // 图集不放播放地址，界面按图集展示
        assertEquals(
            listOf("https://i0.hdslb.com/bfs/new_dyn/a.png", "https://i0.hdslb.com/bfs/new_dyn/b.jpg"),
            media.images,
        )
        assertEquals("新返图", media.title)
        assertEquals("葱油饼er", media.author)
        assertEquals(1722173701L, media.publishTime)
        assertTrue(seenPaths.contains("/x/polymer/web-dynamic/v1/detail"))
    }

    /** 「转发专栏」型动态本身没有图片，图片在链接的专栏里 —— 要再拉一次专栏接口。 */
    @Test
    fun `转发专栏型动态落到专栏里拿图`() = runBlocking {
        opusMode = "article"
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/opus/1132111305778397224", opusId = 1132111305778397224L),
        )
        assertEquals(listOf("https://i0.hdslb.com/bfs/article/a.jpg"), media.images)
        assertEquals("白金攻略", media.title)
        assertEquals("李卡农", media.author)
        assertTrue(seenPaths.contains("/x/article/view"))
    }

    @Test
    fun `文字动态没有图时明确报错`() = runBlocking {
        opusMode = "empty"
        val error = runCatching {
            resolver().resolve(MediaLink.Bilibili(url = "$base/opus/1", opusId = 1L))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("没有图片"))
    }

    /** 实测有的动态给 http 地址（i0.hdslb.com），统一升级成 https。 */
    @Test
    fun `动态图片的http地址会升级成https`() {
        val post = parseDynamicPost(
            """{"code":0,"data":{"item":{"modules":{"module_dynamic":{"major":{"draw":{"items":[""" +
                """{"src":"http://i0.hdslb.com/a.png"},{"src":"//i0.hdslb.com/b.jpg"}]}}}}}}}""",
        )
        assertEquals(listOf("https://i0.hdslb.com/a.png", "https://i0.hdslb.com/b.jpg"), post.images)
    }

    /** 新版 opus 样式的动态图片在 major.opus.pics[].url。 */
    @Test
    fun `opus样式动态从pics取图`() {
        val post = parseDynamicPost(
            """{"code":0,"data":{"item":{"modules":{"module_dynamic":{"major":{"opus":""" +
                """{"title":"标题","pics":[{"url":"https://i0.hdslb.com/p.png"}]}}}}}}}""",
        )
        assertEquals(listOf("https://i0.hdslb.com/p.png"), post.images)
        assertEquals("标题", post.title)
    }

    @Test
    fun `专栏解析图片列表`() {
        val post = parseArticle(
            """{"code":0,"data":{"title":"攻略","publish_time":1722173701,"author":{"name":"作者"},""" +
                """"image_urls":["https://i0.hdslb.com/bfs/article/a.jpg"],"summary":"摘要"}}""",
        )
        assertEquals(listOf("https://i0.hdslb.com/bfs/article/a.jpg"), post.images)
        assertEquals("攻略", post.title)
        assertEquals("作者", post.author)
        assertEquals(1722173701L, post.publishTime)
        assertEquals("摘要", post.description)
    }

    // ------------------------------------------------------------------ 假服务端

    private fun handle(exchange: HttpExchange) {
        seenPaths += exchange.requestURI.path
        seenUris += exchange.requestURI.toString()
        exchange.requestHeaders.forEach { (name, values) -> values.forEach { seenHeaders += name + ": " + it } }
        when (exchange.requestURI.path) {
            // 首页：B站在这里种 buvid3
            "/" -> if (homepageSetsBuvid) {
                exchange.responseHeaders.add("Set-Cookie", "buvid3=HOMEPAGE3; Path=/")
                json(exchange, """{"code":0}""")
            } else {
                json(exchange, """{"code":0}""")
            }
            "/x/frontend/finger/spi" -> json(exchange, """{"code":0,"data":{"b_3":"SPI3","b_4":"SPI4"}}""")
            "/b23" -> redirect(exchange, "$base/video/BV1GJ411x7h7?p=2")
            "/x/web-interface/view" -> {
                val bvid = exchange.requestURI.query.orEmpty().substringAfter("bvid=", "")
                if (htmlInsteadOfJson) {
                    html(exchange, "<!DOCTYPE html><html><body>安全验证</body></html>")
                } else if (bvid.startsWith("BV0000")) {
                    json(exchange, """{"code":-404,"message":"啥都木有","data":null}""")
                } else {
                    json(
                        exchange,
                        """{"code":0,"message":"0","data":{"bvid":"BV1GJ411x7h7","title":"测试视频","pages":[""" +
                            """{"cid":111,"page":1,"part":"P1 开头"},{"cid":222,"page":2,"part":"P2 结尾"}]}}""",
                    )
                }
            }
            "/x/player/playurl" -> {
                // fnval=16 是 DASH 请求，其余仍按 MP4 直链返回
                if (exchange.requestURI.query.orEmpty().contains("fnval=16") && dashMode) {
                    json(exchange, dashBody())
                } else {
                    json(exchange, playUrlBody())
                }
            }
            "/x/polymer/web-dynamic/v1/detail" -> json(exchange, dynamicBody())
            "/x/article/view" -> json(
                exchange,
                """{"code":0,"data":{"title":"白金攻略","publish_time":1722173701,""" +
                    """"author":{"name":"李卡农"},"image_urls":["https://i0.hdslb.com/bfs/article/a.jpg"],""" +
                    """"summary":"感谢使用"}}""",
            )
            "/pgc/view/web/season" -> json(
                exchange,
                """{"code":0,"message":"success","result":{"title":"测试番剧","episodes":[""" +
                    """{"id":444,"cid":333,"bvid":"BV1GJ411x7h7","title":"1","long_title":"第1话"}, """ +
                    """{"id":555,"cid":334,"bvid":"BV1GJ411x7h7","title":"2","share_copy":"《测试番剧》第2话"}]}}""",
            )
            else -> json(exchange, """{"code":-404,"message":"no such path"}""")
        }
    }

    /**
     * DASH 返回：同一档位（id=32）同时给 hev1 和 avc1 两条，模拟真实的编码重复情况。
     * 高阶档 80 只给 avc1。[dashSourceHeight] 非 0 时把它注入成各档的真实高度
     * （模拟「1080P 档位但片源只有 804 高」）。
     */
    private var dashSourceHeight = 0

    private fun dashBody(): String {
        val h = if (dashSourceHeight > 0) """"height":$dashSourceHeight,""" else ""
        val v = listOf(
            """{"id":32,$h"codecs":"hev1.1.6.L120.90","bandwidth":900000,"baseUrl":"$base/media/32-hevc.mp4"}""",
            """{"id":32,$h"codecs":"avc1.64001F","bandwidth":786766,"baseUrl":"$base/media/32-avc.mp4"}""",
            """{"id":80,$h"codecs":"avc1.640028","bandwidth":2000000,"baseUrl":"$base/media/80-avc.mp4"}""",
        ).joinToString(",")
        val a = """{"id":30280,"codecs":"mp4a.40.2","bandwidth":192000,"baseUrl":"$base/media/audio-hi.m4a"},""" +
            """{"id":30216,"codecs":"mp4a.40.5","bandwidth":64000,"baseUrl":"$base/media/audio-lo.m4a"}"""
        return """{"code":0,"message":"0","data":{"quality":32,"accept_quality":[80,32],""" +
            """"accept_description":["高清 1080P","清晰 480P"],"dash":{"duration":100,"video":[$v],"audio":[$a]}}}"""
    }

    private fun playUrlBody(): String = when (playUrlMode) {
        "segments" -> """{"code":0,"message":"0","data":{"quality":64,"durl":[""" +
            """{"order":1,"url":"$base/media/video-1.mp4"},{"order":2,"url":"$base/media/video-2.mp4"}]}}"""
        "dash" -> """{"code":0,"message":"0","data":{"quality":80,"dash":{"video":[{"id":80}]}}}"""
        "hd" -> """{"code":0,"message":"0","data":{"quality":80,"accept_quality":[80,64,32,16],""" +
            """"accept_description":["高清 1080P","高清 720P","清晰 480P","流畅 360P"],""" +
            """"durl":[{"order":1,"url":"$base/media/video.mp4"}]}}"""
        else -> """{"code":0,"message":"0","data":{"quality":64,"accept_quality":[80,64,32,16],""" +
            """"accept_description":["高清 1080P","高清 720P","清晰 480P","流畅 360P"],""" +
            """"durl":[{"order":1,"url":"$base/media/video.mp4"}]}}"""
    }

    private fun dynamicBody(): String = when (opusMode) {
        "article" -> """{"code":0,"data":{"item":{"type":"DYNAMIC_TYPE_ARTICLE","modules":""" +
            """{"module_dynamic":{"major":{"article":{"id":43606912,"title":"攻略补充资料"}}}}}}}"""
        "empty" -> """{"code":0,"data":{"item":{"type":"DYNAMIC_TYPE_WORD","modules":{"module_dynamic":{}}}}}"""
        else -> """{"code":0,"data":{"item":{"type":"DYNAMIC_TYPE_DRAW","modules":""" +
            """{"module_author":{"name":"葱油饼er","pub_ts":1722173701},""" +
            """"module_dynamic":{"desc":{"text":"新返图"},"major":{"draw":{"items":[""" +
            """{"src":"https://i0.hdslb.com/bfs/new_dyn/a.png"},""" +
            """{"src":"https://i0.hdslb.com/bfs/new_dyn/b.jpg"}]}}}}}}}"""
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

    /* ---------------- 分集与清晰度：播放页要用的可切换信息 ---------------- */

    /**
     * 多分P视频必须带 parts，而且**每一P的 link 要指向它自己**。
     *
     * 回归：换集以前拿"原链接"重新解析，解析回来还是原来那一集 —— 换集等于没换。
     */
    @Test
    fun `多分P视频带 parts 且每一条 link 指向自己那一P`() = runBlocking {
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7?p=2", bvid = "BV1GJ411x7h7", page = 2),
        )

        assertEquals(2, media.parts.size)
        // 当前播的是第 2P
        assertEquals(1, media.partIndex)
        // 每条 link 都要带自己的 p 参数，不能全都是原链接
        assertTrue("第1P的 link 应带 p=1，实际 " + media.parts[0].link, media.parts[0].link.endsWith("p=1"))
        assertTrue("第2P的 link 应带 p=2，实际 " + media.parts[1].link, media.parts[1].link.endsWith("p=2"))
        // 当前这一P已经拿到直链，另一P没有（切过去时要重新解析）
        assertTrue(media.parts[1].resolvedUrl != null)
        assertNull(media.parts[0].resolvedUrl)
    }

    @Test
    fun `番剧带 parts 且每一条 link 指向自己的 ep`() = runBlocking {
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/bangumi/play/ep444", epId = 444L),
        )

        assertEquals(2, media.parts.size)
        assertEquals(0, media.partIndex)
        assertTrue("第1集的 link 应含 ep444，实际 " + media.parts[0].link, media.parts[0].link.contains("ep444"))
        assertTrue("第2集的 link 应含 ep555，实际 " + media.parts[1].link, media.parts[1].link.contains("ep555"))
        // 两集 link 必须不同，否则换集就是原地踏步
        assertTrue(media.parts[0].link != media.parts[1].link)
    }

    /** 分P的 link 必须能真的解析出**对应那一P**，而不是永远回第一P。 */
    @Test
    fun `按 parts 里的 link 重新解析能拿到对应分P`() = runBlocking {
        val media = resolver().resolve(
            MediaLink.Bilibili(url = "$base/video/BV1GJ411x7h7?p=2", bvid = "BV1GJ411x7h7", page = 2),
        )
        val firstPart = media.parts[0]
        // 用它自己的 link 再解析一次：标题里应该出现 P1 的段名
        val again = resolver().resolve(
            MediaLink.Bilibili(url = firstPart.link, bvid = "BV1GJ411x7h7", page = 1),
        )
        assertTrue("解析第1P应得到 P1 的标题，实际 " + again.title, again.title.orEmpty().contains("P1"))
    }
}
