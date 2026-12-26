package com.qzkt.timetable.ui.common

/**
 * WebView 登录页共用的链接与 Cookie 工具：快递登录页（:plugin-parcel）和影视链接解析的
 * 登录页（:plugin-anime）都走 WebView 抓会话，两个插件各自引 :ui-common 取用——
 * 插件之间不互相依赖，公共工具一律下沉到 ui-common。
 */

/**
 * 判断是不是「深链」：除网页协议外的 scheme（pinduoduo://、intent://、weixin:// 等）都要拦。
 * 纯函数，便于单测。相对地址（没有 scheme）属于网页内部跳转，返回 false。
 */
fun isDeepLinkScheme(url: String): Boolean {
    val scheme = url.substringBefore(':', "").trim().lowercase()
    if (scheme.isEmpty()) return false
    return scheme !in WEB_SCHEMES
}

private val WEB_SCHEMES = setOf("http", "https", "about", "data", "blob", "file", "javascript", "chrome")

/** 合并多段 Cookie；同名以后出现的为准（后面的域更贴近接口主机）。 */
fun mergeCookieStrings(vararg cookieHeaders: String?): String {
    val map = LinkedHashMap<String, String>()
    cookieHeaders.forEach { header ->
        header.orEmpty().split(';').forEach { part ->
            val item = part.trim()
            if (item.isEmpty()) return@forEach
            val name = item.substringBefore('=', "").trim()
            val value = item.substringAfter('=', "").trim()
            if (name.isNotEmpty()) map[name] = value
        }
    }
    return map.entries.filter { it.value.isNotEmpty() }.joinToString("; ") { it.key + "=" + it.value }
}
