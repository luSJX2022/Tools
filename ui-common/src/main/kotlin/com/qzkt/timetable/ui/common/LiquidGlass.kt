package com.qzkt.timetable.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.qzkt.timetable.ui.theme.UiTokens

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
 * 强化玻璃感的三件套：**更厚的模糊 + 更强的折射 + 环境高光**，再叠一层内阴影，
 * 让玻璃片有厚度（内阴影是「边缘变暗」，没有它玻璃就是一张贴纸）。
 *
 * @param shape 形状。折射效果只认 AbsoluteRoundedCornerShape / kyant 的圆角形状，
 *   普通的 RoundedCornerShape 会自动跳过折射（仍有模糊和高光）。
 * @param emphasized 强调态（英雄卡、弹窗）：模糊和折射再高一档，玻璃更"厚"。
 */
@Composable
fun Modifier.glassSurface(
    backdrop: Backdrop? = LocalLiquidBackdrop.current,
    shape: Shape,
    tint: Color,
    blurRadius: Dp = 12.dp,
    refractHeight: Dp = 18.dp,
    refractAmount: Dp = 24.dp,
    refract: Boolean = true,
    shadow: Boolean = true,
    innerShadow: Boolean = true,
    highlightAlpha: Float = 0.8f,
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
        highlight = { Highlight.Default.copy(alpha = highlightAlpha) },
        shadow = if (shadow) {
            { Shadow(radius = 22.dp, alpha = 0.22f) }
        } else {
            null
        },
        // 内阴影给玻璃片「厚度」：边缘压暗一圈，光从上方打下来的感觉
        innerShadow = if (innerShadow) {
            { InnerShadow(radius = 16.dp, alpha = 0.16f) }
        } else {
            null
        },
        // 底色不是一整块平色：上亮下暗一点点，玻璃才有体积
        onDrawSurface = {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        tint.copy(alpha = (tint.alpha * 1.18f).coerceAtMost(1f)),
                        tint,
                        tint.copy(alpha = (tint.alpha * 0.88f).coerceAtLeast(0f)),
                    ),
                ),
            )
        },
    )
}

/**
 * 一张玻璃卡片（替代原来的半透明 Surface）。
 *
 * 相比旧版：圆角统一到令牌（28dp）、模糊 12dp、折射 18/24（原来 10 / 14/18）、
 * 高光更亮、加了内阴影和边缘发丝描边 —— 玻璃的"厚度"出来了。
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = AbsoluteRoundedCornerShape(UiTokens.radiusXl),
    tint: Color? = null,
    emphasized: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface(
                shape = shape,
                tint = tint ?: liquidSurfaceTint(dark),
                blurRadius = if (emphasized) 18.dp else 12.dp,
                refractHeight = if (emphasized) 24.dp else 18.dp,
                refractAmount = if (emphasized) 30.dp else 24.dp,
            )
            // 边缘发丝描边：玻璃的轮廓线，浅色下是白、深色下是淡白
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (dark) 0.10f else 0.55f),
                shape = shape,
            ),
    ) {
        content()
    }
}
