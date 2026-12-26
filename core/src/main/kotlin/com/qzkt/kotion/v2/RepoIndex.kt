package com.qzkt.kotion.v2

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// 顶层别名：模型都挂在 [RepoIndex] 里，但验签、选版这些文件直接用类型名更顺手。
typealias RepositoryMeta = RepoIndex.RepositoryMeta
typealias RepositoryIndex = RepoIndex.RepositoryIndex
typealias PluginEntry = RepoIndex.PluginEntry
typealias ReleaseVersion = RepoIndex.ReleaseVersion
typealias PublicKey = RepoIndex.PublicKey

/**
 * 仓库索引与元信息的模型 + 解析 + 校验。
 *
 * 仓库布局（可托管在 Git 仓库、对象存储或任意 HTTP 目录）：
 * ```
 * repository.json                              仓库元信息与信任锚（发布者公钥）
 * index.json                                   插件索引（全部可安装版本）
 * packages/<name>/<version>/plugin.apk         制品
 * ```
 *
 * 与 Python 侧 `kotion.repo` 语义一致，共用同一份 golden 向量。
 */
object RepoIndex {

    /** 当前支持的仓库结构版本。 */
    const val REPO_VERSION = 1

    /** 仓库结构非法。code 是稳定的机器可读码，message 给人看。 */
    class RepoException(val code: String, message: String, val path: String = "") :
        Exception(message)

    /** 仓库元信息：信任锚（发布者公钥）。 */
    data class RepositoryMeta(
        val repoVersion: Int = REPO_VERSION,
        val name: String = "",
        val owner: String = "",
        val homepage: String = "",
        val description: String = "",
        val updatedAt: String = "",
        /** 公钥条目：id / alg / publicKey(base64 32 字节) / comment。 */
        val keys: List<PublicKey> = emptyList(),
        val raw: JsonObject = JsonObject(emptyMap()),
    ) {
        fun keyById(id: String): PublicKey? = keys.firstOrNull { it.id == id }
    }

    /** 一把发布公钥。 */
    data class PublicKey(
        val id: String,
        val alg: String = "ed25519",
        /** base64 编码的 32 字节 ed25519 公钥。 */
        val publicKey: String,
        val comment: String = "",
    )

    /** 一个可安装版本。 */
    data class ReleaseVersion(
        val version: String,
        /** 相对 baseUrl 的路径，或绝对 URL。 */
        val url: String,
        /** 制品字节的 sha256（64 位十六进制）。 */
        val sha256: String,
        val size: Long = 0,
        val apiMin: Int = 0,
        val apiMax: Int? = null,
        val astVersion: Int = 2,
        /** base64 编码的 ed25519 签名。 */
        val signature: String = "",
        val sigAlg: String = "ed25519",
        val publishedAt: String = "",
        val changelog: String = "",
        val dependencies: List<JsonObject> = emptyList(),
        val provides: List<JsonObject> = emptyList(),
        val requires: List<JsonObject> = emptyList(),
        /**
         * 外置插件入口类（Kotion 扩展字段，可选）。
         *
         * 仓库规范本身只描述制品；宿主要把制品装成「外置插件」时需要知道入口类名，
         * 所以这里允许索引条目直接声明。留空时宿主会从制品包内的 manifest.json 读。
         */
        val entries: List<String> = emptyList(),
        /** 原始条目：签名载荷要按原样规范化，解析后的模型不能替代它。 */
        val raw: JsonObject = JsonObject(emptyMap()),
    )

    /** 索引里的一个插件。 */
    data class PluginEntry(
        val name: String,
        val displayName: String = "",
        val description: String = "",
        val icon: String = "",
        val homepage: String = "",
        val license: String = "",
        val tags: List<String> = emptyList(),
        /** 按版本号升序。 */
        val versions: List<ReleaseVersion> = emptyList(),
    )

