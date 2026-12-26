package com.qzkt.timetable.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.qzkt.timetable.ui.theme.UiTokens

/**
 * 玻璃 UI 组件库。
 *
 * 这里是「统一外观」的落点：所有页面都用这一套卡片 / 行 / 空状态 / 顶栏，
 * 圆角、间距、字号全部取自 [UiTokens]，不再各写各的。
 *
 * 玻璃感来自 [LiquidGlassCard] / [glassSurface]（真实背景模糊 + 折射 + 高光 + 内阴影）。
 */

// ── 卡片 ──────────────────────────────────────────────────

/**
 * 玻璃卡片：走 Liquid Glass（真实背景模糊 + 边缘折射 + 高光 + 内阴影），
 * 不再是纯半透明 Surface —— 放在渐变背景上能看出磨砂质感。
 *
 * 低版本（API < 31）库会自动退化成半透明底色，观感与旧实现一致。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    LiquidGlassCard(modifier = modifier, emphasized = emphasized) {
        Column(content = content)
    }
}

// ── 图标 ──────────────────────────────────────────────────

/**
 * 图标底座：一块小玻璃片 + 图标。
 *
 * 以前每个页面自己拿 Surface 套一个圆角底，圆角还不一样；现在统一成这一种，
 * 列表里的图标自然就对齐了。
 */
@Composable
fun GlassIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val shape = AbsoluteRoundedCornerShape(UiTokens.radiusSm)
    Box(
        modifier = modifier
            .size(size)
            .glassSurface(
                shape = shape,
                tint = liquidSurfaceTint(),
                blurRadius = 10.dp,
                refractHeight = 12.dp,
                refractAmount = 16.dp,
            )
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

// ── 分组标题 ──────────────────────────────────────────────

@Composable
fun GlassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            GlassIconBadge(icon = icon, size = 28.dp)
            Spacer(Modifier.width(UiTokens.spaceSm))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(UiTokens.spaceXxs))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/** 页面顶部的大标题卡（玻璃）。 */
@Composable
fun GlassPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    LiquidGlassCard(modifier = modifier, emphasized = true) {
        Row(
            modifier = Modifier.padding(
                horizontal = UiTokens.spaceXl,
                vertical = UiTokens.spaceLg,
            ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(UiTokens.spaceXs))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

// ── 顶栏 ──────────────────────────────────────────────────

/**
 * 玻璃顶栏：返回 + 标题 + 副标题 + 右侧操作。
 *
 * 替代各页面自己写的 TopAppBar（副标题样式、返回键位置、操作区间距都不一样）。
 * 形状是「下方两个角圆」的玻璃片，压在滚动内容上面。
 */
@Composable
fun GlassTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    /** 自定义导航图标（比如「打开侧边菜单」不是返回箭头时用它）。 */
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    /**
     * 是否保留液态玻璃（模糊遮罩）。
     *
     * false = **实心面板**：近乎不透明的底色 + 细描边 + 投影，不带任何模糊层。
     *
     * 模糊本身就是一层遮罩 —— 内容从底下划过时看到的是一片磨砂，
     * 顶栏像贴在内容上的一层膜，而不是浮在内容之上的一个控件。
     * 这跟悬浮底栏的处理是同一套思路（见 [FloatingTabBar]）。
     */
    masked: Boolean = true,
) {
    val shape = AbsoluteRoundedCornerShape(
        bottomLeft = UiTokens.radiusXl,
        bottomRight = UiTokens.radiusXl,
    )
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // 实心面板：挡住底下的内容，不带模糊 / 半透明遮罩
    val panel = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
    val hairline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val shadowColor = if (dark) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.22f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (masked) {
                    Modifier.glassSurface(
                        shape = shape,
                        tint = liquidSurfaceTint(),
                        blurRadius = 16.dp,
                        refractHeight = 20.dp,
                        refractAmount = 24.dp,
                    )
                } else {
                    Modifier
                        // 投影落在内容上，顶栏才是「浮」在内容之上
                        .shadow(
                            elevation = 12.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = shadowColor,
                            spotColor = shadowColor,
                        )
                        .background(panel, shape)
                },
            )
            .border(
                width = 1.dp,
                color = if (masked) Color.White.copy(alpha = 0.25f) else hairline,
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                // App 是 edge-to-edge 的，状态栏会盖在内容上。
                // 原生 TopAppBar 自带这段内边距，玻璃顶栏得自己加，否则标题被状态栏压住。
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = UiTokens.spaceSm, vertical = UiTokens.spaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (navigationIcon != null) {
                navigationIcon()
            } else if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        GlassIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions?.invoke(this)
        }
    }
}

// ── 列表行 ────────────────────────────────────────────────

/**
 * 统一列表行：图标底座 + 标题 + 副标题 + 尾部内容。
 *
 * 工具页、设置页、书源页…… 原来每页自己写 Row（padding 各不相同、图标大小各不相同），
 * 现在都走这一条，列表的呼吸感就统一了。
 */
@Composable
fun GlassListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                horizontal = UiTokens.spaceLg,
                vertical = UiTokens.spaceMd,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            GlassIconBadge(icon = icon)
            Spacer(Modifier.width(UiTokens.spaceMd))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(UiTokens.spaceXxs))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(UiTokens.spaceSm))
            trailing()
        }
    }
}

// ── 三态：空 / 加载 / 出错 ───────────────────────────────

/**
 * 空状态：玻璃圆盘 + 图标 + 标题 + 说明 + 可选操作。
 *
 * 以前每个页面各写一句「还没有xxx」，字重、颜色、留白都不一样；
 * 现在统一成一个组件，顺带把「没有内容」这件事做得好看点。
 */
@Composable
fun GlassEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val circle = AbsoluteRoundedCornerShape(100)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = UiTokens.spaceXl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .glassSurface(
                    shape = circle,
                    tint = liquidSurfaceTint(),
                    blurRadius = 18.dp,
                    refractHeight = 22.dp,
                    refractAmount = 26.dp,
                )
                .border(1.dp, Color.White.copy(alpha = 0.4f), circle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(UiTokens.spaceLg))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(UiTokens.spaceXs))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(UiTokens.spaceMd))
            action()
        }
    }
}

/**
 * 空状态下面的一排按钮。
 *
 * [GlassEmptyState] 的 action 是竖向容器，直接塞两个按钮会上下排开。
 * 这里给一个横向容器：按钮通常是「主操作 + 次操作」，横排才符合预期。
 */
@Composable
fun GlassEmptyActions(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 加载中：统一的小转圈 + 说明。 */
@Composable
fun GlassLoadingState(
    modifier: Modifier = Modifier,
    message: String = "加载中…",
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = UiTokens.spaceXl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.dp,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.height(UiTokens.spaceMd))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 出错：图标 + 原因 + 重试。 */
@Composable
fun GlassErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = UiTokens.spaceXl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassIconBadge(
            icon = GlassIcons.ErrorOutline,
            size = 56.dp,
            tint = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(UiTokens.spaceMd))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null) {
            Spacer(Modifier.height(UiTokens.spaceSm))
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}
