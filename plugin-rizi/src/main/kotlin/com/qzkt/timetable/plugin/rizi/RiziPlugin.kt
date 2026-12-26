package com.qzkt.timetable.plugin.rizi

import android.content.Context
import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.data.rizi.RiziLogic
import com.qzkt.timetable.data.rizi.RiziStore
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.ui.tools.RiziScreen
import java.time.LocalDate

/**
 * 第一个迁移进插件体系的工具：倒数日。
 *
 * 对应重构方案九 MVP 的「将渲染拆成第一个插件」—— 本项目里等价物是把一个完整的
 * 工具入口 + 页面注册进框架。页面 RiziScreen、数据 RiziStore 原样保留在原包
 * （方案七.5 保留兼容层），插件只负责把入口与页面工厂挂到 PluginAPI 上。
 */
class RiziPlugin(private val appContext: Context? = null) : KotionPlugin {

    override val name: String = "倒数日"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        api.registerTool(
            ToolDescriptor.of(
                id = "rizi",
                route = "rizi",
                title = "倒数日",
                subtitle = "纪念日、生日、出行的天数倒数，支持每年重复",
                artifact = ComposableToolScreen { onBack -> RiziScreen(onBack) },
                icon = "EventNote",
            ),
        )
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "rizi") api.logger.i(name, "打开倒数日页面")
        }
        // 命令扩展点（方案三.2 registerCommand）的首个调用方：调试用途的倒数日统计，
        // 设置页「插件」分区的命令运行器按名字调用。
        api.registerCommand("rizi.stats") { _ ->
            val ctx = appContext ?: return@registerCommand "未注入宿主上下文，无法读取倒数日数据"
            val events = RiziStore(ctx).load()
            val today = LocalDate.now()
            val upcoming = RiziLogic.filterVisible(events, "upcoming", "", today).size
            val past = RiziLogic.filterVisible(events, "past", "", today).size
            """{"total":${events.size},"upcoming":$upcoming,"past":$past,"repeat":${events.count { it.repeat }}}"""
        }
    }
}
