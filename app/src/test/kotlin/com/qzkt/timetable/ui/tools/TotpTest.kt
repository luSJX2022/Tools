package com.qzkt.timetable.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TOTP 用 **RFC 6238 官方测试向量**验证 —— 不是自己造数，而是标准里给的那几组。
 *
 * 标准密钥（ASCII "12345678901234567890"）的 Base32 是
 * GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ，标准在 59 / 1111111109 等时刻给了期望值。
 * 只要这几条对上，算法就和 Google Authenticator 一致。
 */
class TotpTest {

    private val rfcSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"   // "1234567890...20"

    /* ---------- RFC 6238 官方向量（SHA1，8 位，30 秒） ---------- */

    @Test
    fun `RFC6238 SHA1 向量全部匹配`() {
        val vectors = listOf(
            59L to "94287082",
            1111111109L to "07081804",
            1111111111L to "14050471",
            1234567890L to "89005924",
            2000000000L to "69279037",
            20000000000L to "65353130",
        )
        vectors.forEach { (seconds, expected) ->
            val code = Totp.code(
                secret = rfcSecret,
                timeMillis = seconds * 1000L,
                period = 30,
                digits = 8,
                algorithm = Totp.Algorithm.SHA1,
            )
            assertEquals("时刻 " + seconds + " 的码不对", expected, code)
        }
    }

    @Test
    fun `RFC6238 SHA256 向量匹配`() {
        // SHA256 用的密钥长 32 字节：「12345678901234567890123456789012」
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA"
        assertEquals(
            "46119246",
            Totp.code(secret, 59L * 1000, 30, 8, Totp.Algorithm.SHA256),
        )
    }

    @Test
    fun `RFC6238 SHA512 向量匹配`() {
        // SHA512 用的密钥长 64 字节
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" +
            "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNA"
        assertEquals(
            "90693936",
            Totp.code(secret, 59L * 1000, 30, 8, Totp.Algorithm.SHA512),
        )
    }

    /* ---------- Base32 ---------- */

    @Test
    fun `Base32 解码与 RFC 一致`() {
        val bytes = Totp.decodeBase32(rfcSecret)
        assertEquals("12345678901234567890", String(bytes, Charsets.US_ASCII))
    }

    @Test
    fun `Base32 容忍空格小写与填充`() {
        val canonical = Totp.decodeBase32("JBSWY3DPEHPK3PXP")
        // 带空格、小写、= 填充、每 4 位分组
        val messy = Totp.decodeBase32("jbsw y3dp ehpk 3pxp====")
        assertEquals(canonical.toList(), messy.toList())
    }

    /* ---------- 步长与倒计时 ---------- */

    @Test
    fun `同一时间步长内码不变，跨步长会变`() {
        // 从一个 30 秒窗口的**起点**开始，否则 +29s 可能跨到下一个窗口
        val windowStart = (1_700_000_000_000L / 30_000L) * 30_000L
        val a = Totp.code(rfcSecret, windowStart)
        val b = Totp.code(rfcSecret, windowStart + 29_000L)   // 同一窗口内
        val c = Totp.code(rfcSecret, windowStart + 30_000L)   // 下一个窗口
        assertEquals("同一窗口内码不该变", a, b)
        assertTrue("跨步长后码应该变", a != c)
    }

    @Test
    fun `倒计时在 1 到步长之间`() {
        val period = 30
        for (offset in 0..90) {
            val remaining = Totp.secondsRemaining(
                timeMillis = 1_700_000_000_000L + offset * 1000L,
                period = period,
            )
            assertTrue("剩余秒数越界：" + remaining, remaining in 1..period)
        }
    }

    /* ---------- 校验（含时钟漂移） ---------- */

    @Test
    fun `校验当前码通过`() {
        val t = 1_700_000_000_000L
        val code = Totp.code(rfcSecret, t)
        assertTrue(Totp.verify(rfcSecret, code, t))
    }

    @Test
    fun `前一步的码可以容忍一个步长漂移`() {
        val t = 1_700_000_000_000L
        val previous = Totp.code(rfcSecret, t - 30_000L)
        assertTrue("前后各一步的漂移应该容忍", Totp.verify(rfcSecret, previous, t, skew = 1))
    }

    @Test
    fun `漂移超过一个步长就拒绝`() {
        val t = 1_700_000_000_000L
        val old = Totp.code(rfcSecret, t - 300_000L)
        assertFalse(Totp.verify(rfcSecret, old, t, skew = 1))
    }

    @Test
    fun `错误码与位数不符都拒绝`() {
        val t = 1_700_000_000_000L
        assertFalse(Totp.verify(rfcSecret, "000000", t))
        assertFalse("位数不对应该拒绝", Totp.verify(rfcSecret, "12345", t))
        assertFalse(Totp.verify(rfcSecret, "", t))
    }

    @Test
    fun `校验时忽略用户输入里的空格`() {
        val t = 1_700_000_000_000L
        val code = Totp.code(rfcSecret, t)
        val spaced = code.substring(0, 3) + " " + code.substring(3)
        assertTrue(Totp.verify(rfcSecret, spaced, t))
    }

    /* ---------- otpauth:// 解析 ---------- */

    @Test
    fun `解析标准 otpauth 链接`() {
        val entry = Totp.parseOtpAuthUri(
            "otpauth://totp/GitHub:me@example.com?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&period=30&digits=6&algorithm=SHA1",
        )
        assertNotNull(entry)
        assertEquals("GitHub", entry!!.issuer)
        assertEquals("me@example.com", entry.account)
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
        assertEquals(30, entry.period)
        assertEquals(6, entry.digits)
        assertEquals(Totp.Algorithm.SHA1, entry.algorithm)
    }

    @Test
    fun `解析 SHA256 与自定义周期`() {
        val entry = Totp.parseOtpAuthUri(
            "otpauth://totp/Acme?secret=JBSWY3DPEHPK3PXP&algorithm=SHA256&period=60&digits=8",
        )
        assertNotNull(entry)
        assertEquals(Totp.Algorithm.SHA256, entry!!.algorithm)
        assertEquals(60, entry.period)
        assertEquals(8, entry.digits)
    }

    @Test
    fun `issuer 缺省时从 label 前缀取`() {
        val entry = Totp.parseOtpAuthUri("otpauth://totp/ACME%20Co:john@example.com?secret=JBSWY3DPEHPK3PXP")
        assertNotNull(entry)
        assertEquals("ACME Co", entry!!.issuer)
        assertEquals("john@example.com", entry.account)
    }

    @Test
    fun `拒绝 HOTP 和无密钥的链接`() {
        assertNull(Totp.parseOtpAuthUri("otpauth://hotp/X?secret=JBSWY3DPEHPK3PXP&counter=1"))
        assertNull(Totp.parseOtpAuthUri("otpauth://totp/X?issuer=X"))
        assertNull(Totp.parseOtpAuthUri("https://example.com/not-otp"))
    }

    @Test
    fun `标题拼接`() {
        val entry = OtpAuthEntry("GitHub", "me@example.com", "JBSWY3DPEHPK3PXP")
        assertEquals("GitHub · me@example.com", entry.title)
        assertEquals("GitHub", OtpAuthEntry("GitHub", "", "X").title)
    }
}
