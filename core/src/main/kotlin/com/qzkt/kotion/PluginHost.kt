package com.qzkt.kotion

import com.qzkt.kotion.v2.AstMigrator
import com.qzkt.kotion.v2.DependencyResolver
import com.qzkt.kotion.v2.DependencySpec
import com.qzkt.kotion.v2.PluginSpec
import com.qzkt.kotion.v2.SkipReason

/** 插件加载结果状态。 */
enum class PluginState {

    /** setup 成功。 */
    LOADED,

    /** 命中 [KotionConfig.disabledPlugins]，插件不 setup、不注册（宿主无旧入口兜底）。 */
    SKIPPED_DISABLED,

    /** requiresApi 高于宿主 API 版本。 */
    SKIPPED_API_VERSION,

    /** setup 抛异常或依赖不满足；其注册已被回滚。 */
    FAILED,
}

/** 一个插件在本宿主中的加载记录。 */
class PluginInfo(
    val name: String,
    val version: String,
    val priority: Int,
    val state: PluginState,
    val message: String = "",
) {
    /** 外置（第三方 dex）插件标记：宿主装载后由 [PluginHost.markExternalPlugins] 写入，管理页据此显示移除入口。 */
    var external: Boolean = false
}

/** 加载过程中记录的错误（方案八.4：错误要带插件名，可诊断、可禁用）。 */
class PluginError(
    val plugin: String,
    val phase: String,
    val message: String,
    val cause: Throwable? = null,
)

/**
 * 插件宿主：负责装载、排序、隔离与查询（方案五.3 动态加载的宿主侧实现）。
 *
 * 宿主 app 组装层用法：
 * ```
 * val kotion = PluginHost.load(plugins = BuiltInPlugins.all, config = ..., logger = ...)
 * kotion.tool("rizi")?.artifact
 * ```
 */
