package com.qzkt.timetable.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.qzkt.timetable.appContainer
import com.qzkt.timetable.data.AppSettings
import com.qzkt.timetable.model.CourseSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

private val BRAND = Color(0xFF1565C0)
private val ON_BRAND = Color(0xFFFFFFFF)
private val CARD = Color(0xFFF3F6FB)
private val MUTED = Color(0xFF6C7278)

/** 最多展示几节课，再多就折叠成一行提示。 */
private const val MAX_ROWS = 6

/** 标题行大概占多高。 */
private const val HEADER_HEIGHT = 34

/** 一节课大概占多高（时间 + 一行副标题 + 间距）。 */
private const val ROW_HEIGHT = 44

/** 小组件能放到这么多行就算「高个」（够高，能把今天的课全列出来）。 */
private const val TALL_ROWS = 3

/**
 * 桌面小组件：显示今天的课。
 *
 * 两种形态，按小组件高度自己切：
 * - **矮个（2 行左右）**：放不下几节课，按当前时间在**上午 / 下午 / 晚上**之间智能切换 ——
 *   现在是上午就显示上午的课，当前时段没课就显示接下来有课的时段，都上完了就说上完了；
 * - **高个（4 行，2×4）**：够高，把今天**全部**的课都列出来。
 *
 * 每次后台同步或手动刷新后由 [TimetableWidgetUpdater] 主动刷新；
 * 系统也会按 `updatePeriodMillis`（最快 30 分钟）兜底重绘。
 */
class TimetableWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val settings = container.settingsStore.current()
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val week = container.repository.currentWeek(today)
        val todayClasses = container.repository.sessionsOn(week, today.dayOfWeek.value)
        val hasTimetable = container.repository.snapshot.value.sessions.isNotEmpty()
        val plan = planDayPart(todayClasses, settings, now)

        provideContent {
            WidgetContent(
                week = week,
                todayClasses = todayClasses,
                settings = settings,
                hasTimetable = hasTimetable,
                plan = plan,
                rows = widgetRows(LocalSize.current.height.value.toInt()),
            )
        }
    }
}

class TimetableWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimetableWidget()
}

/**
 * 小组件能放下几行课。
 *
 * 靠高度算：标题占 [HEADER_HEIGHT]，每节课占 [ROW_HEIGHT]。
 * 2 行的小组件算出 1–2 行（矮个），4 行的算出 4 行（高个）。
 */
internal fun widgetRows(heightDp: Int): Int =
    ((heightDp - HEADER_HEIGHT) / ROW_HEIGHT).coerceAtLeast(1)

/**
 * 算不算「高个」小组件。
 *
 * 高个（行数够多）显示今天全部的课；矮个放不下几节，改按上下午切换，
 * 只显示当前（接下来）那个时段的课。
 */
internal fun isTallWidget(rows: Int): Boolean = rows >= TALL_ROWS

@Composable
private fun WidgetContent(
    week: Int,
    todayClasses: List<CourseSession>,
    settings: AppSettings,
    hasTimetable: Boolean,
    plan: WidgetPlan,
    rows: Int,
) {
    // 高个（够高）显示今天全部的课；矮个放不下几节，改按上下午切换，只显示当前时段的。
    val tall = isTallWidget(rows)
    val shown = if (tall) todayClasses else plan.sessions
    // 放得下几节就显示几节，多出来的折叠成「…还有 N 节」。
    val limit = rows.coerceAtMost(MAX_ROWS)

    Column(modifier = GlanceModifier.fillMaxSize().background(CARD).padding(10.dp)) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = headerText(week, tall, plan),
                style = TextStyle(color = ColorProvider(BRAND), fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            Text(
                text = if (shown.isEmpty()) "" else shown.size.toString() + " 节课",
                style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        when {
            !hasTimetable -> Hint("还没导入课表，打开 App 配置学校账号")
            !tall && plan.noClasses -> Hint("今天没课")
            !tall && plan.dayOver -> Hint("今天的课都上完了")
            shown.isEmpty() -> Hint("今天没课")
            else -> Column(modifier = GlanceModifier.fillMaxSize()) {
                shown.take(limit).forEach { session ->
                    CourseRow(session = session, settings = settings)
                    Spacer(modifier = GlanceModifier.height(4.dp))
                }
                if (shown.size > limit) {
                    Text(
                        text = "…还有 " + (shown.size - limit) + " 节",
                        style = TextStyle(color = ColorProvider(MUTED), fontSize = 11.sp),
                    )
                }
            }
        }
    }
}

/** 标题：矮个小组件写清楚现在显示的是哪个时段；高个显示全部，标题就只写「今天」。 */
private fun headerText(week: Int, tall: Boolean, plan: WidgetPlan): String {
    if (tall) return "今天 · 第 $week 周"
    val part = plan.part ?: return "今天 · 第 $week 周"
    val prefix = if (plan.isNext) "接下来" else "今天"
    return prefix + " · " + part.label + " · 第 " + week + " 周"
}

@Composable
private fun Hint(text: String) {
    Text(text = text, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
}

@Composable
private fun CourseRow(session: CourseSession, settings: AppSettings) {
    val timeText = settings.slotOf(session.startPeriod)?.start.orEmpty()
    val subtitle = listOfNotNull(session.room.ifBlank { null }, session.teacher.ifBlank { null })
        .joinToString(" · ")

    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(BRAND)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = if (timeText.isEmpty()) session.name else "$timeText  ${session.name}",
            style = TextStyle(color = ColorProvider(ON_BRAND), fontSize = 13.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = TextStyle(color = ColorProvider(ON_BRAND), fontSize = 11.sp),
                maxLines = 1,
            )
        }
    }
}

/** 主动刷新所有已添加的课表小组件。 */
object TimetableWidgetUpdater {

    fun refresh(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { TimetableWidget().updateAll(appContext) }
        }
    }
}
