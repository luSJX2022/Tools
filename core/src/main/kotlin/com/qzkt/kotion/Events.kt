package com.qzkt.kotion

/**
 * 框架生命周期事件（对应重构方案四的事件机制）。
 *
 * 方案里的 onParseStart / onTransform / onRender / onValidate / onExport 是文档工具
 * 的管线阶段事件；toolsapp 没有 AST 管线，等价物是下面这组应用生命周期事件，
 * 事件名保持 onXxx 风格，插件用 `api.on(Events.ON_TOOL_OPEN) { ... }` 订阅。
 */
object Events {

    /** 宿主启动完成、全部插件 setup 结束后广播一次。 */
    const val ON_APP_CREATE = "onAppCreate"

    /** 一个插件 setup 成功后广播。data: version */
    const val ON_PLUGIN_LOADED = "onPluginLoaded"

    /** 一个工具入口注册后广播。data: toolId */
    const val ON_TOOL_REGISTERED = "onToolRegistered"

    /** 用户打开某个工具入口时广播。data: toolId */
    const val ON_TOOL_OPEN = "onToolOpen"

    /** 配置重新加载后广播（data: source 来源）。 */
    const val ON_CONFIG_CHANGED = "onConfigChanged"
}

/** 事件回调收到的上下文，只读：处理器不应假设自己能修改宿主状态。 */
class EventContext(
    val event: String,
    /** 触发事件的插件名或宿主标记（如 "导航"）。 */
    val source: String,
    /** 事件附带数据。 */
    val data: Map<String, Any?> = emptyMap(),
)