    /** 插件索引。 */
    data class RepositoryIndex(
        val repoVersion: Int = REPO_VERSION,
        val name: String = "",
        val owner: String = "",
        val baseUrl: String = "",
        val updatedAt: String = "",
        val signature: String = "",
        val sigAlg: String = "ed25519",
        val plugins: List<PluginEntry> = emptyList(),
        /** 原始索引：索引级签名载荷按原样规范化。 */
        val raw: JsonObject = JsonObject(emptyMap()),
    ) {
        fun find(name: String): PluginEntry? = plugins.firstOrNull { it.name == name }
    }

    /** 解析仓库元信息（信任锚）。 */
    fun parseMeta(doc: JsonObject): RepositoryMeta {
        val version = doc.int("repoVersion", REPO_VERSION)
        if (version > REPO_VERSION) {
            throw RepoException(
                "UNSUPPORTED_REPO_VERSION",
                "仓库版本 " + version + " 高于支持的 " + REPO_VERSION,
                "$.repoVersion",
            )
        }
        val keys = ArrayList<PublicKey>()
        val rawKeys = doc["keys"]
        if (rawKeys != null && rawKeys !is JsonArray) {
            throw RepoException("INVALID_TYPE", "keys 必须是数组", "$.keys")
        }
        if (rawKeys is JsonArray) {
            for ((index, item) in rawKeys.withIndex()) {
                val path = "$.keys[" + index + "]"
                if (item !is JsonObject) {
                    throw RepoException("INVALID_TYPE", "公钥条目必须是对象", path)
                }
                val id = item.str("id", "")
                if (id.isEmpty()) {
                    throw RepoException("MISSING_FIELD", "公钥缺少 id", path + ".id")
                }
                val alg = item.str("alg", "ed25519")
                if (alg != "ed25519") {
                    throw RepoException("UNSUPPORTED_ALG", "仅支持 ed25519 签名", path + ".alg")
                }
                val publicKey = item.str("publicKey", "")
                val decoded = decodeBase64(publicKey)
                    ?: throw RepoException("INVALID_KEY", "publicKey 必须是 base64", path + ".publicKey")
                if (decoded.size != 32) {
                    throw RepoException("INVALID_KEY", "ed25519 公钥必须是 32 字节", path + ".publicKey")
                }
                keys.add(PublicKey(id, alg, publicKey, item.str("comment", "")))
            }
        }
        return RepositoryMeta(
            repoVersion = version,
            name = doc.str("name", ""),
            owner = doc.str("owner", ""),
            homepage = doc.str("homepage", ""),
            description = doc.str("description", ""),
            updatedAt = doc.str("updatedAt", ""),
            keys = keys,
            raw = doc,
        )
    }

