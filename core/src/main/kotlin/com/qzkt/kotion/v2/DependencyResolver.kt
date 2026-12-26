package com.qzkt.kotion.v2

import java.util.Comparator
import java.util.PriorityQueue

/** 插件被跳过的原因。 */
enum class SkipReason {
    DISABLED,
    API_VERSION,
    AST_VERSION,
    MISSING_DEPENDENCY,
    DEPENDENCY_SKIPPED,
    MISSING_CAPABILITY,
    CONFLICT,
    CYCLE,
    DUPLICATE_NAME
}

/** 一条可读的问题记录。level 取值 error / warning / info。 */
data class ResolutionIssue(
    val code: String,
    val message: String,
    val plugin: String = "",
    val level: String = "error",
    val detail: Map<String, Any?> = emptyMap()
)

/** 解析结果：激活顺序 + 被跳过的插件 + 问题清单。 */
data class Resolution(
    val order: List<String> = emptyList(),
    val skipped: Map<String, SkipReason> = emptyMap(),
    val skipDetail: Map<String, String> = emptyMap(),
    val issues: List<ResolutionIssue> = emptyList(),
    val providers: Map<String, String> = emptyMap(),
    val bindings: Map<String, Map<String, String>> = emptyMap(),
    val capabilityEdges: Map<String, List<String>> = emptyMap()
) {
    val ok: Boolean get() = issues.none { it.level == "error" }
}

/**
 * 依赖解析器。
 *
 * 流程：重名检测 -> 前置过滤 -> 依赖校验与级联 -> 冲突检测 -> 能力协商
 *      -> 循环检测 -> 拓扑排序。
 * 与 Python 侧 kotion.resolver 行为一致，共用 golden 向量。
 */
object DependencyResolver {

    fun resolve(
        specs: List<PluginSpec>,
        hostApiVersion: Int = 1,
        supportedAstVersions: Collection<Int> = listOf(1, 2)
    ): Resolution {
        val skipped = LinkedHashMap<String, SkipReason>()
        val skipDetail = LinkedHashMap<String, String>()
        val issues = ArrayList<ResolutionIssue>()
        val bindings = LinkedHashMap<String, Map<String, String>>()
        val providers = LinkedHashMap<String, String>()
        val capabilityEdges = LinkedHashMap<String, List<String>>()

        // 0. 重名检测
        val byName = LinkedHashMap<String, PluginSpec>()
        for (spec in specs) {
            if (byName.containsKey(spec.name)) {
                skipped[spec.name] = SkipReason.DUPLICATE_NAME
                skipDetail[spec.name] = "同名插件重复安装，保留首个定义"
                issues.add(
                    ResolutionIssue(
                        "DUPLICATE_NAME",
                        "插件名重复，已跳过重复项",
                        spec.name
                    )
                )
                continue
            }
            byName[spec.name] = spec
        }

        // 1. 前置过滤
        val candidates = LinkedHashMap<String, PluginSpec>()
        for (name in byName.keys.sorted()) {
            val spec = byName[name]!!
            if (!spec.enabled) {
                skipped[name] = SkipReason.DISABLED
                skipDetail[name] = "已在配置中禁用"
                continue
            }
            if (spec.requiresApi > hostApiVersion) {
                skipped[name] = SkipReason.API_VERSION
                skipDetail[name] = "要求宿主 API >= " + spec.requiresApi + "，当前 " + hostApiVersion
                issues.add(
                    ResolutionIssue(
                        "API_VERSION",
                        "要求宿主 API 版本 " + spec.requiresApi + "，高于当前 " + hostApiVersion,
                        name
                    )
                )
                continue
            }
            if (!supportedAstVersions.contains(spec.astVersion)) {
                skipped[name] = SkipReason.AST_VERSION
                skipDetail[name] = "清单 AST 版本 " + spec.astVersion + " 不受支持"
                issues.add(
                    ResolutionIssue(
                        "AST_VERSION",
                        "清单 AST 版本 " + spec.astVersion + " 不受支持",
                        name
                    )
                )
                continue
            }
            candidates[name] = spec
        }

        val resolver = DepResolver(candidates)

        // 2. 依赖校验与级联
        validateDependencies(candidates, skipped, skipDetail, issues, resolver)

        // 3. 冲突检测
        detectConflicts(candidates, skipped, skipDetail, issues)

        // 4. 能力协商
        resolveCapabilities(
            candidates, skipped, skipDetail, issues, bindings, providers,
            capabilityEdges, resolver
        )

        // 5. 循环检测，移除环之后重新做依赖级联
        val cycle = findCycle(candidates, resolver, capabilityEdges)
        if (cycle.isNotEmpty()) {
            for (node in cycle) {
                if (candidates.containsKey(node)) {
                    skipped[node] = SkipReason.CYCLE
                    skipDetail[node] = "依赖成环"
                    candidates.remove(node)
                }
            }
            issues.add(
                ResolutionIssue(
                    "CYCLE",
                    "检测到依赖环: " + (cycle + cycle[0]).joinToString(" -> "),
                    "",
                    "error",
                    mapOf("cycle" to cycle)
                )
            )
            validateDependencies(candidates, skipped, skipDetail, issues, resolver)
        }

        // 6. 拓扑排序
        val order = topoSort(candidates, resolver, capabilityEdges)

        return Resolution(
            order,
            skipped,
            skipDetail,
            issues,
            providers,
            bindings,
            capabilityEdges
        )
    }

