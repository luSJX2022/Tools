package com.qzkt.timetable.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 悬浮胶囊底栏的一个页签。
 *
 * 图标两种来源都支持：Material 矢量（[ImageVector]）和项目里的 drawable（[Painter]）——
 * 快递信息页的三个页签是拼多多页面里抠出来的 png，只能走 Painter。
 */
@Immutable
class FloatingTabItem(
    val label: String,
    /** 未读角标数字；0 表示不显示。 */
    val badge: Int = 0,
    internal val vector: ImageVector? = null,
    internal val painter: Painter? = null,
) {
    init {
        require(vector != null || painter != null) { "页签图标不能为空" }
    }

    constructor(label: String, icon: ImageVector, badge: Int = 0) : this(label, badge, vector = icon)

    constructor(label: String, icon: Painter, badge: Int = 0) : this(label, badge, painter = icon)
}

/**
 * 悬浮胶囊底栏（对应设计稿：整条圆角胶囊浮在内容之上，选中项有圆形高亮 + 主题色）。
 *
 * 设计要点（照着截图还原）：
 * - 整条是一个完整胶囊（圆角 = 高度一半），左右留边、浮在内容上方，不贴屏幕边缘
 * - 每一项「图标在上、文字在下」，选中项背后有一个**圆形**浅色高亮，图标与文字同时变成主题色
 * - 未读角标是图标右上角的红点圆牌，数字白色
 * - 背景半透明 + 细边框，浅色主题是白玻璃、深色主题是深色玻璃，跟随 App 主题
 *
 * 全局底栏和快递信息页的底栏共用这一个组件，改一处两边一起变。
 */
@Composable
fun FloatingTabBar(
    items: List<FloatingTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // 深色：近黑的半透明玻璃；浅色：白玻璃。边框各取一点对比。
    val container = if (dark) Color(0xFF1B1D1F).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.95f)
    val borderColor = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val highlight = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    val accent = MaterialTheme.colorScheme.primary
    val idle = if (dark) Color(0xFFEDEDED) else Color(0xFF3A3F3C)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .background(container, RoundedCornerShape(34.dp))
                .border(1.dp, borderColor, RoundedCornerShape(34.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val tint by animateColorAsState(
                    targetValue = if (selected) accent else idle,
                    label = "tabTint",
                )
                val circleScale by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "tabCircle",
                )
                val lift by animateDpAsState(
                    targetValue = if (selected) 1.dp else 0.dp,
                    label = "tabLift",
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        // 选中高亮：圆形底，从 0 弹到 1（截图里就是图标背后那一圈）
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .offset(y = -lift)
                                .scale(circleScale)
                                .background(highlight, CircleShape),
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box {
                                TabIcon(item = item, tint = tint)
                                if (item.badge > 0) {
                                    Badge(count = item.badge)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = item.label,
                                fontSize = 11.sp,
                                color = tint,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(item: FloatingTabItem, tint: Color) {
    val vector = item.vector
    val painter = item.painter
    when {
        vector != null -> Icon(
            imageVector = vector,
            contentDescription = item.label,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        painter != null -> Image(
            painter = painter,
            contentDescription = item.label,
            colorFilter = ColorFilter.tint(tint),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** 未读角标：右上角红色圆牌 + 白色数字（超过 99 显示 99+）。 */
@Composable
private fun Badge(count: Int) {
    Box(
        modifier = Modifier
            .offset(x = 11.dp, y = (-7).dp)
            .height(16.dp)
            .background(Color(0xFFFF3B6B), CircleShape)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            fontSize = 9.sp,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
    }
}