class PluginHost private constructor(
    val config: KotionConfig,
    private val logger: PluginLogger,
    private val eventBus: EventBus,
) {

    private val toolRegistry = LinkedHashMap<String, ToolDescriptor>()
    private val commandRegistry = LinkedHashMap<String, Command>()
    private val lintRegistry = LinkedHashMap<String, LintRule>()
    private val infos = mutableListOf<PluginInfo>()
    private val errors = mutableListOf<PluginError>()

    /** 注册成功的工具入口，按注册顺序。 */
    val tools: List<ToolDescriptor> get() = toolRegistry.values.toList()

    /** 按 id 查工具入口。 */
    fun tool(id: String): ToolDescriptor? = toolRegistry[id]

    /** 已注册的命令（只读快照）。 */
    val commands: Map<String, Command> get() = commandRegistry.toMap()

    /**
     * 注册 lint 校验规则（方案七.4）：宿主组装层与插件都可挂载；同 id 先到先得，
     * 后到的忽略并记入 [pluginErrors]。
     */
    fun registerLintRule(id: String, rule: LintRule) {
        if (lintRegistry.containsKey(id)) {
            errors += PluginError("lint", "registerLintRule", "lint 规则「$id」已被占用，本次注册被忽略")
            return
        }
        lintRegistry[id] = rule
    }

    /**
     * 跑全部 lint 规则：宿主装载 / 插件管理页重建后各跑一次，告警同时进
     * [pluginErrors] 与日志（tag = lint），供插件管理页与日志页查看。
     * 单条规则抛异常只产生一条告警，互相隔离。
     */
    fun runLintChecks(): List<LintIssue> {
        val issues = mutableListOf<LintIssue>()
        for ((id, rule) in lintRegistry) {
            val message = runCatching { rule.check(this) }
                .getOrElse { "规则执行异常：${it.message ?: it.javaClass.simpleName}" }
            if (message != null) {
                issues += LintIssue(id, message)
                errors += PluginError("lint", "lint:$id", message)
                logger.w("lint", "[$id] $message", null)
            }
        }
        return issues
    }

    /** 全部插件的加载记录（含被禁用 / 失败的）。 */
    val plugins: List<PluginInfo> get() = infos.toList()

    /** 加载与运行期错误记录。 */
    val pluginErrors: List<PluginError> get() = errors.toList()

    /**
     * 记录宿主装载之前已知的外部加载失败（如外置 dex 加载失败）：
     * 并入 [pluginErrors]，并为每个失败名字补一条 FAILED 加载记录——
     * 让插件管理页能展示「装了但没加载起来」的第三方插件及原因。
     */
    fun recordPreloadFailures(failures: List<PluginError>) {
        for (error in failures) {
            errors += error
            if (infos.none { it.name == error.plugin }) {
                infos += PluginInfo(error.plugin, "未知", 0, PluginState.FAILED, error.message)
            }
        }
    }

    /**
     * 标记外置（第三方 dex）插件：宿主装载成功后按名字写入 [PluginInfo.external]，
     * 插件管理页据此展示「移除」入口；名字对不上的直接忽略。
     */
    fun markExternalPlugins(names: Collection<String>) {
        for (info in infos) {
            if (info.name in names) info.external = true
        }
    }

    /** 广播事件给所有订阅者（处理器异常已在总线内隔离）。 */
    fun emit(event: String, source: String = "", data: Map<String, Any?> = emptyMap()) {
        eventBus.emit(event, source, data)
    }

    companion object {

        /**
         * 装载一批插件：去重 → 禁用/版本门槛 → 拓扑排序 → 逐个隔离 setup。
         * 任何插件失败都不会抛出，错误都在 [pluginErrors] 与日志里。
         */
        fun load(
            plugins: List<KotionPlugin>,
            config: KotionConfig = KotionConfig(),
            logger: PluginLogger = PluginLogger.NONE,
        ): PluginHost {
            val host = PluginHost(config, logger, EventBus(logger))
            host.install(plugins)
            return host
        }
    }

    private fun install(plugins: List<KotionPlugin>) {
        // ① 同名去重：后声明的同名插件直接忽略。
        val unique = LinkedHashMap<String, KotionPlugin>()
        for (plugin in plugins) {
            if (unique.containsKey(plugin.name)) {
                errors += PluginError(plugin.name, "注册", "插件名重复，忽略重复注册")
            } else {
                unique[plugin.name] = plugin
            }
        }

        // ② 禁用与版本门槛（方案八.1 / 八.3）。
        val active = mutableListOf<KotionPlugin>()
        for (plugin in unique.values) {
            when {
                !config.isEnabled(plugin.name) -> {
                    infos += PluginInfo(plugin.name, plugin.version, plugin.priority, PluginState.SKIPPED_DISABLED, "按配置禁用")
                    logger.i(plugin.name, "插件已按配置禁用，本次不 setup")
                }

                plugin.requiresApi > Kotion.API_VERSION -> {
                    infos += PluginInfo(
                        plugin.name, plugin.version, plugin.priority, PluginState.SKIPPED_API_VERSION,
                        "需要 API ${plugin.requiresApi}，宿主只有 ${Kotion.API_VERSION}",
                    )
                    errors += PluginError(plugin.name, "版本检查", "插件要求 API ${plugin.requiresApi} > 宿主 ${Kotion.API_VERSION}，未启用")
                }

                else -> active += plugin
            }
        }

        // ③ 加载顺序：v2 依赖解析器（可选）或 v1 拓扑排序。
        //    v2 把依赖检查从「名字存在」升级为「名字存在且版本匹配」，
        //    缺失 / 成环 / 冲突都有明确原因，不再静默失效。
        val order = if (config.useV2Resolver) {
            resolveWithV2(active)
        } else {
            topoSort(active)
        }

        // ④ 逐个 setup：失败只停用自己，并回滚它注册过的东西（方案八.4）。
        for (plugin in order) {
            val toolsBefore = toolRegistry.keys.toSet()
            val commandsBefore = commandRegistry.keys.toSet()
            val api = BoundPluginAPI(plugin.name, this)
            val failure = runCatching { plugin.setup(api) }.exceptionOrNull()
            if (failure != null) {
                toolRegistry.keys.retainAll(toolsBefore)
                commandRegistry.keys.retainAll(commandsBefore)
                eventBus.removeOwner(plugin.name)
                infos += PluginInfo(
                    plugin.name, plugin.version, plugin.priority, PluginState.FAILED,
                    failure.message ?: failure.javaClass.simpleName,
                )
                errors += PluginError(plugin.name, "setup", "插件初始化失败，已停用并回滚注册：${failure.message}", failure)
                logger.e(plugin.name, "插件初始化失败，已停用并回滚注册", failure)
                continue
            }
            infos += PluginInfo(plugin.name, plugin.version, plugin.priority, PluginState.LOADED)
            logger.i(plugin.name, "插件加载完成 v${plugin.version}")
            eventBus.emit(Events.ON_PLUGIN_LOADED, source = plugin.name, data = mapOf("version" to plugin.version))
        }
    }

    /**
     * v2 依赖解析：把插件声明映射成 [PluginSpec] 交给 [DependencyResolver]，
     * 按它给出的顺序 setup，被跳过的插件记录明确原因。
     *
     * 与 v1 [topoSort] 的差异：依赖按**名字 + 版本范围**校验，
     * 依赖缺失 / 成环 / 冲突 / 能力缺失都会被跳过并写进 [pluginErrors]，
     * 不再是「静默不生效」。
     */
    private fun resolveWithV2(plugins: List<KotionPlugin>): List<KotionPlugin> {
        val specs = plugins.map { plugin ->
            PluginSpec(
                name = plugin.name,
                version = plugin.version,
                requiresApi = plugin.requiresApi,
                priority = plugin.priority,
                enabled = true,
                // 代码内插件没有清单文件，按 v1 声明语义处理
                astVersion = 1,
                dependencies = plugin.dependsOn.map { DependencySpec(name = it) },
            )
        }
        val resolution = DependencyResolver.resolve(
            specs = specs,
            hostApiVersion = Kotion.API_VERSION,
            supportedAstVersions = AstMigrator.SUPPORTED,
        )
        val byName = plugins.associateBy { it.name }

        // 解析器给出的问题先落错误列表：宿主与插件管理页都能看到原因
        for (issue in resolution.issues) {
            if (issue.level != "error") continue
            errors += PluginError(issue.plugin, "依赖解析", issue.message)
            logger.w(issue.plugin, "依赖解析：" + issue.message, null)
        }

        // 被跳过的插件：写一条 FAILED 记录 + 明确原因（与 v1 同口径，便于管理页展示）
        for ((name, reason) in resolution.skipped) {
            val plugin = byName[name] ?: continue
            val detail = resolution.skipDetail[name] ?: reason.name
            infos += PluginInfo(plugin.name, plugin.version, plugin.priority, PluginState.FAILED, detail)
            if (reason != SkipReason.DISABLED && reason != SkipReason.API_VERSION) {
                errors += PluginError(plugin.name, "依赖解析", "插件未加载：" + detail)
                logger.e(plugin.name, "插件未加载：" + detail)
            }
        }

        return resolution.order.mapNotNull { byName[it] }
    }

    /**
     * Kahn 拓扑排序：同层 priority 大者先加载，同优先级按声明顺序稳定。
     * 依赖缺失或成环的插件不进入结果，错误记入 [errors]。
     */
    private fun topoSort(plugins: List<KotionPlugin>): List<KotionPlugin> {
        val byName = plugins.associateBy { it.name }
        val pending = HashMap<String, Int>()
        val dependents = HashMap<String, MutableList<KotionPlugin>>()
        for (plugin in plugins) {
            var unsatisfied = 0
            for (dep in plugin.dependsOn) {
                val target = byName[dep]
                if (target != null && target !== plugin) {
                    dependents.getOrPut(dep) { mutableListOf() }.add(plugin)
                }
                unsatisfied++ // 缺失 / 自依赖的边永远无法满足
            }
            pending[plugin.name] = unsatisfied
        }
        val ready = plugins.filter { pending[it.name] == 0 }.toMutableList()
        val ordered = mutableListOf<KotionPlugin>()
        while (ready.isNotEmpty()) {
            var best = 0
            for (i in 1 until ready.size) {
                if (ready[i].priority > ready[best].priority) best = i
            }
            val next = ready.removeAt(best)
            ordered += next
            for (child in dependents[next.name].orEmpty()) {
                val left = pending.merge(child.name, -1, Int::plus) ?: 0
                if (left == 0) ready += child
            }
        }
        val orderedNames = ordered.mapTo(mutableSetOf()) { it.name }
        for (plugin in plugins) {
            if (plugin.name in orderedNames) continue
            val missing = plugin.dependsOn.filter { it !in orderedNames }
            val why = if (missing.isEmpty()) "依赖成环" else "依赖未满足：${missing.joinToString("、")}"
            infos += PluginInfo(plugin.name, plugin.version, plugin.priority, PluginState.FAILED, why)
            errors += PluginError(plugin.name, "依赖检查", "插件未加载：$why")
            logger.e(plugin.name, "插件未加载：$why")
        }
        return ordered
    }

    /** 绑定到具体插件的 API 实现：注册归属、日志 tag、配置命名空间都在这里收口。 */
    private class BoundPluginAPI(
        private val owner: String,
        private val host: PluginHost,
    ) : PluginAPI {

        override val apiVersion: Int get() = Kotion.API_VERSION

        override val config: PluginConfigView get() = PluginConfigView(owner, host.config)

        override val logger: PluginLogger get() = ScopedLogger(owner, host.logger)

        override fun registerTool(tool: ToolDescriptor) {
            if (host.toolRegistry.containsKey(tool.id)) {
                host.errors += PluginError(owner, "registerTool", "工具 id「${tool.id}」已被占用，本次注册被忽略")
                return
            }
            host.toolRegistry[tool.id] = tool
            host.eventBus.emit(Events.ON_TOOL_REGISTERED, source = owner, data = mapOf("toolId" to tool.id))
        }

        override fun registerCommand(name: String, command: Command) {
            if (host.commandRegistry.containsKey(name)) {
                host.errors += PluginError(owner, "registerCommand", "命令「$name」已被占用，本次注册被忽略")
                return
            }
            host.commandRegistry[name] = command
        }

        override fun registerLintRule(id: String, rule: LintRule) {
            host.registerLintRule(id, rule)
        }

        override fun on(event: String, handler: (EventContext) -> Unit) {
            host.eventBus.on(owner, event, handler)
        }
    }

    /** 给日志出口补上插件名 tag：插件侧调 api.logger.i("", "...") 也会落到自己名下。 */
    private class ScopedLogger(private val owner: String, private val delegate: PluginLogger) : PluginLogger {
        override fun i(plugin: String, message: String) = delegate.i(plugin.ifBlank { owner }, message)
        override fun w(plugin: String, message: String, error: Throwable?) = delegate.w(plugin.ifBlank { owner }, message, error)
        override fun e(plugin: String, message: String, error: Throwable?) = delegate.e(plugin.ifBlank { owner }, message, error)
    }
}
