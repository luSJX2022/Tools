package com.qzkt.kotion.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 清单非法。code 用于机器判定，path 指出错字段。 */
class ManifestException(
    val code: String,
    message: String,
    val path: String = ""
) : Exception(message)

/**
 * 插件清单 AST。
 *
 * astVersion 决定清单语法的版本，宿主只接受自己支持的版本；
 * 旧版本清单由 AstMigrator 迁移到当前版本后再解析。
 */
data class PluginAst(
    val astVersion: Int,
    val name: String,
    val version: String,
    val displayName: String = "",
    val description: String = "",
    val author: Map<String, String> = emptyMap(),
    val icon: String = "",
    val category: String = "",
    val apiMin: Int = 0,
    val apiMax: Int? = null,
    val entryClass: String = "",
    val permissions: List<String> = emptyList(),
    val dependencies: List<DependencySpec> = emptyList(),
    val provides: List<CapabilitySpec> = emptyList(),
    val requires: List<CapabilityRequirement> = emptyList(),
    val conflicts: List<DependencySpec> = emptyList(),
    val priority: Int = 0,
    val subscribeEvents: List<String> = emptyList(),
    val emitEvents: List<String> = emptyList(),
    val tools: List<Map<String, String>> = emptyList(),
    val commands: List<Map<String, String>> = emptyList(),
    val configSections: List<Map<String, String>> = emptyList(),
    val autoActivate: Boolean = true,
    val migratedFrom: Int? = null,
    val migrationSteps: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    /** 归一化成解析器输入。 */
    fun toSpec(enabled: Boolean = true, source: String = ""): PluginSpec = PluginSpec(
        name = name,
        version = version,
        requiresApi = apiMin,
        priority = priority,
        enabled = enabled,
        astVersion = astVersion,
        dependencies = dependencies,
        provides = provides,
        requires = requires,
        conflicts = conflicts,
        source = source
    )
}

/**
 * AST 版本迁移链。
 *
 * v1 = 代码内插件声明面（name / version / dependsOn / requiresApi / priority）；
 * v2 = 声明式清单（新增能力、事件、工具命令、权限、配置 schema 等）。
 */
object AstMigrator {

    const val CURRENT = 2
    val SUPPORTED: List<Int> = listOf(1, 2)

    private val migrations: Map<Int, (JsonObject) -> JsonObject> = mapOf(
        1 to { doc -> migrateV1ToV2(doc) }
    )

