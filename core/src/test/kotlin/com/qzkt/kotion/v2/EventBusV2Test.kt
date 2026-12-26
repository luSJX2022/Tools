package com.qzkt.kotion.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventBusV2Test {

    @Test
    fun dispatchesToAllSubscribers() {
        val bus = EventBusV2(null, null)
        var count = 0
        bus.on("tool.opened", "a") { count++ }
        bus.on("tool.*", "b") { count++ }
        bus.on("tool.**", "c") { count++ }
        val result = bus.emit("tool.opened", "host")
        assertEquals(3, result.delivered)
        assertEquals(3, count)
    }

    @Test
    fun respectsPriority() {
        val bus = EventBusV2(null, null)
        val order = ArrayList<String>()
        bus.on("x", "low") { order.add("low") }
        bus.on("x", "high", priority = 10) { order.add("high") }
        bus.emit("x", "host")
        assertEquals("high", order[0])
    }

    @Test
    fun isolatesHandlerFailure() {
        val bus = EventBusV2(null, null)
        var reached = false
        bus.on("x", "bad") { throw IllegalStateException("boom") }
        bus.on("x", "good") { reached = true }
        val result = bus.emit("x", "host")
        assertEquals(1, result.failed)
        assertTrue(reached)
    }

    @Test
    fun removesByOwner() {
        val bus = EventBusV2(null, null)
        bus.on("x", "plugin-1") { }
        assertEquals(1, bus.removeOwner("plugin-1"))
        assertEquals(0, bus.subscriberCount())
    }

    @Test
    fun stickyReplaysToLateSubscriber() {
        val bus = EventBusV2(null, null)
        bus.emitSticky("config.changed", "host", mapOf("k" to "v"))
        var seen: String? = null
        bus.on("config.changed", "late", replay = true) { seen = it.data["k"] as String? }
        assertEquals("v", seen)
    }

    @Test
    fun wildcardRules() {
        assertTrue(EventBusV2.matches("a.b", "a.b"))
        assertTrue(EventBusV2.matches("a.*", "a.b"))
        assertTrue(EventBusV2.matches("a.**", "a.b.c"))
        assertTrue(!EventBusV2.matches("a.*", "a.b.c"))
    }
}
