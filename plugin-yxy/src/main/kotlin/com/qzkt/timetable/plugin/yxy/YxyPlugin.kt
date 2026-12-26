package com.qzkt.timetable.plugin.yxy

import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.yxy.YxyScreen
import com.qzkt.timetable.yxy.yxyDns
import com.qzkt.timetable.yxy.yxyLog
import okhttp3.Dns

/**
 * 第五个物理拆出的插件：易校园（校园卡余额 / 消费明细 / 宿舍电费，签名接口出网）。
 *
 * 页面 / 客户端 / Keystore 会话存储 / 电费历史都在原包（yxy，包名不变）；
 * 插件负责注册入口与页面工厂，并把日志出口、出网 DNS 两个钩子接进来。
 */
class YxyPlugin(private val dns: Dns = Dns.SYSTEM) : KotionPlugin {

    override val name: String = "易校园"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        yxyLog = { level, message, error ->
            when (level) {
                "WARN" -> api.logger.w(name, message, error)
                "ERROR" -> api.logger.e(name, message, error)
                else -> api.logger.i(name, message)
            }
        }
        yxyDns = dns
        api.registerTool(
            ToolDescriptor.of(
                id = "yxy",
                title = "易校园",
                subtitle = "校园卡余额与消费明细",
                artifact = ComposableToolScreen { onBack -> YxyScreen(onBack) },
                icon = "AccountBalanceWallet",
            ),
        )
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "yxy") api.logger.i(name, "打开易校园页面")
        }
    }
}
