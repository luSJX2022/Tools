package com.qzkt.timetable.plugin.parcel

import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.data.tools.PddExpressApi
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.ui.tools.ParcelPickupScreen
import okhttp3.Dns

/**
 * 第三个物理拆出的插件：快递信息（拼多多取快递，唯一带网络出网的插件）。
 *
 * 页面 / 数据 / 接口 / 条码组件都在原包（ui.tools / data.tools，包名不变）；
 * 插件负责注册入口与页面工厂，并把日志出口、出网 DNS 两个钩子接进来。
 * [dns] 构造参数：宿主内置时传 IPv4 优先的 Ipv4FirstDns；从插件市场装进来的插件
 * 只能拿默认系统 DNS，宿主会在装载后覆盖回来。
 */
class ParcelPlugin(private val dns: Dns = Dns.SYSTEM) : KotionPlugin {

    override val name: String = "快递信息"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        PddExpressApi.log = { level, message, error ->
            when (level) {
                "WARN" -> api.logger.w(name, message, error)
                "ERROR" -> api.logger.e(name, message, error)
                else -> api.logger.i(name, message)
            }
        }
        PddExpressApi.dns = dns
        api.registerTool(
            ToolDescriptor.of(
                id = "parcel",
                title = "快递信息",
                subtitle = "取件码、身份码与包裹进度，拼多多取快递",
                artifact = ComposableToolScreen { onBack -> ParcelPickupScreen(onBack) },
                icon = "LocalShipping",
            ),
        )
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "parcel") api.logger.i(name, "打开快递信息页面")
        }
    }
}
