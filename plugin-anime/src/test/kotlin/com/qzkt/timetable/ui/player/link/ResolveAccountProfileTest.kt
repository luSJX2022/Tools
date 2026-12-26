package com.qzkt.timetable.ui.player.link

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 账号资料（昵称 / 头像）解析的纯逻辑部分。
 * B站 nav 接口走假服务器在解析器测试里覆盖；这里覆盖抖音页面抠 JSON 的形状匹配。
 */
class ResolveAccountProfileTest {

    @Test
    fun `抖音页面里抠出昵称和头像`() {
        val html = """
            <script>window._ROUTER_DATA = {"userInfo":{"nickname":"小明同学","avatarThumb":{"urlList":["https://p3.douyinpic.com/aweme/100x100/abc.jpeg"]}}}</script>
        """.trimIndent()
        val profile = parseDouyinProfile(html)
        assertEquals("小明同学", profile?.username)
        assertEquals("https://p3.douyinpic.com/aweme/100x100/abc.jpeg", profile?.avatar)
    }

    @Test
    fun `昵称带转义时还原`() {
        val html = """{"nickname":"阿\u59b9\"号"}"""
        assertEquals("阿妹\"号", parseDouyinProfile(html)?.username)
    }

    @Test
    fun `页面没有用户信息时返回null不硬猜`() {
        assertNull(parseDouyinProfile("<html><body>游客页面</body></html>"))
        assertNull(parseDouyinProfile(""))
    }

    @Test
    fun `芒果TV资料接口取出昵称和头像`() {
        val root = JSONObject(
            """{"code":200,"data":{"user":{"nickname":"芒果用户","avatar":"https://img.example/avatar.jpg"}}}""",
        )
        val profile = parseMangoProfile(root)
        assertEquals("芒果用户", profile?.username)
        assertEquals("https://img.example/avatar.jpg", profile?.avatar)
    }

    /** 字段名大小写变过（NickName / Face），不区分大小写才不会抓空。 */
    @Test
    fun `芒果TV昵称头像字段大小写不敏感`() {
        val root = JSONObject(
            """{"code":200,"data":{"user":{"NickName":"大小写","Face":"https://img.example/f.jpg"}}}""",
        )
        val profile = parseMangoProfile(root)
        assertEquals("大小写", profile?.username)
        assertEquals("https://img.example/f.jpg", profile?.avatar)
    }

    @Test
    fun `芒果TV头像支持JSON数组和urlList`() {
        val arrayProfile = parseMangoProfile(
            JSONObject("""{"code":200,"data":{"nickname":"A","avatar":"[\"https://img.example/a.jpg\"]"}}"""),
        )
        val listProfile = parseMangoProfile(
            JSONObject("""{"code":200,"data":{"nickname":"B","avatar":"{\"urlList\":[\"https://img.example/b.jpg\"]}"}}"""),
        )
        assertEquals("https://img.example/a.jpg", arrayProfile?.avatar)
        assertEquals("https://img.example/b.jpg", listProfile?.avatar)
    }

    /** 页面缓存（localStorage.userInfo）形状未知，递归按名字找，多候选逐个试。 */
    @Test
    fun `芒果TV页面缓存用户信息可抠出昵称头像`() {
        val cached = """{"uid":"123","userInfo":{"nickName":"缓存里的我","avatarUrl":"https://img.example/c.jpg"}}"""
        val profile = parseMangoUserJson(cached)
        assertEquals("缓存里的我", profile?.username)
        assertEquals("https://img.example/c.jpg", profile?.avatar)
    }

    /** 登录页把候选打包成 [{key,value}] 传回来，要能逐个试出第一个认得出的。 */
    @Test
    fun `芒果TV候选集合逐个尝试`() {
        val bundle = org.json.JSONArray().apply {
            put(org.json.JSONObject().put("key", "theme").put("value", """{"name":"dark"}"""))
            put(
                org.json.JSONObject().put("key", "userInfo").put(
                    "value", """{"nickname":"第二个","face":"https://img.example/2.png"}""",
                ),
            )
        }.toString()
        val profile = parseMangoUserJson(bundle)
        assertEquals("第二个", profile?.username)
        assertEquals("https://img.example/2.png", profile?.avatar)
    }

    /** 空集合 / 不是 JSON 时返回 null，不让保存流程炸掉。 */
    @Test
    fun `芒果TV页面缓存解析不了时返回null`() {
        assertNull(parseMangoUserJson(""))
        assertNull(parseMangoUserJson("[]"))
        assertNull(parseMangoUserJson("not-json"))
        assertNull(parseMangoUserJson("""{"list":[1,2,3]}"""))
    }

    /** 接口成功码不是 200 也要能解析出数据（nuc.api 无效 ticket 回 6424，成功码未证实）。 */
    @Test
    fun `芒果TV接口返回码非200时仍解析用户数据`() {
        val root = JSONObject(
            """{"code":0,"msg":"success","data":{"nickname":"零码用户","avatar":"https://img.example/z.jpg"}}""",
        )
        val profile = parseMangoProfile(root)
        assertEquals("零码用户", profile?.username)
        assertEquals("https://img.example/z.jpg", profile?.avatar)
    }

    /** 错误响应里没有用户数据，不能被误认成昵称。 */
    @Test
    fun `芒果TV错误响应返回null`() {
        assertNull(parseMangoProfile(JSONObject("""{"code":6424,"msg":"ticket不合法"}""")))
    }

    @Test
    fun `芒果TV ticket从HDCN提取并解码`() {
        assertEquals("abc_123", mangotvTicket("abc_123|other"))
        assertEquals("abc_123", mangotvTicket("abc_123%7Cother"))
        assertNull(mangotvTicket(""))
    }
}