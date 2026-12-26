package com.qzkt.kotion

/**
 * 插件协议（对应重构方案三.1 的 KotionPlugin）。
 *
 * 加载顺序由 dependsOn 拓扑排序 + priority 决定（方案八.2）；
 * setup 抛异常不会拖垮宿主，只会停用该插件并记录带插件名的错误（方案八.4）。
 */
interface KotionPlugin {

    /** 插件名，全局唯一；toolsapp 里与 PluginLog.PLUGINS / 工具列表的叫法保持一致。 */
    val name: String

    /** 插件自身版本（语义化版本，展示与排查用）。 */
    val version: String

    /** 依赖的其他插件名；依赖不存在或成环时本插件不加载并记录错误。 */
    val dependsOn: List<String> get() = emptyList()

    /** 同层加载顺序，大的先加载；默认 0，同优先级按声明顺序稳定排序。 */
    val priority: Int get() = 0

    /** 需要的框架 API 版本；宿主低于该值时不启用（方案八.1 的版本化）。 */
    val requiresApi: Int get() = 1

    /**
     * 注册扩展点。只允许通过 [api] 做事，不得绕过 API 直接引用宿主内部对象；
     * 这是方案核心约束「插件只能通过框架公开的 API 扩展」的代码化。
     */
    fun setup(api: PluginAPI)
}
