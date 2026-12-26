package com.qzkt.timetable.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 主题色 / 背景色的解析与预设表。
 *
 * 设置页把颜色存成 hex 字符串，启动时再解析回 Color —— 中间任何一步认不出来，
 * 表现都是「整个 App 配色崩了」，所以这里盯死。
 */
class ThemeColorTest {

    @Test
    fun `六位和八位十六进制都能解析`() {
        assertEquals(Color(0xFF1565C0.toInt()), parseHexColor("#1565C0"))
        assertEquals(Color(0xFF1565C0.toInt()), parseHexColor("1565C0"))
        assertEquals(Color(0x801565C0.toInt()), parseHexColor("#801565C0"))
    }

    @Test
    fun `空串和认不出来的值返回 null 也就是用默认配色`() {
        assertNull(parseHexColor(null))
        assertNull(parseHexColor(""))
        assertNull(parseHexColor("   "))
        assertNull(parseHexColor("#12345"))
        assertNull(parseHexColor("zzzzzz"))
        assertNull(parseHexColor("#1234567"))
    }

    @Test
    fun `预设色板里的颜色都能解析回来`() {
        val all = ThemePalettes.accent + ThemePalettes.lightBackground + ThemePalettes.darkBackground
        all.forEach { choice ->
            if (choice.isDefault) {
                assertEquals("", choice.hex)
                assertNull(choice.color)
            } else {
                assertNotNull(choice.hex)
                assertNotNull(parseHexColor(choice.hex))
                assertTrue(choice.hex.length == 8)
            }
        }
    }

    @Test
    fun `默认项存在且排第一 方便界面上先显示它`() {
        assertTrue(ThemePalettes.accent.first().isDefault)
        assertTrue(ThemePalettes.lightBackground.first().isDefault)
        assertTrue(ThemePalettes.darkBackground.first().isDefault)
    }

    @Test
    fun `预设色板不带井号 存储格式统一`() {
        ThemePalettes.accent.filter { !it.isDefault }.forEach {
            assertTrue(!it.hex.startsWith("#"))
        }
    }
}
