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
import com.qzkt.timetable.data.rizi.RiziLogic
import com.qzkt.timetable.data.rizi.RiziStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

private val ACCENT = Color(0xFFE86F51)
private val ON_ACCENT = Color(0xFFFFFFFF)
private val CARD = Color(0xFFFBF3EF)
private val MUTED = Color(0xFF6C7278)

/**
 * 倒数日小组件：桌面���看最近要来的日子。
 *
 * 高个小组件显示两条（每条一个大数字 + 标题），矮的显示一条。
 * 数据来自 App 自己的 [RiziStore]（filesDir 下的 rizi.json），改动后由
 * [RiziWidgetUpdater] 主动刷新，系统也会按 `updatePeriodMillis` 兜底重绘。
 */
class RiziWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = LocalDate.now()
        val events = RiziStore(context).load()
        val upcoming = RiziLogic.filterVisible(events, "upcoming", "", today)
        provideContent {
            val rows = ((LocalSize.current.height.value.toInt() - 46) / 62).coerceIn(1, 3)
            RiziWidgetContent(
                items = upcoming.take(rows),
                hasAny = events.isNotEmpty(),
            )
        }
    }
}

class RiziAppWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RiziWidget()
}

@Composable
private fun RiziWidgetContent(
    items: List<Pair<RiziStore.Event, RiziLogic.Info>>,
    hasAny: Boolean,
) {
    Column(modifier = GlanceModifier.fillMaxSize().background(CARD).padding(10.dp)) {
        Text(
            text = "倒数日",
            style = TextStyle(color = ColorProvider(ACCENT), fontSize = 14.sp, fontWeight = FontWeight.Bold),
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        when {
            items.isEmpty() && !hasAny -> Text(
                text = "还没有记日子",
                style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
            )
            items.isEmpty() -> Text(
                text = "没有要来的日子了",
                style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
            )
            else -> Column(modifier = GlanceModifier.fillMaxSize()) {
                items.forEach { pair ->
                    CountdownRow(pair.first, pair.second)
                    Spacer(modifier = GlanceModifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun CountdownRow(event: RiziStore.Event, info: RiziLogic.Info) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(ACCENT)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = info.days.toString(),
            style = TextStyle(color = ColorProvider(ON_ACCENT), fontSize = 22.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Column {
            Text(
                text = event.title,
                style = TextStyle(color = ColorProvider(ON_ACCENT), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                text = event.date + (if (event.repeat) " · 每年" else ""),
                style = TextStyle(color = ColorProvider(ON_ACCENT), fontSize = 11.sp),
                maxLines = 1,
            )
        }
    }
}

/** 主动刷新所有已添加的倒数日小组件。 */
object RiziWidgetUpdater {

    fun refresh(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { RiziWidget().updateAll(appContext) }
        }
    }
}
