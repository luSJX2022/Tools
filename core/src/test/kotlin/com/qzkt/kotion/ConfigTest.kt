package com.qzkt.kotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {

    @Test
    fun `命名空间互相隔离`() {
        val config = KotionConfig(
            sections = mapOf(
                "rizi" to mapOf("theme" to "paper"),
                "book" to mapOf("font" to "serif"),
            ),
        )
        assertEquals(mapOf("theme" to "paper"), config.section("rizi"))
        assertEquals("serif", config.string("book", "font", "sans"))
        // 没配置的命名空间拿默认值。
        assertEquals("default", config.string("html", "theme", "default"))
    }

    @Test
    fun `类型化读取与非法值兜底`() {
        val config = KotionConfig(
            sections = mapOf(
                "a" to mapOf("on" to "TRUE", "off" to "no", "num" to " 42 ", "bad" to "abc"),
            ),
        )
        assertTrue(config.boolean("a", "on", false))
        assertFalse(config.boolean("a", "off", true))
        assertEquals(42, config.int("a", "num", 0))
        // 非法布尔 / 整数都退回默认值（配置校验）。
        assertTrue(config.boolean("a", "bad", true))
        assertEquals(7, config.int("a", "bad", 7))
    }

    @Test
    fun `禁用清单生效`() {
        val config = KotionConfig(disabledPlugins = setOf("倒数日"))
        assertFalse(config.isEnabled("倒数日"))
        assertTrue(config.isEnabled("图书"))
    }

    @Test
    fun `插件视图只看到自己的命名空间`() {
        val base = KotionConfig(sections = mapOf("rizi" to mapOf("theme" to "paper")))
        val view = PluginConfigView("rizi", base)
        assertEquals(mapOf("theme" to "paper"), view.all)
        assertEquals("paper", view.string("theme", "dark"))
        assertEquals(10, view.int("rows", 10))
        // 别的插件命名空间对它不可见。
        val other = PluginConfigView("book", base)
        assertTrue(other.all.isEmpty())
    }
}
