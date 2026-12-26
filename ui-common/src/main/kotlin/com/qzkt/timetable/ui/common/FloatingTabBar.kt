package com.qzkt.timetable.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 胶囊本体高度。 */
val FLOATING_TAB_BAR_HEIGHT = 68.dp

/** 胶囊上下的留白（到系统手势条之间空出这一条，胶囊才是「浮」起来的）。 */
val FLOATING_TAB_BAR_V_PADDING = 10.dp

/** 胶囊左右的留白。 */
val FLOATING_TAB_BAR_H_PADDING = 16.dp

/**
 * 悬浮底栏在内容区要占掉的底部高度（胶囊本体 + 胶囊下方的留白 + 系统手势条）。
 *
 * **加在可滚动内容的尾部**（LazyColumn 的 contentPadding / 滚动 Column 的尾部 padding），
 * 不能加在容器上：加在容器上内容就到不了胶囊底下，等于根本没浮起来。
 */
@Composable
fun floatingTabBarBottomInset(): Dp =
    FLOATING_TAB_BAR_HEIGHT +
        FLOATING_TAB_BAR_V_PADDING +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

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
 * 让底栏「浮」在内容之上的修饰符。
 *
 * 放进 Scaffold 的 bottomBar 槽位时，槽位会占掉一段布局高度：内容区被截断，
 * 底栏就成了「贴在布局里的一栏」，内容永远从它上方断掉。
 *
 * 这个修饰符把那段高度还回去 —— 向 Scaffold 报告 0 高度，同时把整块底栏
 * 往上挪自己那么高：胶囊正好落在内容区底部、浮在内容之上，内容从它底下穿过去。
 *
 * 要加在底栏根节点的**最外层**（组件的 modifier 参数就是最外层）。
 */
fun Modifier.floatingBarOverlay(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(constraints.maxWidth, 0) {
        placeable.place(0, -placeable.height)
    }
}

/**
 * 悬浮胶囊底栏 —— **纯悬浮，不带遮罩**。
 *
 * 以前这里用液态玻璃（[com.qzkt.timetable.ui.common.glassSurface]）：胶囊背后实时模糊
 * 再压一层半透明底色，内容从底下划过时看到的是一片磨砂。那层模糊本身就是一层
 * **遮罩** —— 底栏看着像贴在内容上的一层膜，而不是浮在内容之上的一个控件。
 *
 * 现在胶囊是**实色面板 + 细描边 + 投影**：
 *  - 没有模糊层，也就没有遮罩：胶囊周围的内容原样透出来；
 *  - 胶囊自己是不透明的（不然底下的字会透上来），投影落在内容上 —— 这才是「悬浮」；
 *  - 底栏浮在内容**之上**：内容一路铺到屏幕底部、从胶囊底下穿过去，
 *    所以胶囊占掉的底部高度由 [floatingTabBarBottomInset] 给出。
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
    val capsule = AbsoluteRoundedCornerShape(34.dp)
    // 胶囊本体：近乎不透明，挡住底下的内容；不带任何模糊 / 半透明遮罩
    val pill = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
    val hairline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val shadowColor = if (dark) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.22f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            // 系统手势条：组件内部统一处理，调用方不用各自记得加
            .navigationBarsPadding()
            .padding(horizontal = FLOATING_TAB_BAR_H_PADDING, vertical = FLOATING_TAB_BAR_V_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(FLOATING_TAB_BAR_HEIGHT)
                // 投影落在内容上，胶囊才是「浮」在内容之上，而不是画在内容里
                .shadow(
                    elevation = 14.dp,
                    shape = capsule,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .background(pill, capsule)
                .border(1.dp, hairline, capsule),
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
