package com.qzkt.kotion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventBusTest {

    @Test
    fun `处理器异常被隔离，其他处理器照常执行`() {
        val logger = CollectingLogger()
        val bus = EventBus(logger)
        val ok = mutableListOf<String>()
        bus.on("坏插件", "onTest") { error("boom") }
        bus.on("好插件", "onTest") { ok += it.source }
        val ctx = bus.emit("onTest", source = "宿主")
        assertEquals(listOf("宿主"), ok)
        assertEquals("onTest", ctx.event)
        assertTrue(logger.lines.any { it.startsWith("ERROR/坏插件:") })
    }

    @Test
    fun `removeOwner 移除该插件全部订阅`() {
        val bus = EventBus(PluginLogger.NONE)
        var count = 0
        bus.on("p", "e") { count++ }
        bus.removeOwner("p")
        bus.emit("e")
        assertEquals(0, count)
    }

    @Test
    fun `无人订阅时 emit 安全返回`() {
        val bus = EventBus(PluginLogger.NONE)
        val ctx = bus.emit("onNothing", source = "x")
        assertEquals("onNothing", ctx.event)
    }
}
