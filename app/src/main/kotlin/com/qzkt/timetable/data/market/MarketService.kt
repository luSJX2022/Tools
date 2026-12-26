package com.qzkt.timetable.data.market

import android.content.Context
import com.qzkt.kotion.v2.RepoIndex
import com.qzkt.kotion.v2.RepoTrust
import com.qzkt.kotion.v2.ReleaseVersion
import com.qzkt.kotion.v2.RepositoryIndex
import com.qzkt.kotion.v2.RepositoryMeta
import com.qzkt.timetable.data.net.ipv4First
import com.qzkt.timetable.plugin.ExternalPlugins
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** 市场流程里的失败。message 直接给用户看。 */
open class MarketException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 信任相关的失败：公钥变了、签名对不上、信任锚缺失。
 *
 * 这类失败**不回落**到内置仓库——公钥变了就是安全事件，
 * 悄悄换成另一个来源只会把问题盖住。
 */
class TrustException(message: String) : MarketException(message)

/**
 * 插件市场：拉仓库、验签、下载安装。
 *
 * 校验顺序按仓库规范来：先验条目签名，再下载，然后比 size 与 sha256，
 * 任何一步不过就拒绝安装，不做「部分可用」。
 */
class MarketService(private val context: Context) {

    /** 仓库来源。 */
    sealed interface Source {
        val label: String

        /** 内置示例仓库：应用 assets 里的 kotion-repo/，随包发布，离线可用。 */
        data object Builtin : Source {
            override val label: String get() = "内置示例仓库"
        }

        /** 用户配置的远程仓库。 */
        data class Remote(val url: String) : Source {
            override val label: String get() = url
        }
    }

    /** 信任结论。 */
    data class TrustReport(
        val mode: RepoTrust.Mode,
        /** 是否做了签名校验（仅校验模式下为 false）。 */
        val signatureChecked: Boolean,
        /** 索引级验签结论。 */
        val indexVerdict: RepoTrust.Verdict?,
        /** 条目级验签结论，键是 name@version。 */
        val entryVerdicts: Map<String, RepoTrust.Verdict>,
        /** 本次实际用于验签的公钥编号。 */
        val trustedKeyIds: List<String>,
        val warnings: List<String>,
    )

    /** 一次拉取的完整结果。 */
    data class Snapshot(
        val source: Source,
        val meta: RepositoryMeta,
        val index: RepositoryIndex,
        val trust: TrustReport,
        /**
         * 非空表示这份快照来自本地缓存的远端索引（值是上次拉取成功的时间，毫秒）。
         *
         * 列表与版本信息照常能看，但插件包本身没有缓存 —— 安装仍然要联网下载。
         */
        val cachedAt: Long? = null,
    )

    /** 拉取结果。 */
    data class LoadResult(
        val snapshot: Snapshot,
        /** 回落到内置仓库时的说明；正常拉到远程仓库时为空。 */
        val fallbackNotice: String? = null,
    )

