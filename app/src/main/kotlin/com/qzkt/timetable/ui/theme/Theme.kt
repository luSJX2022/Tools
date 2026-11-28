package com.qzkt.timetable.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import android.os.Build

/** 主题模式：跟随系统 / 强制浅色 / 强制深色。 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001B3F),
    secondary = Color(0xFF4C6178),
    surface = Color(0xFFF7F9FC),
    surfaceVariant = Color(0xFFE3E8F0),
)

/**
 * 深色主题：中性近黑（不带蓝味）。
 *
 * 之前是 #11131A 的冷色底，配 #142235 的玻璃色，整体偏蓝；现在改成纯中性灰阶，
 * 和阅读页夜间模式同一套色 —— 正文纯黑、浮层比正文亮一档，层次靠明度而不是色相。
 */
private val DarkColors = darkColorScheme(
    primary = Color(0xFFCFD3D8),
    onPrimary = Color(0xFF1A1C1E),
    primaryContainer = Color(0xFF2A2D31),
    onPrimaryContainer = Color(0xFFE8EAEC),
    secondary = Color(0xFFB6BABE),
    background = Color(0xFF0D0D0D),
    onBackground = Color(0xFFE6E6E6),
    surface = Color(0xFF0D0D0D),
    onSurface = Color(0xFFE6E6E6),
    surfaceVariant = Color(0xFF1A1A1C),
    onSurfaceVariant = Color(0xFF9EA0A4),
    outline = Color(0xFF3A3C3F),
    outlineVariant = Color(0xFF2A2C2F),
    error = Color(0xFFFFB4AB),
)

private val LiquidGlassShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

private val LiquidGlassTypography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun QzktTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = rememberIsDarkTheme(themeMode)

    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        dark -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = baseScheme.withGlassSurfaces(dark),
        typography = LiquidGlassTypography,
        shapes = LiquidGlassShapes,
        content = content,
    )
}

private fun ColorScheme.withGlassSurfaces(dark: Boolean): ColorScheme {
    // 深色用中性灰玻璃（原来偏蓝），浅色保持淡淡的冷白
    val tint = if (dark) Color(0xFF16161A) else Color(0xFFEAF2FF)
    val glass = tint.copy(alpha = if (dark) 0.76f else 0.72f)
    val glassSoft = tint.copy(alpha = if (dark) 0.62f else 0.64f)
    val glassStrong = tint.copy(alpha = if (dark) 0.86f else 0.84f)
    return copy(
        background = Color.Transparent,
        surface = glass,
        surfaceVariant = glassSoft,
        surfaceDim = tint.copy(alpha = if (dark) 0.80f else 0.68f),
        surfaceBright = glassStrong,
        surfaceContainerLowest = tint.copy(alpha = if (dark) 0.48f else 0.48f),
        surfaceContainerLow = glassSoft,
        surfaceContainer = glass,
        surfaceContainerHigh = glassStrong,
        surfaceContainerHighest = tint.copy(alpha = if (dark) 0.92f else 0.92f),
    )
}

/**
 * 主题模式 → 当前是不是深色。
 *
 * QzktTheme 用它挑配色；内嵌的网页（词达人解析）也用它决定网页的浅色 / 深色，
 * 这样「主题由 Tools 统一设置」只有一处判断。
 */
@Composable
fun rememberIsDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
