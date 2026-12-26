package com.qzkt.kotion.v2

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** 目录扫描的差异结果。 */
data class PluginDiff(
    val added: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    val changed: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = added.isEmpty() && removed.isEmpty() && changed.isEmpty()
}

/**
 * 动态加载器：扫描插件目录，比对已加载集合，产出增量。
 *
 * 只负责“发现与差异”，真正的加载与激活交给 PluginHostV2，
 * 这样 CLI 推送、文件监听、手动刷新三种入口可以共用同一条重载链路。
 */
class DynamicLoader(private val pluginDir: File) {

    fun scan(): List<File> {
        if (!pluginDir.isDirectory) return emptyList()
        val children = pluginDir.listFiles() ?: return emptyList()
        return children
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name }
    }

    fun pluginNames(): Set<String> = scan().map { it.name }.toSet()

    fun manifestOf(dir: File): JsonObject? {
        for (candidate in listOf("manifest.json", "plugin.json", "kotion.json")) {
            val file = File(dir, candidate)
            if (!file.isFile) continue
            return try {
                ManifestParser.parseJson(file.readText())
            } catch (t: Throwable) {
                null
            }
        }
        return null
    }

    /** 目录内插件的 name -> version 映射。 */
    fun versions(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (dir in scan()) {
            val manifest = manifestOf(dir) ?: continue
            val name = (manifest["name"] as? JsonPrimitive)?.content ?: dir.name
            val version = (manifest["version"] as? JsonPrimitive)?.content ?: "0.0.0"
            out[name] = version
        }
        return out
    }

    /** 与已知集合比对：新增、移除、版本变化。 */
    fun diff(known: Map<String, String>): PluginDiff {
        val current = versions()
        val added = ArrayList<String>()
        val changed = ArrayList<String>()
        for (entry in current.entries) {
            val previous = known[entry.key]
            if (previous == null) {
                added.add(entry.key)
            } else if (previous != entry.value) {
                changed.add(entry.key)
            }
        }
        val removed = known.keys.filter { !current.containsKey(it) }.sorted()
        return PluginDiff(added.sorted(), removed, changed.sorted())
    }
}
