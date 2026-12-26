package com.qzkt.kotion

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 极简事件总线。方案八.4 的隔离原则同样适用于事件处理器：
 * 单个处理器抛异常只记日志（tag = 订阅者插件名），不影响其他处理器与宿主。
 */
class EventBus(private val logger: PluginLogger) {

    private class Handler(val owner: String, val action: (EventContext) -> Unit)

    private val handlers = ConcurrentHashMap<String, CopyOnWriteArrayList<Handler>>()

    /** [owner] 是订阅者插件名，出错时用于打日志；由 [PluginAPI.on] 自动填。 */
    fun on(owner: String, event: String, action: (EventContext) -> Unit) {
        handlers.getOrPut(event) { CopyOnWriteArrayList() }.add(Handler(owner, action))
    }

    /** 移除某个插件订阅的全部事件（setup 失败回滚时用）。 */
    fun removeOwner(owner: String) {
        for (list in handlers.values) {
            list.removeAll { it.owner == owner }
        }
    }

    fun emit(event: String, source: String = "", data: Map<String, Any?> = emptyMap()): EventContext {
        val ctx = EventContext(event = event, source = source, data = data)
        for (handler in handlers[event].orEmpty()) {
            try {
                handler.action(ctx)
            } catch (t: Throwable) {
                logger.e(handler.owner, "事件「$event」处理器执行失败，已隔离", t)
            }
        }
        return ctx
    }
}
