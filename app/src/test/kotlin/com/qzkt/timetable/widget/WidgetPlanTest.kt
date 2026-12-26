package com.qzkt.timetable.widget

import com.qzkt.timetable.data.AppSettings
import com.qzkt.timetable.model.CourseSession
import com.qzkt.timetable.model.TimeSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * 小组件的「上下午智能切换」逻辑。
 *
 * 这是纯函数（课表 + 作息表 + 当前时刻 → 显示哪一段），所以能直接单测；
 * 界面那部分只负责把结果画出来。
 */
class WidgetPlanTest {

    /** 上午两节、下午两节、晚上一节。 */
    private val settings = AppSettings(
        slots = listOf(
            TimeSlot(1, "08:00", "08:45"),
            TimeSlot(2, "09:00", "09:45"),
            TimeSlot(5, "14:00", "14:45"),
            TimeSlot(6, "15:00", "15:45"),
            TimeSlot(9, "19:00", "19:45"),
        ),
    )

    private fun course(name: String, period: Int, day: Int = 1) = CourseSession(
        id = name + period,
        name = name,
        dayOfWeek = day,
        startPeriod = period,
        endPeriod = period,
        weeks = listOf(1),
    )

    private val morning = listOf(course("高数", 1), course("英语", 2))
    private val afternoon = listOf(course("体育", 5), course("专业课", 6))
    private val evening = listOf(course("晚自习", 9))

    @Test
    fun 课按作息时间分到上午下午晚上() {
        assertEquals(DayPart.MORNING, partOf(course("高数", 1), settings))
        assertEquals(DayPart.AFTERNOON, partOf(course("体育", 5), settings))
        assertEquals(DayPart.EVENING, partOf(course("晚自习", 9), settings))
    }

    @Test
    fun 没有作息时间就按节次猜() {
        val empty = AppSettings(slots = emptyList())
        assertEquals(DayPart.MORNING, partOf(course("早课", 3), empty))
        assertEquals(DayPart.AFTERNOON, partOf(course("中课", 7), empty))
        assertEquals(DayPart.EVENING, partOf(course("晚课", 10), empty))
    }

    @Test
    fun 当前时刻落在哪个时段() {
        assertEquals(DayPart.MORNING, currentPart(LocalDateTime.of(2026, 12, 9, 8, 30)))
        assertEquals(DayPart.AFTERNOON, currentPart(LocalDateTime.of(2026, 12, 9, 13, 0)))
        assertEquals(DayPart.EVENING, currentPart(LocalDateTime.of(2026, 12, 9, 20, 0)))
    }

    @Test
    fun 上午时显示上午的课() {
        val plan = planDayPart(morning + afternoon + evening, settings, LocalDateTime.of(2026, 12, 9, 8, 30))
        assertEquals(DayPart.MORNING, plan.part)
        assertEquals(2, plan.sessions.size)
        assertFalse("就是当前时段，不算「接下来」", plan.isNext)
        assertFalse(plan.dayOver)
    }

    @Test
    fun 下午时显示下午的课() {
        val plan = planDayPart(morning + afternoon + evening, settings, LocalDateTime.of(2026, 12, 9, 14, 30))
        assertEquals(DayPart.AFTERNOON, plan.part)
        assertEquals(2, plan.sessions.size)
        assertFalse(plan.isNext)
    }

    @Test
    fun 当前时段没课就顺延到下一个有课的时段() {
        val plan = planDayPart(afternoon + evening, settings, LocalDateTime.of(2026, 12, 9, 9, 0))
        assertEquals(DayPart.AFTERNOON, plan.part)
        assertTrue("跨到了后面的时段，要标成「接下来」", plan.isNext)
    }

    @Test
    fun 今天的课都上完了就说上完了() {
        val plan = planDayPart(morning, settings, LocalDateTime.of(2026, 12, 9, 21, 0))
        assertEquals(null, plan.part)
        assertTrue(plan.dayOver)
        assertFalse(plan.noClasses)
    }

    @Test
    fun 今天本来就没课() {
        val plan = planDayPart(emptyList(), settings, LocalDateTime.of(2026, 12, 9, 9, 0))
        assertTrue(plan.noClasses)
        assertFalse(plan.dayOver)
    }

    @Test
    fun 小组件高度决定能放几行() {
        // 2 行高的小组件放不下几节课 → 矮个
        assertTrue(widgetRows(110) <= 2)
        // 4 行高（2×4）的小组件能放下好几节 → 高个
        assertTrue(widgetRows(220) >= 4)
    }

    @Test
    fun 矮个按上下午切换高个显示全部() {
        // 矮个：放不下几节课，改按上午 / 下午 / 晚上切换
        assertFalse("2 行的小组件是矮个，不按上下午切换", isTallWidget(widgetRows(110)))
        assertFalse("3 行以内仍是矮个", isTallWidget(widgetRows(150)))
        // 高个：够高，把今天的课全列出来
        assertTrue("4 行（2×4）的小组件是高个", isTallWidget(widgetRows(220)))
    }
}
