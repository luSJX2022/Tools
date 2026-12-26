package com.qzkt.kotion.v2

/**
 * 仓库信任模型与验签。
 *
 * 信任分两层，互补不可互替：
 * - sha256 覆盖制品字节，解决「传输 / 存储被篡改」；
 * - ed25519 覆盖发布者身份，解决「这份索引 / 这条记录到底是谁发的」。
 *
 * 签名只认「受信任的公钥」，而受信任公钥的来源由 [Mode] 决定：
 * - PINNED：只有用户手动固定的公钥，仓库自述的密钥一律不认；
 * - TOFU：第一次访问时记住仓库公钥，之后公钥变了直接拒绝；
 * - OPEN：不验签，只留 sha256。
 */
object RepoTrust {

    /** 信任模式。 */
    enum class Mode(val id: String, val label: String, val hint: String) {
        /** 只信用户显式固定的公钥。 */
        PINNED("PINNED", "固定密钥", "只信任你手动固定的公钥，仓库自述的密钥不算数"),

        /** 首次见到仓库时记住其公钥，之后公钥变化即拒绝。 */
        TOFU("TOFU", "首次信任", "第一次访问记住仓库公钥，之后公钥变了就拒绝"),

        /** 只校验 sha256，不验签。 */
        OPEN("OPEN", "仅校验", "不验签，只校验制品摘要，适合内网镜像或离线包"),
        ;

        companion object {
            fun from(id: String?): Mode = entries.firstOrNull { it.id == id } ?: TOFU
        }
    }

    /** 一把受信任的公钥。 */
    data class TrustedKey(val id: String, val publicKey: String)

    /** 验签结论。[ok] 为真时 [keyId] 是通过验证的公钥编号。 */
    data class Verdict(val ok: Boolean, val keyId: String? = null, val reason: String = "")

    /**
     * 索引级验签：对去掉 signature 的整个索引做规范化后验签。
     *
     * 索引签名是「这份清单整体没被改过」的凭据；条目签名再单独覆盖每条版本记录。
     */
    fun verifyIndex(index: RepositoryIndex, keys: List<TrustedKey>): Verdict {
        if (index.signature.isBlank()) return Verdict(false, reason = "索引没有签名")
        if (keys.isEmpty()) return Verdict(false, reason = "没有受信任的公钥")
        val signature = RepoIndex.decodeBase64(index.signature)
            ?: return Verdict(false, reason = "索引签名不是合法 base64")
        val payload = CanonicalJson.payload(index.raw)
        return verifyWith(signature, payload, keys)
    }

    /** 条目级验签：对去掉 signature 的单个版本条目做规范化后验签。 */
    fun verifyEntry(entry: ReleaseVersion, keys: List<TrustedKey>): Verdict {
        if (entry.signature.isBlank()) return Verdict(false, reason = "条目没有签名")
        if (keys.isEmpty()) return Verdict(false, reason = "没有受信任的公钥")
        val signature = RepoIndex.decodeBase64(entry.signature)
            ?: return Verdict(false, reason = "条目签名不是合法 base64")
        val payload = CanonicalJson.payload(entry.raw)
        return verifyWith(signature, payload, keys)
    }

    /** 逐把公钥试验，任一把通过即可（公钥数量少，开销可忽略）。 */
    private fun verifyWith(
        signature: ByteArray,
        payload: ByteArray,
        keys: List<TrustedKey>,
    ): Verdict {
        var reason = "签名与受信任公钥都不匹配"
        for (key in keys) {
            val publicKey = decodeKey(key.publicKey)
            if (publicKey == null) {
                reason = "公钥 " + key.id + " 不是合法的 32 字节 base64"
                continue
            }
            if (Ed25519.verify(publicKey, signature, payload)) {
                return Verdict(true, key.id)
            }
        }
        return Verdict(false, reason = reason)
    }

    private fun decodeKey(base64: String): ByteArray? {
        val decoded = RepoIndex.decodeBase64(base64) ?: return null
        return if (decoded.size == 32) decoded else null
    }
}
