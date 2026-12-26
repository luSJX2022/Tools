package com.qzkt.kotion

/**
 * Kotion 插件框架 —— toolsapp「框架与插件分离」重构的核心。
 *
 * :core 是纯 Kotlin 模块，不依赖 Android：插件协议、扩展点、事件、配置、加载都在这里。
 * 界面等平台能力通过 [PluginArtifact] 以不透明负载注册，由宿主 app 侧解释，
 * 所以 core 永远不需要跟随 UI 依赖升级。
 */
object Kotion {

    /**
     * 框架扩展点 API 版本（对应重构方案的 astVersion）。
     *
     * 插件用 [KotionPlugin.requiresApi] 声明需要的最低版本，宿主低于该值时插件不启用。
     * 任何破坏性变更（ToolDescriptor / PluginAPI / EventContext 的字段语义）都必须递增，
     * 并在 docs/kotion-架构.md 里补一段迁移说明。
     */
    const val API_VERSION = 1
}
