package com.qzkt.timetable.ui.player

import com.qzkt.timetable.ui.player.link.MediaPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用内网页登录的纯逻辑部分：登录入口地址与登录态判定。
 *
 * WebView 抓 Cookie 那一段依赖 Android 环境，单元测试跑在 JVM 上碰不到，
 * 在真机上登录一次验证；这里只覆盖「拿到 Cookie 后认不认得出登录态」。
 */
class ResolveLoginTest {

    @Test
    fun `B站登录态看 SESSDATA`() {
        assertTrue(resolveLoginReady(MediaPlatform.BILIBILI, "buvid3=abc; SESSDATA=xyz%2C123; bili_jct=t"))
        assertFalse(resolveLoginReady(MediaPlatform.BILIBILI, "buvid3=abc; bili_jct=t"))
        // 有名字没值不算登录
        assertFalse(resolveLoginReady(MediaPlatform.BILIBILI, "SESSDATA=; buvid3=abc"))
        assertFalse(resolveLoginReady(MediaPlatform.BILIBILI, ""))
    }

    @Test
    fun `抖音登录态看 sessionid 或 sessionid_ss`() {
        assertTrue(resolveLoginReady(MediaPlatform.DOUYIN, "ttwid=abc; sessionid=def"))
        assertTrue(resolveLoginReady(MediaPlatform.DOUYIN, "ttwid=abc; sessionid_ss=def"))
        assertFalse(resolveLoginReady(MediaPlatform.DOUYIN, "ttwid=abc; passport_csrf_token=x"))
        assertFalse(resolveLoginReady(MediaPlatform.DOUYIN, ""))
    }

    /**
     * 芒果 TV 只看 HDCN / ticket。
     *
     * 真机踩过：游客态访问 m.mgtv.com，页面 JS 也会种 sessionid，
     * 以前按 sessionid 判就变成「没登录也显示已检测到登录态」。
     */
    @Test
    fun `芒果TV登录态看HDCN，游客态sessionid不算登录`() {
        assertTrue(resolveLoginReady(MediaPlatform.MANGOTV, "HDCN=abc_123%7Cother; xff=1.2.3.4"))
        assertTrue(resolveLoginReady(MediaPlatform.MANGOTV, "ticket=abc_123"))
        // 游客态实测会拿到这三个，一个都不算登录
        assertFalse(resolveLoginReady(MediaPlatform.MANGOTV, "sessionid=abc; xff=1.2.3.4; locale=CHN"))
        assertFalse(resolveLoginReady(MediaPlatform.MANGOTV, "PM_CHKID=def; sessionid=abc"))
        // 有名字没值不算登录
        assertFalse(resolveLoginReady(MediaPlatform.MANGOTV, "HDCN=; sessionid=abc"))
        assertFalse(resolveLoginReady(MediaPlatform.MANGOTV, ""))
    }

    /**
     * 咪咕通行证登录后下发的是「通行证会话」这一套，不是 pacmtoken。
     *
     * 真机踩过：用户在咪咕通行证里已经登录成功（昵称、退出登录都在），
     * 抓到的 Cookie 只有 mgpt_session_id / mg_uem_user_id_* / idmpauth，
     * 以前只认 pacmtoken 就变成「登录成功却判定为未登录」。
     */
    /**
     * 取链接口真正认的是网页端下发的 UserInfo / userInfo，
     * 通行证会话只是「登录过」，两样都要认成已登录。
     */
    @Test
    fun `咪咕登录态看通行证会话`() {
        assertTrue(resolveLoginReady(MediaPlatform.MIGUVIDEO, "UserInfo=1990069990|nlpsEC8A4E79E9EA89BFAE86"))
        assertTrue(resolveLoginReady(MediaPlatform.MIGUVIDEO, """userInfo={"userId":"1990069990","userToken":"tok"}"""))
        assertTrue(resolveLoginReady(MediaPlatform.MIGUVIDEO, "mgpt_session_id=abc; idmpauth=true"))
        assertTrue(resolveLoginReady(MediaPlatform.MIGUVIDEO, "mg_uem_user_id_2d1cc310579741c887883ac8351dd878=1"))
        assertTrue(resolveLoginReady(MediaPlatform.MIGUVIDEO, "pacmtoken=abc"))
        // 游客态只有这几样，不算登录
        assertFalse(resolveLoginReady(MediaPlatform.MIGUVIDEO, "mgnd_session_id=abc; cookieId=def; LTToken=; USessionID="))
        assertFalse(resolveLoginReady(MediaPlatform.MIGUVIDEO, ""))
    }

    @Test
    fun `登录入口是官方地址`() {
        assertEquals("https://passport.bilibili.com/login", resolveLoginUrl(MediaPlatform.BILIBILI))
        assertEquals("https://www.douyin.com/", resolveLoginUrl(MediaPlatform.DOUYIN))
        // 芒果 TV 用直接登录页：首页会 302 到 m 站并弹「打开方式」引导下载 App，找不到登录入口
        assertEquals("https://www.mgtv.com/login", resolveLoginUrl(MediaPlatform.MANGOTV))
        // 咪咕要进**咪咕视频站自己页面**登录，不能只开通行证。
        //
        // 取链接口认的凭据是 www.miguvideo.com 域下的 UserInfo Cookie，
        // 它由站点登录弹窗（LoginModal.js → passport 的 iframe）整条链路跑完才种下来。
        // 只开 passport 裸页面拿到的只是通行证会话，取链接口不认 —— 会员账号也只有 540P。
        assertEquals("https://www.miguvideo.com/", resolveLoginUrl(MediaPlatform.MIGUVIDEO))
    }

    /** 默认 UA：芒果 TV、咪咕走电脑页（手机页拿不到 HDCN / UserInfo），其余平台保持手机页。 */
    @Test
    fun `芒果TV默认用电脑浏览器UA`() {
        assertEquals(LoginUserAgent.DESKTOP, resolveDefaultLoginUa(MediaPlatform.MANGOTV))
        assertEquals(LoginUserAgent.DESKTOP, resolveDefaultLoginUa(MediaPlatform.MIGUVIDEO))
        assertEquals(LoginUserAgent.MOBILE, resolveDefaultLoginUa(MediaPlatform.BILIBILI))
        assertEquals(LoginUserAgent.MOBILE, resolveDefaultLoginUa(MediaPlatform.DOUYIN))
        assertTrue(LoginUserAgent.DESKTOP.agent.contains("Windows NT"))
        assertTrue(LoginUserAgent.MOBILE.agent.contains("Android"))
    }

    /** 键名大小写不敏感：下发小写 hdcn 也要认成已登录。 */
    @Test
    fun `芒果TV登录判定键名大小写不敏感`() {
        assertTrue(resolveLoginReady(MediaPlatform.MANGOTV, "hdcn=abc; xff=1.2.3.4"))
        assertTrue(resolveLoginReady(MediaPlatform.MANGOTV, "Ticket=abc"))
    }
}