    /** 解析插件索引。 */
    fun parseIndex(doc: JsonObject): RepositoryIndex {
        val version = doc.int("repoVersion", REPO_VERSION)
        if (version > REPO_VERSION) {
            throw RepoException(
                "UNSUPPORTED_REPO_VERSION",
                "索引版本 " + version + " 高于支持的 " + REPO_VERSION,
                "$.repoVersion",
            )
        }
        val rawPlugins = doc["plugins"]
        if (rawPlugins !is JsonArray) {
            throw RepoException("INVALID_TYPE", "plugins 必须是数组", "$.plugins")
        }
        val entries = ArrayList<PluginEntry>()
        val seen = HashSet<String>()
        for ((pIndex, plugin) in rawPlugins.withIndex()) {
            val pPath = "$.plugins[" + pIndex + "]"
            if (plugin !is JsonObject) {
                throw RepoException("INVALID_TYPE", "插件条目必须是对象", pPath)
            }
            val name = plugin.str("name", "")
            if (name.isEmpty()) {
                throw RepoException("MISSING_FIELD", "缺少必填字段 name", pPath + ".name")
            }
            if (!seen.add(name)) {
                throw RepoException("DUPLICATE_PLUGIN", "索引中插件名重复: " + name, pPath + ".name")
            }
            val rawVersions = plugin["versions"]
            if (rawVersions !is JsonArray || rawVersions.isEmpty()) {
                throw RepoException("MISSING_VERSIONS", "插件 " + name + " 缺少 versions", pPath + ".versions")
            }
            val versions = ArrayList<ReleaseVersion>()
            for ((vIndex, item) in rawVersions.withIndex()) {
                val vPath = pPath + ".versions[" + vIndex + "]"
                if (item !is JsonObject) {
                    throw RepoException("INVALID_TYPE", "版本条目必须是对象", vPath)
                }
                val releaseVersion = item.str("version", "")
                if (releaseVersion.isEmpty()) {
                    throw RepoException("MISSING_FIELD", "缺少必填字段 version", vPath + ".version")
                }
                if (KVersion.parseOrNull(releaseVersion) == null) {
                    throw RepoException("INVALID_VERSION", "非法版本号: " + releaseVersion, vPath + ".version")
                }
                val url = item.str("url", "")
                if (url.isEmpty()) {
                    throw RepoException("MISSING_FIELD", "缺少必填字段 url", vPath + ".url")
                }
                val sha = item.str("sha256", "")
                if (sha.length != 64 || !sha.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
                    throw RepoException("INVALID_SHA256", "sha256 必须是 64 位十六进制", vPath + ".sha256")
                }
                val api = item["api"] as? JsonObject
                val apiMin = api?.int("minVersion", 0) ?: 0
                val apiMax = api?.get("maxVersion")?.let { (it as? JsonPrimitive)?.content?.toIntOrNull() }
                val astVersion = item.int("astVersion", 2)
                if (astVersion < 1) {
                    throw RepoException("INVALID_AST_VERSION", "astVersion 必须 >= 1", vPath + ".astVersion")
                }
                versions.add(
                    ReleaseVersion(
                        version = releaseVersion,
                        url = url,
                        sha256 = sha.lowercase(),
                        size = item.long("size", 0),
                        apiMin = apiMin,
                        apiMax = apiMax,
                        astVersion = astVersion,
                        signature = item.str("signature", ""),
                        sigAlg = item.str("sigAlg", "ed25519"),
                        publishedAt = item.str("publishedAt", ""),
                        changelog = item.str("changelog", ""),
                        dependencies = item.objects("dependencies"),
                        provides = item.objects("provides"),
                        requires = item.objects("requires"),
                        entries = item.strings("entries"),
                        raw = item,
                    )
                )
            }
            // 版本按 semver 升序，末尾即最高版
            versions.sortWith(compareBy { KVersion.parse(it.version) })
            entries.add(
                PluginEntry(
                    name = name,
                    displayName = plugin.str("displayName", ""),
                    description = plugin.str("description", ""),
                    icon = plugin.str("icon", ""),
                    homepage = plugin.str("homepage", ""),
                    license = plugin.str("license", ""),
                    tags = plugin.strings("tags"),
                    versions = versions,
                )
            )
        }
        return RepositoryIndex(
            repoVersion = version,
            name = doc.str("name", ""),
            owner = doc.str("owner", ""),
            baseUrl = doc.str("baseUrl", ""),
            updatedAt = doc.str("updatedAt", ""),
            signature = doc.str("signature", ""),
            sigAlg = doc.str("sigAlg", "ed25519"),
            plugins = entries,
            raw = doc,
        )
    }

    // ── JSON 取值小工具（带默认值，缺字段不报错） ────────────────

    private fun JsonObject.str(key: String, default: String): String =
        (this[key] as? JsonPrimitive)?.content ?: default

    private fun JsonObject.int(key: String, default: Int): Int =
        (this[key] as? JsonPrimitive)?.content?.toIntOrNull() ?: default

    private fun JsonObject.long(key: String, default: Long): Long =
        (this[key] as? JsonPrimitive)?.content?.toLongOrNull() ?: default

    private fun JsonObject.strings(key: String): List<String> {
        val raw = this[key] as? JsonArray ?: return emptyList()
        return raw.mapNotNull { (it as? JsonPrimitive)?.content }
    }

    private fun JsonObject.objects(key: String): List<JsonObject> {
        val raw = this[key] as? JsonArray ?: return emptyList()
        return raw.filterIsInstance<JsonObject>()
    }

    /** base64 解码（标准字母表，带填充）。失败返回 null。 */
    fun decodeBase64(text: String): ByteArray? = runCatching {
        java.util.Base64.getDecoder().decode(text)
    }.getOrNull()
}