    private class DepResolver(val candidates: Map<String, PluginSpec>) {
        fun resolveDep(spec: PluginSpec, dep: DependencySpec): String? {
            val target = candidates[dep.name] ?: return null
            if (!KVersionRange.parse(dep.version).matches(KVersion.parse(target.version))) {
                return null
            }
            return dep.name
        }
    }

    private fun validateDependencies(
        candidates: MutableMap<String, PluginSpec>,
        skipped: MutableMap<String, SkipReason>,
        skipDetail: MutableMap<String, String>,
        issues: MutableList<ResolutionIssue>,
        resolver: DepResolver
    ) {
        val missing = LinkedHashMap<String, String>()
        for (name in candidates.keys.sorted()) {
            val spec = candidates[name]!!
            for (dep in spec.dependencies) {
                if (dep.optional) continue
                if (resolver.resolveDep(spec, dep) == null) {
                    missing[name] = dep.name
                    issues.add(
                        ResolutionIssue(
                            "MISSING_DEPENDENCY",
                            "缺少必需依赖 " + dep.name,
                            name,
                            "error",
                            mapOf("dependency" to dep.name, "range" to dep.version)
                        )
                    )
                    break
                }
            }
        }

        var changed = true
        while (changed) {
            changed = false
            for (name in candidates.keys.sorted()) {
                if (missing.containsKey(name) || skipped.containsKey(name)) continue
                val spec = candidates[name]!!
                for (dep in spec.dependencies) {
                    if (dep.optional) continue
                    if (skipped.containsKey(dep.name) || missing.containsKey(dep.name)) {
                        missing[name] = dep.name
                        issues.add(
                            ResolutionIssue(
                                "DEPENDENCY_SKIPPED",
                                "依赖 " + dep.name + " 不可用，插件被跳过",
                                name,
                                "error",
                                mapOf("dependency" to dep.name)
                            )
                        )
                        changed = true
                        break
                    }
                }
            }
        }

        for (entry in missing.entries) {
            if (skipped.containsKey(entry.key)) continue
            skipped[entry.key] = SkipReason.MISSING_DEPENDENCY
            skipDetail[entry.key] = "缺少依赖 " + entry.value
            candidates.remove(entry.key)
        }
    }

