package com.qzkt.timetable.data.market

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 插件市场的本地状态：用户固定的公钥、TOFU 记住的仓库公钥、已安装记录。
 *
 * 放在 filesDir/kotion/market/ 下，不塞进 DataStore：
 * - 固定公钥是「信任锚」，跟着备份导出只会扩大信任面；
 * - 已安装记录描述的是 filesDir/kotion/plugins/ 里的文件，跟着插件目录走才对。
 */
object MarketStore {

    /** 市场状态目录（相对 filesDir）。 */
    const val DIR = "kotion/market"

    private const val PINNED_FILE = "pinned-keys.json"
    private const val TOFU_FILE = "tofu-keys.json"
    private const val INSTALLED_FILE = "installed.json"
    private const val REPO_CACHE_FILE = "repo-cache.json"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** 一把公钥的本地记录。 */
    @Serializable
    data class KeyRecord(
        val id: String,
        val alg: String = "ed25519",
        val publicKey: String,
    )

    @Serializable
    data class KeyFile(val keys: List<KeyRecord> = emptyList())

    /** TOFU 记住的仓库公钥（连同仓库地址，换仓库就重新记）。 */
    @Serializable
    data class TofuFile(
        val repo: String = "",
        val keys: List<KeyRecord> = emptyList(),
    )

    /** 一个已安装插件的记录。 */
    @Serializable
    data class InstalledRecord(
        val name: String,
        val version: String,
        val sha256: String = "",
        val size: Long = 0,
        /** 插件文件名（相对 kotion/plugins/）。 */
        val file: String = "",
        val installedAt: Long = 0,
    )

    @Serializable
    data class InstalledFile(val plugins: List<InstalledRecord> = emptyList())

    /**
     * 远端仓库最近一次成功拉取的索引缓存。
     *
     * 只存仓库的两份 JSON 原文（repository.json / index.json），不存插件包 ——
     * 断网时能列出云端插件与版本，但安装仍要联网下载。原文原样留着，
     * 读回来时重新解析、重新验签，缓存文件被改过同样会被验签拦下。
     */
    @Serializable
    data class RepoCache(
        val url: String = "",
        val fetchedAt: Long = 0,
        val repository: String = "",
        val index: String = "",
    )

    private fun dir(context: Context): File =
        File(context.filesDir, DIR).apply { if (!isDirectory) mkdirs() }

    private fun file(context: Context, name: String): File = File(dir(context), name)

    private fun writeText(context: Context, name: String, content: String) {
        runCatching { file(context, name).writeText(content) }
    }

    // ── 用户固定的公钥 ──────────────────────────────────────

    fun pinnedKeys(context: Context): List<KeyRecord> {
        val file = file(context, PINNED_FILE)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(KeyFile.serializer(), file.readText()).keys
        }.getOrDefault(emptyList())
    }

    /** 固定一把公钥（同 id 覆盖）。 */
    fun addPinnedKey(context: Context, record: KeyRecord) {
        val current = pinnedKeys(context).filterNot { it.id == record.id } + record
        writeText(
            context,
            PINNED_FILE,
            json.encodeToString(KeyFile.serializer(), KeyFile(current)),
        )
    }

    /** 取消固定。 */
    fun removePinnedKey(context: Context, id: String) {
        val current = pinnedKeys(context).filterNot { it.id == id }
        writeText(
            context,
            PINNED_FILE,
            json.encodeToString(KeyFile.serializer(), KeyFile(current)),
        )
    }

    // ── TOFU 记忆 ──────────────────────────────────────────

    fun tofuState(context: Context): TofuFile {
        val file = file(context, TOFU_FILE)
        if (!file.isFile) return TofuFile()
        return runCatching {
            json.decodeFromString(TofuFile.serializer(), file.readText())
        }.getOrDefault(TofuFile())
    }

    fun saveTofuState(context: Context, repo: String, keys: List<KeyRecord>) {
        writeText(
            context,
            TOFU_FILE,
            json.encodeToString(TofuFile.serializer(), TofuFile(repo, keys)),
        )
    }

    // ── 已安装记录 ──────────────────────────────────────────

    fun installed(context: Context): List<InstalledRecord> {
        val file = file(context, INSTALLED_FILE)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(InstalledFile.serializer(), file.readText()).plugins
        }.getOrDefault(emptyList())
    }

    fun recordInstalled(context: Context, record: InstalledRecord) {
        val current = installed(context).filterNot { it.name == record.name } + record
        writeText(
            context,
            INSTALLED_FILE,
            json.encodeToString(InstalledFile.serializer(), InstalledFile(current)),
        )
    }

    fun removeInstalled(context: Context, name: String) {
        val current = installed(context).filterNot { it.name == name }
        writeText(
            context,
            INSTALLED_FILE,
            json.encodeToString(InstalledFile.serializer(), InstalledFile(current)),
        )
    }

    // ── 远端索引缓存 ────────────────────────────────────────

    /** 读上次缓存的远端索引；没有或内容不完整时返回 null。 */
    fun repoCache(context: Context): RepoCache? {
        val file = file(context, REPO_CACHE_FILE)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString(RepoCache.serializer(), file.readText())
        }.getOrNull()?.takeIf { it.url.isNotBlank() && it.index.isNotBlank() }
    }

    /** 写入远端索引缓存（同一时刻只留最近一个仓库的）。 */
    fun saveRepoCache(context: Context, url: String, repository: String, index: String) {
        writeText(
            context,
            REPO_CACHE_FILE,
            json.encodeToString(
                RepoCache.serializer(),
                RepoCache(
                    url = url,
                    fetchedAt = System.currentTimeMillis(),
                    repository = repository,
                    index = index,
                ),
            ),
        )
    }

    /** 清掉索引缓存（换仓库 / 手动清理时用）。 */
    fun clearRepoCache(context: Context) {
        runCatching { file(context, REPO_CACHE_FILE).delete() }
    }
}
