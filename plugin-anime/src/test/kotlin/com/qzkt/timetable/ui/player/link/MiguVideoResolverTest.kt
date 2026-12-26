package com.qzkt.timetable.ui.player.link

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 咪咕视频解析器测试。
 *
 * 用本地 HttpServer 顶掉取链 / 内容接口，检查：
 * 播放地址拼上了咪咕 CDN 认的旧版签名（少一个参数就 661）、
 * 剧集列表能带出来、DRM / 下架的片子会给出人话提示，
 * 以及**登录凭据挑得对不对**（这是「会员账号仍然只有 540P」的关键）。
 */
class MiguVideoResolverTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val seenQueries = CopyOnWriteArrayList<String>()
    private val seenHeaders = CopyOnWriteArrayList<String>()
    private val seenRates = CopyOnWriteArrayList<String>()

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
    fun `解析咪咕链接并拼出带签名的播放地址`() = runBlocking {
        val media = resolver().resolve(MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"))

        assertEquals(
            "$base/media/720.m3u8?puData=78732e3ec9ccf95e395e24157a199ca0&ProgramID=722208612" +
                "&timestamp=20261208150116&ddCalcu=07a8vc7a93w92a1ea37e5c194c2cef59953e&sv=10004&ct=android",
            media.url,
        )
        assertEquals(MediaPlatform.MIGUVIDEO, media.platform)
        assertEquals("测试节目", media.title)
        assertEquals("节目简介", media.description)
        assertEquals("https://img.example/cover.jpg", media.cover)
        // 取链请求要带签名和 contId
        assertTrue(seenQueries.any { it.startsWith("/playurl/v1/play/playurl?") && it.contains("contId=722208612") })
        assertTrue(seenQueries.any { it.contains("sign=") && it.contains("salt=1230024") })
    }

    @Test
    fun `内容接口带出每集的名字和链接`() = runBlocking {
        val media = resolver().resolve(MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"))

        assertEquals(2, media.parts.size)
        assertEquals("第一集", media.parts[0].label)
        assertTrue(media.parts[0].link.endsWith("/p/detail/722208612"))
        assertTrue(media.parts[1].link.endsWith("/p/detail/722202592"))
        // 当前播的这一集已经有直链，其余留给切换时再解析
        assertTrue(media.parts[0].resolvedUrl != null)
        assertNull(media.parts[1].resolvedUrl)
        assertEquals(0, media.partIndex)
    }

    @Test
    fun `咪咕只给了一档时如实显示并提示`() = runBlocking {
        val media = resolver().resolve(MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"))

        assertEquals(1, media.qualities.size)
        assertEquals("migu2", media.qualityKey)
        assertEquals("标清 540P", media.qualities.first().label)
        assertTrue(media.warning.orEmpty().contains("540P"))
    }

    @Test
    fun `DRM 片子给出明确提示`() = runBlocking {
        drm = true
        val error = runCatching {
            resolver().resolve(MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("DRM"))
    }

    @Test
    fun `下架的节目把接口的话转述出来`() = runBlocking {
        offline = true
        val error = runCatching {
            resolver().resolve(MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("节目已下线"))
    }

    @Test
    fun `链接里认不出 id 时直接报错`() = runBlocking {
        val error = runCatching {
            resolver().resolve(MediaLink.MiguVideo("$base/p/detail/", contentId = null))
        }.exceptionOrNull() as LinkResolveException
        assertTrue(error.message!!.contains("作品 ID"))
    }

    /**
     * 网页端登录后咪咕视频站会下发 `UserInfo`（值是「用户id|用户token」）。
     * 取链接口认的就是这一对 —— 之前只挑通行证会话，所以永远按游客处理。
     */
    @Test
    fun `凭据头从咪咕视频站点的 UserInfo 里挑出来`() {
        val headers = miguAuthHeaders("UserInfo=1990069990|nlpsEC8A4E79E9EA89BFAE86; other=1")

        assertEquals("1990069990", headers["UserId"])
        assertEquals("nlpsEC8A4E79E9EA89BFAE86", headers["UserToken"])
        // 别的平台的 Cookie 不该被当成咪咕凭据
        assertTrue(miguAuthHeaders("SESSDATA=abc").isEmpty())
    }

    /** `userInfo`（小写 u）是 JSON，里面同样有 userId / userToken。 */
    @Test
    fun `凭据头从 userInfo 的 JSON 里挑出来`() {
        val headers = miguAuthHeaders(
            """userInfo={"userId":"1990069990","userToken":"nlpsEC8A4E79E9EA89BFAE86","clientId":"x"}""",
        )

        assertEquals("1990069990", headers["UserId"])
        assertEquals("nlpsEC8A4E79E9EA89BFAE86", headers["UserToken"])
    }

    /**
     * `UserInfo` 和 `userInfo` **只差大小写**，两个都要在时不能认串。
     */
    @Test
    fun `UserInfo 与 userInfo 同时存在时各认各的`() {
        val credentials = miguCredentials(
            "UserInfo=1990069990|nlpsEC8A4E79E9EA89BFAE86; " +
                """userInfo={"userId":"777","userToken":"tok777"}""",
        )

        assertEquals("1990069990", credentials?.userId)
        assertEquals("nlpsEC8A4E79E9EA89BFAE86", credentials?.token)
        assertTrue(credentials?.fromWebCookie == true)
    }

    /** 站点用 encodeURIComponent 写值，竖线会被编码成 %7C。 */
    @Test
    fun `UserInfo 的值是 URL 编码时也能认出来`() {
        val headers = miguAuthHeaders("UserInfo=1990069990%7CnlpsEC8A4E79E9EA89BFAE86")

        assertEquals("1990069990", headers["UserId"])
        assertEquals("nlpsEC8A4E79E9EA89BFAE86", headers["UserToken"])
    }

    /**
     * 通行证会话（pacmtoken / mg_uem_user_id_*）取链接口不认，
     * 但也别把信息丢掉 —— 至少能认出「这只是通行证会话」。
     */
    @Test
    fun `通行证会话被认出但不算网页端凭据`() {
        val credentials = miguCredentials(
            "mgnd_session_id=abc; mg_uem_user_id_2d1cc310579741c887883ac8351dd878=; " +
                "cookieId=def; LTToken=; USessionID=; idmpauth=true; mgpt_session_id=sess-123",
        )

        assertEquals("2d1cc310579741c887883ac8351dd878", credentials?.userId)
        assertEquals("sess-123", credentials?.token)
        assertFalse(credentials?.fromWebCookie == true)
    }

    @Test
    fun `带账号时取链请求带上咪咕凭据`() = runBlocking {
        resolver().resolve(
            MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"),
            userHeaders = mapOf("Cookie" to "UserInfo=1990069990|nlpsEC8A4E79E9EA89BFAE86"),
        )

        assertTrue(seenHeaders.any { it.equals("UserId: 1990069990", ignoreCase = true) })
        assertTrue(seenHeaders.any { it.equals("UserToken: nlpsEC8A4E79E9EA89BFAE86", ignoreCase = true) })
    }

    /** 登录态地址按地址里的 userid 签名（游客位那一位不一样）。 */
    @Test
    fun `登录态地址按地址里的 userid 签名`() = runBlocking {
        loggedIn = true
        val media = resolver().resolve(
            MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"),
            userHeaders = mapOf("Cookie" to "mg_auth_uid=1234567890; pacmtoken=token-abc"),
        )

        // 登录态签名和游客签名不同（用户位那一位不一样），否则 CDN 认不出来
        assertTrue(media.url.contains("ddCalcu=07a8kc7a93w92a1ea37e5c194c2cef59953e"))
        assertEquals("migu3", media.qualityKey)
        // 登录后清晰度菜单按高度倒序摆（蓝光在最前），当前这一档按 key 找
        assertEquals("高清 720P", media.qualities.first { it.key == "migu3" }.label)
        assertEquals("蓝光 1080P", media.qualities.first().label)
        // 抓到的只是通行证会话：取链接口不认，如实说明白
        assertTrue(media.warning.orEmpty().contains("通行证会话"))
    }

    /**
     * 地址里没回显 userid 时，签名改用网页端凭据里那个 userid
     * （和请求头 UserId 一致，用户位算错 CDN 会返回 661）。
     */
    @Test
    fun `地址里没有 userid 时按网页端凭据的 userid 签名`() = runBlocking {
        loggedIn = true
        echoUserId = false
        val media = resolver().resolve(
            MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"),
            userHeaders = mapOf("Cookie" to "UserInfo=1990069990|nlpsEC8A4E79E9EA89BFAE86"),
        )

        // 1990069990 的第 8 位是 9 → 掺进签名的是 keys[9] = l
        assertTrue(media.url.contains("ddCalcu=07a8lc7a93w92a1ea37e5c194c2cef59953e"))
    }

    /**
     * 接口说这个账号没有会员权限（TIPS_NEED_MEMBER）时降档重试，
     * 最后拿到账号真能看的那一档，并如实写出来。
     */
    @Test
    fun `会员不够时降档重试并如实提示`() = runBlocking {
        needMember = true
        loggedIn = true
        val media = resolver().resolve(
            MediaLink.MiguVideo("$base/p/detail/722208612", contentId = "722208612"),
            userHeaders = mapOf("Cookie" to "UserInfo=1990069990|nlpsEC8A4E79E9EA89BFAE86"),
        )

        // 先要蓝光（4），被拒后降到高清（3）
        assertEquals(listOf("4", "3"), seenRates.toList())
        assertEquals("migu3", media.qualityKey)
        assertTrue(media.warning.orEmpty().contains("会员"))
    }

    @Test
    fun `ddCalcu 与咪咕旧版算法一致`() {
        // 真机抓到的真实样本：puData / ProgramID / 清晰度 → ddCalcu
        assertEquals(
            "07a8vc7a93w92a1ea37e5c194c2cef59953e",
            miguDdCalcu("78732e3ec9ccf95e395e24157a199ca0", "722208612", 2),
        )
    }

    @Test
    fun `取链签名与咪咕安卓端一致`() {
        assertEquals(
            "ff4ed29a23ea86674930956a40a31ec3",
            miguPlaySign(1700000000000L, "722208612"),
        )
    }

    @Test
    fun `从各种链接形态里认出咪咕 id`() {
        assertEquals("722208612", parseMiguVideoUrl("https://www.miguvideo.com/p/detail/722208612").contentId)
        assertEquals("722208612", parseMiguVideoUrl("https://www.miguvideo.com/mgs/website/prd/detail.html?cid=722208612").contentId)
        assertEquals("722208612", parseMiguVideoUrl("https://m.miguvideo.com/p/detail/722208612?from=app").contentId)
        assertNull(parseMiguVideoUrl("https://www.miguvideo.com/").contentId)
    }

    private var drm = false
    private var offline = false
    private var loggedIn = false
    /** 模拟「地址里没有回显 userid」（咪咕有时不回显）。 */
    private var echoUserId = true
    /** 模拟「账号没有这一档的会员权限」（接口回 TIPS_NEED_MEMBER）。 */
    private var needMember = false

    private fun resolver() = MiguVideoResolver(
        playApiBase = base,
        infoApiBase = base,
        webBase = base,
    )

    private fun handle(exchange: HttpExchange) {
        seenQueries += exchange.requestURI.toString()
        exchange.requestHeaders.forEach { (name, values) -> values.forEach { seenHeaders += "$name: $it" } }
        when (exchange.requestURI.path) {
            "/playurl/v1/play/playurl" -> {
                val rate = exchange.requestURI.query
                    ?.split('&')
                    ?.firstOrNull { it.startsWith("rateType=") }
                    ?.substringAfter('=')
                    ?.toIntOrNull() ?: 2
                seenRates += rate.toString()
                respondJson(exchange, playUrlBody(rate))
            }
            "/program/v4/cont/content-info/722134488/1" -> respondJson(exchange, contentInfoBody())
            else -> {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
            }
        }
    }

    /**
     * 取链接口的假响应。
     *
     * rateType=2 标清 540P / 3 高清 720P / 4 蓝光 1080P，
     * `needMember` 为真时对高于 3 的档位回 TIPS_NEED_MEMBER（模拟「不是会员」）。
     */
    private fun playUrlBody(requestedRate: Int): String {
        if (offline) {
            return """{"code":"200","rid":"PROGRAM_OFFLINE","message":"节目已下线，请尝试其他节目","body":null}"""
        }
        if (needMember && requestedRate > 3) {
            return """{"code":"200","rid":"TIPS_NEED_MEMBER","message":"该账号没有会员","body":null}"""
        }
        val rate = if (loggedIn) 3 else 2
        val label = if (loggedIn) "高清 720P" else "标清 540P"
        val height = if (loggedIn) 720 else 540
        val loggedInText = if (loggedIn) "true" else "false"
        val url = "$base/media/720.m3u8?puData=78732e3ec9ccf95e395e24157a199ca0&ProgramID=722208612" +
            "&timestamp=20261208150116" + if (loggedIn && echoUserId) "&userid=1234567890" else ""
        return """{"code":"200","rid":"SUCCESS","message":"SUCCESS","body":{
            "urlInfo":{"url":"$url","rateType":$rate,"rateDesc":"$label","mediaHeight":$height,"mediaWidth":960,
                       "codeRate":80,"mediaSize":30423643},
            "auth":{"logined":$loggedInText,"authResult":"SUCCESS","member":null},
            "mediaFiles":[
                {"rateType":2,"rateDesc":"标清 540P","codeRate":80,"fileSize":"30423643","needAuth":false},
                {"rateType":3,"rateDesc":"高清 720P","codeRate":160,"fileSize":"60000000","needAuth":true},
                {"rateType":4,"rateDesc":"蓝光 1080P","codeRate":320,"fileSize":"120000000","needAuth":true}
            ],
            "content":{"contId":"722208612","contName":"测试节目","epsId":"722134488","drm":$drm,
                       "subcollectionList":[{"index":1,"subSetId":"722204068"},{"index":2,"subSetId":"722202592"}]}
        }}"""
    }

    private fun contentInfoBody(): String = """{"code":200,"message":"OK","body":{"data":{
        "name":"测试专辑","detail":"节目简介","publishTime":"2022-01-27 16:37:29",
        "datas":[
            {"index":"1","pID":"722208612","name":"第一集","duration":"03:01",
             "pics":{"highResolutionH":"https://img.example/cover.jpg"}},
            {"index":"2","pID":"722202592","name":"第二集","duration":"03:47",
             "pics":{"highResolutionH":"https://img.example/cover2.jpg"}}
        ]
    }}}"""

    private fun respondJson(exchange: HttpExchange, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
