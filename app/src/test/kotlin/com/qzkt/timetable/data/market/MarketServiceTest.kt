package com.qzkt.timetable.data.market

import com.qzkt.kotion.v2.RepoTrust
import com.qzkt.timetable.plugin.ExternalPlugins
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 插件市场的端到端验证（Robolectric）。
 *
 * 用的是随应用打包的内置仓库：它是线上市场仓库的副本（真实 index.json +
 * 真实 ed25519 签名 + 真实插件制品），所以这里过的是
 * 「拉取 → 验签 → 校验摘要 → 落盘外置清单」整条链路，
 * 不是把每一步 mock 掉的自娱自乐。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MarketServiceTest {

    private fun service(): MarketService = MarketService(RuntimeEnvironment.getApplication())

    @Test
    fun 内置仓库能拉下来且验签通过() = runBlocking {
        val snapshot = service().load("", RepoTrust.Mode.TOFU)
        assertEquals("kotion-repo", snapshot.meta.name)
        // 内置仓库 = 线上市场仓库的副本，插件条目要跟市场一致（教务也是市场插件）
        assertEquals(
            listOf("book", "cidaren", "jw", "keycheck", "parcel", "rizi", "yxy"),
            snapshot.index.plugins.map { it.name }.sorted(),
        )
        assertTrue(snapshot.trust.signatureChecked)
        assertTrue(snapshot.trust.indexVerdict?.ok == true)
        for (plugin in snapshot.index.plugins) {
            for (release in plugin.versions) {
                val verdict = snapshot.trust.entryVerdicts[plugin.name + "@" + release.version]
                assertTrue(plugin.name + " 签名应有效", verdict?.ok == true)
            }
        }
    }

    @Test
    fun 安装会校验摘要并写出外置清单() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val service = service()
        val snapshot = service.load("", RepoTrust.Mode.TOFU)
        val outcome = service.install(snapshot, "rizi", "1.0.0").getOrThrow()
        assertEquals("rizi.apk", outcome.file)
        assertEquals(listOf("com.qzkt.timetable.plugin.rizi.RiziPlugin"), outcome.entries)

        val dir = File(context.filesDir, ExternalPlugins.DIR)
        assertTrue(File(dir, "rizi.apk").isFile)
        val manifest = File(dir, "rizi.json")
        assertTrue(manifest.isFile)
        assertTrue(manifest.readText().contains("com.qzkt.timetable.plugin.rizi.RiziPlugin"))
        // 已安装记录也落盘了
        assertEquals("1.0.0", MarketStore.installed(context).first { it.name == "rizi" }.version)
    }

    @Test
    fun 安装的制品落成只读文件() = runBlocking {
        // Android 14 起 ART 拒绝加载「可写」的 dex（"Writable dex file ... is not allowed"），
        // 制品装上后必须已经是只读，否则插件一装上就是加载失败。
        val context = RuntimeEnvironment.getApplication()
        val service = service()
        val snapshot = service.load("", RepoTrust.Mode.TOFU)
        service.install(snapshot, "rizi", "1.0.0").getOrThrow()
        val artifact = File(context.filesDir, ExternalPlugins.DIR + "/rizi.apk")
        assertTrue(artifact.isFile)
        assertFalse("制品必须是只读文件（Android 14 的硬要求）", artifact.canWrite())
    }

    @Test
    fun 摘要对不上就拒绝安装() = runBlocking {
        val service = service()
        val snapshot = service.load("", RepoTrust.Mode.TOFU)
        val plugin = snapshot.index.plugins.first { it.name == "rizi" }
        val broken = plugin.versions.first().copy(sha256 = "0".repeat(64))
        val brokenIndex = snapshot.index.copy(
            plugins = snapshot.index.plugins.map {
                if (it.name == "rizi") plugin.copy(versions = listOf(broken)) else it
            },
        )
        val result = service.install(snapshot.copy(index = brokenIndex), "rizi", "1.0.0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("sha256") == true)
    }

    @Test
    fun 教务是市场插件且声明了教务工具入口() = runBlocking {
        // 教务已插件化：宿主不再自带教务入口，市场里的 jw 插件负责注册工具。
        val service = service()
        val snapshot = service.load("", RepoTrust.Mode.TOFU)
        val jw = snapshot.index.plugins.first { it.name == "jw" }
        assertEquals("教务", jw.displayName)
        val release = jw.versions.first { it.version == "1.0.0" }
        assertEquals(listOf("com.qzkt.timetable.plugin.jw.JwPlugin"), release.entries)
        // 制品能装下来：宿主按 entries 找入口类，再交给外置装载器
        val outcome = service.install(snapshot, "jw", "1.0.0").getOrThrow()
        assertEquals("jw.apk", outcome.file)
    }

    @Test
    fun 卸载会删掉插件文件与记录() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val service = service()
        val snapshot = service.load("", RepoTrust.Mode.TOFU)
        service.install(snapshot, "rizi", "1.0.0").getOrThrow()
        val dir = File(context.filesDir, ExternalPlugins.DIR)
        assertTrue(File(dir, "rizi.apk").isFile)

        assertTrue(service.uninstall("rizi"))
        assertFalse(File(dir, "rizi.apk").exists())
        assertFalse(File(dir, "rizi.json").exists())
        assertTrue(MarketStore.installed(context).none { it.name == "rizi" })
    }

    @Test
    fun 远程仓库拉不到时回落到内置仓库() = runBlocking {
        val service = service()
        // 故意给一个非法地址：请求会在构造 URL 时就失败，不依赖网络
        val result = service.loadWithFallback("not a url", RepoTrust.Mode.TOFU)
        assertTrue(result.fallbackNotice != null)
        assertEquals(7, result.snapshot.index.plugins.size)
    }

    @Test
    fun 远端拉不到时优先用上次的索引缓存() = runBlocking {
        // 假扮上次从「not a url」这个仓库成功拉过一次：把内置仓库的索引原样当缓存写进去
        val context = RuntimeEnvironment.getApplication()
        val repoText = String(context.assets.open("kotion-repo/repository.json").readBytes(), Charsets.UTF_8)
        val indexText = String(context.assets.open("kotion-repo/index.json").readBytes(), Charsets.UTF_8)
        MarketStore.saveRepoCache(context, "not a url/", repoText, indexText)
        try {
            val result = service().loadWithFallback("not a url", RepoTrust.Mode.TOFU)
            assertTrue("应说明正在用本地缓存", result.fallbackNotice?.contains("本地缓存") == true)
            assertTrue(result.snapshot.cachedAt != null)
            assertTrue(result.snapshot.source is MarketService.Source.Remote)
            // 缓存里照样是云端那 7 个插件（含教务），不是内置占位仓库
            assertEquals(7, result.snapshot.index.plugins.size)
            assertTrue(result.snapshot.trust.indexVerdict?.ok == true)
        } finally {
            MarketStore.clearRepoCache(context)
        }
    }

    @Test
    fun 缓存属于别的仓库时不使用并回落到内置仓库() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repoText = String(context.assets.open("kotion-repo/repository.json").readBytes(), Charsets.UTF_8)
        val indexText = String(context.assets.open("kotion-repo/index.json").readBytes(), Charsets.UTF_8)
        MarketStore.saveRepoCache(context, "https://other.example/repo/", repoText, indexText)
        try {
            val result = service().loadWithFallback("not a url", RepoTrust.Mode.TOFU)
            assertTrue(result.snapshot.source is MarketService.Source.Builtin)
            assertEquals(null, result.snapshot.cachedAt)
            assertTrue(result.fallbackNotice?.contains("内置") == true)
        } finally {
            MarketStore.clearRepoCache(context)
        }
    }

    @Test
    fun 索引缓存能写入再读回() {
        val context = RuntimeEnvironment.getApplication()
        MarketStore.clearRepoCache(context)
        assertEquals(null, MarketStore.repoCache(context))
        MarketStore.saveRepoCache(context, "https://example.com/repo/", "{\"a\":1}", "{\"b\":2}")
        val cache = MarketStore.repoCache(context)
        assertEquals("https://example.com/repo/", cache?.url)
        assertEquals("{\"b\":2}", cache?.index)
        MarketStore.clearRepoCache(context)
        assertEquals(null, MarketStore.repoCache(context))
    }

    @Test
    fun 地址留空就是内置仓库且没有回落提示() = runBlocking {
        val result = service().loadWithFallback("", RepoTrust.Mode.TOFU)
        assertEquals(null, result.fallbackNotice)
        assertTrue(result.snapshot.source is MarketService.Source.Builtin)
    }

    @Test
    fun 仅校验模式不做签名校验() = runBlocking {
        val snapshot = service().load("", RepoTrust.Mode.OPEN)
        assertFalse(snapshot.trust.signatureChecked)
        assertEquals(null, snapshot.trust.indexVerdict)
        assertTrue(snapshot.trust.warnings.isNotEmpty())
    }

    @Test
    fun 固定密钥模式下没有固定公钥就拒绝验签() = runBlocking {
        val snapshot = service().load("", RepoTrust.Mode.PINNED)
        assertTrue(snapshot.trust.signatureChecked)
        assertFalse(snapshot.trust.indexVerdict?.ok == true)
        assertTrue(snapshot.trust.warnings.any { it.contains("公钥") })
    }
}
