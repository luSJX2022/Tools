package com.qzkt.timetable.plugin

import android.content.Context
import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionConfig
import com.qzkt.kotion.LintRule
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginHost
import com.qzkt.kotion.PluginState
import com.qzkt.kotion.PluginLogger
import com.qzkt.timetable.cidaren.CidarenAi
import com.qzkt.timetable.data.PluginLog
import com.qzkt.timetable.data.anime.animeDns
import com.qzkt.timetable.data.anime.animeLog
import com.qzkt.timetable.data.book.bookDns
import com.qzkt.timetable.data.book.bookLog
import com.qzkt.timetable.data.net.Ipv4FirstDns
import com.qzkt.timetable.data.tools.PddExpressApi
import com.qzkt.timetable.jw.jwDns
import com.qzkt.timetable.jw.jwLog
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.ui.tools.ToolsModel
import com.qzkt.timetable.ui.tools.installKeyCheckHostLog
import com.qzkt.timetable.yxy.yxyDns
import com.qzkt.timetable.yxy.yxyLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 内置插件清单：现在是空的。
 *
 * 所有插件都从插件市场安装，不再随 App 内置。插件要能独立升级与分发，
 * 编进 APK 就等于把版本锁死在宿主上；市场装进来的插件由外置装载器
 * （ExternalPlugins）加载，工具页与插件管理页只看得到装过的那些。
 *
 * 插件模块的代码目前仍然编在宿主里（教务 / 图书 / 影视的数据层与页面被 App
 * 直接引用，倒数日小组件与四级词库的 assets 也依赖它们），但**注册与分发**
 * 走市场：插件不再内置启用，用户装完才出现。
 */
object BuiltInPlugins {
    fun all(): List<KotionPlugin> = emptyList()
}

/**
 * Kotion 框架在 toolsapp 的组装层（重构方案二里的 App Entry）：
 * core + 内置插件在这里拼装，QzApp 只需要 `KotionBootstrap.create(context)`。
 */
object KotionBootstrap {

    private val json = Json { ignoreUnknownKeys = true }

    /** 配置文件（方案五.2 配置式加载）：filesDir/kotion/plugins.json。 */
    @Serializable
    private data class PluginsConfigFile(
        val disabled: List<String> = emptyList(),
        val sections: Map<String, Map<String, String>> = emptyMap(),
    )

    fun create(context: Context): PluginHost = load(context, emitAppCreate = true)

    /** 插件管理页切换开关后整体重建宿主：禁用的插件不 setup，对应工具不可用（无旧入口兜底）。 */
    fun reload(context: Context): PluginHost {
        val host = load(context, emitAppCreate = false)
        host.emit(Events.ON_CONFIG_CHANGED, source = "插件管理", data = mapOf("from" to "reload"))
        return host
    }

    private fun load(context: Context, emitAppCreate: Boolean): PluginHost {
        // 外置（第三方）插件（方案七.1 预留的动态源）：装载失败经 recordPreloadFailures 进插件管理页
        val external = ExternalPlugins.load(context)
        val logger = pluginLogLogger()
        val host = PluginHost.load(
            plugins = BuiltInPlugins.all() + external.plugins,
            config = loadConfig(context),
            logger = logger,
        )
        // 装载之后再写钩子：插件 setup 里写的是它自己的默认值（系统 DNS），
        // 市场装进来的插件构造器拿不到宿主实例。宿主写一遍，出网才仍是 IPv4 优先、
        // 日志才仍进框架日志（tag=插件名）。
        installHostHooks(logger)
        if (external.failures.isNotEmpty()) host.recordPreloadFailures(external.failures)
        if (external.plugins.isNotEmpty()) host.markExternalPlugins(external.plugins.map { it.name })
        // 方案七.4：lint 校验（create / reload 各跑一次，告警进 PluginLog 与插件管理页错误列表）
        host.registerLintRule("tool-entry", toolEntryLintRule())
        host.runLintChecks()
        if (emitAppCreate) host.emit(Events.ON_APP_CREATE, source = "QzApp")
        return host
    }

