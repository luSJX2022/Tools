package com.qzkt.timetable.data.rizi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 倒数日的日期算法（网页版 index.html 脚本的 Kotlin 移植）。
 *
 * 网页版约定：diff 按本地日历日整数天计；repeat 是「下一个周年日」；
 * 过去的日子可按年显示，1 年 = 365 天。
 */
class RiziLogicTest {

    private val today: LocalDate = LocalDate.of(2026, 11, 27)

    private fun event(date: String, repeat: Boolean = false) = RiziStore.Event(
        id = "t", title = "测试", date = date, repeat = repeat,
    )

    /* ---------------- nextAnniversary ---------------- */

    @Test
    fun `周年日还没过就用今年`() {
        val next = RiziLogic.nextAnniversary(LocalDate.of(2000, 12, 3), today)
        assertEquals(LocalDate.of(2026, 12, 3), next)
    }

    @Test
    fun `周年日已过就顺延明年`() {
        val next = RiziLogic.nextAnniversary(LocalDate.of(2000, 3, 1), today)
        assertEquals(LocalDate.of(2027, 3, 1), next)
    }

    @Test
    fun `周年日就是今天`() {
        val next = RiziLogic.nextAnniversary(LocalDate.of(2010, 11, 27), today)
        assertEquals(LocalDate.of(2026, 11, 27), next)
    }

    @Test
    fun `2月29日的周年日在闰年是2月29日`() {
        val next = RiziLogic.nextAnniversary(LocalDate.of(2028, 2, 29), LocalDate.of(2028, 2, 28))
        assertEquals(LocalDate.of(2028, 2, 29), next)
    }

    @Test
    fun `2月29日的周年日在平年顺延到3月1日`() {
        // 网页版 new Date(2027, 1, 29) 会顺延成 3 月 1 日，这里保持一致
        val next = RiziLogic.nextAnniversary(LocalDate.of(2028, 2, 29), LocalDate.of(2027, 2, 28))
        assertEquals(LocalDate.of(2027, 3, 1), next)
    }

    /* ---------------- dateInfo ---------------- */

    @Test
    fun `未来日期的天数`() {
        val info = RiziLogic.dateInfo(event("2026-12-01"), today)!!
        assertEquals(4L, info.diff)
        assertTrue(info.upcoming)
        assertEquals(4L, info.days)
    }

    @Test
    fun `过去日期的天数`() {
        val info = RiziLogic.dateInfo(event("2026-11-20"), today)!!
        assertEquals(-7L, info.diff)
        assertFalse(info.upcoming)
        assertEquals(7L, info.days)
    }

    @Test
    fun `今天就是零天`() {
        val info = RiziLogic.dateInfo(event("2026-11-27"), today)!!
        assertEquals(0L, info.diff)
        assertTrue(info.isToday)
        assertTrue(info.upcoming)
    }

    @Test
    fun `每年重复的过去日期指向下一个周年`() {
        // 生日 2000-08-08，今年周年已过（8/8 < 11/27），倒数的是 2027-08-08
        val info = RiziLogic.dateInfo(event("2000-08-08", repeat = true), today)!!
        assertEquals(LocalDate.of(2027, 8, 8), info.target)
        assertEquals(LocalDate.of(2000, 8, 8), info.original)
        assertTrue(info.upcoming)
    }

    @Test
    fun `每年重复且周年未到指向今年`() {
        val info = RiziLogic.dateInfo(event("2000-12-31", repeat = true), today)!!
        assertEquals(LocalDate.of(2026, 12, 31), info.target)
    }

    @Test
    fun `非法日期返回 null`() {
        assertNull(RiziLogic.dateInfo(event("2026-13-01"), today))
        assertNull(RiziLogic.dateInfo(event("abc"), today))
    }

    @Test
    fun `isValidDate 的判定`() {
        assertTrue(RiziLogic.isValidDate("2026-02-28"))
        assertFalse(RiziLogic.isValidDate("2027-02-29"))
        assertFalse(RiziLogic.isValidDate(""))
    }

    /* ---------------- formatYears ---------------- */

