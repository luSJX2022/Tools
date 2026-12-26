package com.qzkt.timetable.ui.theme

import com.qzkt.timetable.ui.grid.weekDateRangeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设计令牌与课表日期区间文案。
 *
 * 令牌是全 App 视觉的基准：圆角/间距/字号一旦被改乱，页面之间就会「不是一个设计」。
 * 这里钉住它们的取值和递增关系，防止有人随手改一个数值把整套比例带偏。
 */
class DesignTokensTest {

    @Test
    fun `圆角从小到大严格递增`() {
        val radii = listOf(
            UiTokens.radiusXs,
            UiTokens.radiusSm,
            UiTokens.radiusMd,
            UiTokens.radiusLg,
            UiTokens.radiusXl,
        )
        for (i in 0 until radii.size - 1) {
            assertTrue("圆角必须递增", radii[i] < radii[i + 1])
        }
    }

    @Test
    fun `间距从小到大严格递增`() {
        val spaces = listOf(
            UiTokens.spaceXxs,
            UiTokens.spaceXs,
            UiTokens.spaceSm,
            UiTokens.spaceMd,
            UiTokens.spaceLg,
            UiTokens.spaceXl,
            UiTokens.spaceXxl,
        )
        for (i in 0 until spaces.size - 1) {
            assertTrue("间距必须递增", spaces[i] < spaces[i + 1])
        }
    }

    @Test
    fun `字号从小到大严格递增`() {
        val sizes = listOf(
            UiTokens.textMicro,
            UiTokens.textCaption,
            UiTokens.textBody,
            UiTokens.textBodyLarge,
            UiTokens.textTitle,
            UiTokens.textDisplay,
        )
        for (i in 0 until sizes.size - 1) {
            assertTrue("字号必须递增", sizes[i] < sizes[i + 1])
        }
    }

    @Test
    fun `课表日期区间按周次推算`() {
        // 2026-03-02 是周一，作为「第 1 周周一」
        assertEquals("3月2日 - 3月8日", weekDateRangeText("2026-03-02", 1))
        assertEquals("3月9日 - 3月15日", weekDateRangeText("2026-03-02", 2))
        assertEquals("3月16日 - 3月22日", weekDateRangeText("2026-03-02", 3))
    }

    @Test
    fun `没配开学日期或日期非法时区间为空串`() {
        assertEquals("", weekDateRangeText("", 1))
        assertEquals("", weekDateRangeText("   ", 1))
        assertEquals("", weekDateRangeText("不是日期", 1))
    }
}
