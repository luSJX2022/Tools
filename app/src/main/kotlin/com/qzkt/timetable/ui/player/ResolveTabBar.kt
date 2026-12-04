package com.qzkt.timetable.ui.player

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem

/** 链接解析模块的五个页签：首页（解析页本身）/ 批量 / 收藏 / 任务 / 设置，都是模块内独立页面。 */
enum class ResolveTab { HOME, BATCH, COLLECTION, TASKS, SETTINGS }

/**
 * 链接解析模块专用底栏，五个页面共用。
 *
 * 和全局主页底栏是两套：这里的「首页」指解析页自己，「设置」指模块自己的设置，
 * 不跳全局工具页 / 全局设置页。
 *
 * @param taskBadge 排队 / 下载中的任务数，挂在「任务」页签右上角。
 */
@Composable
fun ResolveTabBar(
    selected: ResolveTab,
    onSelect: (ResolveTab) -> Unit,
    taskBadge: Int = 0,
    modifier: Modifier = Modifier,
) {
    FloatingTabBar(
        items = listOf(
            FloatingTabItem("首页", Icons.Default.Home),
            FloatingTabItem("批量", Icons.Default.Layers),
            // B站登录后能看自己的收藏夹和追番 / 追剧，点进去直接播
            FloatingTabItem("收藏", Icons.Default.Favorite),
            FloatingTabItem("任务", Icons.AutoMirrored.Filled.Assignment, badge = taskBadge),
            FloatingTabItem("设置", Icons.Default.Settings),
        ),
        selectedIndex = selected.ordinal,
        onSelect = { index -> ResolveTab.entries.getOrNull(index)?.let(onSelect) },
        modifier = modifier,
    )
}