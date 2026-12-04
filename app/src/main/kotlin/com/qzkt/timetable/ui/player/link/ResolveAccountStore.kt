package com.qzkt.timetable.ui.player.link

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 链接解析模块的账号：B站 / 抖音 / 芒果 TV 的登录 Cookie 各存一份（可多账号，解析时只用启用的第一条）。
 *
 * 为什么是 Cookie 不是账号密码：两个平台都没有给第三方用的登录接口，
 * 本项目现有机制就是拿浏览器里登录后的 Cookie 当凭据（B站 SESSDATA 提画质、
 * 抖音 sessionid 看登录可见作品），这里只是把它从「每次手填」变成「存下来自动带」。
 *
 * Cookie 是登录凭据，只存在本机应用私有目录，不上传任何地方。
 */
class ResolveAccountStore(context: Context) {

    data class Account(
        val id: Long,
        val platform: MediaPlatform,
        /** 用户自己起的备注名，区分大小号。 */
        val name: String,
        val cookie: String,
        val enabled: Boolean = true,
        val at: Long = System.currentTimeMillis(),
        /** 平台昵称（登录后从官方接口拿的）；拿不到为 null，界面退回备注名。 */
        val username: String? = null,
        /** 平台头像地址；拿不到为 null。 */
        val avatar: String? = null,
    )

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun entries(): List<Account> {
        val raw = prefs.getString(KEY_ACCOUNTS, "[]") ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val platform = runCatching { MediaPlatform.valueOf(obj.optString("platform")) }.getOrNull()
                ?: return@mapNotNull null
            Account(
                id = obj.optLong("id"),
                platform = platform,
                name = obj.optString("name"),
                cookie = obj.optString("cookie"),
                enabled = obj.optBoolean("enabled", true),
                at = obj.optLong("at"),
                username = obj.optString("username").ifBlank { null },
                avatar = obj.optString("avatar").ifBlank { null },
            )
        }.filter { it.cookie.isNotBlank() }
    }

    fun add(platform: MediaPlatform, name: String, cookie: String) {
        val trimmed = cookie.trim()
        if (trimmed.isEmpty()) return
        val account = Account(
            id = nextId(),
            platform = platform,
            name = name.trim().ifBlank { platform.label + "账号" },
            cookie = trimmed,
        )
        save(listOf(account) + entries())
    }

    fun setEnabled(id: Long, enabled: Boolean) {
        save(entries().map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    /** 登录保存后从官方接口拿到昵称 / 头像，回填进来。 */
    fun updateProfile(id: Long, username: String?, avatar: String?) {
        save(entries().map {
            if (it.id == id) it.copy(username = username?.ifBlank { null }, avatar = avatar?.ifBlank { null }) else it
        })
    }

    fun remove(id: Long) {
        save(entries().filterNot { it.id == id })
    }

    /** 解析某平台链接时自动带的 Cookie：取第一条启用的账号；没有则 null。 */
    fun cookieFor(platform: MediaPlatform): String? =
        entries().firstOrNull { it.platform == platform && it.enabled }?.cookie

    private fun save(accounts: List<Account>) {
        val array = JSONArray()
        accounts.forEach { account ->
            array.put(JSONObject().apply {
                put("id", account.id)
                put("platform", account.platform.name)
                put("name", account.name)
                put("cookie", account.cookie)
                put("enabled", account.enabled)
                put("at", account.at)
                put("username", account.username ?: "")
                put("avatar", account.avatar ?: "")
            })
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    private fun nextId(): Long {
        var id = System.currentTimeMillis()
        val existing = entries().map { it.id }.toSet()
        while (id in existing) id++
        return id
    }

    private companion object {
        const val PREFS_NAME = "resolve_accounts"
        const val KEY_ACCOUNTS = "accounts"
    }
}