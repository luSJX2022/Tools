package com.qzkt.timetable.data.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 过滤规则的单测。
 *
 * 用例里的片名 / 分类都取自 2026-12 线上真实样本（6 个源约 2200 条），
 * 正例是资源站明确标了 AI 或明显是 AI 短剧的条目，
 * 反例是同一批样本里被旧规则误伤的真人作品。
 */
class AnimeContentFilterTest {

    private fun ai(
        name: String,
        remark: String = "",
        category: String = "",
        metadata: String = "",
        content: String = "",
    ) = AnimeItem(
        source = "source",
        id = name,
        name = name,
        remark = remark,
        filterMetadata = metadata,
        categoryMeta = category,
        contentMeta = content,
    )

    @Test
    fun `站点自标的 AI 分类会被命中`() {
        val items = listOf(
            ai("月亮来见他", category = "都市爱情,AI漫剧"),
            ai("戏精心声泄露，暴君他失控了", category = "爱情,系统,AI漫剧"),
            ai("穿越逆风歌王", category = "漫剧"),
            ai("号外，闪婚后千亿老公马甲掉了", category = "爽文短剧"),
            ai("离职即登顶      AI", category = "爽文短剧"),
            ai("云端奇遇", remark = "AIGC作品"),
            ai("姐，姐夫真是修仙大佬        漫剧"),
        )

        assertTrue(items.all(AnimeContentFilter::isAiGenerated))
    }

    @Test
    fun `片名和备注里的显式 AI 标注会被命中`() {
        val items = listOf(
            ai("AI短剧：末日重生"),
            ai("未来世界", remark = "AIGC作品"),
            ai("人工智能生成动画"),
            ai("AI-generated video"),
            ai("AI短片"),
            ai("【A.I.】恋爱实验"),
            ai("云端奇遇", remark = "人工智能制作"),
            ai("机器生成的奇幻世界"),
            ai("AI配音版"),
            ai("十年血汗钱，换一场及时止损      AI"),
            ai("ChatGPT 的奇幻之旅"),
            ai("可灵AI生成短片"),
            ai("深度伪造的邻居"),
            ai("数字人档案"),
        )

        assertTrue(items.all(AnimeContentFilter::isAiGenerated))
    }

    @Test
    fun `简介里出现 AI 台词的真人剧不会被误伤`() {
        val items = listOf(
            // 剧情里提到「AI诊断」的日剧
            ai(
                "经验派护士～数字化到底是什么啊！？～",
                category = "日本剧",
                metadata = "她不依赖电子病历和AI诊断，而是通过五感观察患者",
            ),
            // 剧情里提到「女扮男装」的日剧
            ai(
                "花样少男少女2026",
                category = "日本剧",
                metadata = "为了调查真相他女扮男装混入女校",
            ),
            // 分类标签里带「女扮男装」的古装剧
            ai(
                "天命相师",
                category = "古装仙侠",
                metadata = "反转,奇幻脑洞,古装仙侠 女扮男装",
            ),
            // 2001 年的真人电影《人工智能》
            ai("人工智能", category = "科幻片"),
            // 综艺名里带 AI，但不是 AI 作品
            ai("AI了，大医生", category = "大陆综艺"),
        )

        assertTrue(items.none(AnimeContentFilter::isAiGenerated))
    }

    @Test
    fun `正版动画里的修仙题材不会被套路规则误伤`() {
        val items = listOf(
            ai("凡人修仙传", category = "动画,奇幻,武侠,中国动漫"),
            ai("凡人修仙传 慕兰之战", category = "国产动漫"),
            ai("外挂仙尊", category = "冒险,中国动漫"),
            ai("一家三口闯仙域", category = "穿越,古装,中国动漫"),
            ai("沉睡万年，带废宗杀回修仙", category = "中国动漫"),
            ai("逆天至尊", category = "国产动漫"),
            ai("火旺", category = "国产动漫"),
        )

        assertTrue(items.none(AnimeContentFilter::isAiGenerated))
    }

    @Test
    fun `短剧套路只对短剧类生效`() {
        val shortDramaItems = listOf(
            ai("开局大帝封顶我", category = "爽文短剧"),
            ai("谁让这个文盲修仙", category = "爽文短剧"),
            ai("重生后前夫抢着娶我", category = "短剧"),
            ai("踏凡问仙", category = "短剧"),
            ai("裴总别装了你尾巴露出来了", category = "短剧"),
            ai("一个馒头换来的首辅夫君", category = "短剧"),
            ai("收徒就变强这个徒弟", category = "短剧"),
            ai("穿书成炮灰，他的白月光竟是我", category = "言情总裁"),
            ai("修仙归来，我只手遮天", category = "古装仙侠"),
            ai("离婚后，前夫捡到我的孕检单", category = "短剧"),
        )

        shortDramaItems.forEach { item ->
            assertTrue(item.name, AnimeContentFilter.isAiGenerated(item))
        }
    }

    @Test
    fun `简介里的 AIGC 制作声明会被命中`() {
        val item = ai(
            "云边孤桥",
            category = "剧情片",
            content = "她将法治的阳光彻底引入了无边的黑暗。</p><p>　　本片为AIGC作品。</p>",
        )

        assertTrue(AnimeContentFilter.isAiGenerated(item))
    }

    @Test
    fun `普通影片不会被命中`() {
        val items = listOf(
            ai("Said the Spider"),
            ai("Detail of a Dream"),
            ai("普通影片"),
            ai("漫长的季节", category = "剧情片"),
        )

        assertTrue(items.none(AnimeContentFilter::isAiGenerated))
    }

    @Test
    fun `过滤可关闭且保持原顺序`() {
        val items = listOf(
            ai("AI动画"),
            ai("普通影片"),
            ai("凡人修仙传", category = "中国动漫"),
        )

        assertEquals(listOf(items[1], items[2]), AnimeContentFilter.visible(items, enabled = true))
        assertEquals(items, AnimeContentFilter.visible(items, enabled = false))
    }

    @Test
    fun `分类信息缺失时靠标题里的短剧字样兜底`() {
        assertTrue(AnimeContentFilter.isAiGenerated(ai("开局大帝封顶我        短剧")))
        assertFalse(AnimeContentFilter.isAiGenerated(ai("开局大帝封顶我")))
    }
}
