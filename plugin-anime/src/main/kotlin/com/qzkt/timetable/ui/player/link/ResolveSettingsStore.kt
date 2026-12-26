package com.qzkt.timetable.ui.player.link

import android.content.Context

/**
 * 链接解析模块自己的设置，和全局应用设置互不相干。
 *
 * - [Settings.defaultHeaders]：默认请求头（一行一个「名称: 值」）。
 *   解析页 / 批量页没手填请求头时用它兜底，防盗链站不用每次都粘贴一遍。
 * - [Settings.saveHistory]：是否把解析成功的链接记进「最近解析」。
 * - [Settings.downloadMaxHeight]：下载默认清晰度上限（1080 / 720 / 480，0=不限高取最高）。
 *   批量页拿它当默认值，首页解析完也按它预选一档；用户在界面上另选时以界面为准。
 *
 * 存在独立的 SharedPreferences 里，改这里不影响全局设置页。
 */
class ResolveSettingsStore(context: Context) {

    data class Settings(
        val defaultHeaders: String = "",
        val saveHistory: Boolean = true,
        val downloadMaxHeight: Int = 0,
    )

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): Settings = Settings(
        defaultHeaders = prefs.getString(KEY_DEFAULT_HEADERS, "").orEmpty(),
        saveHistory = prefs.getBoolean(KEY_SAVE_HISTORY, true),
        downloadMaxHeight = prefs.getInt(KEY_DOWNLOAD_MAX_HEIGHT, 0),
    )

    fun save(settings: Settings) {
        prefs.edit()
            .putString(KEY_DEFAULT_HEADERS, settings.defaultHeaders)
            .putBoolean(KEY_SAVE_HISTORY, settings.saveHistory)
            .putInt(KEY_DOWNLOAD_MAX_HEIGHT, settings.downloadMaxHeight)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "resolve_settings"
        const val KEY_DEFAULT_HEADERS = "default_headers"
        const val KEY_SAVE_HISTORY = "save_history"
        const val KEY_DOWNLOAD_MAX_HEIGHT = "download_max_height"
    }
}