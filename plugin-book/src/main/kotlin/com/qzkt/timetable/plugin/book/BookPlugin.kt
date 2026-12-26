package com.qzkt.timetable.plugin.book

import android.content.Context
import com.qzkt.kotion.Events
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.kotion.ToolDescriptor
import com.qzkt.timetable.data.book.BookStore
import com.qzkt.timetable.data.book.bookDns
import com.qzkt.timetable.data.book.bookLog
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.ui.book.BookRoot
import okhttp3.Dns

/**
 * 第六个物理拆出的插件：图书（本地 TXT / DOCX 书架 + 在线书源 + 阅读器）。
 *
 * 书城抓取（okhttp + jsoup）与阅读页都在原包（data.book / ui.book，包名不变）；
 * 插件负责注册入口与页面工厂，并把日志出口、出网 DNS 两个钩子接进来。
 * app 里的三条旧路由（BOOK / BOOK_SOURCE / BOOK_READ）保留为兼容层：
 * 插件启用时由 [BookRoot] 一个工件内部完成书架 → 书源 / 阅读器的切换（方案七.5）。
 */
class BookPlugin(
    private val appContext: Context? = null,
    private val dns: Dns = Dns.SYSTEM,
) : KotionPlugin {

    override val name: String = "图书"

    override val version: String = "1.0.0"

    override fun setup(api: PluginAPI) {
        bookLog = { level, message, error ->
            when (level) {
                "WARN" -> api.logger.w(name, message, error)
                "ERROR" -> api.logger.e(name, message, error)
                else -> api.logger.i(name, message)
            }
        }
        bookDns = dns
        val store = appContext?.let { BookStore(it) }
        if (store != null) {
            api.registerTool(
                ToolDescriptor.of(
                    id = "book",
                    route = "book",
                    title = "图书",
                    subtitle = "本地 TXT / DOCX 书架与在线书源阅读",
                    artifact = ComposableToolScreen { onBack -> BookRoot(store, onBack) },
                    icon = "MenuBook",
                ),
            )
        }
        api.on(Events.ON_TOOL_OPEN) { ctx ->
            if (ctx.data["toolId"] == "book") api.logger.i(name, "打开图书页面")
        }
    }
}
