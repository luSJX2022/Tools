package com.qzkt.timetable.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.floatingBarOverlay
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.player.link.ResolveTaskCenter
import com.qzkt.timetable.ui.player.link.readableSize
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 任务中心：解析页 / 批量页加入的下载都在这排队执行。
 *
 * 任务挂在应用级单例上，切页签、退解析页都不中断；这里能看进度、
 * 失败重试、取消下载、清理已结束的记录。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolveTasksScreen(
    onBack: () -> Unit,
    onSelectTab: (ResolveTab) -> Unit,
) {
    val context = LocalContext.current
    val taskCenter = remember { ResolveTaskCenter.get(context) }
    val tasks by taskCenter.tasks.collectAsState()
    val taskBadge by taskCenter.activeCount.collectAsState()
    // 顶栏副标题用的计数：运行中 / 等待中
    val runningCount = tasks.count { it.status == ResolveTaskCenter.Status.RUNNING }
    val waitingCount = tasks.count { it.status == ResolveTaskCenter.Status.QUEUED }

    // 返回（按钮 / 系统返回键）与其他工具统一：退出整个解析模块回工具页，不在页签间绕圈
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            // 玻璃顶栏：副标题报运行中 / 等待中的任务数
            GlassTopBar(
                masked = false,
                title = "下载任务",
                subtitle = when {
                    tasks.isEmpty() -> "暂无下载任务"
                    else -> "${runningCount} 个进行中 · ${waitingCount} 个等待中 · 共 ${tasks.size} 个"
                },
                onBack = onBack,
                actions = {
                    if (tasks.any { it.status != ResolveTaskCenter.Status.QUEUED && it.status != ResolveTaskCenter.Status.RUNNING }) {
                        TextButton(onClick = { taskCenter.clearFinished() }) { Text("清理已结束") }
                    }
                },
            )
        },
        bottomBar = {
            // floatingBarOverlay：底栏不占布局，浮在内容之上，内容从胶囊底下穿过去
            ResolveTabBar(
                selected = ResolveTab.TASKS,
                onSelect = onSelectTab,
                taskBadge = taskBadge,
                modifier = Modifier.floatingBarOverlay(),
            )
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
                .padding(
                    start = UiTokens.spaceMd,
                    end = UiTokens.spaceMd,
                    top = UiTokens.spaceSm,
                    bottom = UiTokens.spaceSm + floatingTabBarBottomInset(),
                ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            if (tasks.isEmpty()) {
                GlassEmptyState(
                    icon = GlassIcons.DownloadDone,
                    title = "还没有下载任务",
                    message = "在首页解析结果或批量解析里点「下载」，任务就会出现在这里；" +
                        "下载中的任务切到别的页签也会继续跑。",
                )
            }

            for (task in tasks) {
                GlassCard {
                    // 玻璃卡不带内边距，内容自己套一层，别让文字贴着卡边
                    Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                        val statusText = when (task.status) {
                            ResolveTaskCenter.Status.QUEUED -> "排队中"
                            ResolveTaskCenter.Status.RUNNING -> "下载中"
                            ResolveTaskCenter.Status.DONE -> "已完成"
                            ResolveTaskCenter.Status.FAILED -> "失败"
                            ResolveTaskCenter.Status.CANCELLED -> "已取消"
                        }
                        val statusColor = when (task.status) {
                            ResolveTaskCenter.Status.DONE -> MaterialTheme.colorScheme.primary
                            ResolveTaskCenter.Status.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(UiTokens.spaceXs))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = statusText + when {
                                    task.audio -> " · 音频"
                                    task.isDashPair -> " · DASH 合并"
                                    else -> " · 视频"
                                },
                                fontSize = UiTokens.textBody,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                                modifier = Modifier.weight(1f),
                            )
                            when (task.status) {
                                ResolveTaskCenter.Status.QUEUED, ResolveTaskCenter.Status.RUNNING ->
                                    TextButton(onClick = { taskCenter.cancel(task.id) }) { Text("取消") }
                                ResolveTaskCenter.Status.FAILED, ResolveTaskCenter.Status.CANCELLED -> {
                                    TextButton(onClick = { taskCenter.retry(task.id) }) { Text("重试") }
                                    TextButton(onClick = { taskCenter.remove(task.id) }) { Text("删除") }
                                }
                                ResolveTaskCenter.Status.DONE ->
                                    TextButton(onClick = { taskCenter.remove(task.id) }) { Text("删除记录") }
                            }
                        }

                        if (task.status == ResolveTaskCenter.Status.RUNNING || task.status == ResolveTaskCenter.Status.QUEUED) {
                            val progress = task.progress
                            if (progress != null) {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.height(UiTokens.spaceXs))
                            Text(
                                text = task.progressFraction?.let { "${(it * 100).toInt()}%" }
                                    ?: (readableSize(task.written) + (task.total?.let { " / " + readableSize(it) } ?: "")),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        task.location?.let { location ->
                            Text(
                                text = "已保存到 $location",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        task.error?.let { error ->
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Text(
                            text = task.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(UiTokens.spaceXl))
        }
    }
}