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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qzkt.timetable.ui.common.SectionCard
import com.qzkt.timetable.ui.player.link.ResolveTaskCenter
import com.qzkt.timetable.ui.player.link.readableSize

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

    // 返回（按钮 / 系统返回键）与其他工具统一：退出整个解析模块回工具页，不在页签间绕圈
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("下载任务") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (tasks.any { it.status != ResolveTaskCenter.Status.QUEUED && it.status != ResolveTaskCenter.Status.RUNNING }) {
                        TextButton(onClick = { taskCenter.clearFinished() }) { Text("清理已结束") }
                    }
                },
            )
        },
        bottomBar = {
            ResolveTabBar(selected = ResolveTab.TASKS, onSelect = onSelectTab, taskBadge = taskBadge)
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tasks.isEmpty()) {
                SectionCard("暂无任务") {
                    Text(
                        text = "在首页解析结果或批量解析里点「下载」，任务就会出现在这里；" +
                            "下载中的任务切到别的页签也会继续跑。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            tasks.forEach { task ->
                SectionCard(task.title) {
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = statusText + when {
                                task.audio -> " · 音频"
                                task.isDashPair -> " · DASH 合并"
                                else -> " · 视频"
                            },
                            fontSize = 13.sp,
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
                        Spacer(Modifier.height(4.dp))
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

            Spacer(Modifier.height(24.dp))
        }
    }
}