    /** 安装结果。 */
    data class InstallOutcome(
        val name: String,
        val version: String,
        /** 插件文件名。 */
        val file: String,
        /** 入口类全限定名。 */
        val entries: List<String>,
        val size: Long,
        val signatureVerified: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val client = OkHttpClient.Builder()
        .ipv4First()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 内置示例仓库在 assets 里的目录。 */
    private val assetRoot = "kotion-repo"

    // ── 拉取 ────────────────────────────────────────────────

    /**
     * 拉一个仓库：元信息 + 索引，并按信任模式做验签。
     *
     * 仓库地址留空就是内置示例仓库。
     */
    suspend fun load(repoUrl: String, mode: RepoTrust.Mode): Snapshot = withContext(Dispatchers.IO) {
        val source = sourceOf(repoUrl)
        val repoText = readRepoText(source, "repository.json")
        val indexText = readRepoText(source, "index.json")
        val snapshot = parseSnapshot(source, repoText, indexText, mode)
        // 远端仓库拉成功一次就落盘：之后断网时还能列出云端插件与版本（见 loadWithFallback）。
        // 只缓存远端：内置仓库本来就在 assets 里，不用再抄一份。
        if (source is Source.Remote) {
            runCatching { MarketStore.saveRepoCache(context, source.url, repoText, indexText) }
        }
        snapshot
    }

    /** 把仓库的两份 JSON 解析成快照并做验签；读远端 / 读缓存走的是同一条路。 */
    private fun parseSnapshot(
        source: Source,
        repoText: String,
        indexText: String,
        mode: RepoTrust.Mode,
    ): Snapshot {
        val meta = RepoIndex.parseMeta(parseObject(repoText))
        val index = RepoIndex.parseIndex(parseObject(indexText))
        val trust = evaluateTrust(source, meta, index, mode)
        return Snapshot(source, meta, index, trust)
    }

    /**
     * 拉仓库；远程不可用时按这个顺序兜底：
     *
     * 1. **上次拉取的本地缓存**（同一个仓库地址才用）—— 断网也能列出云端插件与版本；
     * 2. 没有缓存才回落到 App 内置示例仓库。
     *
     * 兜底只处理「拿不到」的情况（网络不通、仓库不存在、文件损坏）；
     * 信任类失败（[TrustException]）原样抛出去，不降级。
     */
    suspend fun loadWithFallback(repoUrl: String, mode: RepoTrust.Mode): LoadResult {
        val trimmed = repoUrl.trim()
        if (trimmed.isEmpty()) return LoadResult(load("", mode))
        return try {
            LoadResult(load(trimmed, mode))
        } catch (e: TrustException) {
            throw e
        } catch (e: Exception) {
            val reason = e.message ?: "未知错误"
            val cached = cachedSnapshot(trimmed, mode)
            if (cached != null) {
                val notice = "远程仓库不可用（" + reason + "），正在使用上次拉取的本地缓存（" +
                    formatCachedAt(cached.cachedAt ?: 0L) + "）；安装插件仍需联网"
                LoadResult(cached, notice)
            } else {
                val notice = "远程仓库不可用（" + reason + "），已回落到内置示例仓库"
                LoadResult(load("", mode), notice)
            }
        }
    }

    /**
     * 读上次缓存的远端索引。
     *
     * 地址对不上就返回 null（换了仓库不能用别人的缓存）；
     * 缓存内容照样重新验签 —— 缓存文件被改过会体现在信任结论里，不会静默放行。
     * 信任失败不吞：公钥对不上属于安全事件，按 [TrustException] 原样抛出。
     */
    private fun cachedSnapshot(repoUrl: String, mode: RepoTrust.Mode): Snapshot? {
        val cache = MarketStore.repoCache(context) ?: return null
        val url = if (repoUrl.endsWith("/")) repoUrl else repoUrl + "/"
        if (cache.url != url) return null
        return try {
            val source = Source.Remote(url)
            parseSnapshot(source, cache.repository, cache.index, mode).copy(cachedAt = cache.fetchedAt)
        } catch (e: TrustException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun formatCachedAt(ms: Long): String =
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(ms))

    /** 仓库地址 → 来源。 */
    fun sourceOf(repoUrl: String): Source {
        val trimmed = repoUrl.trim()
        if (trimmed.isEmpty()) return Source.Builtin
        return Source.Remote(if (trimmed.endsWith("/")) trimmed else trimmed + "/")
    }

    // ── 安装 ────────────────────────────────────────────────

    /**
     * 下载并安装一个版本。
     *
     * 顺序：条目签名 → 下载 → size/sha256 → 入口类 → 落盘。
     */
    suspend fun install(
        snapshot: Snapshot,
        name: String,
        version: String,
    ): Result<InstallOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val plugin = snapshot.index.find(name) ?: error("仓库里没有这个插件：" + name)
            val release = plugin.versions.firstOrNull { it.version == version }
                ?: error("仓库里没有这个版本：" + version)

            // 1) 条目签名
            if (snapshot.trust.signatureChecked) {
                val verdict = snapshot.trust.entryVerdicts[name + "@" + version]
                if (verdict == null || !verdict.ok) {
                    error("条目签名校验未通过：" + (verdict?.reason ?: "缺少验签结论"))
                }
            }

            // 2) 下载
            val bytes = readArtifact(snapshot.source, snapshot.index, release.url)

            // 3) 大小与摘要
            if (release.size > 0 && bytes.size.toLong() != release.size) {
                error("制品大小不符：期望 " + release.size + " 字节，实际 " + bytes.size + " 字节")
            }
            val digest = sha256Hex(bytes)
            if (!digest.equals(release.sha256, ignoreCase = true)) {
                error("制品 sha256 与索引不一致，疑似被篡改")
            }

            // 4) 入口类：索引里声明了就用索引的，否则从包里的 manifest.json 读
            val entries = release.entries.ifEmpty { readEntriesFromPackage(bytes) }
            if (entries.isEmpty()) {
                error("这个包没有声明入口类（索引无 entries，包里也没有 manifest.json），无法装载")
            }

            // 5) 落盘
            val fileName = artifactFileName(release.url)
            val dir = pluginsDir()
            if (!dir.isDirectory) dir.mkdirs()
            // 先清掉同名旧文件：换扩展名后旧文件还在的话，插件会被加载两次
            for (old in dir.listFiles().orEmpty()) {
                if (old.name == name + ".apk" || old.name == name + ".dex" || old.name == name + ".json") {
                    old.delete()
                }
            }
            val target = File(dir, name + "." + fileName)
            target.writeBytes(bytes)
            // 制品必须落成只读文件：Android 14 起 ART 拒绝加载「可写」的 dex，
            // 直接报 "Writable dex file ... is not allowed"，插件装上也是加载失败。
            target.setReadOnly()
            File(dir, name + ".json").writeText(
                json.encodeToString(
                    ExternalPlugins.Manifest.serializer(),
                    ExternalPlugins.Manifest(entries = entries),
                ),
            )
            MarketStore.recordInstalled(
                context,
                MarketStore.InstalledRecord(
                    name = name,
                    version = version,
                    sha256 = digest,
                    size = bytes.size.toLong(),
                    file = target.name,
                    installedAt = System.currentTimeMillis(),
                ),
            )
            InstallOutcome(
                name = name,
                version = version,
                file = target.name,
                entries = entries,
                size = bytes.size.toLong(),
                signatureVerified = snapshot.trust.signatureChecked,
            )
        }.let { result ->
            // 缓存索引离线可看，但插件包没有缓存：安装失败时把原因说清楚，
            // 别让用户对着「Unable to resolve host」猜是不是插件坏了
            val cause = result.exceptionOrNull()
            if (cause != null && snapshot.cachedAt != null) {
                Result.failure(
                    MarketException(
                        "当前显示的是本地缓存，安装需要联网（" + (cause.message ?: "未知错误") + "）",
                        cause,
                    ),
                )
            } else {
                result
            }
        }
    }