    private fun declaresConflict(who: PluginSpec, other: PluginSpec): Boolean {
        for (conflict in who.conflicts) {
            if (conflict.name != other.name) continue
            if (conflict.version == "*" || conflict.version.isEmpty()) return true
            if (KVersionRange.parse(conflict.version).matches(KVersion.parse(other.version))) {
                return true
            }
        }
        return false
    }

    private fun detectConflicts(
        candidates: MutableMap<String, PluginSpec>,
        skipped: MutableMap<String, SkipReason>,
        skipDetail: MutableMap<String, String>,
        issues: MutableList<ResolutionIssue>
    ) {
        val names = candidates.keys.sorted()
        for (i in names.indices) {
            for (j in i + 1 until names.size) {
                val left = candidates[names[i]] ?: continue
                val right = candidates[names[j]] ?: continue
                if (!declaresConflict(left, right) && !declaresConflict(right, left)) continue
                val loser: PluginSpec
                val winner: PluginSpec
                when {
                    left.priority > right.priority -> {
                        loser = right; winner = left
                    }
                    right.priority > left.priority -> {
                        loser = left; winner = right
                    }
                    names[i] < names[j] -> {
                        loser = right; winner = left
                    }
                    else -> {
                        loser = left; winner = right
                    }
                }
                if (skipped.containsKey(loser.name)) continue
                skipped[loser.name] = SkipReason.CONFLICT
                skipDetail[loser.name] = "与 " + winner.name + " 冲突"
                issues.add(
                    ResolutionIssue(
                        "CONFLICT",
                        "与 " + winner.name + " 存在互斥声明，已跳过优先级较低者",
                        loser.name,
                        "error",
                        mapOf("other" to winner.name)
                    )
                )
                candidates.remove(loser.name)
            }
        }
    }

    private fun resolveCapabilities(
        candidates: MutableMap<String, PluginSpec>,
        skipped: MutableMap<String, SkipReason>,
        skipDetail: MutableMap<String, String>,
        issues: MutableList<ResolutionIssue>,
        bindings: MutableMap<String, Map<String, String>>,
        providers: MutableMap<String, String>,
        capabilityEdges: MutableMap<String, List<String>>,
        resolver: DepResolver
    ) {
        for (name in candidates.keys.sorted()) {
            val spec = candidates[name]!!
            val map = LinkedHashMap<String, String>()
            for (dep in spec.dependencies) {
                val target = resolver.resolveDep(spec, dep)
                if (target != null) map[dep.name] = target
            }
            bindings[name] = map
        }

        val capabilityIndex = LinkedHashMap<String, MutableList<Pair<String, String>>>()
        for (name in candidates.keys.sorted()) {
            for (cap in candidates[name]!!.provides) {
                val list = capabilityIndex.getOrPut(cap.id) { ArrayList() }
                list.add(Pair(name, cap.version))
            }
        }

        for (name in candidates.keys.sorted()) {
            val spec = candidates[name] ?: continue
            for (requirement in spec.requires) {
                val providers_ = capabilityIndex[requirement.id] ?: emptyList()
                val matched = providers_.filter {
                    KVersionRange.parse(requirement.version)
                        .matches(KVersion.parse(it.second))
                }
                if (matched.isEmpty()) {
                    if (requirement.optional) {
                        issues.add(
                            ResolutionIssue(
                                "OPTIONAL_CAPABILITY_MISSING",
                                "可选能力 " + requirement.id + " 暂无提供者",
                                name,
                                "warning"
                            )
                        )
                        continue
                    }
                    skipped[name] = SkipReason.MISSING_CAPABILITY
                    skipDetail[name] = "缺少能力 " + requirement.id
                    issues.add(
                        ResolutionIssue(
                            "MISSING_CAPABILITY",
                            "缺少能力 " + requirement.id,
                            name,
                            "error",
                            mapOf("capability" to requirement.id, "range" to requirement.version)
                        )
                    )
                    candidates.remove(name)
                    break
                }
                val sorted = matched.sortedWith(
                    compareByDescending<Pair<String, String>> { KVersion.parse(it.second) }
                        .thenBy { it.first }
                )
                val provider = sorted[0].first
                if (!providers.containsKey(requirement.id)) {
                    providers[requirement.id] = provider
                }
                val edges = ArrayList(capabilityEdges[name] ?: emptyList())
                if (!edges.contains(provider)) edges.add(provider)
                capabilityEdges[name] = edges
                if (sorted.size > 1) {
                    issues.add(
                        ResolutionIssue(
                            "CAPABILITY_AMBIGUOUS",
                            "能力 " + requirement.id + " 有多个提供者，已选 " + provider,
                            name,
                            "info",
                            mapOf(
                                "capability" to requirement.id,
                                "candidates" to sorted.map { it.first }
                            )
                        )
                    )
                }
            }
        }
    }

