package com.qzkt.timetable.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.MaterialTheme

@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier, backgroundColor: Color? = null) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    // 用户在设置里选的背景色；没选就用默认底色
    val base = backgroundColor ?: if (dark) Color(0xFF0D0D0D) else Color(0xFFF2F6FC)

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.linearGradient(
                colors = if (backgroundColor != null) {
                // 自定义背景：围绕用户选的色做一点明暗过渡，别做成死板的一块
                listOf(base.shift(0.03f), base, base.shift(-0.025f))
            } else if (dark) {
                    // 中性近黑：叠一点极淡的冷暖过渡，别做出「蓝黑」那种偏色
                    listOf(Color(0xFF0D0D0D), Color(0xFF131316), Color(0xFF0D0D0D))
                } else {
                    listOf(Color(0xFFF8FAFF), Color(0xFFEAF1FC), Color(0xFFF5F7FC))
                },
            ),
        )
        val firstCenter = Offset(size.width * 0.08f, size.height * 0.12f)
        val secondCenter = Offset(size.width * 0.94f, size.height * 0.48f)
        val thirdCenter = Offset(size.width * 0.34f, size.height * 0.96f)
        drawCircle(
            brush = Brush.radialGradient(
                // 深色主题的 primary 是浅灰，光晕要压很低，否则近黑底上会浮出一块灰斑
                colors = listOf(primary.copy(alpha = if (dark) 0.05f else 0.18f), base.copy(alpha = 0f)),
                center = firstCenter,
                radius = size.minDimension * 0.72f,
            ),
            radius = size.minDimension * 0.72f,
            center = firstCenter,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = if (dark) 0.04f else 0.16f), base.copy(alpha = 0f)),
                center = secondCenter,
                radius = size.minDimension * 0.66f,
            ),
            radius = size.minDimension * 0.66f,
            center = secondCenter,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = if (dark) 0.03f else 0.10f), base.copy(alpha = 0f)),
                center = thirdCenter,
                radius = size.minDimension * 0.72f,
            ),
            radius = size.minDimension * 0.72f,
            center = thirdCenter,
        )
    }
}

/** 整体加减一点明度（夹在 0..1），用来在同一底色上做出细微的过渡。 */
private fun Color.shift(delta: Float): Color = Color(
    red = (red + delta).coerceIn(0f, 1f),
    green = (green + delta).coerceIn(0f, 1f),
    blue = (blue + delta).coerceIn(0f, 1f),
    alpha = alpha,
)