    /**
     * 工具入口可用性 lint（方案七.4 的第一条真实规则，语义随「工具页动态化」调整）：
     *
     * 工具页的入口现在完全由插件注册表生成 —— 插件注册了带页面工件的具，
     * 工具页就出它的入口，宿主不为它写任何代码。所以检查点从「路由在不在」
     * 变成「注册的工具能不能在工具页用起来」：
     *
     * 1. 注册了工具但没给页面工件（artifact 不是 ComposableToolScreen）：
     *    工具页不会出它的入口（宿主只显示有页面工件的工具），
     *    作者以为装上就能用、实际用不了 —— 值得告警。
     * 2. 工具 id 与宿主自带入口重名（链接解析 / 影视）：
     *    宿主入口优先，插件这个工具会被工具页丢掉 —— 值得告警。
     *
     * SKIPPED_DISABLED / FAILED 的插件不 setup、不注册，不在检查范围。
     */
    internal fun toolEntryLintRule(): LintRule = LintRule { host ->
        val problems = mutableListOf<String>()
        for (tool in host.tools) {
            if (tool.artifact !is ComposableToolScreen) {
                problems += "${tool.id}（注册了工具但没给 ComposableToolScreen 页面工件，工具页不会显示它）"
            }
            if (tool.id in ToolsModel.HOST_TOOL_KEYS) {
                problems += "${tool.id}（与宿主自带入口重名，工具页保留宿主入口，插件这个工具不会显示）"
            }
        }
        if (problems.isEmpty()) return@LintRule null
        "以下工具入口在工具页用不起来：" + problems.joinToString("、")
    }

    /** 把当前插件配置写回 filesDir/kotion/plugins.json（禁用清单 + 命名空间）；失败静默，下次启动仍按旧配置。 */
    fun saveConfig(context: Context, config: KotionConfig) {
        runCatching {
            val dir = File(context.filesDir, "kotion")
            dir.mkdirs()
            File(dir, "plugins.json").writeText(
                json.encodeToString(
                    PluginsConfigFile.serializer(),
                    PluginsConfigFile(disabled = config.disabledPlugins.toList(), sections = config.sections),
                ),
            )
        }
    }

    /**
     * 读取插件配置；文件缺失或损坏都退回默认值（方案八.3：配置校验 + 默认值合并）。
     * 可选文件格式：
     * ```json
     * {"disabled": ["倒数日"], "sections": {"rizi": {"key": "value"}}}
     * ```
     */
    fun loadConfig(context: Context): KotionConfig {
        val file = File(context.filesDir, "kotion/plugins.json")
        if (!file.exists()) return KotionConfig()
        val decoded = runCatching {
            json.decodeFromString(PluginsConfigFile.serializer(), file.readText())
        }.getOrNull() ?: return KotionConfig()
        return KotionConfig(
            disabledPlugins = decoded.disabled.toSet(),
            sections = decoded.sections,
        )
    }

    /**
     * 把宿主的出网 DNS 与日志出口写进各插件模块的钩子。
     *
     * 这些钩子以前是在插件 setup() 里接的（内置插件加载时自然接上）。插件改成
     * 从市场安装后，setup 由外置装载器触发，构造器只能是无参的，拿不到宿主的
     * DNS 与日志实现，于是功能会悄悄退化（出网退回系统 DNS、日志不进框架）。
     * 宿主在装载完成后统一覆盖一次，两种加载方式的行为就一致了。
     */
    private fun installHostHooks(logger: PluginLogger) {
        fun hook(tag: String): (String, String, Throwable?) -> Unit = { level, message, error ->
            when (level) {
                "WARN" -> logger.w(tag, message, error)
                "ERROR" -> logger.e(tag, message, error)
                else -> logger.i(tag, message)
            }
        }

        jwDns = Ipv4FirstDns
        jwLog = hook("教务")
        animeDns = Ipv4FirstDns
        animeLog = hook("影视")
        bookDns = Ipv4FirstDns
        bookLog = hook("图书")
        yxyDns = Ipv4FirstDns
        yxyLog = hook("易校园")
        CidarenAi.dns = Ipv4FirstDns
        CidarenAi.log = hook("四级词库")
        PddExpressApi.dns = Ipv4FirstDns
        PddExpressApi.log = hook("快递信息")
        installKeyCheckHostLog { message -> logger.i("密钥守护", message) }
    }

    /** 把 core 的日志出口接到 PluginLog（按插件名 tag，设置里的日志页可筛）。 */
    private fun pluginLogLogger(): PluginLogger = object : PluginLogger {
        override fun i(plugin: String, message: String) = PluginLog.i(plugin, message)
        override fun w(plugin: String, message: String, error: Throwable?) = PluginLog.w(plugin, message, error)
        override fun e(plugin: String, message: String, error: Throwable?) = PluginLog.e(plugin, message, error)
    }
}
