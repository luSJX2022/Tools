package com.qzkt.kotion

/** 把所有日志行收进列表，单测断言用。 */
class CollectingLogger : PluginLogger {

    val lines = mutableListOf<String>()

    private fun record(level: String, plugin: String, message: String) {
        lines += "$level/$plugin: $message"
    }

    override fun i(plugin: String, message: String) = record("INFO", plugin, message)
    override fun w(plugin: String, message: String, error: Throwable?) = record("WARN", plugin, message)
    override fun e(plugin: String, message: String, error: Throwable?) = record("ERROR", plugin, message)
}
