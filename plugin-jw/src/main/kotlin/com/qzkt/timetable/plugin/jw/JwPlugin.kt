package com.qzkt.timetable.plugin.jw

import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.jw.jwDns
import com.qzkt.timetable.jw.jwLog
import com.qzkt.timetable.plugin.ComposableToolScreen
import okhttp3.Dns

/**
 * 教务插件：教务接口层（JwAdapter 双适配器 + 课表/成绩/考试解析 + 数据模型）+ 教务页面。
 *
 * 教务页（ui/academic / ui/grades，包名不变）随本插件一起走插件市场分发：
 * 插件从市场装上并加载后，宿主工具页才会出现「教务」入口（见下面的工具注册）。
 * 宿主不再自带教务入口 —— 没装这个插件，工具页就没有教务这一项。
 *
 * 页面里课表与选课两块内容由宿主通过 [AcademicHost] 桥提供（宿主的数据层不能反向依赖插件），
 * 成绩 / 考试页由本插件自己提供。
 */
class JwPlugin(private val dns: Dns = Dns.SYSTEM) : KotionPlugin {

    override val name: String = "教务"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        jwLog = { level, message, error ->
            when (level) {
                "WARN" -> api.logger.w(name, message, error)
                "ERROR" -> api.logger.e(name, message, error)
                else -> api.logger.i(name, message)
            }
        }
        jwDns = dns
        // 工具页入口：装上这个插件才会出现在工具页（宿主零改动，入口由注册表生成）
        api.registerTool(
            ToolDescriptor.of(
                id = "academic",
                title = "教务",
                subtitle = "课表 · 成绩 · 考试安排 · 选课",
                artifact = ComposableToolScreen { onBack -> AcademicToolRoot(onBack) },
                icon = "School",
            ),
        )
        api.on(Events.ON_APP_CREATE) { _ ->
            api.logger.i(name, "教务接口层就绪（QzJsxsd / QzAppDo 两套适配器可用）")
        }
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "academic") api.logger.i(name, "打开教务页面")
        }
    }
}