    private fun prerequisites(
        node: String,
        spec: PluginSpec,
        candidates: Map<String, PluginSpec>,
        resolver: DepResolver,
        capabilityEdges: Map<String, List<String>>
    ): List<String> {
        val out = ArrayList<String>()
        for (dep in spec.dependencies) {
            if (dep.optional) continue
            val target = resolver.resolveDep(spec, dep)
            if (target != null && candidates.containsKey(target) && target != node) {
                out.add(target)
            }
        }
        for (provider in capabilityEdges[node] ?: emptyList()) {
            if (candidates.containsKey(provider) && provider != node) out.add(provider)
        }
        return out
    }

    private fun findCycle(
        candidates: Map<String, PluginSpec>,
        resolver: DepResolver,
        capabilityEdges: Map<String, List<String>>
    ): List<String> {
        val state = HashMap<String, Int>()
        val stack = ArrayList<String>()

        fun visit(node: String): List<String> {
            state[node] = 1
            stack.add(node)
            val spec = candidates[node] ?: return emptyList()
            for (target in prerequisites(node, spec, candidates, resolver, capabilityEdges)) {
                val s = state[target] ?: 0
                if (s == 1) {
                    val index = stack.indexOf(target)
                    return stack.subList(index, stack.size).toList()
                }
                if (s == 0) {
                    val found = visit(target)
                    if (found.isNotEmpty()) return found
                }
            }
            stack.removeAt(stack.size - 1)
            state[node] = 2
            return emptyList()
        }

        for (name in candidates.keys.sorted()) {
            if ((state[name] ?: 0) == 0) {
                val found = visit(name)
                if (found.isNotEmpty()) return found
            }
        }
        return emptyList()
    }

    private fun topoSort(
        candidates: Map<String, PluginSpec>,
        resolver: DepResolver,
        capabilityEdges: Map<String, List<String>>
    ): List<String> {
        val indegree = HashMap<String, Int>()
        val dependents = HashMap<String, MutableList<String>>()
        for (name in candidates.keys) {
            indegree[name] = 0
            dependents[name] = ArrayList()
        }
        for (name in candidates.keys.sorted()) {
            val spec = candidates[name]!!
            for (target in prerequisites(name, spec, candidates, resolver, capabilityEdges)) {
                dependents[target]?.add(name)
                indegree[name] = (indegree[name] ?: 0) + 1
            }
        }
        val comparator = Comparator<String> { left, right ->
            val lp = -(candidates[left]?.priority ?: 0)
            val rp = -(candidates[right]?.priority ?: 0)
            if (lp != rp) lp.compareTo(rp) else left.compareTo(right)
        }
        val queue = PriorityQueue<String>(comparator)
        for (name in candidates.keys) {
            if ((indegree[name] ?: 0) == 0) queue.add(name)
        }
        val order = ArrayList<String>()
        while (queue.isNotEmpty()) {
            val name = queue.poll()
            order.add(name)
            for (child in dependents[name] ?: emptyList()) {
                val left = (indegree[child] ?: 0) - 1
                indegree[child] = left
                if (left == 0) queue.add(child)
            }
        }
        return order
    }
}
