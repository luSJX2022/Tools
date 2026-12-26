package com.qzkt.kotion.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest

/**
 * 跨语言 golden 向量（由 tools/kotion/tools/make_golden_vectors.py 生成）。
 *
 * Python 发布侧算出来的规范化字节就是宿主侧必须复现的字节，
 * 所以这些用例是「两端真的说同一种话」的证据，而不是自己跟自己对。
 */
object GoldenVectors {

    private val json = Json { ignoreUnknownKeys = true }

    fun load(): JsonObject {
        val stream = GoldenVectors::class.java.getResourceAsStream("/golden/repo_vectors.json")
            ?: error("找不到测试资源 golden/repo_vectors.json")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return json.parseToJsonElement(text) as JsonObject
    }
}

/** 取字符串字段。 */
fun JsonObject.text(key: String): String =
    (this[key] as? JsonPrimitive)?.content ?: ""

/** sha256 的十六进制小写。 */
fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val hex = "0123456789abcdef"
    val sb = StringBuilder(digest.size * 2)
    for (byte in digest) {
        sb.append(hex[(byte.toInt() shr 4) and 0xF])
        sb.append(hex[byte.toInt() and 0xF])
    }
    return sb.toString()
}