    /** 卸载：删掉插件文件与外置清单，并清掉已安装记录。 */
    fun uninstall(name: String): Boolean {
        val dir = pluginsDir()
        var removed = false
        for (file in dir.listFiles().orEmpty()) {
            if (file.name == name + ".apk" || file.name == name + ".dex" || file.name == name + ".json") {
                // 制品是只读文件（Android 14 要求），删之前先恢复可写
                file.setWritable(true)
                removed = file.delete() || removed
            }
        }
        MarketStore.removeInstalled(context, name)
        return removed
    }

    // ── 信任 ────────────────────────────────────────────────

    /**
     * 按信任模式算出「这次拿哪些公钥验签」，并给出验签结论。
     *
     * PINNED 只认用户手动固定的公钥；TOFU 第一次记住仓库公钥、之后变了就拒绝；
     * OPEN 不验签，只留 sha256。
     */
    private fun evaluateTrust(
        source: Source,
        meta: RepositoryMeta,
        index: RepositoryIndex,
        mode: RepoTrust.Mode,
    ): TrustReport {
        val warnings = ArrayList<String>()
        val repoKeys = meta.keys.map { RepoTrust.TrustedKey(it.id, it.publicKey) }
        val checked: Boolean
        val trusted: List<RepoTrust.TrustedKey>

        when (mode) {
            RepoTrust.Mode.OPEN -> {
                checked = false
                trusted = emptyList()
                warnings += "当前是「仅校验」模式：不验签名，只校验制品 sha256"
            }

            RepoTrust.Mode.PINNED -> {
                checked = true
                trusted = MarketStore.pinnedKeys(context)
                    .map { RepoTrust.TrustedKey(it.id, it.publicKey) }
                if (trusted.isEmpty()) {
                    warnings += "还没有固定任何公钥：索引与插件都会因为无法验签而被拒绝"
                }
            }

            RepoTrust.Mode.TOFU -> {
                checked = true
                trusted = when (source) {
                    is Source.Builtin -> {
                        // 信任锚随应用发布，仓库公钥变了只能是应用更新
                        repoKeys
                    }

                    is Source.Remote -> {
                        val stored = MarketStore.tofuState(context)
                        when {
                            stored.repo.isBlank() -> {
                                warnings += "首次访问：已记住该仓库的公钥，之后公钥变化会被拒绝"
                                MarketStore.saveTofuState(context, source.url, repoKeys.toRecords())
                                repoKeys
                            }

                            stored.repo != source.url -> {
                                warnings += "仓库地址变了，已重新记住该仓库的公钥"
                                MarketStore.saveTofuState(context, source.url, repoKeys.toRecords())
                                repoKeys
                            }

                            else -> {
                                val current = repoKeys.map { it.id to it.publicKey }.toSet()
                                val remembered = stored.keys.map { it.id to it.publicKey }.toSet()
                                if (current != remembered) {
                                    throw TrustException(
                                        "仓库公钥与首次访问时不一致，已拒绝加载。" +
                                            "如果仓库确实换了发布密钥，请把信任模式改成「仅校验」或先清掉记忆再重新信任。"
                                    )
                                }
                                stored.keys.map { RepoTrust.TrustedKey(it.id, it.publicKey) }
                            }
                        }
                    }
                }
            }
        }

        val indexVerdict = if (checked) RepoTrust.verifyIndex(index, trusted) else null
        val entryVerdicts = HashMap<String, RepoTrust.Verdict>()
        if (checked) {
            for (plugin in index.plugins) {
                for (release in plugin.versions) {
                    entryVerdicts[plugin.name + "@" + release.version] =
                        RepoTrust.verifyEntry(release, trusted)
                }
            }
        }
        if (checked && indexVerdict != null && !indexVerdict.ok) {
            warnings += "索引签名校验未通过：" + indexVerdict.reason
        }
        return TrustReport(
            mode = mode,
            signatureChecked = checked,
            indexVerdict = indexVerdict,
            entryVerdicts = entryVerdicts,
            trustedKeyIds = trusted.map { it.id },
            warnings = warnings,
        )
    }

