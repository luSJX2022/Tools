package com.qzkt.timetable.plugin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 外置插件移除（registry 名字→文件映射）的纯 JVM 单测：
 * DexClassLoader 装载在 JVM 上不可用，这里只验证 remove 的文件删除与注册表语义。
 */
class ExternalPluginsRegistryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `remove 删除 dex 与同名清单并清出注册表`() {
        val dex = tmp.newFile("demo.dex")
        val manifest = tmp.newFile("demo.json")
        ExternalPlugins.registry["Demo"] = dex

        assertTrue(ExternalPlugins.remove("Demo"))
        assertFalse("dex 文件应被删除", dex.exists())
        assertFalse("清单文件应被删除", manifest.exists())
        assertFalse(ExternalPlugins.registry.containsKey("Demo"))
    }

    @Test
    fun `remove 未知名字返回 false 且不动其他注册表项`() {
        val keep = tmp.newFile("keep.dex")
        ExternalPlugins.registry["Keep"] = keep

        assertFalse(ExternalPlugins.remove("不存在"))
        assertTrue(keep.exists())
        assertTrue(ExternalPlugins.registry.containsKey("Keep"))
    }
}
