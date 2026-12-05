package com.qzkt.timetable.ui.tools

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * TOTP（RFC 6238）—— 两步验证动态码，和 Google Authenticator 等价。
 *
 * 完全离线计算：给定 Base32 密钥、时间戳、位数与步长，算出当前 6 / 8 位动态码。
 * 没有联网、没有第三方库，用的是 JDK 自带的 HmacSHA1 / HmacSHA256 / HmacSHA512。
 *
 * 算法（RFC 6238 / RFC 4226 HOTP）：
 * 1. counter = 当前 Unix 秒 / 步长（默认 30 秒）
 * 2. HMAC(密钥, counter 的 8 字节大端)
 * 3. 动态截断：取最后一字节低 4 位做 offset，从那里取 4 字节，去掉最高位
 * 4. 对 10^位数 取模，左边补 0
 */
internal object Totp {

    /** 支持的哈希算法，对应 otpauth:// 的 algorithm 参数。 */
    enum class Algorithm(val label: String, val macName: String) {
        SHA1("SHA1", "HmacSHA1"),
        SHA256("SHA256", "HmacSHA256"),
        SHA512("SHA512", "HmacSHA512"),
    }

    /**
     * 算某一时刻的动态码。
     *
     * secret 是 Base32 密钥（可带空格 / 小写 / 结尾的 = 填充，都会先规范化）。
     */
    fun code(
        secret: String,
        timeMillis: Long = System.currentTimeMillis(),
        period: Int = 30,
        digits: Int = 6,
        algorithm: Algorithm = Algorithm.SHA1,
    ): String {
        require(period > 0) { "步长必须大于 0" }
        require(digits in 1..10) { "位数必须在 1..10 之间" }
        val key = decodeBase32(secret)
        require(key.isNotEmpty()) { "密钥为空" }

        val counter = (timeMillis / 1000L) / period
        val mac = Mac.getInstance(algorithm.macName)
        mac.init(SecretKeySpec(key, algorithm.macName))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())

        // 动态截断（RFC 4226 5.4）
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)

        val mod = pow10(digits)
        return (binary % mod).toString().padStart(digits, '0')
    }

    /** 当前这一步还剩几秒（用于倒计时）。 */
    fun secondsRemaining(
        timeMillis: Long = System.currentTimeMillis(),
        period: Int = 30,
    ): Int {
        if (period <= 0) return 0
        val elapsed = ((timeMillis / 1000L) % period).toInt()
        return period - elapsed
    }

    /**
     * 校验用户输入：允许 skew 个步长的时钟漂移（默认前后各 1 步）。
     *
     * 真机 / 服务器的时钟常差几秒，严格只认当前步长会经常「明明对却提示错」。
     */
    fun verify(
        secret: String,
        input: String,
        timeMillis: Long = System.currentTimeMillis(),
        period: Int = 30,
        digits: Int = 6,
        algorithm: Algorithm = Algorithm.SHA1,
        skew: Int = 1,
    ): Boolean {
        val target = input.filter(Char::isDigit)
        if (target.length != digits) return false
        for (offset in -skew..skew) {
            val t = timeMillis + offset * period * 1000L
            if (code(secret, t, period, digits, algorithm) == target) return true
        }
        return false
    }

    private fun pow10(n: Int): Int {
        var v = 1
        repeat(n) { v *= 10 }
        return v
    }

    /**
     * Base32 解码（RFC 4648，字母表 A-Z2-7）。
     *
     * 真实场景里的密钥常带空格、小写、结尾 = 填充，甚至每 4 位一个空格
     * （有些网站这么显示），所以先规范化再解。
     */
    internal fun decodeBase32(secret: String): ByteArray {
        val clean = secret
            .uppercase()
            .filter { it in 'A'..'Z' || it in '2'..'7' }
        if (clean.isEmpty()) return ByteArray(0)

        val out = ArrayList<Byte>(clean.length * 5 / 8 + 1)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            val value = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                else -> ch - '2' + 26
            }
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer shr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    /**
     * 从 otpauth:// 链接里解析出密钥和参数。
     *
     * 用户扫到 / 粘进来的一般就是这种链接：
     * otpauth://totp/Issuer:account?secret=XXXX&period=30&digits=6&algorithm=SHA1
     */
    internal fun parseOtpAuthUri(uri: String): OtpAuthEntry? {
        val trimmed = uri.trim()
        if (!trimmed.startsWith("otpauth://", ignoreCase = true)) return null
        val body = trimmed.substringAfter("://")
        val type = body.substringBefore('/').lowercase()
        if (type != "totp") return null   // HOTP 需要计数器，暂不支持
        val rest = body.substringAfter('/', "")
        val label = rest.substringBefore('?')
        val query = rest.substringAfter('?', "")

        var secret = ""
        var period = 30
        var digits = 6
        var algorithm = Algorithm.SHA1
        var issuer = ""
        query.split('&').forEach { pair ->
            val key = pair.substringBefore('=', "").lowercase()
            val value = pair.substringAfter('=', "")
            when (key) {
                "secret" -> secret = value
                "period" -> period = value.toIntOrNull()?.takeIf { it > 0 } ?: 30
                "digits" -> digits = value.toIntOrNull()?.takeIf { it in 1..10 } ?: 6
                "algorithm" -> algorithm = when (value.uppercase()) {
                    "SHA256" -> Algorithm.SHA256
                    "SHA512" -> Algorithm.SHA512
                    else -> Algorithm.SHA1
                }
                "issuer" -> issuer = value
            }
        }
        if (secret.isBlank()) return null

        val decodedLabel = java.net.URLDecoder.decode(label, "UTF-8")
        val account = if (decodedLabel.contains(':')) decodedLabel.substringAfter(':').trim() else decodedLabel.trim()
        if (issuer.isBlank() && decodedLabel.contains(':')) {
            issuer = decodedLabel.substringBefore(':').trim()
        }
        return OtpAuthEntry(
            issuer = issuer,
            account = account,
            secret = secret,
            period = period,
            digits = digits,
            algorithm = algorithm,
        )
    }
}

/** 录入的一条两步验证条目。 */
internal data class OtpAuthEntry(
    val issuer: String,
    val account: String,
    val secret: String,
    val period: Int = 30,
    val digits: Int = 6,
    val algorithm: Totp.Algorithm = Totp.Algorithm.SHA1,
) {
    /** 界面上的一行标题：「GitHub / me@example.com」 */
    val title: String
        get() = listOf(issuer, account).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "未命名" }
}
