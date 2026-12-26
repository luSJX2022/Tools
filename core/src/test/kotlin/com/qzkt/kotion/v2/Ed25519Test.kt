package com.qzkt.kotion.v2

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * Ed25519 验签：RFC 8032 官方向量 + 与 Python 发布侧同源的向量。
 */
class Ed25519Test {

    @Test
    fun 官方与Python向量都能验过() {
        val vectors = GoldenVectors.load()["ed25519"] as JsonArray
        assertTrue("ed25519 向量不该是空的", vectors.isNotEmpty())
        for (item in vectors) {
            val obj = item as JsonObject
            val name = obj.text("name")
            val publicKey = Base64.getDecoder().decode(obj.text("publicKey"))
            val message = Base64.getDecoder().decode(obj.text("message"))
            val signature = Base64.getDecoder().decode(obj.text("signature"))
            assertTrue("验签失败：" + name, Ed25519.verify(publicKey, signature, message))
            // 改一个字节就不该过
            var tampered = message.copyOf()
            if (tampered.isEmpty()) {
                tampered = byteArrayOf(1)
            } else {
                tampered[0] = (tampered[0].toInt() xor 1).toByte()
            }
            assertFalse(
                "被篡改的消息竟然验过了：" + name,
                Ed25519.verify(publicKey, signature, tampered),
            )
        }
    }

    @Test
    fun 签名验签自洽() {
        val seed = ByteArray(32) { it.toByte() }
        val publicKey = Ed25519.publicKeyFromSeed(seed)
        val message = "插件市场".toByteArray(Charsets.UTF_8)
        val signature = Ed25519.sign(seed, message)
        assertTrue(Ed25519.verify(publicKey, signature, message))
        assertFalse(Ed25519.verify(publicKey, signature, "插件市埸".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun 长度不对的输入直接判否() {
        assertFalse(Ed25519.verify(ByteArray(31), ByteArray(64), ByteArray(0)))
        assertFalse(Ed25519.verify(ByteArray(32), ByteArray(63), ByteArray(0)))
    }
}
