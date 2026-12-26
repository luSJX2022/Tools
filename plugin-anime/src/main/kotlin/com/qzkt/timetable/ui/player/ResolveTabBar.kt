package com.qzkt.timetable.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 链接解析模块的四个页签：首页（解析页本身）/ 批量 / 任务 / 设置，都是模块内独立页面。
 *
 * 以前还有第五个「收藏」（B站账号的收藏夹与追番），已经去掉 —— 那套数据要登录 B站
 * 才能读，功能又只服务 B站一个平台，跟「链接解析」的定位不符。
 */
enum class ResolveTab { HOME, BATCH, TASKS, SETTINGS }

/**
 * 链接解析模块专用底栏，四个页面共用。
 *
 * 和全局主页底栏是两套：这里的「首页」指解析页自己，「设置」指模块自己的设置，
 * 不跳全局工具页 / 全局设置页。
 *
 * 页签顺序与 [ResolveTab] 的枚举顺序一一对应（底栏按下标选中）。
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
            FloatingTabItem("首页", GlassIcons.Home),
            FloatingTabItem("批量", GlassIcons.Layers),
            FloatingTabItem("任务", GlassIcons.Assignment, badge = taskBadge),
            FloatingTabItem("设置", GlassIcons.Settings),
        ),
        selectedIndex = selected.ordinal,
        onSelect = { index -> ResolveTab.entries.getOrNull(index)?.let(onSelect) },
        modifier = modifier,
    )
}