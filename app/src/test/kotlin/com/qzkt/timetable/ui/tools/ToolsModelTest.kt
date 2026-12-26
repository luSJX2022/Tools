package com.qzkt.timetable.ui.tools

import com.qzkt.kotion.ToolDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 工具页入口组装规则的验证（工具页动态化之后，规则与插件运行时状态彻底分开）：
 *
 * - 插件注册了工具 → 工具页就有它的入口（宿主零改动）
 * - 官方插件工具占 DEFAULT_TOOL_ORDER 里的位置，第三方插件追加在最后
 * - 教务也是插件入口（它注册的工具 id = academic），宿主自己不提供
 * - 与宿主自带入口重名的插件 id 被丢掉（宿主入口优先）
 * - 插件没给副标题 / 图标时有兜底，不至于显示空白
 */
class ToolsModelTest {

    private val order = listOf("academic", "book", "resolve", "anime", "cidaren", "rizi")

    @Test
    fun `插件注册的工具都会变成工具页入口`() {
        val entries = ToolsModel.pluginEntries(
            listOf(
                ToolDescriptor(id = "hello", title = "打个招呼", subtitle = "示例插件"),
                ToolDescriptor(id = "world", title = "世界"),
            ),
        )
        assertEquals(listOf("hello", "world"), entries.map { it.id })
        assertEquals("打个招呼", entries[0].title)
        assertEquals("示例插件", entries[0].subtitle)
    }

    @Test
    fun `工具页顺序按默认顺序排 第三方插件追加在最后`() {
        val entries = ToolsModel.pluginEntries(
            listOf(
                ToolDescriptor(id = "academic", title = "教务"),
                ToolDescriptor(id = "third", title = "第三方"),
                ToolDescriptor(id = "rizi", title = "倒数日"),
                ToolDescriptor(id = "book", title = "图书"),
            ),
        )
        val slots = ToolsModel.orderSlots(
            hostKeys = ToolsModel.HOST_TOOL_KEYS,
            pluginEntries = entries,
            order = order,
        )
        val keys = slots.map {
            when (it) {
                is ToolsModel.ToolSlot.Host -> it.key
                is ToolsModel.ToolSlot.Plugin -> it.entry.id
            }
        }
        // 宿主入口按默认顺序，插件工具插在自己的位置（教务也是插件入口），第三方插件垫底
        assertEquals(
            listOf("academic", "book", "resolve", "anime", "rizi", "third"),
            keys,
        )
    }

    @Test
    fun `插件 id 与宿主入口重名时保留宿主入口`() {
        val entries = ToolsModel.pluginEntries(
            listOf(ToolDescriptor(id = "resolve", title = "冒牌解析")),
        )
        val slots = ToolsModel.orderSlots(
            hostKeys = ToolsModel.HOST_TOOL_KEYS,
            pluginEntries = entries,
            order = order,
        )
        val host = slots.filterIsInstance<ToolsModel.ToolSlot.Host>().map { it.key }
        val plugin = slots.filterIsInstance<ToolsModel.ToolSlot.Plugin>().map { it.entry.id }
        // 宿主入口都在，插件那个同名工具被丢掉
        assertEquals(listOf("resolve", "anime"), host)
        assertTrue("同名插件工具应被丢掉", plugin.isEmpty())
    }

    @Test
    fun `教务是插件入口 宿主不自带教务入口`() {
        // 教务页归市场插件管：宿主入口里没有它，但排序表里给它留了位置
        assertFalse("宿主不该自带教务入口", "academic" in ToolsModel.HOST_TOOL_KEYS)
        val entries = ToolsModel.pluginEntries(
            listOf(ToolDescriptor(id = "academic", title = "教务")),
        )
        val slots = ToolsModel.orderSlots(
            hostKeys = ToolsModel.HOST_TOOL_KEYS,
            pluginEntries = entries,
            order = order,
        )
        val plugin = slots.filterIsInstance<ToolsModel.ToolSlot.Plugin>().map { it.entry.id }
        assertTrue("教务插件装上后应出现在工具页", "academic" in plugin)
    }

    @Test
    fun `插件没给副标题和图标时用兜底值`() {
        val entries = ToolsModel.pluginEntries(
            listOf(ToolDescriptor(id = "bare", title = "裸插件")),
        )
        assertEquals(ToolsModel.DEFAULT_THIRD_PARTY_SUBTITLE, entries[0].subtitle)
        assertEquals(ToolsModel.DEFAULT_ICON_NAME, entries[0].iconName)
    }

    @Test
    fun `插件自己声明的图标名优先于官方兜底表`() {
        val entries = ToolsModel.pluginEntries(
            listOf(
                ToolDescriptor(id = "rizi", title = "倒数日").also { it.icon = "Bookmark" },
                ToolDescriptor(id = "book", title = "图书"),
            ),
        )
        assertEquals("Bookmark", entries[0].iconName)
        // 老版本插件制品没有 icon 字段，走官方兜底表
        assertEquals("MenuBook", entries[1].iconName)
    }

    @Test
    fun `统计还差几个官方插件没装`() {
        val none = ToolsModel.pluginEntries(emptyList())
        assertEquals(ToolsModel.OFFICIAL_PLUGIN_IDS.size, ToolsModel.missingOfficialCount(none))

        val all = ToolsModel.pluginEntries(
            ToolsModel.OFFICIAL_PLUGIN_IDS.map { ToolDescriptor(id = it, title = it) },
        )
        assertEquals(0, ToolsModel.missingOfficialCount(all))
    }
}
