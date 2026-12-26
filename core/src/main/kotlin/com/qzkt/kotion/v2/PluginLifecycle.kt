package com.qzkt.kotion.v2

import com.qzkt.kotion.PluginLogger

/**
 * 插件生命周期阶段。
 *
 * DISCOVERED -> VALIDATED -> RESOLVED -> INSTALLED -> LOADED -> ACTIVE
 * ACTIVE <-> SUSPENDED，ACTIVE/SUSPENDED -> DEACTIVATING -> UNLOADED -> UNINSTALLED
 * FAILED / SKIPPED 可回到 DISCOVERED 重试。
 */
enum class PluginPhase {
    DISCOVERED,
    VALIDATED,
    RESOLVED,
    INSTALLED,
    LOADED,
    ACTIVE,
    SUSPENDED,
    DEACTIVATING,
    UNLOADED,
    UNINSTALLED,
    FAILED,
    SKIPPED
}

/** 生命周期钩子，默认全部空实现，插件按需覆写。 */
interface PluginLifecycleHooks {
    fun onInstall(handle: PluginHandle) {}
    fun onActivate(handle: PluginHandle) {}
    fun onDeactivate(handle: PluginHandle) {}
    fun onUnload(handle: PluginHandle) {}
}

/** 插件的运行期句柄。 */
data class PluginHandle(
    val name: String,
    val version: String = "0.0.0",
    val priority: Int = 0,
    val astVersion: Int = 2,
    val provides: List<CapabilitySpec> = emptyList(),
    val requires: List<CapabilityRequirement> = emptyList(),
    val source: String = "",
    var phase: PluginPhase = PluginPhase.DISCOVERED,
    var message: String = "",
    var failure: Throwable? = null
) {
    /**
     * 插件在宿主里注册的资源（工具、命令、lint 规则、事件订阅）。
     * 停用时按注册逆序释放，避免残留。
     */
    val resources: MutableList<() -> Unit> = ArrayList()

    fun releaseResources() {
        for (i in resources.indices.reversed()) {
            try {
                resources[i].invoke()
            } catch (t: Throwable) {
                // 释放失败不应阻断其余资源回收
            }
        }
        resources.clear()
    }
}

/** 非法的生命周期迁移。 */
class IllegalPhaseTransitionException(
    val from: PluginPhase,
    val to: PluginPhase
) : IllegalStateException("非法生命周期迁移: " + from + " -> " + to)

/**
 * 生命周期状态机：集中定义允许的阶段迁移，并记录每次迁移的原因。
 */
class LifecycleController(private val logger: PluginLogger? = null) {

    private val allowed: Map<PluginPhase, Set<PluginPhase>> = mapOf(
        PluginPhase.DISCOVERED to setOf(
            PluginPhase.VALIDATED, PluginPhase.FAILED, PluginPhase.SKIPPED
        ),
        PluginPhase.VALIDATED to setOf(
            PluginPhase.RESOLVED, PluginPhase.FAILED, PluginPhase.SKIPPED
        ),
        PluginPhase.RESOLVED to setOf(
            PluginPhase.INSTALLED, PluginPhase.FAILED, PluginPhase.SKIPPED
        ),
        PluginPhase.INSTALLED to setOf(
            PluginPhase.LOADED, PluginPhase.FAILED, PluginPhase.UNINSTALLED
        ),
        PluginPhase.LOADED to setOf(
            PluginPhase.ACTIVE, PluginPhase.FAILED, PluginPhase.DEACTIVATING
        ),
        PluginPhase.ACTIVE to setOf(
            PluginPhase.SUSPENDED, PluginPhase.DEACTIVATING, PluginPhase.FAILED
        ),
        PluginPhase.SUSPENDED to setOf(
            PluginPhase.ACTIVE, PluginPhase.DEACTIVATING, PluginPhase.FAILED
        ),
        PluginPhase.DEACTIVATING to setOf(PluginPhase.UNLOADED, PluginPhase.FAILED),
        PluginPhase.UNLOADED to setOf(
            PluginPhase.ACTIVE, PluginPhase.INSTALLED, PluginPhase.UNINSTALLED
        ),
        PluginPhase.UNINSTALLED to emptySet(),
        PluginPhase.FAILED to setOf(PluginPhase.DISCOVERED),
        PluginPhase.SKIPPED to setOf(PluginPhase.DISCOVERED)
    )

    fun canTransition(from: PluginPhase, to: PluginPhase): Boolean =
        allowed[from]?.contains(to) == true

    /**
     * 执行一次阶段迁移。非法迁移抛 IllegalPhaseTransitionException，
     * 避免插件进入半初始化状态后继续被使用。
     */
    fun transition(handle: PluginHandle, to: PluginPhase, message: String = ""): Boolean {
        if (handle.phase == to) return true
        if (!canTransition(handle.phase, to)) {
            throw IllegalPhaseTransitionException(handle.phase, to)
        }
        val from = handle.phase
        handle.phase = to
        if (message.isNotEmpty()) handle.message = message
        logger?.i(
            "插件 " + handle.name + " 生命周期 " + from + " -> " + to,
            "kotion.lifecycle"
        )
        return true
    }

    fun fail(handle: PluginHandle, message: String, cause: Throwable? = null): Boolean {
        handle.message = message
        handle.failure = cause
        if (!canTransition(handle.phase, PluginPhase.FAILED)) {
            handle.phase = PluginPhase.FAILED
            return false
        }
        return transition(handle, PluginPhase.FAILED, message)
    }

    fun skip(handle: PluginHandle, reason: SkipReason, message: String): Boolean {
        handle.message = reason.name + ": " + message
        if (!canTransition(handle.phase, PluginPhase.SKIPPED)) {
            handle.phase = PluginPhase.SKIPPED
            return false
        }
        return transition(handle, PluginPhase.SKIPPED, handle.message)
    }

    /** 挂起：释放资源但保留实例，可恢复。 */
    fun suspendPlugin(handle: PluginHandle): Boolean {
        if (!canTransition(handle.phase, PluginPhase.SUSPENDED)) return false
        handle.releaseResources()
        return transition(handle, PluginPhase.SUSPENDED, "已挂起")
    }

    /** 恢复：从挂起状态回到激活态。 */
    fun resumePlugin(handle: PluginHandle): Boolean {
        if (!canTransition(handle.phase, PluginPhase.ACTIVE)) return false
        return transition(handle, PluginPhase.ACTIVE, "已恢复")
    }

    /** 停用：ACTIVE/SUSPENDED -> DEACTIVATING -> UNLOADED。 */
    fun deactivate(handle: PluginHandle): Boolean {
        if (!canTransition(handle.phase, PluginPhase.DEACTIVATING)) return false
        transition(handle, PluginPhase.DEACTIVATING, "停用中")
        handle.releaseResources()
        return transition(handle, PluginPhase.UNLOADED, "已卸载")
    }

    /** 卸载：UNLOADED -> UNINSTALLED。 */
    fun uninstall(handle: PluginHandle): Boolean {
        if (!canTransition(handle.phase, PluginPhase.UNINSTALLED)) return false
        handle.releaseResources()
        return transition(handle, PluginPhase.UNINSTALLED, "已卸载安装")
    }

    /** 重置到初始态，用于重试。 */
    fun reset(handle: PluginHandle): Boolean {
        if (!canTransition(handle.phase, PluginPhase.DISCOVERED)) return false
        handle.failure = null
        handle.message = ""
        return transition(handle, PluginPhase.DISCOVERED, "重置")
    }
}
