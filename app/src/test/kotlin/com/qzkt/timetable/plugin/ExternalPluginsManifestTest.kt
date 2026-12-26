package com.qzkt.timetable.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 外置插件清单解析的纯 JVM 单测（[ExternalPlugins.parseManifest]）：
 * dex / DexClassLoader 路径在设备上，这里只验证清单文件的解析与失败隔离语义。
 */
class ExternalPluginsManifestTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun parse(name: String, content: String?): List<String>? {
        if (content != null) File(tmp.root, name).writeText(content)
        return ExternalPlugins.parseManifest(File(tmp.root, name))
    }

    @Test
    fun `正常清单返回全部 entry`() {
        assertEquals(
            listOf("com.example.One", "com.example.Two"),
            parse("one.json", """{"entries": ["com.example.One", "com.example.Two"]}"""),
        )
    }

    @Test
    fun `清单文件缺失返回 null`() {
        assertNull(ExternalPlugins.parseManifest(File(tmp.root, "none.json")))
    }

    @Test
    fun `JSON 损坏返回 null（外置失败进插件管理页）`() {
        assertNull(parse("bad.json", "{entries: "))
    }

    @Test
    fun `空 entries 是合法占位`() {
        assertEquals(emptyList<String>(), parse("empty.json", """{"entries": []}"""))
    }

    @Test
    fun `缺 entries 字段按空清单处理`() {
        assertEquals(emptyList<String>(), parse("nokey.json", """{"note": "占位"}"""))
    }

    @Test
    fun `未知字段被忽略`() {
        assertEquals(
            listOf("com.x.Only"),
            parse("extra.json", """{"entries": ["com.x.Only"], "author": "someone"}"""),
        )
    }
}
