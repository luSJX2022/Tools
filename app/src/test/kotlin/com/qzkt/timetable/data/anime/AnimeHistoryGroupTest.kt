package com.qzkt.timetable.data.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * 历史页「按自然日分组」和「断点时长格式化」的纯函数逻辑。
 *
 * 这部分直接影响界面正确性（分组错了会跨天串行、时长错了会显示 00:00），
 * 但不需要 Android，可以脱离设备测。
 */
class AnimeHistoryGroupTest {

    private val zone = ZoneId.systemDefault()

    /** 与 AnimeScreen.groupHistoryByDay 相同的实现，用于纯逻辑验证。 */
    private fun groupByDay(items: List<AnimeProgress>): List<Pair<String, List<AnimeProgress>>> {
        val formatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
        return items.sortedByDescending { it.updatedAt }
            .groupBy { p ->
                java.time.Instant.ofEpochMilli(p.updatedAt).atZone(zone).toLocalDate().format(formatter)
            }
            .map { (day, list) -> day to list }
            .sortedByDescending { it.first }
    }

    /** 与 AnimeScreen.formatClock 相同的实现。 */
    private fun clock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }

    private fun at(date: LocalDate, hour: Int, minute: Int): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun progress(updatedAt: Long, key: String = "s1") = AnimeProgress(
        source = "src", id = key, name = "测试剧", episodeIndex = 0,
        episodeLabel = "第1集", updatedAt = updatedAt,
    )

    @Test
    fun `同一自然日的记录归到一组`() {
        val today = LocalDate.now(zone)
        val items = listOf(
            progress(at(today, 20, 1), "a"),
            progress(at(today, 13, 40), "b"),
        )
        val groups = groupByDay(items)
        assertEquals(1, groups.size)
        assertEquals(2, groups[0].second.size)
        // 组内时间倒序
        assertTrue(groups[0].second[0].updatedAt > groups[0].second[1].updatedAt)
    }

    @Test
    fun `跨天分成两组且新的在前`() {
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)
        val items = listOf(
            progress(at(yesterday, 13, 40), "old"),
            progress(at(today, 20, 1), "new"),
        )
        val groups = groupByDay(items)
        assertEquals(2, groups.size)
        // 今天那组在前面
        assertEquals(today.toString(), groups[0].first)
        assertEquals(yesterday.toString(), groups[1].first)
    }

    @Test
    fun `断点时长格式正确`() {
        assertEquals("00:00", clock(0))
        assertEquals("00:42", clock(42_000))
        assertEquals("23:40", clock(23 * 60_000 + 40_000))
        assertEquals("1:23:40", clock(3600_000 + 23 * 60_000 + 40_000))
    }

    @Test
    fun `负数与零毫秒不炸`() {
        // 负的播放位置（个别播放器提前回调）要夹成 00:00，不能显示 -0:05
        assertEquals("00:00", clock(-5_000))
        assertEquals("00:00", clock(0))
    }

    @Test
    fun `断点进度比例在 0 到 1 之间`() {
        fun fraction(pos: Long, dur: Long) = (pos.toFloat() / dur).coerceIn(0f, 1f)
        assertEquals(0.5f, fraction(50, 100), 0.001f)
        assertEquals(1f, fraction(150, 100), 0.001f)
        assertEquals(0f, fraction(-10, 100), 0.001f)
    }
}
