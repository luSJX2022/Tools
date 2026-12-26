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

class MangoTvResolverTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val seenQueries = CopyOnWriteArrayList<String>()
    private val seenHeaders = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    @Test
    fun `解析芒果TV并选择最高可免费播放档`() = runBlocking {
        val media = resolver().resolve(
            link = MediaLink.MangoTv("$base/b/782868/23423317.html", videoId = "23423317"),
            userHeaders = mapOf("Cookie" to "mba_sessionid=test"),
        )

        assertEquals("$base/media/720.m3u8", media.url)
        assertEquals(MediaPlatform.MANGOTV, media.platform)
        assertEquals("测试剧集 · 第1集", media.title)
        assertEquals("mgtv3", media.qualityKey)
        assertEquals(listOf("1080P", "720P", "540P"), media.qualities.map { it.label })
        assertEquals("需要会员", media.qualities.first().note)
        assertEquals("mba_sessionid=test", media.headers["Cookie"])
        assertTrue(seenQueries.any { it.startsWith("/player/video?") && it.contains("video_id=23423317") })
        assertTrue(seenQueries.any { it.startsWith("/video/streamList?") && it.contains("tk2=") })
        assertTrue(seenHeaders.any { it.equals("Cookie: mba_sessionid=test", ignoreCase = true) })
    }

    @Test
    fun `指定会员档时回退到可播放档并提示`() = runBlocking {
        val media = resolver().resolve(
            link = MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"),
            qualityKey = "mgtv4",
        )

        assertEquals("mgtv3", media.qualityKey)
        assertTrue(media.warning.orEmpty().contains("已改用 720P"))
    }

    @Test
    fun `只有专辑id时从页面提取默认视频`() = runBlocking {
        val media = resolver().resolve(MediaLink.MangoTv("$base/album", videoId = null, collectionId = "782868"))

        assertEquals("$base/media/720.m3u8", media.url)
        assertTrue(seenQueries.any { it == "/album" })
        assertTrue(seenQueries.any { it.startsWith("/player/video?") && it.contains("video_id=23423317") })
    }

    @Test
    fun `影视合集页从video_id提取默认单集`() = runBlocking {
        val media = resolver().resolve(MediaLink.MangoTv("$base/drama", videoId = null, collectionId = "812213"))

        assertEquals("$base/media/720.m3u8", media.url)
        assertTrue(seenQueries.any { it == "/drama" })
        assertTrue(seenQueries.any { it.startsWith("/player/video?") && it.contains("video_id=23966018") })
    }

    /** 让 streamList 把 1080P 也带上地址，模拟会员账号生效的情况。 */
    private var vipStreams = false

    /** 让所有档都不给地址，只剩标了付费的档。 */
    private var memberOnly = false

    /**
     * 会员账号时接口会给 1080P 真实地址 —— 必须能选中它。
     *
     * 真机踩过：以前用 `!needPay` 过滤，会员档永远被丢掉，
     * 有会员也只能播免费档。
     */
    @Test
    fun `会员账号给出高清地址时自动选最高档`() = runBlocking {
        vipStreams = true
        val media = resolver().resolve(
            link = MediaLink.MangoTv("$base/b/782868/23423317.html", videoId = "23423317"),
            userHeaders = mapOf("Cookie" to "HDCN=ticket123%7Cx"),
        )

        assertEquals("mgtv4", media.qualityKey)
        assertEquals("$base/media/1080.m3u8", media.url)
        // 有地址说明这一档能播，不该再标「需要会员」
        assertNull(media.qualities.first { it.key == "mgtv4" }.note)
        assertEquals(listOf("1080P", "720P", "540P"), media.qualities.map { it.label })
    }

    /** 指定会员档且接口给了地址时，就按那一档播。 */
    @Test
    fun `指定会员档且地址可用时不再回退`() = runBlocking {
        vipStreams = true
        val media = resolver().resolve(
            link = MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"),
            qualityKey = "mgtv4",
        )
        assertEquals("mgtv4", media.qualityKey)
        assertNull(media.warning)
    }

    /** 一档都给不了（全是付费无地址）时，错误里要说清是会员问题并指路登录入口。 */
    @Test
    fun `全是会员档没地址时提示登录会员账号`() = runBlocking {
        vipStreams = false
        memberOnly = true
        val error = runCatching {
            resolver().resolve(MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("会员"))
        assertTrue(error.message!!.contains("解析设置"))
    }

    @Test
    fun `tk2与播放器算法一致`() {
        assertEquals("-MjMx0Ddpx2Y8FDMzAjLz4CM9IXZ2xHMzATM98mbwx3YiFWPklGZ", mangotvTk2("abc", 123))
    }

    private fun resolver() = MangoTvResolver(apiBase = base, webBase = base, deviceId = "abc")

    private fun handle(exchange: HttpExchange) {
        seenQueries += exchange.requestURI.toString()
        exchange.requestHeaders.forEach { (name, values) -> values.forEach { seenHeaders += "$name: $it" } }
        when (exchange.requestURI.path) {
            "/album" -> respondText(exchange, """<script>window.VIDEOINFO={"videoId":"23423317"}</script>""")
            "/drama" -> respondText(exchange, """<script>window.VIDEOINFO={video_id=23966018&version=5.5.35}</script>""")
            "/player/video" -> respondJson(
                exchange,
                """{"code":200,"data":{"drm":{"drmType":""},"info":{"title":"测试剧集","partName":"第1集","desc":"简介","thumb":"https://img.example/cover.jpg"}}}""",
            )
            "/video/streamList" -> respondJson(exchange, streamBody())
            // 分集列表：list 是正片（t1 是集号），结构照真实接口
            "/episode/list" -> respondJson(exchange, episodeBody())
            "/atcl" -> {
                // 按 token 回不同地址，方便断言选中了哪一档
                val token = exchange.requestURI.query.orEmpty().substringAfter("token=").substringBefore("&")
                respondJson(exchange, """{"status":"ok","info":"$base/media/$token.m3u8"}""")
            }
            else -> {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
            }
        }
    }

    /** 分集列表返回几集；<=1 时解析器应该不给 parts（不显示选集）。 */
    private var episodeCount = 3
    /** 让 episode/list 返回花絮（short）而不是正片（list）。 */
    private var episodesInShort = false

    private fun episodeBody(): String {
        val items = (1..episodeCount).joinToString(",") { i ->
            // 第1集的 video_id 与主流程一致，其它集不同 —— 换集要靠它区分
            val vid = if (i == 1) "23423317" else (23423317 + i - 1).toString()
            """{"video_id":"$vid","url":"/s/$vid.html","t1":"$i","t3":"第${i}集 剧情简介"}"""
        }
        val key = if (episodesInShort) "short" else "list"
        return """{"code":200,"data":{"total":$episodeCount,"count":$episodeCount,"total_page":1,"$key":[$items],"info":{"title":"测试剧集"}}}"""
    }

    /**
     * 会员生效时接口会给 1080P 真实地址（vipStreams）；
     * memberOnly 时连免费档也不给地址，只剩付费空档。
     */
    private fun streamBody(): String {
        val pay1080 = if (vipStreams) "/atcl?token=1080" else ""
        val free = if (memberOnly) "" else "/atcl?token=720"
        val low = if (memberOnly) "" else "/atcl?token=540"
        return """{"code":200,"data":{"stream_domain":["$base"],"stream":[
            {"definition":"4","standardName":"1080P","url":"$pay1080","videoHeight":"1080","filebitrate":"3305","fileSize":"25214863","fileId":"v1080","needPay":1},
            {"definition":"3","standardName":"720P","url":"$free","videoHeight":"720","filebitrate":"1604","fileSize":"12231956","fileId":"v720","needPay":0},
            {"definition":"2","standardName":"540P","url":"$low","videoHeight":"540","filebitrate":"1065","fileSize":"8122648","fileId":"v540","needPay":0}
        ]}}"""
    }

    private fun respondText(exchange: HttpExchange, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "text/html")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun respondJson(exchange: HttpExchange, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    /* ---------------- 分集 + 清晰度：播放页要用的可切换信息 ---------------- */

    @Test
    fun `芒果多集带 parts 且每一条 link 指向自己的 video_id`() = runBlocking {
        val media = resolver().resolve(MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"))

        assertEquals(3, media.parts.size)
        // 当前播的是第 1 集（video_id 与主流程一致的那条）
        assertEquals(0, media.partIndex)
        // 每条 link 指向自己那一集，不能都是同一个
        assertTrue(media.parts[0].link.contains("23423317"))
        assertTrue(media.parts[1].link.contains("23423318"))
        assertTrue(media.parts[2].link.contains("23423319"))
        assertTrue(media.parts[0].link != media.parts[1].link)
        // 当前这一集已经拿到直链，其余留空（切过去时重新解析）
        assertTrue(media.parts[0].resolvedUrl != null)
        assertNull(media.parts[1].resolvedUrl)
    }

    @Test
    fun `芒果只有一集时不给 parts（不显示选集按钮）`() = runBlocking {
        episodeCount = 1
        val media = resolver().resolve(MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"))
        assertEquals(0, media.parts.size)
    }

    @Test
    fun `芒果正片为空时退回 short（花絮）`() = runBlocking {
        episodesInShort = true
        val media = resolver().resolve(MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"))
        assertEquals(3, media.parts.size)
    }

    @Test
    fun `芒果清晰度档位同时带出来（播放页可切）`() = runBlocking {
        val media = resolver().resolve(MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"))
        // 三档（1080P / 720P / 540P）都要在列表里
        assertTrue(media.qualities.size >= 2)
        // 当前档有 key，播放页用它标出选中项
        assertTrue(media.qualityKey != null)
        // 每一档的 key 唯一，否则菜单里会串
        assertEquals(media.qualities.size, media.qualities.map { it.key }.distinct().size)
    }

    @Test
    fun `芒果换集后解析的是那一集（按 link 重新解析）`() = runBlocking {
        val first = resolver().resolve(MediaLink.MangoTv("$base/s/23423317.html", videoId = "23423317"))
        val secondLink = first.parts[1].link
        // 用第2集的 link 重新解析：video_id 应该是第2集的
        val second = resolver().resolve(parseMangoTvUrl(secondLink))
        assertEquals("23423318", parseMangoTvUrl(secondLink).videoId)
        assertTrue(second.url.isNotBlank())
        // 解析出来的 partIndex 应指向第2集
        assertEquals(1, second.partIndex)
    }
}
