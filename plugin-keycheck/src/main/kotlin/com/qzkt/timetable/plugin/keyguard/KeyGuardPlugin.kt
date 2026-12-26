package com.qzkt.timetable.plugin.keyguard

import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.ui.tools.KeyCheckEngine
import com.qzkt.timetable.ui.tools.KeyGuardScreen

/**
 * 第二个物理拆出的插件：密钥守护（TOTP 动态码 + WireGuard 密钥校验，全本地）。
 *
 * 页面 / 存储 / 引擎 / 生物识别封装都在 ui.tools 包（包名不变）；
 * 插件只负责注册入口与页面工厂，并把 KeyCheckEngine 的日志钩子接进框架
 * （tag=密钥守护，设置里的日志页可筛）。
 */
class KeyGuardPlugin : KotionPlugin {

    override val name: String = "密钥守护"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        KeyCheckEngine.log = { message -> api.logger.i(name, message) }
        api.registerTool(
            ToolDescriptor.of(
                id = "keycheck",
                title = "密钥守护",
                subtitle = "两步验证动态码，兼查 WireGuard 密钥与配置",
                artifact = ComposableToolScreen { onBack -> KeyGuardScreen(onBack) },
                icon = "Security",
            ),
        )
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "keycheck") api.logger.i(name, "打开密钥守护页面")
        }
    }
}
