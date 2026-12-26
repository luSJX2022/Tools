package com.qzkt.kotion

/**
 * lint 校验规则（方案七.4）：宿主组装层或插件对框架状态做的自检，违规产出告警。
 *
 * - 在宿主装载完成后由 [PluginHost.runLintChecks] 统一执行（KotionBootstrap 的
 *   create / reload 各跑一次），返回 `null` 视为通过，返回文案即为告警；
 * - 收到的 [PluginHost] 只读使用（tool / plugins / commands 查询）；
 * - 单条规则抛异常会被隔离成一条「规则执行异常」告警，互相不影响。
 */
fun interface LintRule {

    /**
     * 执行检查：`null` = 通过；非 `null` = 告警文案（面向维护者，说明哪里不对、影响是什么）。
     */
    fun check(host: PluginHost): String?
}

/** 一条 lint 告警（ruleId 对应注册时给的 id）。 */
class LintIssue(
    val ruleId: String,
    val message: String,
)
