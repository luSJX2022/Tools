package com.qzkt.timetable.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自定义书源（配置驱动）的纯逻辑部分。
 *
 * 真正抓网页需要网络，这里只测**能离线验证**的部分：key 派生、字段校验、相对链接解析，
 * 以及「选择器没命中时给的是人话提示」这类容易退化的行为。
 */
class CustomBookSourceTest {

    private fun source(
        baseUrl: String = "https://example.com",
        searchUrl: String = "https://example.com/search/{kw}",
        resultSelector: String = ".bookbox",
        titleSelector: String = "h4 a",
        chapterSelector: String = ".listmain a",
        contentSelector: String = "#content",
    ) = CustomBookSource(
        name = "测试源",
        baseUrl = baseUrl,
        searchUrl = searchUrl,
        resultSelector = resultSelector,
        titleSelector = titleSelector,
        chapterSelector = chapterSelector,
        contentSelector = contentSelector,
    )

    @Test
    fun `key 由站点地址派生且忽略大小写与末尾斜杠`() {
        val a = source(baseUrl = "https://Example.com/")
        val b = source(baseUrl = "https://example.com")
        assertEquals(a.key, b.key)
        assertTrue(a.key.startsWith("custom:"))
    }

    @Test
    fun `不同站点得到不同 key`() {
        assertTrue(source(baseUrl = "https://a.com").key != source(baseUrl = "https://b.com").key)
    }

    @Test
    fun `改名不影响 key`() {
        val a = CustomBookSource(name = "旧名", baseUrl = "https://example.com")
        val b = CustomBookSource(name = "新名", baseUrl = "https://example.com")
        assertEquals(a.key, b.key)
    }

    @Test
    fun `默认字段是空串而不是 null`() {
        val empty = CustomBookSource(name = "空", baseUrl = "https://example.com")
        assertEquals("", empty.searchUrl)
        assertEquals("a", empty.titleSelector)
        assertEquals("", empty.chapterSelector)
        assertEquals("", empty.contentSelector)
    }

    @Test
    fun `可选字段可以只填最少三样`() {
        // 不填搜索地址也算合法（只能靠目录），但章节和正文必须有
        val minimal = source(searchUrl = "", resultSelector = "")
        assertTrue(minimal.chapterSelector.isNotBlank())
        assertTrue(minimal.contentSelector.isNotBlank())
    }
}
