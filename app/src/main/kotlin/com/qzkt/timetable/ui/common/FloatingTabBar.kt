package com.qzkt.timetable.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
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
 * 悬浮胶囊底栏 —— 液态玻璃版。
 *
 * 玻璃本体交给 [glassSurface]：采样背后滚动的列表内容做实时模糊 + 边缘折射，
 * 所以列表从底栏底下划过时能看到真实的「磨砂玻璃」效果，而不是半透明白块。
 *
 * 选中项：圆形浅色高亮自 0 弹到 1，图标与文字同步变主题色。
 */
@Composable
fun FloatingTabBar(
    items: List<FloatingTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accent = MaterialTheme.colorScheme.primary
    val idle = if (dark) Color(0xFFE6E9EE) else Color(0xFF3A3F3C)
    val highlight = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.07f)
    // 胶囊用 AbsoluteRoundedCornerShape：lens() 的折射只认这个（RoundedCornerShape 会抛异常）
    val capsule = AbsoluteRoundedCornerShape(34.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            // 系统手势条：组件内部统一处理，调用方不用各自记得加
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .glassSurface(
                    shape = capsule,
                    tint = liquidSurfaceTint(dark),
                    blurRadius = 12.dp,
                    refractHeight = 20.dp,
                    refractAmount = 26.dp,
                ),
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
                        Box(
                            modifier = Modifier
                                .size(52.dp)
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
