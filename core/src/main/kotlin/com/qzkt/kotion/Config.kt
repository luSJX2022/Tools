package com.qzkt.kotion

/**
 * 框架配置（方案六：插件配置命名空间化，避免互相抢占）。
 *
 * 数据来源由宿主决定 —— toolsapp 启动时读 filesDir/kotion/plugins.json，
 * 文件缺失或损坏都退回默认值（方案八.3 的配置校验 + 默认值合并）。
 */
class KotionConfig(
    /** 按插件名禁用：被禁用的插件不 setup、不注册任何工件（宿主不保留旧入口兜底）。 */
    val disabledPlugins: Set<String> = emptySet(),
    /** 插件命名空间 → (键 → 字符串值)。 */
    val sections: Map<String, Map<String, String>> = emptyMap(),
    /**
     * 是否用 v2 依赖解析器（[com.qzkt.kotion.v2.DependencyResolver]）替代 v1 的拓扑排序。
     *
     * 默认 false = 保持 v1 行为（只按名字排依赖，缺失依赖静默失效）。
     * 打开后依赖检查从「名字存在」升级为「名字存在且版本匹配」，
     * 缺失 / 成环 / 冲突的插件会被明确跳过并给出原因 —— 行为收紧，需要时可一键回滚。
     */
    val useV2Resolver: Boolean = false,
) {

    /** 取某插件的命名空间；没有配置时返回空 map，默认值合并交给插件自己。 */
    fun section(plugin: String): Map<String, String> = sections[plugin] ?: emptyMap()

    fun isEnabled(plugin: String): Boolean = plugin !in disabledPlugins

    fun string(plugin: String, key: String, default: String): String =
        section(plugin)[key] ?: default

    fun boolean(plugin: String, key: String, default: Boolean): Boolean =
        when (section(plugin)[key]?.trim()?.lowercase()) {
            null -> default
            "true", "1", "yes", "on" -> true
            "false", "0", "no", "off" -> false
            else -> default
        }

    fun int(plugin: String, key: String, default: Int): Int =
        section(plugin)[key]?.trim()?.toIntOrNull() ?: default
}

/**
 * 插件视角的配置：只暴露自己的命名空间（方案八.3 的配置冲突防护）。
 * [PluginAPI.config] 返回的就是这个，插件拿不到别人的 section。
 */
class PluginConfigView(private val owner: String, private val base: KotionConfig) {

    /** 自己命名空间下的全部键值（只读）。 */
    val all: Map<String, String> get() = base.section(owner)

    fun string(key: String, default: String): String = base.string(owner, key, default)

    fun boolean(key: String, default: Boolean): Boolean = base.boolean(owner, key, default)

    fun int(key: String, default: Int): Int = base.int(owner, key, default)
}
