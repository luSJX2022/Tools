package com.qzkt.kotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakePlugin(
    override val name: String,
    override val version: String = "1.0.0",
    override val dependsOn: List<String> = emptyList(),
    override val priority: Int = 0,
    override val requiresApi: Int = 1,
    private val onSetup: (PluginAPI) -> Unit = {},
) : KotionPlugin {
    override fun setup(api: PluginAPI) = onSetup(api)
}

class PluginHostTest {

    @Test
    fun `加载顺序按依赖拓扑排序，与声明顺序无关`() {
        val a = FakePlugin("a")
        val b = FakePlugin("b", dependsOn = listOf("a"))
        val c = FakePlugin("c", dependsOn = listOf("b"))
        val host = PluginHost.load(listOf(c, b, a))
        assertEquals(
            listOf("a", "b", "c"),
            host.plugins.filter { it.state == PluginState.LOADED }.map { it.name },
        )
    }

    @Test
    fun `同层按优先级加载，同优先级按声明顺序`() {
        val low = FakePlugin("low", priority = 0)
        val high = FakePlugin("high", priority = 10)
        val highLater = FakePlugin("high-later", priority = 10)
        val host = PluginHost.load(listOf(low, high, highLater))
        assertEquals(listOf("high", "high-later", "low"), host.plugins.map { it.name })
    }

    @Test
    fun `依赖缺失的插件不加载并记录错误，宿主不崩`() {
        val ok = FakePlugin("ok")
        val broken = FakePlugin("broken", dependsOn = listOf("不存在的插件"))
        val host = PluginHost.load(listOf(broken, ok))
        assertEquals(listOf("ok"), host.plugins.filter { it.state == PluginState.LOADED }.map { it.name })
        val error = host.pluginErrors.single { it.plugin == "broken" }
        assertTrue(error.message.contains("依赖未满足"))
    }

    @Test
    fun `依赖成环的插件都不加载`() {
        val x = FakePlugin("x", dependsOn = listOf("y"))
        val y = FakePlugin("y", dependsOn = listOf("x"))
        val host = PluginHost.load(listOf(x, y))
        assertEquals(0, host.plugins.count { it.state == PluginState.LOADED })
        assertEquals(2, host.pluginErrors.size)
    }

    @Test
    fun `v2 解析器开关打开时依赖缺失给出明确原因`() {
        val ok = FakePlugin("ok")
        val broken = FakePlugin("broken", dependsOn = listOf("不存在的插件"))
        val host = PluginHost.load(
            listOf(broken, ok),
            config = KotionConfig(useV2Resolver = true),
        )
        // 可加载的照常加载
        assertEquals(listOf("ok"), host.plugins.filter { it.state == PluginState.LOADED }.map { it.name })
        // 缺失依赖的插件被跳过，且错误里有原因（v1 是「依赖未满足」，v2 是解析器的措辞）
        val failed = host.plugins.single { it.name == "broken" }
        assertEquals(PluginState.FAILED, failed.state)
        assertTrue(
            "v2 解析器应记录缺失依赖的原因，实际：" + failed.message,
            failed.message.contains("不存在的插件") || failed.message.contains("依赖"),
        )
    }

    @Test
    fun `v2 解析器开关默认关闭，行为与 v1 一致`() {
        val ok = FakePlugin("ok")
        val broken = FakePlugin("broken", dependsOn = listOf("不存在的插件"))
        val host = PluginHost.load(listOf(broken, ok))
        assertEquals(listOf("ok"), host.plugins.filter { it.state == PluginState.LOADED }.map { it.name })
        assertTrue(host.pluginErrors.any { it.plugin == "broken" && it.message.contains("依赖未满足") })
    }

    @Test
    fun `v2 解析器下的加载顺序同样按依赖拓扑`() {
        val a = FakePlugin("a")
        val b = FakePlugin("b", dependsOn = listOf("a"))
        val c = FakePlugin("c", dependsOn = listOf("b"))
        val host = PluginHost.load(
            listOf(c, b, a),
            config = KotionConfig(useV2Resolver = true),
        )
        assertEquals(
            listOf("a", "b", "c"),
            host.plugins.filter { it.state == PluginState.LOADED }.map { it.name },
        )
    }

    @Test
    fun `setup 抛异常只停用自己并回滚注册`() {
        val good = FakePlugin("good", onSetup = { it.registerTool(ToolDescriptor(id = "good-tool", title = "好的")) })
        val bad = FakePlugin("bad", onSetup = {
            it.registerTool(ToolDescriptor(id = "bad-tool", title = "坏的"))
            it.on(Events.ON_TOOL_OPEN) { }
            throw IllegalStateException("爆炸了")
        })
        val host = PluginHost.load(listOf(bad, good))
        // bad 的注册被回滚，good 不受影响。
        assertEquals(listOf("good-tool"), host.tools.map { it.id })
        val failed = host.plugins.single { it.name == "bad" }
        assertEquals(PluginState.FAILED, failed.state)
        assertNotNull(host.pluginErrors.single { it.plugin == "bad" }.cause)
    }

    @Test
    fun `禁用的插件被跳过，不注册任何东西`() {
        val a = FakePlugin("a", onSetup = { it.registerTool(ToolDescriptor(id = "t", title = "T")) })
        val host = PluginHost.load(listOf(a), config = KotionConfig(disabledPlugins = setOf("a")))
        val info = host.plugins.single()
        assertEquals(PluginState.SKIPPED_DISABLED, info.state)
        assertTrue(host.tools.isEmpty())
    }

