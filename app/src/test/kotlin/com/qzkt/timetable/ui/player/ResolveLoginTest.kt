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

    @Test
    fun `登录入口是官方地址`() {
        assertEquals("https://passport.bilibili.com/login", resolveLoginUrl(MediaPlatform.BILIBILI))
        assertEquals("https://www.douyin.com/", resolveLoginUrl(MediaPlatform.DOUYIN))
        // 芒果 TV 用直接登录页：首页会 302 到 m 站并弹「打开方式」引导下载 App，找不到登录入口
        assertEquals("https://www.mgtv.com/login", resolveLoginUrl(MediaPlatform.MANGOTV))
    }

    /** 默认 UA：芒果 TV 走电脑页（手机页拿不到 HDCN），其余平台保持手机页。 */
    @Test
    fun `芒果TV默认用电脑浏览器UA`() {
        assertEquals(LoginUserAgent.DESKTOP, resolveDefaultLoginUa(MediaPlatform.MANGOTV))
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