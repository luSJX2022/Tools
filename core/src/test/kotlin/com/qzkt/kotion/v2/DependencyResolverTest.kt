package com.qzkt.kotion.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DependencyResolverTest {

    @Test
    fun dependencyComesFirst() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "top", dependencies = listOf(DependencySpec("base"))),
                PluginSpec(name = "base")
            )
        )
        assertEquals(listOf("base", "top"), resolution.order)
        assertTrue(resolution.ok)
    }

    @Test
    fun priorityBreaksTies() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "beta", priority = 1),
                PluginSpec(name = "alpha", priority = 10)
            )
        )
        assertEquals(listOf("alpha", "beta"), resolution.order)
    }

    @Test
    fun missingDependencySkipsDependent() {
        val resolution = DependencyResolver.resolve(
            listOf(PluginSpec(name = "top", dependencies = listOf(DependencySpec("nope"))))
        )
        assertEquals(SkipReason.MISSING_DEPENDENCY, resolution.skipped["top"])
    }

    @Test
    fun optionalDependencyDoesNotSkip() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(
                    name = "top",
                    dependencies = listOf(DependencySpec("nope", optional = true))
                )
            )
        )
        assertEquals(listOf("top"), resolution.order)
    }

    @Test
    fun disabledAndApiVersionAreFiltered() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "off", enabled = false),
                PluginSpec(name = "new", requiresApi = 5),
                PluginSpec(name = "ok")
            ),
            hostApiVersion = 2
        )
        assertEquals(SkipReason.DISABLED, resolution.skipped["off"])
        assertEquals(SkipReason.API_VERSION, resolution.skipped["new"])
        assertEquals(listOf("ok"), resolution.order)
    }

    @Test
    fun conflictSkipsLowerPriority() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "high", priority = 10, conflicts = listOf(DependencySpec("low"))),
                PluginSpec(name = "low", priority = 1)
            )
        )
        assertEquals(SkipReason.CONFLICT, resolution.skipped["low"])
    }

    @Test
    fun capabilityProviderIsOrderedFirst() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "consumer", requires = listOf(CapabilityRequirement("x.y"))),
                PluginSpec(name = "provider", provides = listOf(CapabilitySpec("x.y", "1.0.0")))
            )
        )
        assertEquals(listOf("provider", "consumer"), resolution.order)
        assertEquals("provider", resolution.providers["x.y"])
    }

    @Test
    fun cycleIsDetected() {
        val resolution = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "a", dependencies = listOf(DependencySpec("b"))),
                PluginSpec(name = "b", dependencies = listOf(DependencySpec("a")))
            )
        )
        assertTrue(resolution.order.isEmpty())
        assertEquals(SkipReason.CYCLE, resolution.skipped["a"])
        assertEquals(SkipReason.CYCLE, resolution.skipped["b"])
    }

    @Test
    fun goldenVectorsMatch() {
        val stream = javaClass.getResourceAsStream("/golden/resolution_vectors.json")
        assertTrue("缺少 golden 向量文件", stream != null)
        val text = stream!!.readBytes().toString(Charsets.UTF_8)
        val root = kotlinx.serialization.json.Json.parseToJsonElement(text)
        val vectors = root as kotlinx.serialization.json.JsonArray
        for (element in vectors) {
            val vector = element as kotlinx.serialization.json.JsonObject
            val name = (vector["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val hostApi = (vector["hostApiVersion"] as? kotlinx.serialization.json.JsonPrimitive)
                ?.content?.toIntOrNull() ?: 1
            val specs = ArrayList<PluginSpec>()
            val plugins = vector["plugins"] as kotlinx.serialization.json.JsonArray
            for (pluginElement in plugins) {
                val plugin = pluginElement as kotlinx.serialization.json.JsonObject
                val deps = ArrayList<DependencySpec>()
                val depsElement = plugin["dependencies"] as? kotlinx.serialization.json.JsonArray
                if (depsElement != null) {
                    for (depElement in depsElement) {
                        val dep = depElement as kotlinx.serialization.json.JsonObject
                        deps.add(
                            DependencySpec(
                                name = (dep["name"] as kotlinx.serialization.json.JsonPrimitive).content,
                                version = (dep["version"] as? kotlinx.serialization.json.JsonPrimitive)
                                    ?.content ?: "*",
                                optional = (dep["optional"] as? kotlinx.serialization.json.JsonPrimitive)
                                    ?.content == "true"
                            )
                        )
                    }
                }
                val provides = ArrayList<CapabilitySpec>()
                val providesElement = plugin["provides"] as? kotlinx.serialization.json.JsonArray
                if (providesElement != null) {
                    for (capElement in providesElement) {
                        val cap = capElement as kotlinx.serialization.json.JsonObject
                        provides.add(
                            CapabilitySpec(
                                id = (cap["id"] as kotlinx.serialization.json.JsonPrimitive).content,
                                version = (cap["version"] as? kotlinx.serialization.json.JsonPrimitive)
                                    ?.content ?: "1.0.0"
                            )
                        )
                    }
                }
                val requires = ArrayList<CapabilityRequirement>()
                val requiresElement = plugin["requires"] as? kotlinx.serialization.json.JsonArray
                if (requiresElement != null) {
                    for (capElement in requiresElement) {
                        val cap = capElement as kotlinx.serialization.json.JsonObject
                        requires.add(
                            CapabilityRequirement(
                                id = (cap["id"] as kotlinx.serialization.json.JsonPrimitive).content,
                                version = (cap["version"] as? kotlinx.serialization.json.JsonPrimitive)
                                    ?.content ?: "*"
                            )
                        )
                    }
                }
                val conflicts = ArrayList<DependencySpec>()
                val conflictsElement = plugin["conflicts"] as? kotlinx.serialization.json.JsonArray
                if (conflictsElement != null) {
                    for (conflictElement in conflictsElement) {
                        val conflict = conflictElement as kotlinx.serialization.json.JsonObject
                        conflicts.add(
                            DependencySpec(
                                name = (conflict["name"] as kotlinx.serialization.json.JsonPrimitive).content
                            )
                        )
                    }
                }
                specs.add(
                    PluginSpec(
                        name = (plugin["name"] as kotlinx.serialization.json.JsonPrimitive).content,
                        version = (plugin["version"] as? kotlinx.serialization.json.JsonPrimitive)
                            ?.content ?: "1.0.0",
                        requiresApi = (plugin["requiresApi"] as? kotlinx.serialization.json.JsonPrimitive)
                            ?.content?.toIntOrNull() ?: 0,
                        priority = (plugin["priority"] as? kotlinx.serialization.json.JsonPrimitive)
                            ?.content?.toIntOrNull() ?: 0,
                        enabled = (plugin["enabled"] as? kotlinx.serialization.json.JsonPrimitive)
                            ?.content != "false",
                        astVersion = (plugin["astVersion"] as? kotlinx.serialization.json.JsonPrimitive)
                            ?.content?.toIntOrNull() ?: 2,
                        dependencies = deps,
                        provides = provides,
                        requires = requires,
                        conflicts = conflicts
                    )
                )
            }
            val resolution = DependencyResolver.resolve(specs, hostApi)
            val expectedOrder = ArrayList<String>()
            val orderElement = vector["order"] as kotlinx.serialization.json.JsonArray
            for (item in orderElement) {
                expectedOrder.add((item as kotlinx.serialization.json.JsonPrimitive).content)
            }
            assertEquals(name, expectedOrder, resolution.order)
        }
    }
}
