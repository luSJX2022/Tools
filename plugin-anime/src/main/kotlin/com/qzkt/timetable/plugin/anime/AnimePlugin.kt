package com.qzkt.timetable.plugin.anime

import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.timetable.data.anime.animeDns
import com.qzkt.timetable.data.anime.animeLog
import okhttp3.Dns

/**
 * 第八个物理拆出的插件：影视/播放器（番剧源 + 链接解析 + media3 播放器 + 下载）。
 *
 * **能力插件**：data.anime / ui.anime / ui.player（含 link/ 解析器）整域迁出，包名不变；
 * 宿主的路由、备份、设置页继续按原 import 使用（app 依赖 :plugin-anime 后零改动）。
 * 影视各路由与 animeViewModel / 宿主设置（autoPlayNext）深度联动，不做工件注册；
 * PlaybackService 的 manifest 声明随库合并，运行时入口不变。
 */
class AnimePlugin(private val dns: Dns = Dns.SYSTEM) : KotionPlugin {

    override val name: String = "影视"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        animeLog = { level, message, error ->
            when (level) {
                "WARN" -> api.logger.w(name, message, error)
                "ERROR" -> api.logger.e(name, message, error)
                else -> api.logger.i(name, message)
            }
        }
        animeDns = dns
        api.on(Events.ON_APP_CREATE) { _ ->
            api.logger.i(name, "影视模块就绪（番剧源 / 链接解析 / 播放器可用）")
        }
    }
}
