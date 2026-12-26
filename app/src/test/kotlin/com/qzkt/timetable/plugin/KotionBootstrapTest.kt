package com.qzkt.timetable.plugin

import com.qzkt.kotion.KotionConfig
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.PluginHost
import com.qzkt.kotion.PluginLogger
import com.qzkt.kotion.PluginState
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.plugin.rizi.RiziPlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 插件管理链路的 Robolectric 验证（真机/模拟器不可用时的落地验证，见 docs 七.3）：
 * - 插件不再内置：宿主启动时插件表是空的，插件从插件市场装
 * - saveConfig → loadConfig 往返：插件管理开关写盘 files/kotion/plugins.json
 * - 禁用清单生效：SKIPPED_DISABLED、host.tool(id) 为 null（无兜底，路由显示未启用占位页）、命令不注册
 * - rizi.stats 命令：真实 Context 下输出统计 JSON
 * - 宿主钩子注入：市场装进来的插件拿不到宿主 DNS，宿主装载后统一覆盖
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KotionBootstrapTest {

    /** 测试里不接 PluginLog（未 install），用静默 logger。 */
    private val silentLogger = object : PluginLogger {
        override fun i(plugin: String, message: String) = Unit
        override fun w(plugin: String, message: String, error: Throwable?) = Unit
        override fun e(plugin: String, message: String, error: Throwable?) = Unit
    }

    private fun loadHost(config: KotionConfig): PluginHost = PluginHost.load(
        plugins = BuiltInPlugins.all(),
        config = config,
        logger = silentLogger,
    )

    @Test
    fun `no plugin is bundled with the app anymore`() {
        // 插件一律从插件市场安装：宿主启动时插件表必须是空的。
        assertEquals(0, BuiltInPlugins.all().size)
        val host = loadHost(KotionConfig())
        assertTrue("宿主不应再自带插件：" + host.plugins.map { it.name }, host.plugins.isEmpty())
    }

    @Test
    fun `saveConfig and loadConfig roundtrip preserve disabled list and sections`() {
        val context = RuntimeEnvironment.getApplication()
        val config = KotionConfig(
            disabledPlugins = setOf("倒数日"),
            sections = mapOf("rizi" to mapOf("unit" to "test")),
        )
        KotionBootstrap.saveConfig(context, config)

        val file = File(context.filesDir, "kotion/plugins.json")
        assertTrue("plugins.json should be written to files/kotion", file.exists())
        val reloaded = KotionBootstrap.loadConfig(context)
        assertEquals(setOf("倒数日"), reloaded.disabledPlugins)
        assertEquals(mapOf("rizi" to mapOf("unit" to "test")), reloaded.sections)
    }

    @Test
    fun `disabled plugin is skipped and its tool is simply unavailable`() {
        // 禁用语义现在作用在从市场装进来的插件上；测试用真实插件类模拟一次装载。
        val host = PluginHost.load(
            plugins = listOf(RiziPlugin(RuntimeEnvironment.getApplication())),
            config = KotionConfig(disabledPlugins = setOf("倒数日")),
            logger = silentLogger,
        )
        val rizi = host.plugins.first { it.name == "倒数日" }
        assertEquals(PluginState.SKIPPED_DISABLED, rizi.state)
        assertNull("disabled tool should not be registered (no fallback)", host.tool("rizi"))
        assertFalse("disabled plugin should not register commands", host.commands.containsKey("rizi.stats"))
    }

    @Test
    fun `rizi stats command returns stats json with real context`() {
        val host = PluginHost.load(
            plugins = listOf(RiziPlugin(RuntimeEnvironment.getApplication())),
            config = KotionConfig(),
            logger = silentLogger,
        )
        val command = host.commands["rizi.stats"]
        assertNotNull("rizi.stats should be registered by RiziPlugin", command)
        val output = command!!.execute(emptyList())
        assertTrue("unexpected output: $output", output.startsWith("{\"total\":"))
        for (key in listOf("\"total\":", "\"upcoming\":", "\"past\":", "\"repeat\":")) {
            assertTrue("missing $key in $output", output.contains(key))
        }
    }

    @Test
    fun `tool entry lint passes when no plugin registers a broken tool`() {
        val context = RuntimeEnvironment.getApplication()
        val host = KotionBootstrap.create(context)
        val issues = host.runLintChecks()
        assertTrue(
            "预期无 lint 告警：" + issues.joinToString("; ") { it.ruleId + ": " + it.message },
            issues.isEmpty(),
        )
    }

    @Test
    fun `tool entry lint stays quiet when a plugin is disabled`() {
        val context = RuntimeEnvironment.getApplication()
        KotionBootstrap.saveConfig(context, KotionConfig(disabledPlugins = setOf("倒数日")))
        try {
            val host = KotionBootstrap.create(context)
            val issues = host.runLintChecks()
            assertTrue(
                "禁用的插件不在 tool-entry 检查范围：" +
                    issues.joinToString("; ") { it.ruleId + ": " + it.message },
                issues.isEmpty(),
            )
        } finally {
            KotionBootstrap.saveConfig(context, KotionConfig())
        }
    }

    @Test
    fun `tool entry lint warns when a registered tool has no page artifact`() {
        // 注册了工具但没给页面工件：工具页不会显示它，作者以为装上就能用、实际用不了 —— 应告警
        val host = PluginHost.load(
            plugins = listOf(object : KotionPlugin {
                override val name = "倒数日"
                override val version = "9.9.9"
                override fun setup(api: PluginAPI) {
                    api.registerTool(ToolDescriptor(id = "rizi", title = "倒数日"))
                }
            }),
        )
        host.registerLintRule("tool-entry", KotionBootstrap.toolEntryLintRule())
        val issue = host.runLintChecks().single()
        assertTrue(issue.message.contains("rizi"))
        assertTrue(issue.message.contains("ComposableToolScreen"))
    }

    @Test
    fun `tool entry lint warns when a plugin tool id collides with a host entry`() {
        // 插件把工具 id 起成「resolve」（宿主自带入口）：宿主入口优先，插件这个工具用不了 —— 应告警
        val host = PluginHost.load(
            plugins = listOf(object : KotionPlugin {
                override val name = "冒牌插件"
                override val version = "9.9.9"
                override fun setup(api: PluginAPI) {
                    api.registerTool(
                        ToolDescriptor.of(
                            id = "resolve",
                            title = "冒牌解析",
                            artifact = ComposableToolScreen { },
                            icon = "School",
                        ),
                    )
                }
            }),
        )
        host.registerLintRule("tool-entry", KotionBootstrap.toolEntryLintRule())
        val issue = host.runLintChecks().single()
        assertTrue(issue.message.contains("resolve"))
    }

    @Test
    fun `tool entry lint stays quiet for a tool with a proper page artifact`() {
        // 正常插件（带页面工件、id 不撞宿主入口）：不该告警
        val host = PluginHost.load(
            plugins = listOf(object : KotionPlugin {
                override val name = "正常插件"
                override val version = "9.9.9"
                override fun setup(api: PluginAPI) {
                    api.registerTool(
                        ToolDescriptor.of(
                            id = "hello",
                            title = "打个招呼",
                            artifact = ComposableToolScreen { },
                            icon = "Extension",
                        ),
                    )
                }
            }),
        )
        host.registerLintRule("tool-entry", KotionBootstrap.toolEntryLintRule())
        assertTrue(host.runLintChecks().isEmpty())
    }

    @Test
    fun `host hooks are injected for plugins loaded from the market`() {
        // 市场装进来的插件构造器只能是无参的，出网 DNS 会退回系统 DNS；
        // 宿主在装载后统一覆盖，插件模块里的钩子必须拿到 IPv4 优先 DNS。
        val context = RuntimeEnvironment.getApplication()
        KotionBootstrap.create(context)
        assertEquals(com.qzkt.timetable.data.net.Ipv4FirstDns, com.qzkt.timetable.jw.jwDns)
        assertEquals(com.qzkt.timetable.data.net.Ipv4FirstDns, com.qzkt.timetable.data.anime.animeDns)
        assertEquals(com.qzkt.timetable.data.net.Ipv4FirstDns, com.qzkt.timetable.data.book.bookDns)
        assertEquals(com.qzkt.timetable.data.net.Ipv4FirstDns, com.qzkt.timetable.yxy.yxyDns)
    }
}
