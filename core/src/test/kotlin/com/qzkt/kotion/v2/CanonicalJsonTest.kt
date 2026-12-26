package com.qzkt.kotion.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规范化 JSON 必须与 Python 侧逐字节一致。
 *
 * 这是整个插件市场可信链的地基：签名载荷只要差一个字节，验签就永远失败。
 */
class CanonicalJsonTest {

    @Test
    fun 规范化结果与Python逐字节一致() {
        val vectors = GoldenVectors.load()["canonical"] as JsonArray
        assertTrue("golden 向量不该是空的", vectors.isNotEmpty())
        for (item in vectors) {
            val obj = item as JsonObject
            val name = obj.text("name")
            val docText = obj.text("docText")
            val expected = obj.text("canonical")
            val expectedSha = obj.text("sha256")
            val exclude = (obj["exclude"] as? JsonPrimitive)?.content
            val parsed = Json.parseToJsonElement(docText)
            val bytes = if (exclude != null) {
                CanonicalJson.payload(parsed as JsonObject, exclude)
            } else {
                CanonicalJson.encode(parsed)
            }
            assertEquals("规范化结果不一致：" + name, expected, String(bytes, Charsets.UTF_8))
            assertEquals("sha256 不一致：" + name, expectedSha, sha256Hex(bytes))
        }
    }

    @Test
    fun 剔除签名字段后与整份文档规范化一致() {
        val parsed = Json.parseToJsonElement(
            """{"b":2,"signature":"xxxx","a":1}""",
        ) as JsonObject
        assertEquals("""{"a":1,"b":2}""", String(CanonicalJson.payload(parsed), Charsets.UTF_8))
    }

    @Test
    fun 键按Unicode码点排序() {
        // U+FF21（！全角）排在 U+10000（补充平面）之前：按码点是这样，按 UTF-16 码元就不是
        val parsed = Json.parseToJsonElement(
            "{\"\uD800\uDC00\":1,\"\uFF21\":2}",
        ) as JsonObject
        assertEquals(
            "{\"\uFF21\":2,\"\uD800\uDC00\":1}",
            CanonicalJson.canonical(parsed),
        )
    }
}
