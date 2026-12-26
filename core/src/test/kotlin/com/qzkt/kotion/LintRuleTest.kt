package com.qzkt.kotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 方案七.4：lint 校验扩展点（registerLintRule / runLintChecks）的行为测试。 */
class LintRuleTest {

    @Test
    fun `passing rule produces no issues`() {
        val host = PluginHost.load(plugins = emptyList())
        host.registerLintRule("ok") { null }
        assertTrue(host.runLintChecks().isEmpty())
    }

    @Test
    fun `failing rule surfaces as issue and plugin error`() {
        val host = PluginHost.load(plugins = emptyList())
        host.registerLintRule("broken") { "配置不对" }
        val issues = host.runLintChecks()
        assertEquals(1, issues.size)
        assertEquals("broken", issues[0].ruleId)
        assertEquals("配置不对", issues[0].message)
        assertTrue(
            host.pluginErrors.any { it.phase == "lint:broken" && it.message == "配置不对" },
        )
    }

    @Test
    fun `rule exception is isolated as an issue and other rules still run`() {
        val host = PluginHost.load(plugins = emptyList())
        host.registerLintRule("throws") { error("boom") }
        host.registerLintRule("ok") { null }
        val issues = host.runLintChecks()
        assertEquals(1, issues.size)
        assertEquals("throws", issues[0].ruleId)
        assertTrue(issues[0].message.contains("boom"))
    }

    @Test
    fun `duplicate rule id keeps the first registration`() {
        val host = PluginHost.load(plugins = emptyList())
        host.registerLintRule("dup") { null }
        host.registerLintRule("dup") { "second" }
        assertTrue(host.runLintChecks().isEmpty())
        assertTrue(host.pluginErrors.any { it.phase == "registerLintRule" })
    }

    @Test
    fun `plugin registered rule runs on host`() {
        val host = PluginHost.load(
            plugins = listOf(object : KotionPlugin {
                override val name = "linted"
                override val version = "1.0.0"
                override fun setup(api: PluginAPI) {
                    api.registerLintRule("from-plugin") { h ->
                        if (h.commands.isEmpty()) "还没有命令" else null
                    }
                }
            }),
        )
        val issues = host.runLintChecks()
        assertEquals(1, issues.size)
        assertEquals("还没有命令", issues[0].message)
    }

    @Test
    fun `rule can inspect registered tools`() {
        val host = PluginHost.load(
            plugins = listOf(object : KotionPlugin {
                override val name = "with-tool"
                override val version = "1.0.0"
                override fun setup(api: PluginAPI) {
                    api.registerTool(ToolDescriptor(id = "demo", title = "示例"))
                    api.registerLintRule("tool-check") { h ->
                        if (h.tool("demo") == null) "工具丢了" else null
                    }
                }
            }),
        )
        assertNull(host.runLintChecks().firstOrNull()?.message)
    }
}
