package com.qzkt.timetable.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qzkt.timetable.data.AppSettings
import com.qzkt.timetable.ui.common.GlassIconBadge
import com.qzkt.timetable.ui.common.GlassIcons
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.LiquidGlassCard
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens

/** 工具页一个入口的全部展示信息：key 对应 AppSettings.DEFAULT_TOOL_ORDER 里的顺序。 */
private class ToolSpec(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: () -> String,
    val onClick: () -> Unit,
)

/**
 * 工具页：整个 App 的出发点。
 *
 * 底部页签是「工具 / 设置」，打开 App 先看到工具列表，再进具体功能。
 *
 * 原来的顶栏、插件管理和「编辑首页」（隐藏入口 / 调顺序 / 主题样式）都删掉了：
 * 主题样式挪去了设置页的「个性化」，工具列表固定按默认顺序全量展示。
 *
 * **插件入口是动态的**：[pluginTools] 由宿主从插件注册表里筛出来（已装 + 有页面工件），
 * 第三方插件装上就能出现在这里，宿主不需要为它加任何代码。
 * 教务也是这样的插件入口：装上市场里的「教务」插件才出现（它注册的工具 id = academic）。
 */
@Composable
fun ToolsScreen(
    animeFavoriteCount: Int = 0,
    onOpenResolve: () -> Unit = {},
    onOpenAnime: () -> Unit = {},
    /**
     * 已安装插件提供的工具入口（宿主从注册表筛好：已启用 + 有页面工件）。
     *
     * 标题 / 副标题 / 图标都由插件自己注册时给，宿主只负责排版与路由。
     */
    pluginTools: List<PluginToolEntry> = emptyList(),
    /** 打开某个插件入口（宿主导航到通用插件工具路由）。 */
    onOpenPluginTool: (String) -> Unit = {},
    /** 去插件市场（工具页提示还差哪些插件时用）。 */
    onOpenMarket: (() -> Unit)? = null,
) {
    val specs = remember(animeFavoriteCount) {
        listOf(
            ToolSpec(
                key = "resolve",
                icon = GlassIcons.Link,
                title = "链接解析",
                subtitle = { "B站 / 抖音分享链接，解析后直接播放" },
                onClick = onOpenResolve,
            ),
            ToolSpec(
                key = "anime",
                icon = GlassIcons.Movie,
                title = "影视",
                subtitle = {
                    if (animeFavoriteCount > 0) {
                        "收藏 $animeFavoriteCount 部 · 电影、剧集、动漫都能搜能看"
                    } else {
                        "电影、剧集、动漫，搜索、收藏和在线播放"
                    }
                },
                onClick = onOpenAnime,
            ),
        ).associateBy { it.key }
    }

    // 排序：宿主入口与插件入口各占 DEFAULT_TOOL_ORDER 里的位置，
    // 第三方插件（不在默认顺序里）按注册顺序追加在最后。
    val slots = remember(pluginTools) {
        ToolsModel.orderSlots(
            hostKeys = ToolsModel.HOST_TOOL_KEYS,
            pluginEntries = pluginTools,
            order = AppSettings.DEFAULT_TOOL_ORDER,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 顶栏去掉了：内容自己让出状态栏，页面标题交给下面的分组标题
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = 8.dp,
                bottom = 8.dp + floatingTabBarBottomInset(),
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassSectionHeader(
            title = "校园工具",
            subtitle = "常用功能一站进入",
        )
        for (slot in slots) {
            when (slot) {
                is ToolsModel.ToolSlot.Host -> {
                    val spec = specs[slot.key] ?: continue
                    ToolEntry(
                        icon = spec.icon,
                        title = spec.title,
                        subtitle = spec.subtitle(),
                        onClick = spec.onClick,
                    )
                }

                is ToolsModel.ToolSlot.Plugin -> {
                    val entry = slot.entry
                    ToolEntry(
                        icon = PluginToolIcons.resolve(entry.iconName),
                        title = entry.title,
                        subtitle = entry.subtitle,
                        onClick = { onOpenPluginTool(entry.id) },
                    )
                }
            }
        }
        // 官方插件没装几个时提示去市场装：装完立刻出现在上面（不用重启宿主以外的东西）。
        val missingPlugins = remember(pluginTools) { ToolsModel.missingOfficialCount(pluginTools) }
        if (missingPlugins > 0 && onOpenMarket != null) {
            ToolEntry(
                icon = GlassIcons.Extension,
                title = "插件市场",
                subtitle = "还有 $missingPlugins 个插件没装，从市场装上就能用",
                onClick = onOpenMarket,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 一张玻璃入口卡：图标底座 + 标题 + 副标题 + 右侧箭头。 */
@Composable
private fun ToolEntry(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = UiTokens.spaceLg,
                vertical = UiTokens.spaceMd,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconBadge(icon = icon, size = 44.dp)
            Spacer(Modifier.width(UiTokens.spaceMd))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(UiTokens.spaceXxs))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                GlassIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
