package com.qzkt.kotion.v2

import com.qzkt.kotion.PluginLogger
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong

/** 一次事件投递的上下文。 */
data class EventContext(
    val event: String,
    val source: String,
    val data: Map<String, Any?> = emptyMap()
)

/** 一次投递的结果。 */
data class EmitResult(
    val delivered: Int = 0,
    val failed: Int = 0,
    val cancelled: Int = 0
) {
    val ok: Boolean get() = failed == 0
}

/**
 * 插件事件总线。
 *
 * 相对既有 EventBus 的增强：
 *  - 订阅带 owner，插件停用时按 owner 一次性摘除；
 *  - 支持通配订阅，* 匹配一段，** 匹配剩余多段；
 *  - 支持优先级，优先级高的先收到；
 *  - 处理器异常被隔离，单个插件出错不影响其他订阅者；
 *  - 可选异步投递（Executor），同步模式下顺序确定；
 *  - 支持 sticky 事件，新订阅者可立即拿到最后一次值。
 */
class EventBusV2(
    private val logger: PluginLogger? = null,
    private val executor: Executor? = null
) {

    private class Handler(
        val owner: String,
        val pattern: String,
        val priority: Int,
        val seq: Long,
        val action: (EventContext) -> Unit
    )

    private val handlers = CopyOnWriteArrayList<Handler>()
    private val sequence = AtomicLong(0L)
    private val sticky = ConcurrentHashMap<String, EventContext>()

    /** 注册订阅。owner 用于生命周期回收，priority 越大越先收到。 */
    fun on(
        event: String,
        owner: String,
        priority: Int = 0,
        replay: Boolean = false,
        action: (EventContext) -> Unit
    ) {
        val handler = Handler(owner, event, priority, sequence.getAndIncrement(), action)
        handlers.add(handler)
        if (replay) {
            val cached = sticky[event]
            if (cached != null) {
                try {
                    action(cached)
                } catch (t: Throwable) {
                    logger?.e("事件回放失败: " + event, "kotion.events", t)
                }
            }
        }
    }

    /** 投递事件。配置了 executor 时为异步投递。 */
    fun emit(
        event: String,
        source: String,
        data: Map<String, Any?> = emptyMap()
    ): EmitResult {
        val context = EventContext(event, source, data)
        val pool = executor
        if (pool != null) {
            pool.execute { dispatch(context) }
            return EmitResult(0, 0, 0)
        }
        return dispatch(context)
    }

    /** 投递并记住最后一次值，后续 replay 订阅可立即拿到。 */
    fun emitSticky(
        event: String,
        source: String,
        data: Map<String, Any?> = emptyMap()
    ): EmitResult {
        val context = EventContext(event, source, data)
        sticky[event] = context
        return dispatch(context)
    }

    /** 摘除某个 owner 的全部订阅，返回摘除数量。 */
    fun removeOwner(owner: String): Int {
        val before = handlers.size
        handlers.removeAll { it.owner == owner }
        return before - handlers.size
    }

    fun subscriberCount(): Int = handlers.size

    fun clear() {
        handlers.clear()
        sticky.clear()
    }

    private fun dispatch(context: EventContext): EmitResult {
        val matched = handlers
            .filter { matches(it.pattern, context.event) }
            .sortedWith(compareByDescending<Handler> { it.priority }.thenBy { it.seq })
        var delivered = 0
        var failed = 0
        for (handler in matched) {
            try {
                handler.action(context)
                delivered++
            } catch (t: Throwable) {
                failed++
                logger?.e(
                    "事件处理异常: " + context.event + " owner=" + handler.owner,
                    "kotion.events",
                    t
                )
            }
        }
        return EmitResult(delivered, failed, 0)
    }

    companion object {
        /**
         * 通配匹配规则：
         *  - 完全相等直接命中；
         *  - "*" 匹配一段（a.* 匹配 a.b，不匹配 a.b.c）；
         *  - "**" 匹配剩余多段且只能出现在最后一段（a.** 匹配 a.b.c）。
         */
        fun matches(pattern: String, event: String): Boolean {
            if (pattern == event) return true
            if (!pattern.contains("*")) return false
            val p = pattern.split('.')
            val e = event.split('.')
            var i = 0
            while (i < p.size) {
                if (i >= e.size) return false
                val segment = p[i]
                if (segment == "**") return i == p.size - 1
                if (segment != "*" && segment != e[i]) return false
                i++
            }
            return i == e.size
        }
    }
}
