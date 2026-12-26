package com.qzkt.timetable.data.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第三方广告过滤的规则测试。
 *
 * 正例取自采集站常见的推广写法，反例取自真实剧名 ——
 * 误伤一部正常片子比漏掉一条广告更让人恼火，所以反例的权重更高。
 */
class AnimeAdFilterTest {

    private fun item(
        name: String,
        remark: String = "",
        category: String = "",
        metadata: String = "",
    ) = AnimeItem(
        source = "s",
        id = name,
        name = name,
        remark = remark,
        filterMetadata = metadata,
        categoryMeta = category,
    )

    @Test
    fun `站点标注的推广条目会被命中`() {
        val items = listOf(
            item("某某大片（加微信看片）"),
            item("热门剧集", remark = "含广告"),
            item("某剧", remark = "本片带广告"),
            item("某剧", category = "广告"),
            item("某剧", category = "短剧,广告推广"),
            item("某剧", category = "微短剧,贴片"),
            item("某剧", category = "真人秀,招商合作"),
        )

        assertTrue(items.all { AnimeAdFilter.isAd(it) })
    }

    @Test
    fun `正常剧名不会被当成广告`() {
        val items = listOf(
            // 剧情里出现「广告设计行业」，但标题和分类都很正常
            item("婚期失约，爱意如期", category = "都市爱情,现代都市", metadata = "回归广告设计行业"),
            // 广告行业背景的剧
            item("顶层智囊团", category = "喜剧,内地剧", metadata = "发布了最后一次招聘广告"),
            // 英文片名里的 AD 不算广告标记（《AD Police》《Bad Boys》都是正常片名）
            item("Bad Boys", category = "动作片"),
            item("AD Police", category = "日本动漫"),
            // 普通剧名
            item("流浪地球2", category = "电影,动作片"),
        )

        assertTrue(items.none { AnimeAdFilter.isAd(it) })
    }

    @Test
    fun `手动标记过的条目会被命中`() {
        val target = item("普通片名", category = "电影")

        assertFalse(AnimeAdFilter.isAd(target))
        assertTrue(AnimeAdFilter.isAd(target, setOf("s:普通片名")))
        // 别的源 / 别的条目不算
        assertFalse(AnimeAdFilter.isAd(target, setOf("other:普通片名")))
    }

    @Test
    fun `HLS 里的广告标记能被认出来`() {
        val withAd = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-CUE-OUT:30
            #EXTINF:10.0,
            https://cdn.example.com/ad0.ts
            #EXT-X-CUE-IN
            #EXTINF:10.0,
            https://cdn.example.com/main0.ts
        """.trimIndent()
        val withDaterange = """
            #EXTM3U
            #EXT-X-DATERANGE:ID="ad-123",CLASS="com.apple.hls.interstitial",START-DATE="2026-01-01T00:00:00Z"
        """.trimIndent()
        val clean = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-KEY:METHOD=AES-128,URI="enc.key"
            #EXTINF:10.0,
            https://cdn.example.com/main0.ts
        """.trimIndent()

        assertTrue(AnimeAdProbe.manifestHasAd(withAd))
        assertTrue(AnimeAdProbe.manifestHasAd(withDaterange))
        assertFalse(AnimeAdProbe.manifestHasAd(clean))
    }

    @Test
    fun `列表过滤可以单独开关广告过滤`() {
        val items = listOf(
            item("AI短剧：末日重生"),
            item("某某大片（加微信看片）"),
            item("普通影片"),
        )

        // 两个开关都开：AI 的和广告的都被去掉
        assertEquals(
            listOf("普通影片"),
            AnimeAdFilter.visible(items, aiEnabled = true, adEnabled = true).map { it.name },
        )
        // 只开广告过滤：AI 的留着
        assertEquals(
            listOf("AI短剧：末日重生", "普通影片"),
            AnimeAdFilter.visible(items, aiEnabled = false, adEnabled = true).map { it.name },
        )
        // 都关：原样返回
        assertEquals(items, AnimeAdFilter.visible(items, aiEnabled = false, adEnabled = false))
    }
}
