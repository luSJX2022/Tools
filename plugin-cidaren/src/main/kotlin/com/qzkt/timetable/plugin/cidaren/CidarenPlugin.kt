package com.qzkt.timetable.plugin.cidaren

import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.cidaren.CidarenAi
import com.qzkt.timetable.cidaren.CidarenScreen
import com.qzkt.timetable.plugin.ComposableToolScreen
import okhttp3.Dns

/**
 * 第四个物理拆出的插件：四级词库（词达人词汇查询 / 练习 / AI 解析，本地题库 + 免费模型出网）。
 *
 * 页面 / 引擎 / 存储 / 题库 assets 都在原包与原 assets 路径（cidaren/，包名与资源路径均不变，
 * 库模块 assets 合并后 context.assets.open("cidaren/...") 零改动）；插件负责注册入口与页面
 * 工厂，并把日志出口、出网 DNS 两个钩子接进来。AI 网络出网与练习日志都走框架出口。
 */
class CidarenPlugin(private val dns: Dns = Dns.SYSTEM) : KotionPlugin {

    override val name: String = "四级词库"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        CidarenAi.log = { level, message, error ->
            when (level) {
                "WARN" -> api.logger.w(name, message, error)
                "ERROR" -> api.logger.e(name, message, error)
                else -> api.logger.i(name, message)
            }
        }
        CidarenAi.dns = dns
        api.registerTool(
            ToolDescriptor.of(
                id = "cidaren",
                title = "四级词库",
                subtitle = "大学英语四级词汇查询、练习和错题复习",
                artifact = ComposableToolScreen { onBack -> CidarenScreen(onBack) },
                icon = "Spellcheck",
            ),
        )
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "cidaren") api.logger.i(name, "打开四级词库页面")
        }
    }
}
