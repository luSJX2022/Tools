package com.qzkt.kotion.v2

import com.qzkt.kotion.Kotion

/**
 * 选版：在仓库索引里给一个插件挑「当前宿主装得下」的版本。
 *
 * 过滤条件与 Python 侧 kotion.repo.select_release 一致：
 * 版本范围、预发布、宿主 API 区间、清单 AST 版本；
 * 多个候选时取版本号最高的。
 *
 * 与 Python 版的一个差别：这里把「为什么被排除」一起带出来。
 * 仓库规范要求报错时列出排除原因，而不是只说「没有可用版本」——
 * 用户看到「需要宿主 API 2，当前只有 1」才知道该升级宿主还是换版本。
 */
object RepoSelect {

    /** 一个被排除的版本与原因。 */
    data class Rejection(val version: String, val reason: String)

    /** 选版结果。 */
    data class Selection(
        val release: ReleaseVersion,
        /** 同插件下被排除的其它版本及原因（供界面提示）。 */
        val rejected: List<Rejection> = emptyList(),
    )

    fun select(
        index: RepositoryIndex,
        name: String,
        hostApiVersion: Int = Kotion.API_VERSION,
        supportedAstVersions: List<Int> = AstMigrator.SUPPORTED,
        versionRange: String = "*",
        allowPrerelease: Boolean = false,
    ): Selection? {
        val entry = index.find(name) ?: return null
        val range = runCatching { KVersionRange.parse(versionRange) }.getOrNull() ?: return null
        val candidates = ArrayList<ReleaseVersion>()
        val rejected = ArrayList<Rejection>()
        for (release in entry.versions) {
            val version = KVersion.parse(release.version)
            val reason = exclusionReason(
                release, version, hostApiVersion, supportedAstVersions, range, allowPrerelease,
            )
            if (reason == null) candidates.add(release) else rejected.add(Rejection(release.version, reason))
        }
        if (candidates.isEmpty()) return null
        candidates.sortBy { KVersion.parse(it.version) }
        return Selection(candidates.last(), rejected)
    }

    /**
     * 某个版本在当前宿主下装不装得下。
     *
     * 返回排除原因；null 表示可以装。界面里逐版本给按钮开关用的就是它。
     */
    fun check(
        release: ReleaseVersion,
        hostApiVersion: Int = Kotion.API_VERSION,
        supportedAstVersions: List<Int> = AstMigrator.SUPPORTED,
        versionRange: String = "*",
        allowPrerelease: Boolean = false,
    ): String? {
        val range = runCatching { KVersionRange.parse(versionRange) }.getOrNull()
            ?: return "版本范围非法：" + versionRange
        return exclusionReason(
            release, KVersion.parse(release.version), hostApiVersion, supportedAstVersions, range, allowPrerelease,
        )
    }

    /** 返回排除原因；null 表示这个版本可用。 */
    private fun exclusionReason(
        release: ReleaseVersion,
        version: KVersion,
        hostApiVersion: Int,
        supportedAstVersions: List<Int>,
        range: KVersionRange,
        allowPrerelease: Boolean,
    ): String? {
        if (version.isPrerelease && !allowPrerelease) return "预发布版本"
        if (!range.matches(version)) return "不在要求的版本范围 " + range.text
        if (release.apiMin > hostApiVersion) {
            return "需要宿主 API " + release.apiMin + "，当前只有 " + hostApiVersion
        }
        if (release.apiMax != null && hostApiVersion > release.apiMax) {
            return "宿主 API " + hostApiVersion + " 超出该版本支持的上限 " + release.apiMax
        }
        if (!supportedAstVersions.contains(release.astVersion)) {
            return "清单版本 " + release.astVersion + " 不受支持"
        }
        return null
    }
}
