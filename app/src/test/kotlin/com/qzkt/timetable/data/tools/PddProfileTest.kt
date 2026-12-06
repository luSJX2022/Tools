package com.qzkt.timetable.data.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** 头像 / 昵称解析的测试。夹具来自抓包的真实响应（昵称「成羽」）。 */
class PddProfileTest {

    @Test
    fun `解析真实响应：昵称与头像`() {
        val raw = """{"success":true,"error_code":"0","error_msg":"成功","result":{"avatar":"https://avatar3.pddpic.com/a/Q0dYbnp1bStEc1NabGE2OXR3VHBuckp6Qng0RENqZWdiZz09djA0-1793374107?imageMogr2/thumbnail/100x","nickname":"成羽"},"http_code":200,"error_message":"成功"}"""
        val profile = PddExpressApi.parseProfile(raw, 1000L)
        assertEquals("成羽", profile.nickname)
        assertEquals("成羽", profile.displayName)
        assertTrue(profile.hasAvatar)
        assertTrue(profile.avatarUrl.startsWith("https://avatar3.pddpic.com/"))
        assertEquals(1000L, profile.fetchedAt)
    }

    @Test
    fun `没有昵称头像时退回代收点用户`() {
        val empty = PddExpressApi.parseProfile("""{"success":true,"result":{"nickname":"","avatar":"null"}}""")
        assertEquals("代收点用户", empty.displayName)
        assertFalse(empty.hasAvatar)

        val nul = PddExpressApi.parseProfile("""{"success":true,"result":{"nickname":"null","avatar":"null"}}""")
        assertEquals("代收点用户", nul.displayName)
    }

    @Test
    fun `aes_switch 打开时能解密昵称`() {
        // 用页面同样的 AES/ECB + 固定 key 加密一份，验证我们能解回来
        val key = SecretKeySpec("Pdd123oadefjikmh".toByteArray(), "AES")
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = java.util.Base64.getEncoder().encodeToString(cipher.doFinal("成羽".toByteArray()))
        val raw = """{"success":true,"result":{"aes_switch":true,"nickname":"$encrypted","avatar":"null"}}"""
        val profile = PddExpressApi.parseProfile(raw)
        assertEquals("成羽", profile.nickname)
    }

    @Test
    fun `接口失败时抛异常`() {
        val error = runCatching { PddExpressApi.parseProfile("""{"success":false,"error_code":40001}""") }.exceptionOrNull()
        assertTrue(error is PddApiException)
    }

    /* ---------- 字段名 / 层级变体（真机日志: 200 + 139 字节但读不到） ---------- */

    @Test
    fun `nick_name 这种变体也能读到`() {
        val raw = """{"success":true,"result":{"nick_name":"小明","avatar_url":"https://img/a.png"}}"""
        val p = PddExpressApi.parseProfile(raw, 1L)
        assertEquals("小明", p.nickname)
        assertEquals("https://img/a.png", p.avatarUrl)
    }

    @Test
    fun `字段套在更深一层的 user 对象里也能读到`() {
        val raw = """{"success":true,"result":{"user":{"nickname":"深层用户","avatar":"https://img/b.png"}}}"""
        val p = PddExpressApi.parseProfile(raw, 1L)
        assertEquals("深层用户", p.nickname)
        assertEquals("https://img/b.png", p.avatarUrl)
    }

    @Test
    fun `顶层没套 result 也能读到`() {
        val raw = """{"success":true,"nickname":"顶层用户","avatar":"https://img/c.png"}"""
        val p = PddExpressApi.parseProfile(raw, 1L)
        assertEquals("顶层用户", p.nickname)
        assertEquals("https://img/c.png", p.avatarUrl)
    }

    @Test
    fun `两个字段都空时返回空而不是报错`() {
        // 真机就是这个情况：200 + 139 字节，但内容里没昵称头像
        val raw = """{"success":true,"error_code":0,"error_msg":"","result":{"nickname":"","avatar":"","aes_switch":false}}"""
        val p = PddExpressApi.parseProfile(raw, 1L)
        assertEquals("", p.nickname)
        assertEquals("", p.avatarUrl)
        // 界面按 displayName 兜底
        assertEquals("代收点用户", p.displayName)
        assertFalse(p.hasAvatar)
    }

    @Test
    fun `深层 aes_switch 也能触发解密`() {
        // 加密开关在 result.meta 里，老实现只看 result 这一层
        val key = javax.crypto.spec.SecretKeySpec("Pdd123oadefjikmh".toByteArray(), "AES")
        val cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        val encrypted = java.util.Base64.getEncoder()
            .encodeToString(cipher.doFinal("加密昵称".toByteArray(Charsets.UTF_8)))
        val raw = """{"success":true,"result":{"meta":{"aes_switch":true},"nickname":"$encrypted"}}"""
        val p = PddExpressApi.parseProfile(raw, 1L)
        assertEquals("加密昵称", p.nickname)
    }
}
