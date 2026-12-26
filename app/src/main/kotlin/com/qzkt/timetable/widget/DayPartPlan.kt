package com.qzkt.timetable.widget

import com.qzkt.timetable.data.AppSettings
import com.qzkt.timetable.model.CourseSession
import java.time.LocalDateTime

/** 一天里的时段。 */
enum class DayPart(val label: String) {
    MORNING("上午"),
    AFTERNOON("下午"),
    EVENING("晚上"),
}

/**
 * 小组件在「上下午智能」模式下要显示什么。
 *
 * 纯函数，好单测：给定今天的课、作息表和当前时刻，算出该显示哪一段。
 */
data class WidgetPlan(
    /** 显示的是哪个时段；null 表示今天没课或已经上完。 */
    val part: DayPart?,
    val sessions: List<CourseSession>,
    /** 当前时段没课，显示的是接下来有课的时段。 */
    val isNext: Boolean = false,
    /** 今天的课都上完了。 */
    val dayOver: Boolean = false,
    /** 今天本来就没课。 */
    val noClasses: Boolean = false,
)

/** 一节课属于哪个时段：作息表里有开始时间就按时间算，否则按节次猜。 */
internal fun partOf(session: CourseSession, settings: AppSettings): DayPart {
    val hour = settings.slotOf(session.startPeriod)?.start
        ?.substringBefore(':')
        ?.toIntOrNull()
    return when {
        hour != null -> when {
            hour < 12 -> DayPart.MORNING
            hour < 18 -> DayPart.AFTERNOON
            else -> DayPart.EVENING
        }
        else -> when {
            session.startPeriod <= 4 -> DayPart.MORNING
            session.startPeriod <= 8 -> DayPart.AFTERNOON
            else -> DayPart.EVENING
        }
    }
}

/** 现在是哪个时段。 */
internal fun currentPart(now: LocalDateTime): DayPart = when {
    now.hour < 12 -> DayPart.MORNING
    now.hour < 18 -> DayPart.AFTERNOON
    else -> DayPart.EVENING
}

/**
 * 按当前时刻挑出该显示的那一段课。
 *
 * - 现在是上午 → 显示上午的课；
 * - 上午没课 → 往后找下一个有时段的（标成「接下来」）；
 * - 今天的课都上完了 → [WidgetPlan.dayOver]；
 * - 今天本来就没课 → [WidgetPlan.noClasses]。
 */
internal fun planDayPart(
    todaySessions: List<CourseSession>,
    settings: AppSettings,
    now: LocalDateTime,
): WidgetPlan {
    if (todaySessions.isEmpty()) {
        return WidgetPlan(part = null, sessions = emptyList(), noClasses = true)
    }
    val groups = DayPart.entries.associateWith { part ->
        todaySessions.filter { partOf(it, settings) == part }
    }
    val order = listOf(DayPart.MORNING, DayPart.AFTERNOON, DayPart.EVENING)
    val startIndex = order.indexOf(currentPart(now))
    // 只往后找：早于当前时段的课已经上完了，不能再绕回去当成「接下来」
    for (index in startIndex until order.size) {
        val part = order[index]
        val sessions = groups[part].orEmpty()
        if (sessions.isNotEmpty()) {
            return WidgetPlan(part = part, sessions = sessions, isNext = index > startIndex)
        }
    }
    val hadClassesToday = order.any { groups[it].orEmpty().isNotEmpty() }
    return WidgetPlan(part = null, sessions = emptyList(), dayOver = hadClassesToday)
}