    // ── IO ──────────────────────────────────────────────────

    private fun readRepoText(source: Source, name: String): String =
        String(readRepoBytes(source, name), Charsets.UTF_8)

    private fun readRepoBytes(source: Source, name: String): ByteArray = when (source) {
        is Source.Builtin -> context.assets.open(assetRoot + "/" + name).use { it.readBytes() }
        is Source.Remote -> httpGet(source.url.trimEnd('/') + "/" + name)
    }

    /**
     * 读制品。
     *
     * 相对地址挂在 index.baseUrl 下（没写 baseUrl 就挂在仓库地址下）；
     * 写绝对地址的直接照用。
     */
    private fun readArtifact(source: Source, index: RepositoryIndex, url: String): ByteArray =
        when (source) {
            is Source.Builtin -> context.assets
                .open(assetRoot + "/" + url.trimStart('/'))
                .use { it.readBytes() }

            is Source.Remote -> {
                val target = if (url.startsWith("http://") || url.startsWith("https://")) {
                    url
                } else {
                    val base = index.baseUrl.ifBlank { source.url }
                    base.trimEnd('/') + "/" + url.trimStart('/')
                }
                httpGet(target)
            }
        }

    private fun httpGet(url: String): ByteArray {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP " + response.code + "：" + url)
            return response.body?.bytes() ?: error("空响应：" + url)
        }
    }

    private fun pluginsDir(): File = File(context.filesDir, ExternalPlugins.DIR)

    /** 受信任公钥 → 本地存储记录。 */
    private fun List<RepoTrust.TrustedKey>.toRecords(): List<MarketStore.KeyRecord> =
        map { MarketStore.KeyRecord(id = it.id, publicKey = it.publicKey) }

    /** 制品文件名：外置装载只认 .dex 与 .apk，包格式按 zip 走 .apk。 */
    private fun artifactFileName(url: String): String {
        val tail = url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
        val extension = tail.substringAfterLast('.', "").lowercase()
        return if (extension == "dex" || extension == "apk") extension else "apk"
    }

    /**
     * 从插件包里读入口类。
     *
     * 包是 zip，里面有 manifest.json（单插件）或一组 manifest（bundle）；
     * 入口类在 manifest 的 entry.class。
     */
    private fun readEntriesFromPackage(bytes: ByteArray): List<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.substringAfterLast('/') == "manifest.json") {
                        out += extractEntryClasses(String(zip.readBytes(), Charsets.UTF_8))
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        return out.toList()
    }

    private fun extractEntryClasses(text: String): List<String> {
        val out = ArrayList<String>()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return out
        val single = root["entry"] as? JsonObject
        val singleClass = (single?.get("class") as? JsonPrimitive)?.content
        if (!singleClass.isNullOrBlank()) out += singleClass
        val bundle = root["entries"] as? JsonArray
        if (bundle != null) {
            for (item in bundle) {
                val obj = item as? JsonObject ?: continue
                val cls = ((obj["entry"] as? JsonObject)?.get("class") as? JsonPrimitive)?.content
                if (!cls.isNullOrBlank()) out += cls
            }
        }
        return out
    }

    private fun parseObject(text: String): JsonObject =
        json.parseToJsonElement(text) as? JsonObject
            ?: throw MarketException("仓库文件不是合法 JSON 对象")

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = "0123456789abcdef"
        val sb = StringBuilder(digest.size * 2)
        for (byte in digest) {
            sb.append(hex[(byte.toInt() shr 4) and 0xF])
            sb.append(hex[byte.toInt() and 0xF])
        }
        return sb.toString()
    }
}
