package com.qzkt.timetable.ui.academic

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qzkt.timetable.jw.ExamInfo
import com.qzkt.timetable.jw.examDayLabel
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyActions
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.LiquidGlassCard
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons
import java.time.LocalDate

/**
 * 教务页里的「考试安排」页签。
 *
 * 数据来自教务系统的考试安排页（走应用内登录留下的会话），
 * 有日期的按时间排，「今天 / 明天 / N 天后」直接标在卡片上。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamsScreen(
    viewModel: ExamsViewModel,
    onBack: () -> Unit,
    /** 「该去应用内登录」类错误的出口：直接跳进 WebView 登录页。 */
    onOpenWebLogin: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorMsg = state.error
    var showSnippet by remember { mutableStateOf(false) }

    // 第一次进来直接查一次：用户点进「考试」就是想看安排的，不用再点一次按钮
    LaunchedEffect(Unit) {
        if (!state.hasLoaded && !state.loading) viewModel.refresh()
    }

    // 顶栏副标题：一眼看到「共几场、还有几场要考」
    val today = remember { LocalDate.now() }
    val upcomingCount = state.exams.count { exam -> exam.date?.isBefore(today) != true }

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "考试安排",
                subtitle = if (state.hasLoaded) {
                    "共 ${state.exams.size} 场 · 待考 $upcomingCount 场"
                } else {
                    "教务系统考试安排与考场信息"
                },
                onBack = onBack,
                actions = {
                    if (state.hasLoaded) {
                        IconButton(onClick = { viewModel.refresh() }) {
                            Icon(GlassIcons.Refresh, contentDescription = "重新查询")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 底部不垫：悬浮底栏浮在内容之上，内容要能滚到胶囊底下
                .padding(top = padding.calculateTopPadding()),
        ) {
            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassLoadingState(message = "正在查询考试安排…")
                }

                errorMsg != null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = UiTokens.spaceXl),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlassErrorState(message = errorMsg, onRetry = { viewModel.refresh() })
                        if (state.needsRelogin) {
                            Text(
                                text = "在页面里登录一次，之后考试安排就能直接查了。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(UiTokens.spaceSm))
                            Button(onClick = onOpenWebLogin) { Text("去应用内登录") }
                        }
                    }
                }

                !state.hasLoaded -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassEmptyState(
                        icon = GlassIcons.EventSeat,
                        title = "还没有查询过考试安排",
                        message = "查询一次教务系统，这里会列出每场考试的时间、地点和座位。",
                        action = {
                            Button(onClick = { viewModel.refresh() }) { Text("查询考试安排") }
                        },
                    )
                }

                state.exams.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassEmptyState(
                        icon = GlassIcons.EventSeat,
                        title = "这学期还没有考试安排",
                        message = "放假或还没排考的时候就是这样。",
                        action = {
                            GlassEmptyActions {
                                TextButton(onClick = { viewModel.refresh() }) { Text("重新查询") }
                                if (state.pageSnippet.isNotBlank()) {
                                    TextButton(onClick = { showSnippet = true }) { Text("查看教务返回的页面") }
                                }
                            }
                        },
                    )
                }

                else -> ExamsContent(exams = state.exams)
            }
        }
    }

    if (showSnippet) {
        AlertDialog(
            onDismissRequest = { showSnippet = false },
            title = { Text("教务返回的页面（前 400 字）") },
            text = {
                Text(
                    text = state.pageSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { showSnippet = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun ExamsContent(exams: List<ExamInfo>) {
    val today = LocalDate.now()
    // 没解析出日期的也放在「待考」里，宁可多显示也不漏考
    val upcoming = exams.filter { exam -> exam.date?.isBefore(today) != true }
    val finished = exams.filter { exam -> exam.date?.isBefore(today) == true }
    val next = upcoming.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
        contentPadding = PaddingValues(
            start = UiTokens.spaceMd,
            top = UiTokens.spaceSm,
            end = UiTokens.spaceMd,
            bottom = UiTokens.spaceXl + floatingTabBarBottomInset(),
        ),
        verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
    ) {
        item {
            // 概览卡是这页最该被看见的一块，用强调档玻璃顶掉原来的纯色容器
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                emphasized = true,
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(UiTokens.spaceLg)) {
                    Text(
                        text = "共 ${exams.size} 场，待考 ${upcoming.size} 场",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (next != null) {
                        Spacer(Modifier.height(UiTokens.spaceXs))
                        Text(
                            text = buildString {
                                append("下一场：")
                                append(next.courseName)
                                next.date?.let { date ->
                                    append(" · ")
                                    append(shortDate(date))
                                    examDayLabel(date, today)?.let { label -> append("（$label）") }
                                }
                                next.timeRangeText?.let { time -> append(" ").append(time) }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (upcoming.isNotEmpty()) {
            item(key = "header_upcoming") { GlassSectionHeader(title = "待考") }
            itemsIndexed(upcoming, key = { index, _ -> "upcoming_$index" }) { _, exam ->
                ExamCard(exam = exam, today = today, upcoming = true)
            }
        }

        if (finished.isNotEmpty()) {
            item(key = "header_finished") { GlassSectionHeader(title = "已结束") }
            itemsIndexed(finished, key = { index, _ -> "finished_$index" }) { _, exam ->
                ExamCard(exam = exam, today = today, upcoming = false)
            }
        }

        item { Spacer(Modifier.height(UiTokens.spaceXl)) }
    }
}

@Composable
private fun ExamCard(exam: ExamInfo, today: LocalDate, upcoming: Boolean) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(UiTokens.spaceMd)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = exam.courseName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (upcoming) {
                    val label = exam.date?.let { examDayLabel(it, today) }
                    if (label != null) {
                        Spacer(Modifier.width(UiTokens.spaceSm))
                        Surface(
                            // 圆角走令牌：胶囊形的日期标签比原来的小圆角更像「贴纸」
                            shape = AbsoluteRoundedCornerShape(UiTokens.radiusPill),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(
                                    horizontal = UiTokens.spaceSm,
                                    vertical = UiTokens.spaceXxs,
                                ),
                            )
                        }
                    }
                }
            }

            exam.courseCode?.let { code ->
                Spacer(Modifier.height(UiTokens.spaceXxs))
                Text(
                    text = "课程代码：$code",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(UiTokens.spaceSm))
            InfoRow(
                icon = GlassIcons.Schedule,
                text = buildString {
                    val date = exam.date
                    if (date != null) {
                        append(shortDate(date))
                        append(" ")
                        append(weekdayText(date))
                    }
                    val time = exam.timeRangeText
                    if (time != null) {
                        if (isNotEmpty()) append(" ")
                        append(time)
                    }
                    if (isEmpty()) append(exam.timeText.ifBlank { "时间未定" })
                },
            )
            InfoRow(icon = GlassIcons.Place, text = exam.location ?: "地点未定")
            exam.seat?.let { InfoRow(icon = GlassIcons.EventSeat, text = "座位 $it") }
            exam.form?.let { InfoRow(icon = GlassIcons.Info, text = it) }
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier.padding(top = UiTokens.spaceXxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(UiTokens.spaceSm))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val WEEKDAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

private fun weekdayText(date: LocalDate): String = WEEKDAYS[date.dayOfWeek.value - 1]

private fun shortDate(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"
