package com.qzkt.timetable.ui.tools

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 「密钥守护」的数据：TOTP 条目 + 访问锁配置。
 *
 * 存本地 DataStore。**明文存是刻意的取舍** —— 若用 EncryptedSharedPreferences，
 * 换机 / 恢复备份时容易解不开，而 TOTP 密钥丢了是灾难性的（很多服务恢复码只给一次）。
 * 这里保证「不联网、不外传」，风险面是「拿到设备的人能看到」。
 * 界面上会明确告知这一点，不做假的安全感。
 */
@Serializable
internal data class StoredOtp(
    val issuer: String = "",
    val account: String = "",
    val secret: String,
    val period: Int = 30,
    val digits: Int = 6,
    val algorithm: String = "SHA1",
    val addedAt: Long = 0L,
) {
    /** 解析 [algorithm] 成枚举，非法值退回 SHA1。 */
    val totpAlgorithm: Totp.Algorithm
        get() = when (algorithm.uppercase()) {
            "SHA256" -> Totp.Algorithm.SHA256
            "SHA512" -> Totp.Algorithm.SHA512
            else -> Totp.Algorithm.SHA1
        }

    /** 界面上的一行标题：「GitHub · me@example.com」。 */
    val title: String
        get() = listOf(issuer, account).filter { it.isNotBlank() }
            .joinToString(" · ").ifBlank { "未命名" }
}

/** 访问锁配置。[enabled] 为 false 时不要求验证。 */
@Serializable
internal data class GuardLock(
    val enabled: Boolean = false,
    /**
     * 锁的类型：totp = 用某个已录入条目验证；pin = 固定数字码。
     * 本机自用工具，pin 存明文并明示「这不是安全边界」——不做假的安全感。
     */
    val kind: String = "pin",
    val pin: String = "",
    /** totp 类型时用来验证的 secret（存 secret 本身，条目删了也还能验）。 */
    val totpSecret: String = "",
    /** 每次打开都要验证，还是本次运行内只验证一次。 */
    val everyOpen: Boolean = true,
    /**
     * 允许用系统指纹 / 面容解锁。
     *
     * 和 [kind] 是**并列**关系而不是替换：生物识别不可用（没录入 / 硬件不支持）时
     * 仍然退回 pin 或动态码，所以不会把用户锁死在门外。
     */
    val biometric: Boolean = false,
)

@Serializable
internal data class GuardData(
    val entries: List<StoredOtp> = emptyList(),
    val lock: GuardLock = GuardLock(),
)

private val Context.guardStore by preferencesDataStore(name = "key_guard")

private val GUARD_KEY = stringPreferencesKey("key_guard_data")

private val guardJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal class KeyGuardStore(private val context: Context) {

    val data: Flow<GuardData> = context.guardStore.data.map { prefs ->
        prefs[GUARD_KEY]?.let { raw ->
            runCatching { guardJson.decodeFromString(GuardData.serializer(), raw) }.getOrNull()
        } ?: GuardData()
    }

    /** 同步读一份快照：点开工具时要立刻判断是否上锁，等 Flow 会闪一下。 */
    suspend fun snapshot(): GuardData = data.first()

    suspend fun save(value: GuardData) {
        context.guardStore.edit { prefs ->
            prefs[GUARD_KEY] = guardJson.encodeToString(GuardData.serializer(), value)
        }
    }

    suspend fun addEntry(entry: StoredOtp) {
        val current = snapshot()
        // 同一个 secret 不重复加
        if (current.entries.any { it.secret == entry.secret }) return
        save(current.copy(entries = current.entries + entry))
    }

    suspend fun removeEntry(secret: String) {
        val current = snapshot()
        save(current.copy(entries = current.entries.filterNot { it.secret == secret }))
    }

    suspend fun updateLock(lock: GuardLock) {
        val current = snapshot()
        save(current.copy(lock = lock))
    }
}
