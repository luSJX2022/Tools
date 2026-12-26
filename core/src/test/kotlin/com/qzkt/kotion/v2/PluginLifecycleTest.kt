package com.qzkt.kotion.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginLifecycleTest {

    @Test
    fun followsHappyPath() {
        val controller = LifecycleController(null)
        val handle = PluginHandle(name = "demo")
        assertEquals(PluginPhase.DISCOVERED, handle.phase)
        controller.transition(handle, PluginPhase.VALIDATED)
        controller.transition(handle, PluginPhase.RESOLVED)
        controller.transition(handle, PluginPhase.INSTALLED)
        controller.transition(handle, PluginPhase.LOADED)
        controller.transition(handle, PluginPhase.ACTIVE)
        assertEquals(PluginPhase.ACTIVE, handle.phase)
    }

    @Test
    fun rejectsIllegalTransition() {
        val controller = LifecycleController(null)
        val handle = PluginHandle(name = "demo")
        var failed = false
        try {
            controller.transition(handle, PluginPhase.ACTIVE)
        } catch (e: IllegalPhaseTransitionException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun suspendReleasesResources() {
        val controller = LifecycleController(null)
        val handle = PluginHandle(name = "demo")
        controller.transition(handle, PluginPhase.VALIDATED)
        controller.transition(handle, PluginPhase.RESOLVED)
        controller.transition(handle, PluginPhase.INSTALLED)
        controller.transition(handle, PluginPhase.LOADED)
        controller.transition(handle, PluginPhase.ACTIVE)
        var released = false
        handle.resources.add { released = true }
        controller.suspendPlugin(handle)
        assertTrue(released)
        assertEquals(PluginPhase.SUSPENDED, handle.phase)
        controller.resumePlugin(handle)
        assertEquals(PluginPhase.ACTIVE, handle.phase)
    }

    @Test
    fun deactivateReachesUnloaded() {
        val controller = LifecycleController(null)
        val handle = PluginHandle(name = "demo")
        controller.transition(handle, PluginPhase.VALIDATED)
        controller.transition(handle, PluginPhase.RESOLVED)
        controller.transition(handle, PluginPhase.INSTALLED)
        controller.transition(handle, PluginPhase.LOADED)
        controller.transition(handle, PluginPhase.ACTIVE)
        assertTrue(controller.deactivate(handle))
        assertEquals(PluginPhase.UNLOADED, handle.phase)
    }
}
