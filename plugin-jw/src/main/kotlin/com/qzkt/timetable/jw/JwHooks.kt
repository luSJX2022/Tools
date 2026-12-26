package com.qzkt.timetable.jw

import okhttp3.Dns

/**
 * 插件日志出口与出网 DNS：JwPlugin.setup 注入（级别 INFO / WARN / ERROR，消息，异常；
 * DNS 由宿主在装载后统一注入成 IPv4 优先的 Ipv4FirstDns——插件 setup 里写的只是默认系统 DNS，市场装进来的插件构造器拿不到宿主实例）。两个钩子让本模块不依赖
 * app 的 PluginLog / data.net —— 方案八.4 的隔离原则同样适用于依赖方向。
 */
var jwLog: (level: String, message: String, error: Throwable?) -> Unit = { _, _, _ -> }

var jwDns: Dns = Dns.SYSTEM

/**
 * 教务登录态快照：宿主从自己的设置存储桥接过来（本模块不依赖宿主的 SettingsStore，
 * 方案八.4 的隔离原则同样适用于依赖方向）。
 */
data class JwCredentials(
    val baseUrl: String,
    val username: String,
    val password: String,
    val sessionCookie: String,
    val hasSession: Boolean,
)
