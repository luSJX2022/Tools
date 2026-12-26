package com.qzkt.timetable.ui.tools

import com.qzkt.kotion.ToolDescriptor

/**
 * 工具页的一个插件入口（纯数据，不含 Compose 类型，方便直接单测）。
 *
 * 标题 / 副标题 / 图标名三件套是入口的全部展示信息：
 * 宿主拿 [iconName] 去自己的图标表里查图标，查不到用默认图标。
 */
data class PluginToolEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val iconName: String,
)

/**
 * 工具页入口的组装规则（宿主自带入口 + 插件注册表）。
 *
 * 为什么单独抽出来：工具页要展示什么、顺序怎么排，是产品规则；
 * 而「插件注册了什么」是运行时事实。两者分开后规则可以单测，
 * 插件装上 / 卸下只影响运行时那份列表，宿主代码不用改。
 */
object ToolsModel {

    /**
     * 宿主自带入口的 key（链接解析 / 影视）。
     *
     * 这些是 App 自身的一级功能，不是插件提供的，所以固定由宿主渲染。
     * 插件的工具 id 撞上这里的 key 会被工具页丢掉（lint 规则会告警）。
     *
     * 教务不在这里：它是市场插件提供的入口（工具 id = academic），
     * 装上才出现在工具页。
     */
    val HOST_TOOL_KEYS: Set<String> = setOf("resolve", "anime")

    /**
     * 官方插件工具的**兜底**图标名。
     *
     * 只在插件自己没给图标时用（老版本的插件制品没带图标字段）。
     * 新制品由插件自己声明图标（见各 plugin-* 模块的 ToolDescriptor），
     * 这里的表只是兼容兜底，不是白名单 —— 第三方插件的图标同样由插件自己给。
     */
    val OFFICIAL_ICON_FALLBACK: Map<String, String> = mapOf(
        "academic" to "School",
        "book" to "MenuBook",
        "cidaren" to "Spellcheck",
        "yxy" to "AccountBalanceWallet",
        "parcel" to "LocalShipping",
        "keycheck" to "Security",
        "rizi" to "EventNote",
    )

    /** 官方插件工具 id 集合（工具页用它提示还有几个插件没装）。 */
    val OFFICIAL_PLUGIN_IDS: Set<String> = OFFICIAL_ICON_FALLBACK.keys

    /** 插件没给副标题时的兜底文案。 */
    const val DEFAULT_THIRD_PARTY_SUBTITLE = "插件市场安装的扩展功能"

    /** 插件没给图标名（或宿主不认识这个名字）时的兜底图标名。 */
    const val DEFAULT_ICON_NAME = "Extension"

    /**
     * 把插件注册表里的工具整理成工具页入口。
     *
     * 展示信息一律以插件注册的为准（标题 / 副标题 / 图标名），
     * 插件没给的字段才用宿主的兜底值。
     */
    fun pluginEntries(tools: List<ToolDescriptor>): List<PluginToolEntry> = tools.map { tool ->
        PluginToolEntry(
            id = tool.id,
            title = tool.title.ifBlank { tool.id },
            subtitle = tool.subtitle.ifBlank { DEFAULT_THIRD_PARTY_SUBTITLE },
            iconName = tool.icon ?: OFFICIAL_ICON_FALLBACK[tool.id] ?: DEFAULT_ICON_NAME,
        )
    }

    /** 工具页的一个位置：要么是宿主自带入口，要么是插件入口。 */
    sealed interface ToolSlot {
        /** 宿主自带入口（链接解析 / 影视），key 对应宿主自己的路由。 */
        data class Host(val key: String) : ToolSlot

        /** 插件入口，id 就是插件注册的工具 id。 */
        data class Plugin(val entry: PluginToolEntry) : ToolSlot
    }

    /**
     * 排工具页入口的顺序：
     * - [order] 里的 key 按顺序出（宿主自带入口与插件工具各占自己的位置）；
     * - 不在 [order] 里的插件入口（第三方插件）追加到最后，按注册顺序。
     *
     * 与宿主入口重名的插件 id 直接丢掉：宿主入口优先，避免同名插件把
     * 「链接解析 / 影视」顶掉（这种情况由 lint 规则告警）。
     */
    fun orderSlots(
        hostKeys: Set<String>,
        pluginEntries: List<PluginToolEntry>,
        order: List<String>,
    ): List<ToolSlot> {
        val slots = mutableListOf<ToolSlot>()
        val byId = pluginEntries.associateBy { it.id }
        val used = mutableSetOf<String>()
        for (key in order) {
            if (key in hostKeys) {
                slots += ToolSlot.Host(key)
                continue
            }
            val entry = byId[key] ?: continue
            slots += ToolSlot.Plugin(entry)
            used += key
        }
        for (entry in pluginEntries) {
            if (entry.id in used || entry.id in hostKeys) continue
            slots += ToolSlot.Plugin(entry)
        }
        return slots
    }

    /** 官方插件里还有几个没装（工具页用它提示去插件市场装）。 */
    fun missingOfficialCount(pluginEntries: List<PluginToolEntry>): Int {
        val installed = pluginEntries.mapTo(mutableSetOf()) { it.id }
        return OFFICIAL_PLUGIN_IDS.count { it !in installed }
    }
}
