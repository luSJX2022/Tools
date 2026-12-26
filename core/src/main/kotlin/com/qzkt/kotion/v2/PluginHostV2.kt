package com.qzkt.kotion.v2

import com.qzkt.kotion.PluginLogger

/**
 * v2 插件宿主：把依赖解析、生命周期状态机、事件总线串成一条链路。
 *
 * 与既有 PluginHost 的关系：既有宿主负责工具/命令/lint 的注册表，
 * v2 宿主负责“哪些插件可以加载、按什么顺序、什么阶段、失败怎么处理”。
 * 注册动作由宿主通过 setup 回调接入既有注册表。
 */
class PluginHostV2(
    private val logger: PluginLogger? = null,
    private val apiVersion: Int = 1,
    val eventBus: EventBusV2 = EventBusV2(logger = logger)
) {

    private val lifecycle = LifecycleController(logger)
    private val handles = LinkedHashMap<String, PluginHandle>()
    private val plan = ArrayList<String>()

    /**
     * 安装并解析一组插件。
     *
     * 通过依赖校验的插件进入 VALIDATED -> RESOLVED -> INSTALLED；
     * 被跳过的插件记录跳过原因与诊断信息。
     */
    fun install(specs: List<PluginSpec>): Resolution {
        val resolution = DependencyResolver.resolve(
            specs,
            apiVersion,
            AstMigrator.SUPPORTED
        )
        handles.clear()
        for (spec in specs) {
            val handle = PluginHandle(
                name = spec.name,
                version = spec.version,
                priority = spec.priority,
                astVersion = spec.astVersion,
                provides = spec.provides,
                requires = spec.requires,
                source = spec.source
            )
            val reason = resolution.skipped[spec.name]
            if (reason != null) {
                lifecycle.skip(
                    handle,
                    reason,
                    resolution.skipDetail[spec.name] ?: reason.name
                )
            } else {
                lifecycle.transition(handle, PluginPhase.VALIDATED)
                lifecycle.transition(handle, PluginPhase.RESOLVED)
                lifecycle.transition(handle, PluginPhase.INSTALLED)
            }
            handles[spec.name] = handle
        }
        plan.clear()
        plan.addAll(resolution.order)
        return resolution
    }

    /**
     * 按解析顺序激活插件。
     *
     * setup 回调里完成插件自身的注册（工具、命令、lint、事件订阅），
     * 回调抛异常时该插件进入 FAILED，其余插件继续。
     */
    fun activateAll(setup: (PluginHandle) -> Unit): List<String> {
        val activated = ArrayList<String>()
        for (name in plan) {
            val handle = handles[name] ?: continue
            if (!lifecycle.canTransition(handle.phase, PluginPhase.ACTIVE)) continue
            try {
                lifecycle.transition(handle, PluginPhase.LOADED)
                setup(handle)
                lifecycle.transition(handle, PluginPhase.ACTIVE)
                activated.add(name)
            } catch (t: Throwable) {
                lifecycle.fail(handle, "激活失败: " + (t.message ?: t.javaClass.simpleName), t)
            }
        }
        return activated
    }

    /** 按解析逆序停用全部插件，释放资源并摘除事件订阅。 */
    fun deactivateAll() {
        for (name in plan.asReversed()) {
            deactivate(name)
        }
    }

    fun deactivate(name: String): Boolean {
        val handle = handles[name] ?: return false
        if (!lifecycle.canTransition(handle.phase, PluginPhase.DEACTIVATING)) return false
        lifecycle.transition(handle, PluginPhase.DEACTIVATING, "停用中")
        handle.releaseResources()
        eventBus.removeOwner(name)
        lifecycle.transition(handle, PluginPhase.UNLOADED, "已卸载")
        return true
    }

    /** 挂起插件：释放资源但保留实例，可恢复。 */
    fun suspendPlugin(name: String): Boolean {
        val handle = handles[name] ?: return false
        val ok = lifecycle.suspendPlugin(handle)
        if (ok) eventBus.removeOwner(name)
        return ok
    }

    /** 恢复插件。 */
    fun resumePlugin(name: String): Boolean {
        val handle = handles[name] ?: return false
        return lifecycle.resumePlugin(handle)
    }

    /** 卸载安装。 */
    fun uninstall(name: String): Boolean {
        val handle = handles[name] ?: return false
        val ok = lifecycle.uninstall(handle)
        if (ok) {
            eventBus.removeOwner(name)
            handles.remove(name)
        }
        return ok
    }

    fun handle(name: String): PluginHandle? = handles[name]

    fun handles(): List<PluginHandle> = handles.values.toList()

    fun phases(): Map<String, PluginPhase> {
        val out = LinkedHashMap<String, PluginPhase>()
        for (handle in handles.values) out[handle.name] = handle.phase
        return out
    }

    fun resolutionOrder(): List<String> = plan.toList()

    fun lifecycleController(): LifecycleController = lifecycle
}
