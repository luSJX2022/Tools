package com.qzkt.kotion.v2

/** 插件对外提供的能力。 */
data class CapabilitySpec(val id: String, val version: String = "1.0.0")

/** 插件对能力的需求。optional 为 true 时缺少提供者只告警不跳过。 */
data class CapabilityRequirement(
    val id: String,
    val version: String = "*",
    val optional: Boolean = false
)

/** 对另一个插件的依赖声明。 */
data class DependencySpec(
    val name: String,
    val version: String = "*",
    val optional: Boolean = false
)

/**
 * 解析器输入单元。清单 AST、代码内插件、仓库条目都归一化成这个结构。
 */
data class PluginSpec(
    val name: String,
    val version: String = "0.0.0",
    val requiresApi: Int = 0,
    val priority: Int = 0,
    val enabled: Boolean = true,
    val astVersion: Int = 2,
    val dependencies: List<DependencySpec> = emptyList(),
    val provides: List<CapabilitySpec> = emptyList(),
    val requires: List<CapabilityRequirement> = emptyList(),
    val conflicts: List<DependencySpec> = emptyList(),
    val source: String = ""
)
