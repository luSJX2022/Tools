package com.qzkt.kotion

/**
 * 插件日志出口。宿主负责把它接到真实日志通道（toolsapp 里是按插件名打 tag 的
 * PluginLog → filesDir/logs/app.log，设置里的日志页可按插件筛选），core 本身不做 IO。
 */
interface PluginLogger {

    fun i(plugin: String, message: String)

    fun w(plugin: String, message: String, error: Throwable? = null)

    fun e(plugin: String, message: String, error: Throwable? = null)

    /** 空实现：测试或不需要日志的宿主用。 */
    object NONE : PluginLogger {
        override fun i(plugin: String, message: String) = Unit
        override fun w(plugin: String, message: String, error: Throwable?) = Unit
        override fun e(plugin: String, message: String, error: Throwable?) = Unit
    }
}