    fun migrate(doc: JsonObject): Pair<JsonObject, List<String>> {
        var version = (doc["astVersion"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 1
        if (version > CURRENT) {
            throw ManifestException(
                "UNSUPPORTED_AST_VERSION",
                "清单 AST 版本 " + version + " 高于宿主支持的 " + CURRENT,
                "astVersion"
            )
        }
        if (version < 1) {
            throw ManifestException("INVALID_AST_VERSION", "astVersion 必须 >= 1", "astVersion")
        }
        val steps = ArrayList<String>()
        var working = doc
        while (version < CURRENT) {
            val migrator = migrations[version]
                ?: throw ManifestException(
                    "NO_MIGRATION_PATH",
                    "缺少从 AST v" + version + " 到 v" + (version + 1) + " 的迁移实现",
                    "astVersion"
                )
            working = migrator(working)
            steps.add("v" + version + "->v" + (version + 1))
            version++
        }
        val out = LinkedHashMap(working)
        out["astVersion"] = JsonPrimitive(version)
        if (steps.isNotEmpty() && !out.containsKey("migratedFrom")) {
            val original = (doc["astVersion"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 1
            out["migratedFrom"] = JsonPrimitive(original)
        }
        return Pair(JsonObject(out), steps)
    }

    private fun migrateV1ToV2(doc: JsonObject): JsonObject {
        val out = LinkedHashMap<String, JsonElement>(doc)
        out["astVersion"] = JsonPrimitive(2)

        val dependencies = ArrayList<JsonElement>()
        val dependsOn = doc["dependsOn"]
        if (dependsOn is JsonArray) {
            for (item in dependsOn) {
                if (item is JsonPrimitive) {
                    dependencies.add(
                        JsonObject(
                            mapOf(
                                "name" to JsonPrimitive(item.content),
                                "version" to JsonPrimitive("*")
                            )
                        )
                    )
                } else if (item is JsonObject) {
                    val name = (item["name"] as? JsonPrimitive)?.content ?: ""
                    val version = (item["version"] as? JsonPrimitive)?.content ?: "*"
                    dependencies.add(
                        JsonObject(
                            mapOf(
                                "name" to JsonPrimitive(name),
                                "version" to JsonPrimitive(version)
                            )
                        )
                    )
                }
            }
        }
        out["dependencies"] = JsonArray(dependencies)

        val requiresApi = (doc["requiresApi"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
        out["api"] = JsonObject(mapOf("minVersion" to JsonPrimitive(requiresApi)))

        if (!out.containsKey("name")) out["name"] = JsonPrimitive("")
        if (!out.containsKey("version")) out["version"] = JsonPrimitive("0.0.0")
        if (!out.containsKey("displayName")) out["displayName"] = JsonPrimitive("")
        if (!out.containsKey("description")) out["description"] = JsonPrimitive("")
        if (!out.containsKey("priority")) out["priority"] = JsonPrimitive(0)
        if (!out.containsKey("permissions")) out["permissions"] = JsonArray(emptyList())
        if (!out.containsKey("provides")) out["provides"] = JsonArray(emptyList())
        if (!out.containsKey("requires")) out["requires"] = JsonArray(emptyList())
        if (!out.containsKey("conflicts")) out["conflicts"] = JsonArray(emptyList())
        if (!out.containsKey("events")) out["events"] = JsonObject(emptyMap())
        if (!out.containsKey("tools")) out["tools"] = JsonArray(emptyList())
        if (!out.containsKey("commands")) out["commands"] = JsonArray(emptyList())
        if (!out.containsKey("configSchema")) out["configSchema"] = JsonObject(emptyMap())
        if (!out.containsKey("lifecycle")) out["lifecycle"] = JsonObject(emptyMap())
        if (!out.containsKey("entry")) out["entry"] = JsonObject(emptyMap())
        return JsonObject(out)
    }
}

/**
 * 清单解析器：迁移 -> 校验 -> 归一化。
 */
object ManifestParser {

    private val json = Json { ignoreUnknownKeys = true }

    private val namePattern = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
    private val capabilityPattern = Regex("^[a-z][a-z0-9-]*(\\.[a-z0-9-]+)+$")
    private val eventPattern = Regex("^[a-z][a-z0-9-]*(\\.[a-z0-9*-]+)*$")

    private val knownPermissions = setOf(
        "events:subscribe",
        "events:publish",
        "config:read",
        "config:write",
        "network",
        "storage",
        "tool:register",
        "command:register"
    )

    fun parse(text: String): PluginAst = parseObject(parseJson(text))

    fun parseJson(text: String): JsonObject {
        val element = try {
            json.parseToJsonElement(text)
        } catch (t: Throwable) {
            throw ManifestException("INVALID_JSON", "清单不是合法 JSON: " + t.message, "$")
        }
        return element as? JsonObject
            ?: throw ManifestException("INVALID_MANIFEST", "清单必须是 JSON 对象", "$")
    }

    fun parseBundle(text: String): List<PluginAst> {
        val root = parseJson(text)
        val entries = root["entries"] as? JsonArray
            ?: throw ManifestException("INVALID_MANIFEST", "缺少 entries 数组", "$.entries")
        val out = ArrayList<PluginAst>()
        for (i in entries.indices) {
            val entry = entries[i] as? JsonObject
                ?: throw ManifestException("INVALID_TYPE", "条目必须是对象", "$.entries[" + i + "]")
            try {
                out.add(parseObject(entry))
            } catch (e: ManifestException) {
                throw ManifestException(
                    e.code,
                    "entries[" + i + "]: " + e.message,
                    e.path
                )
            }
        }
        return out
    }

    fun parseObject(doc: JsonObject): PluginAst {
        val migrated = AstMigrator.migrate(doc)
        val working = migrated.first
        val steps = migrated.second
        val warnings = ArrayList<String>()

        val name = string(working, "name", "$").trim()
        if (!namePattern.matches(name)) {
            throw ManifestException(
                "INVALID_NAME",
                "插件名必须是小写字母数字与 . _ - 组合: " + name,
                "$.name"
            )
        }
        val version = string(working, "version", "$").trim()
        if (KVersion.parseOrNull(version) == null) {
            throw ManifestException("INVALID_VERSION", "非法版本号: " + version, "$.version")
        }

        val api = working["api"] as? JsonObject
        val apiMin = int(api, "minVersion", 0)
        val apiMaxRaw = api?.get("maxVersion") as? JsonPrimitive
        val apiMax = apiMaxRaw?.content?.toIntOrNull()
        if (apiMax != null && apiMax < apiMin) {
            throw ManifestException(
                "INVALID_API_RANGE",
                "api.maxVersion 不能小于 api.minVersion",
                "$.api"
            )
        }

        val entry = working["entry"] as? JsonObject
        val entryClass = string(entry, "class", "$.entry")

        val permissions = ArrayList<String>()
        for (item in array(working, "permissions")) {
            val text = (item as? JsonPrimitive)?.content ?: continue
            if (!knownPermissions.contains(text)) {
                warnings.add("未知权限声明: " + text)
            }
            permissions.add(text)
        }

        val events = working["events"] as? JsonObject
        val subscribeEvents = strings(array(events, "subscribes"))
        val emitEvents = strings(array(events, "emits"))
        for (event in subscribeEvents + emitEvents) {
            if (!eventPattern.matches(event)) {
                throw ManifestException("INVALID_EVENT_NAME", "事件名非法: " + event, "$.events")
            }
        }

        val tools = ArrayList<Map<String, String>>()
        val seenTools = HashSet<String>()
        for (item in array(working, "tools")) {
            val obj = item as? JsonObject ?: continue
            val id = string(obj, "id", "$.tools")
            if (id.isEmpty()) {
                throw ManifestException("MISSING_FIELD", "工具缺少 id", "$.tools.id")
            }
            if (!seenTools.add(id)) {
                throw ManifestException("DUPLICATE_TOOL", "工具 id 重复: " + id, "$.tools.id")
            }
            tools.add(flatten(obj))
        }

        val commands = ArrayList<Map<String, String>>()
        for (item in array(working, "commands")) {
            val obj = item as? JsonObject ?: continue
            val id = string(obj, "id", "$.commands")
            if (id.isEmpty()) {
                throw ManifestException("MISSING_FIELD", "命令缺少 id", "$.commands.id")
            }
            commands.add(flatten(obj))
        }

        val configSchema = working["configSchema"] as? JsonObject
        val configSections = ArrayList<Map<String, String>>()
        for (item in array(configSchema, "sections")) {
            val obj = item as? JsonObject ?: continue
            configSections.add(flatten(obj))
        }

        val lifecycle = working["lifecycle"] as? JsonObject
        val autoActivate = boolean(lifecycle, "autoActivate", true)

        val authorMap = LinkedHashMap<String, String>()
        val authorRaw = working["author"]
        if (authorRaw is JsonPrimitive) {
            authorMap["name"] = authorRaw.content
        } else if (authorRaw is JsonObject) {
            for (entry in authorRaw) {
                val value = (entry.value as? JsonPrimitive)?.content ?: continue
                authorMap[entry.key] = value
            }
        } else if (authorRaw != null) {
            throw ManifestException("INVALID_TYPE", "author 必须是对象或字符串", "$.author")
        }

        return PluginAst(
            astVersion = (working["astVersion"] as? JsonPrimitive)?.content?.toIntOrNull() ?: AstMigrator.CURRENT,
            name = name,
            version = version,
            displayName = string(working, "displayName", "$"),
            description = string(working, "description", "$"),
            author = authorMap,
            icon = string(working, "icon", "$"),
            category = string(working, "category", "$"),
            apiMin = apiMin,
            apiMax = apiMax,
            entryClass = entryClass,
            permissions = permissions,
            dependencies = parseDependencies(array(working, "dependencies"), "$.dependencies"),
            provides = parseProvides(array(working, "provides"), "$.provides"),
            requires = parseRequires(array(working, "requires"), "$.requires"),
            conflicts = parseDependencies(array(working, "conflicts"), "$.conflicts"),
            priority = int(working, "priority", 0),
            subscribeEvents = subscribeEvents,
            emitEvents = emitEvents,
            tools = tools,
            commands = commands,
            configSections = configSections,
            autoActivate = autoActivate,
            migratedFrom = (working["migratedFrom"] as? JsonPrimitive)?.content?.toIntOrNull(),
            migrationSteps = steps,
            warnings = warnings
        )
    }

    private fun parseDependencies(items: List<JsonElement>, path: String): List<DependencySpec> {
        val out = ArrayList<DependencySpec>()
        for (item in items) {
            if (item is JsonPrimitive) {
                out.add(DependencySpec(item.content))
                continue
            }
            val obj = item as? JsonObject ?: continue
            val name = string(obj, "name", path)
            if (name.isEmpty()) {
                throw ManifestException("MISSING_FIELD", "依赖缺少 name", path + ".name")
            }
            val version = string(obj, "version", path).ifEmpty { "*" }
            checkRange(version, path + ".version")
            out.add(
                DependencySpec(
                    name = name,
                    version = version,
                    optional = boolean(obj, "optional", false)
                )
            )
        }
        return out
    }

    private fun parseProvides(items: List<JsonElement>, path: String): List<CapabilitySpec> {
        val out = ArrayList<CapabilitySpec>()
        for (item in items) {
            if (item is JsonPrimitive) {
                out.add(CapabilitySpec(item.content))
                continue
            }
            val obj = item as? JsonObject ?: continue
            val id = string(obj, "id", path)
            if (id.isEmpty()) {
                throw ManifestException("MISSING_FIELD", "能力缺少 id", path + ".id")
            }
            if (!capabilityPattern.matches(id)) {
                throw ManifestException(
                    "INVALID_CAPABILITY_ID",
                    "能力 id 必须形如 a.b 的小写点分形式: " + id,
                    path + ".id"
                )
            }
            val version = string(obj, "version", path).ifEmpty { "1.0.0" }
            out.add(CapabilitySpec(id, version))
        }
        return out
    }

    private fun parseRequires(items: List<JsonElement>, path: String): List<CapabilityRequirement> {
        val out = ArrayList<CapabilityRequirement>()
        for (item in items) {
            if (item is JsonPrimitive) {
                out.add(CapabilityRequirement(item.content))
                continue
            }
            val obj = item as? JsonObject ?: continue
            val id = string(obj, "id", path)
            if (id.isEmpty()) {
                throw ManifestException("MISSING_FIELD", "能力需求缺少 id", path + ".id")
            }
            val version = string(obj, "version", path).ifEmpty { "*" }
            checkRange(version, path + ".version")
            out.add(
                CapabilityRequirement(
                    id = id,
                    version = version,
                    optional = boolean(obj, "optional", false)
                )
            )
        }
        return out
    }

    private fun checkRange(text: String, path: String) {
        try {
            KVersionRange.parse(text)
        } catch (e: IllegalArgumentException) {
            throw ManifestException("INVALID_VERSION_RANGE", e.message ?: "非法版本范围", path)
        }
    }

    private fun array(obj: JsonObject?, key: String): List<JsonElement> {
        val value = obj?.get(key) ?: return emptyList()
        return value as? JsonArray ?: emptyList()
    }

    private fun string(obj: JsonObject?, key: String, path: String): String {
        val value = obj?.get(key) ?: return ""
        val primitive = value as? JsonPrimitive ?: return ""
        return primitive.content
    }

    private fun int(obj: JsonObject?, key: String, default: Int): Int {
        val value = obj?.get(key) as? JsonPrimitive ?: return default
        return value.content.toIntOrNull() ?: default
    }

    private fun boolean(obj: JsonObject?, key: String, default: Boolean): Boolean {
        val value = obj?.get(key) as? JsonPrimitive ?: return default
        return value.content == "true" || value.content == "1"
    }

    private fun strings(items: List<JsonElement>): List<String> {
        val out = ArrayList<String>()
        for (item in items) {
            val primitive = item as? JsonPrimitive ?: continue
            out.add(primitive.content)
        }
        return out
    }

    private fun flatten(obj: JsonObject): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (entry in obj) {
            val primitive = entry.value as? JsonPrimitive ?: continue
            out[entry.key] = primitive.content
        }
        return out
    }
}
