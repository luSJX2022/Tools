package com.qzkt.kotion

/**
 * 命令扩展点：宿主或其他插件可按名字调用，参数与返回值都是纯文本。
 */
fun interface Command {
    fun execute(args: List<String>): String
}

/**
 * 插件扩展 API（对应重构方案三.2 的 PluginAPI）。
 *
 * 每个插件在 setup 期间拿到一个绑定到自己名字的实例：
 * - 注册的东西自动归属该插件，setup 失败会整体回滚；
 * - 日志自动带插件名 tag；
 * - 配置只暴露自己的命名空间。
 *
 * 方案里的 registerRenderer / registerTransform 在 toolsapp 里暂无对应扩展点，先不设；
 * registerLintRule 已随方案七.4 落地（宿主路由兜底一致性检查是第一条真实规则）。
 */
interface PluginAPI {

    /** 宿主框架 API 版本，见 [Kotion.API_VERSION]。 */
    val apiVersion: Int

    /** 只读配置，已限定到本插件命名空间。 */
    val config: PluginConfigView

    /** 日志出口，自动带本插件名 tag。 */
    val logger: PluginLogger

    /** 注册工具页入口 —— 本项目里插件贡献能力的"渲染器"级扩展点。 */
    fun registerTool(tool: ToolDescriptor)

    /** 注册命名命令，供宿主或其他插件按名字调用。 */
    fun registerCommand(name: String, command: Command)

    /** 注册 lint 自检规则（方案七.4）：宿主装载完成后由 [PluginHost.runLintChecks] 统一执行。 */
    fun registerLintRule(id: String, rule: LintRule)

    /** 订阅框架事件，事件名见 [Events]。 */
    fun on(event: String, handler: (EventContext) -> Unit)
}
