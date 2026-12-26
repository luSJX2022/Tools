package com.qzkt.kotion

/**
 * 插件注册进来的「平台工件」标记接口：core 不解释它，宿主 app 侧按需向下转型。
 * 这样 :core 保持纯 Kotlin（无 Android / Compose 依赖），插件仍能注册页面、服务等任意能力。
 */
interface PluginArtifact

/**
 * 工具页一个入口的完整描述（toolsapp 里对应 ToolsScreen 的 ToolSpec + 导航路由）。
 *
 * 宿主拿这份描述直接生成工具页的入口 —— 插件注册了就能出现在工具页，宿主不用改代码。
 *
 * **构造器签名不要动**：插件制品（dex / apk）是编译期链接 :core 的，
 * 改构造参数会让已发布的插件制品在宿主里 NoSuchMethodError 直接装不上。
 * 要加新字段请加成 [icon] 这样的属性，或走 [of] 工厂。
 */
class ToolDescriptor(
    /** 稳定 id；同一宿主实例内不允许重复，冲突时保留先注册者并记录错误。 */
    val id: String,
    val title: String,
    val subtitle: String = "",
    /** 导航路由；缺省与 [id] 相同。 */
    val route: String = id,
    /** 平台工件（如 Compose 页面工厂），由宿主解释。 */
    val artifact: PluginArtifact? = null,
) {

    /**
     * 工具页图标名。
     *
     * core 是纯 Kotlin 模块（没有 Android / Compose 依赖），放不了 ImageVector，
     * 所以这里只给**名字**，由宿主侧查自己的图标表来渲染（见宿主 ToolsScreen）。
     * 填了宿主不认识的图标名时用默认图标，不会因此注册失败。
     *
     * 为什么是属性而不是构造参数：构造参数一改，构造器签名就变，
     * 已经上架的插件制品（编译时链接的是老签名）会直接装不上。
     * 属性是加字段，不破坏已链接的调用点。
     */
    var icon: String? = null

    companion object {

        /**
         * 带图标名的工具入口工厂。
         *
         * 想要「一行写完」就用它；想复用已有的 [ToolDescriptor] 实例就直接给它的 [icon] 赋值。
         */
        fun of(
            id: String,
            title: String,
            subtitle: String = "",
            route: String = id,
            artifact: PluginArtifact? = null,
            icon: String? = null,
        ): ToolDescriptor = ToolDescriptor(id, title, subtitle, route, artifact).also { it.icon = icon }
    }
}