    @Test
    fun `整年不带小数`() {
        assertEquals("1", RiziLogic.formatYears(365))
        assertEquals("2", RiziLogic.formatYears(730))
    }

    @Test
    fun `不足一年保留三位小数`() {
        // 100 / 365 = 0.27397…，网页版 toFixed(3) → "0.274"
        assertEquals("0.274", RiziLogic.formatYears(100))
    }

    @Test
    fun `超过一年保留两位小数`() {
        // 500 / 365 = 1.3698…，网页版 toFixed(2) → "1.37"
        assertEquals("1.37", RiziLogic.formatYears(500))
    }

    /* ---------------- filterVisible 排序 ---------------- */

    private fun fixedEvents(): List<RiziStore.Event> = listOf(
        event("2027-01-01"),                 // 未来：5 天
        event("2026-12-25"),                 // 未来：28 天
        event("2025-06-01"),                 // 过去
        event("2024-06-01"),                 // 过去，更早
        event("2026-12-01", repeat = true),  // repeat 周年未到：未来 4 天
    )

    @Test
    fun `全部：未来在前且按目标日升序，过去按发生时间倒序`() {
        val visible = RiziLogic.filterVisible(fixedEvents(), "all", "", today)
        val titles = visible.map { it.first.date }
        assertEquals(
            listOf("2026-12-01", "2026-12-25", "2027-01-01", "2025-06-01", "2024-06-01"),
            titles,
        )
    }

    @Test
    fun `未来页签只留 upcoming`() {
        val visible = RiziLogic.filterVisible(fixedEvents(), "upcoming", "", today)
        assertTrue(visible.all { it.second.upcoming })
        assertEquals(3, visible.size)
    }

    @Test
    fun `过去页签只留过去且最近发生在前`() {
        val visible = RiziLogic.filterVisible(fixedEvents(), "past", "", today)
        assertEquals(
            listOf("2025-06-01", "2024-06-01"),
            visible.map { it.first.date },
        )
    }

    @Test
    fun `搜索命中标题、分类与备注`() {
        val events = listOf(
            RiziStore.Event(id = "1", title = "出发去旅行", date = "2027-01-01", category = "旅行"),
            RiziStore.Event(id = "2", title = "开始健身", date = "2027-02-01", category = "生活", note = "马拉松报名"),
            RiziStore.Event(id = "3", title = "生日", date = "2027-03-01", category = "生日"),
        )
        assertEquals(listOf("出发去旅行"), RiziLogic.filterVisible(events, "all", "旅行", today).map { it.first.title })
        assertEquals(listOf("开始健身"), RiziLogic.filterVisible(events, "all", "马拉松", today).map { it.first.title })
        // 「生」命中分类「生活」和「生日」两条
        assertEquals(2, RiziLogic.filterVisible(events, "all", "生", today).size)
    }

    /* ---------------- heroEvent ---------------- */

    @Test
    fun `大卡取最近的期待`() {
        val hero = RiziLogic.heroEvent(fixedEvents(), today)!!
        assertEquals("2026-12-01", hero.first.date)
    }

    @Test
    fun `全是过去时没有大卡`() {
        val hero = RiziLogic.heroEvent(listOf(event("2025-01-01"), event("2024-01-01")), today)
        assertNull(hero)
    }

    /* ---------------- 存储编码往返 ---------------- */

    @Test
    fun `事件 JSON 往返`() {
        val source = RiziStore.Event(
            id = "abc", title = "新年倒计时", date = "2027-01-01",
            category = "生活", color = "#e86f51", note = "认真生活", repeat = true, createdAt = 42,
        )
        val decoded = RiziStore.decodeEvent(RiziStore.encodeEvent(source))!!
        assertEquals(source, decoded)
    }

    @Test
    fun `缺关键字段的记录会被丢弃`() {
        val noTitle = org.json.JSONObject().put("id", "x").put("date", "2027-01-01")
        val badDate = org.json.JSONObject()
            .put("id", "x").put("title", "t").put("date", "not-a-date")
        assertNull(RiziStore.decodeEvent(noTitle))
        assertNull(RiziStore.decodeEvent(badDate))
    }
}