    @Test
    fun `API 版本门槛：requiresApi 高于宿主则不启用`() {
        val future = FakePlugin("future", requiresApi = Kotion.API_VERSION + 1)
        val host = PluginHost.load(listOf(future))
        assertEquals(PluginState.SKIPPED_API_VERSION, host.plugins.single().state)
    }

    @Test
    fun `重复注册同 id 工具保留先到者并记录错误`() {
        val first = FakePlugin("first", onSetup = { it.registerTool(ToolDescriptor(id = "t", title = "先")) })
        val second = FakePlugin("second", onSetup = { it.registerTool(ToolDescriptor(id = "t", title = "后")) })
        val host = PluginHost.load(listOf(first, second))
        assertEquals("先", host.tool("t")?.title)
        assertTrue(host.pluginErrors.any { it.plugin == "second" && it.phase == "registerTool" })
    }

    @Test
    fun `工具注册会广播 ON_TOOL_REGISTERED 事件`() {
        val received = mutableListOf<String>()
        val plugin = FakePlugin("p", onSetup = {
            it.on(Events.ON_TOOL_REGISTERED) { ctx -> received += ctx.data["toolId"] as String }
            it.registerTool(ToolDescriptor(id = "t", title = "T"))
        })
        PluginHost.load(listOf(plugin))
        assertEquals(listOf("t"), received)
    }

    @Test
    fun `宿主级别广播事件给全部订阅者`() {
        val got = mutableListOf<String>()
        val plugin = FakePlugin("p", onSetup = { it.on(Events.ON_APP_CREATE) { got += it.source } })
        val host = PluginHost.load(listOf(plugin))
        host.emit(Events.ON_APP_CREATE, source = "QzApp")
        assertEquals(listOf("QzApp"), got)
    }

    @Test
    fun `命令注册与查询`() {
        val plugin = FakePlugin("p", onSetup = { it.registerCommand("ping") { "pong:${it.size}" } })
        val host = PluginHost.load(listOf(plugin))
        assertEquals("pong:2", host.commands["ping"]?.execute(listOf("a", "b")))
    }

    @Test
    fun `apiVersion 暴露宿主版本`() {
        var seen = 0
        val plugin = FakePlugin("p", onSetup = { seen = it.apiVersion })
        PluginHost.load(listOf(plugin))
        assertEquals(Kotion.API_VERSION, seen)
    }

    @Test
    fun `插件日志自动带插件名`() {
        val logger = CollectingLogger()
        val plugin = FakePlugin("倒数日", onSetup = { it.logger.i("", "加载中") })
        PluginHost.load(listOf(plugin), logger = logger)
        assertTrue(logger.lines.contains("INFO/倒数日: 加载中"))
    }

    @Test
    fun `外置预载失败并入 pluginErrors 并补 FAILED 加载记录`() {
        val host = PluginHost.load(emptyList())
        host.recordPreloadFailures(listOf(PluginError("外置A", "外置插件", "清单损坏，跳过")))
        val info = host.plugins.single { it.name == "外置A" }
        assertEquals(PluginState.FAILED, info.state)
        assertEquals("未知", info.version)
        assertTrue(host.pluginErrors.any { it.plugin == "外置A" && it.phase == "外置插件" })
    }

    @Test
    fun `预载失败同名去重：不覆盖已有记录只追加错误`() {
        val host = PluginHost.load(listOf(FakePlugin("p")))
        host.recordPreloadFailures(
            listOf(
                PluginError("p", "外置插件", "第一次"),
                PluginError("p", "外置插件", "第二次"),
            ),
        )
        // 已有 LOADED 记录不被 FAILED 覆盖；错误两条都保留。
        assertEquals(PluginState.LOADED, host.plugins.single { it.name == "p" }.state)
        assertEquals(2, host.pluginErrors.count { it.plugin == "p" && it.phase == "外置插件" })
    }

    @Test
    fun `markExternalPlugins 给匹配的插件打外置标记`() {
        val host = PluginHost.load(listOf(FakePlugin("内置")))
        host.recordPreloadFailures(listOf(PluginError("外置A", "外置插件", "清单损坏")))
        host.markExternalPlugins(listOf("内置", "外置A", "不存在的名字"))
        assertTrue(host.plugins.first { it.name == "内置" }.external)
        assertTrue(host.plugins.first { it.name == "外置A" }.external)
    }

    @Test
    fun `默认装载的插件不带外置标记`() {
        val host = PluginHost.load(listOf(FakePlugin("a")))
        assertFalse(host.plugins.single().external)
    }

    @Test
    fun `后加载成功的插件广播 ON_PLUGIN_LOADED 给先注册的订阅者`() {
        val versions = mutableListOf<Pair<String, String>>()
        // priority 高 → 先加载并订阅；late 后加载成功时广播，listener 应收到。
        val listener = FakePlugin("listener", priority = 1, onSetup = { api ->
            api.on(Events.ON_PLUGIN_LOADED) { ctx ->
                versions += ctx.source to (ctx.data["version"] as String)
            }
        })
        val late = FakePlugin("late", version = "2.0.0")
        val host = PluginHost.load(listOf(late, listener))
        assertTrue(versions.contains("late" to "2.0.0"))
        assertEquals(2, host.plugins.count { it.state == PluginState.LOADED })
    }
}
