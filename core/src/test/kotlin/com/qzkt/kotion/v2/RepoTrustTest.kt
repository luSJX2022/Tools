package com.qzkt.kotion.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 仓库信任：Python 侧签的示例仓库，Kotlin 侧必须验得过；改一个字节就必须验不过。
 */
class RepoTrustTest {

    private fun repo(): Triple<RepositoryMeta, RepositoryIndex, String> {
        val repo = GoldenVectors.load()["repo"] as JsonObject
        val meta = RepoIndex.parseMeta(
            Json.parseToJsonElement(repo.text("metaText")) as JsonObject,
        )
        val index = RepoIndex.parseIndex(
            Json.parseToJsonElement(repo.text("indexText")) as JsonObject,
        )
        return Triple(meta, index, repo.text("publicKey"))
    }

    @Test
    fun 示例仓库的索引与条目签名都能验过() {
        val (meta, index, publicKey) = repo()
        val keys = listOf(RepoTrust.TrustedKey("k1", publicKey))
        val indexVerdict = RepoTrust.verifyIndex(index, keys)
        assertTrue(indexVerdict.reason, indexVerdict.ok)
        assertEquals("k1", indexVerdict.keyId)
        assertEquals(1, meta.keys.size)
        for (plugin in index.plugins) {
            for (release in plugin.versions) {
                val verdict = RepoTrust.verifyEntry(release, keys)
                assertTrue(plugin.name + "@" + release.version + "：" + verdict.reason, verdict.ok)
            }
        }
    }

    @Test
    fun 改一个字段条目签名就过不了() {
        val (_, index, publicKey) = repo()
        val keys = listOf(RepoTrust.TrustedKey("k1", publicKey))
        val plugin = index.plugins.first()
        val release = plugin.versions.first()
        // 只改 sha256，签名还是原来那份
        val raw = release.raw.toMutableMap()
        raw["sha256"] = JsonPrimitive("0".repeat(64))
        val tampered = release.copy(raw = JsonObject(raw))
        val verdict = RepoTrust.verifyEntry(tampered, keys)
        assertFalse(verdict.ok)
    }

    @Test
    fun 没有受信任公钥时直接拒绝() {
        val (_, index, _) = repo()
        val verdict = RepoTrust.verifyIndex(index, emptyList())
        assertFalse(verdict.ok)
        assertTrue(verdict.reason.contains("没有受信任的公钥"))
    }

    @Test
    fun 公钥不合法时不会崩() {
        val (_, index, _) = repo()
        val keys = listOf(RepoTrust.TrustedKey("bad", "不是 base64"))
        val verdict = RepoTrust.verifyIndex(index, keys)
        assertFalse(verdict.ok)
    }

    @Test
    fun 信任模式解析兜底到首次信任() {
        assertEquals(RepoTrust.Mode.TOFU, RepoTrust.Mode.from(null))
        assertEquals(RepoTrust.Mode.TOFU, RepoTrust.Mode.from("乱写"))
        assertEquals(RepoTrust.Mode.PINNED, RepoTrust.Mode.from("PINNED"))
        assertEquals(RepoTrust.Mode.OPEN, RepoTrust.Mode.from("OPEN"))
    }
}
