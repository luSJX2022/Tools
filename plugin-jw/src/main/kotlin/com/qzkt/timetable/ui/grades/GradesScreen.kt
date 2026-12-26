package com.qzkt.timetable.ui.grades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qzkt.timetable.jw.GradeInfo
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.LiquidGlassCard
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    viewModel: GradesViewModel,
    onBack: () -> Unit,
    /** 「该去应用内登录」类错误的出口：直接跳进 WebView 登录页。 */
    onOpenWebLogin: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorMsg = state.error

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "成绩",
                // 副标题顺带把「查到多少」说出来，不用再点进去看汇总卡。
                subtitle = if (state.grades.isEmpty()) {
                    "教务系统学期成绩与学分"
                } else {
                    "${state.grades.size} 门课程 · ${state.studentName ?: "已登录"}"
                },
                onBack = onBack,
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
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassLoadingState(message = "正在查询成绩…")
                }

                errorMsg != null -> Column(
                    modifier = Modifier.fillMaxSize().padding(UiTokens.spaceXl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    GlassErrorState(message = errorMsg, onRetry = { viewModel.refresh() })
                    if (state.needsRelogin) {
                        Text(
                            text = "在页面里登录一次，之后成绩就能直接查了。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(UiTokens.spaceSm))
                        Button(onClick = onOpenWebLogin) { Text("去应用内登录") }
                    }
                }

                state.grades.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassEmptyState(
                        icon = GlassIcons.Assignment,
                        title = "还没有查询过成绩",
                        message = "查询一次教务系统，这里会列出各学期的课程成绩与学分。",
                        action = {
                            TextButton(onClick = { viewModel.refresh() }) { Text("查询成绩") }
                        },
                    )
                }

                else -> GradesContent(
                    grades = state.grades,
                    studentName = state.studentName,
                )
            }
        }
    }
}

@Composable
private fun GradesContent(grades: List<GradeInfo>, studentName: String?) {
    if (grades.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassEmptyState(
                icon = GlassIcons.Assignment,
                title = "没有查到成绩记录",
                message = "可能是学校还没公布成绩，或者页面结构变了。",
            )
        }
        return
    }

    val grouped = grades.groupBy { it.semester ?: "未分类" }
    val totalCredits = grades.sumOf { g -> g.credits?.toDoubleOrNull() ?: 0.0 }
    val avgScore = grades.mapNotNull { g -> g.score.toDoubleOrNull() }
        .takeIf { it.isNotEmpty() }
        ?.let { scores -> String.format("%.1f", scores.average()) }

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
            // 汇总卡是这页的「主色块」，用强调档玻璃代替原来的纯色容器。
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                emphasized = true,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(UiTokens.spaceLg),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    SummaryItem("课程", grades.size.toString())
                    SummaryItem("总学分", String.format("%.1f", totalCredits))
                    avgScore?.let { SummaryItem("平均分", it) }
                    studentName?.let { SummaryItem("学生", it) }
                }
            }
        }

        for ((semester, courses) in grouped) {
            item(key = "header_$semester") {
                GlassSectionHeader(title = semester)
            }
            items(courses.size, key = { semester + courses[it].courseName + it }) { index ->
                val course = courses[index]
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(UiTokens.spaceMd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = course.courseName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = listOfNotNull(
                                course.credits?.let { "学分 $it" },
                                course.courseType,
                            ).joinToString(" · ")
                            if (meta.isNotEmpty()) {
                                Spacer(Modifier.height(UiTokens.spaceXxs))
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.padding(UiTokens.spaceXs))
                        Text(
                            text = course.score,
                            fontSize = UiTokens.textTitle,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                course.score.toDoubleOrNull()?.let { it >= 60 } == true ->
                                    MaterialTheme.colorScheme.primary
                                course.score.toDoubleOrNull() != null ->
                                    MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(UiTokens.spaceXl)) }
    }
}

@Composable
private fun SummaryItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
