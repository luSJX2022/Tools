package com.qzkt.timetable.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/**
 * Liquid Glass 基础设施。
 *
 * 玻璃控件必须知道「自己背后是什么」才能采样出模糊 / 折射，所以需要一层 Backdrop：
 * 把 App 背景（渐变画布）录进一个 GraphicsLayer，控件再按自己的位置和形状把这块内容画进来。
 *
 * 兼容性：RenderEffect 要 API 31、AGSL 折射要 API 33（库内部自己判断）。
 * 低版本上效果函数会静默跳过，只剩半透明底色 —— 观感和普通玻璃卡一致，不会崩。
 */
val LocalLiquidBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 把 [content]（App 背景）录进 backdrop，并把 backdrop 提供给所有子控件。
 *
 * 调用方在 [content] 里必须对背景画布调一次 Modifier.layerBackdrop(backdrop)，
 * 否则控件采样不到内容（会退化成纯色面板）。
 */
@Composable
fun LiquidGlassBackdropHost(content: @Composable (LayerBackdrop) -> Unit) {
    val backdrop = rememberLayerBackdrop()
    CompositionLocalProvider(LocalLiquidBackdrop provides backdrop) {
        content(backdrop)
    }
}

/** 当前深浅主题下的玻璃表面色：浅色偏白、深色偏黑，透明度一致。 */
@Composable
fun liquidSurfaceTint(dark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f): Color =
    if (dark) Color(0xFF12161C).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.62f)

/**
 * 折射只支持 `AbsoluteRoundedCornerShape`（库里的 SDF 着色器按圆角矩形算）。
 *
 * **坑**：`lens()` 收到别的形状是直接 `throw UnsupportedOperationException` 的，
 * 不是静默跳过。而 `RoundedCornerShape` 虽然也是 CornerBasedShape，却**不在**白名单里。
 * 所以这里先判形状，不支持就只留模糊+高光，绝不盲调。
 */
private fun Shape.supportsRefraction(): Boolean = this is AbsoluteRoundedCornerShape

/**
 * 给任意 Composable 加上液态玻璃底板。
 *
 * @param shape 形状。折射效果只认 AbsoluteRoundedCornerShape / kyant 的圆角形状，
 *   普通的 RoundedCornerShape 会自动跳过折射（仍有模糊和高光）。
 */
@Composable
fun Modifier.glassSurface(
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    shape: Shape,
    tint: Color,
    blurRadius: Dp = 8.dp,
    refractHeight: Dp = 18.dp,
    refractAmount: Dp = 24.dp,
    refract: Boolean = true,
    shadow: Boolean = true,
): Modifier {
    // 没有 backdrop（比如在 Dialog / 预览里脱离了宿主）就退化成半透明底色，
    // 绝不能返回 this —— 那样控件会变成全透明，等于凭空消失。
    if (backdrop == null) return this.background(tint, shape)
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blurRadius.toPx())
            // 形状不支持 SDF 时跳过折射：lens() 会抛异常，不能盲调
            if (refract && shape.supportsRefraction()) {
                lens(refractHeight.toPx(), refractAmount.toPx())
            }
        },
        highlight = { Highlight.Default.copy(alpha = 0.6f) },
        shadow = if (shadow) {
            { Shadow(radius = 18.dp, alpha = 0.18f) }
        } else {
            null
        },
        onDrawSurface = { drawRect(tint) },
    )
}

/**
 * 一张玻璃卡片（替代原来的半透明 Surface）。
 *
 * 和旧实现视觉一致的地方：圆角 24dp、浅色主题偏白、深色偏黑；
 * 多出来的是真实的背景模糊与边缘高光，所以放在渐变背景上有磨砂玻璃质感。
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = AbsoluteRoundedCornerShape(24.dp),
    tint: Color? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface(
                shape = shape,
                tint = tint ?: liquidSurfaceTint(),
                blurRadius = 10.dp,
                refractHeight = 14.dp,
                refractAmount = 18.dp,
            ),
    ) {
        content()
    }
}
