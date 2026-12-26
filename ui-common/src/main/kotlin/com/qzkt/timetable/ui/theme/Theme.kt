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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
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

/**
 * 十六进制颜色解析：`#RRGGBB` / `#AARRGGBB`（也接受不带 #）。
 *
 * 认不出来返回 null —— 调用方按「用默认」处理，不给用户看崩溃。
 */
fun parseHexColor(raw: String?): Color? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val hex = text.removePrefix("#")
    val value = hex.toLongOrNull(16) ?: return null
    return when (hex.length) {
        6 -> Color((value or 0xFF000000L).toInt())
        8 -> Color(value.toInt())
        else -> null
    }
}

/** 一个可选颜色：名字 + ARGB。argb = 0 表示「跟随默认」。 */
data class ColorChoice(val name: String, val argb: Long) {
    val isDefault: Boolean get() = argb == 0L
    /** 给界面画色块用；默认项没有具体颜色，返回 null。 */
    val color: Color? get() = if (isDefault) null else Color(argb.toInt())
    /** 存进设置里的 hex（不带 #，带 alpha）。 */
    val hex: String get() = if (isDefault) "" else "%08X".format(argb)
}

/**
 * 主题色 / 背景色预设。
 *
 * 背景色分浅色、深色两套：同一个色值在深浅两套里不能通用（浅底配浅字会看不清），
 * 所以分开存分开选。
 */
object ThemePalettes {
    /** 强调色：按钮、选中态、光晕。 */
    val accent: List<ColorChoice> = listOf(
        ColorChoice("默认", 0L),
        ColorChoice("蓝", 0xFF1565C0L),
        ColorChoice("青", 0xFF00838FL),
        ColorChoice("绿", 0xFF2E7D32L),
        ColorChoice("橙", 0xFFEF6C00L),
        ColorChoice("红", 0xFFC62828L),
        ColorChoice("紫", 0xFF6A1B9AL),
        ColorChoice("粉", 0xFFAD1457L),
        ColorChoice("青灰", 0xFF546E7AL),
    )

    /** 浅色模式背景。 */
    val lightBackground: List<ColorChoice> = listOf(
        ColorChoice("默认", 0L),
        ColorChoice("冷白", 0xFFF2F6FCL),
        ColorChoice("暖白", 0xFFFFF7EDL),
        ColorChoice("米黄", 0xFFFDF6E3L),
        ColorChoice("浅绿", 0xFFF0FDF4L),
        ColorChoice("浅粉", 0xFFFDF2F8L),
        ColorChoice("浅紫", 0xFFF5F3FFL),
        ColorChoice("浅青", 0xFFECFEFFL),
    )

    /** 深色模式背景。 */
    val darkBackground: List<ColorChoice> = listOf(
        ColorChoice("默认", 0L),
        ColorChoice("纯黑", 0xFF0D0D0DL),
        ColorChoice("墨蓝", 0xFF10141BL),
        ColorChoice("墨绿", 0xFF0F1512L),
        ColorChoice("墨紫", 0xFF14111BL),
        ColorChoice("暖褐", 0xFF171310L),
        ColorChoice("石墨", 0xFF121316L),
    )
}

@Composable
fun QzktTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    /** 自定义强调色（null = 默认配色）。 */
    accentColor: Color? = null,
    /** 浅色模式背景色（null = 默认背景）。 */
    lightBackgroundColor: Color? = null,
    /** 深色模式背景色（null = 默认背景）。 */
    darkBackgroundColor: Color? = null,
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

    // 自定义配色顺序：先铺玻璃表面色（surface 会被改写），再套主题色，最后定背景对比色
    val scheme = baseScheme
        .withGlassSurfaces(dark)
        .withAccent(accentColor)
        .withBackground(if (dark) darkBackgroundColor else lightBackgroundColor)

    MaterialTheme(
        colorScheme = scheme,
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
 * 套上用户选的强调色。
 *
 * primary 换成用户选的颜色，配套的 onPrimary / primaryContainer 跟着重算 ——
 * 不然浅色强调色配深色 onPrimary 会看不清字。
 */
private fun ColorScheme.withAccent(accent: Color?): ColorScheme {
    if (accent == null) return this
    val onAccent = if (accent.luminance() > 0.55f) Color(0xFF101114) else Color.White
    return copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(surface),
        onPrimaryContainer = accent.copy(alpha = 0.95f).compositeOver(surface),
        secondary = accent.copy(alpha = 0.72f).compositeOver(surface),
        onSecondary = onAccent,
        tertiary = accent.copy(alpha = 0.45f).compositeOver(surface),
        onTertiary = onAccent,
    )
}

/**
 * 套上用户选的背景色，并按背景明暗重算文字对比色。
 *
 * 背景画在 LiquidGlassBackdrop 上（真正的底色在那儿），
 * 这里主要是把 onBackground 调对：浅底配深字、深底配浅字。
 */
private fun ColorScheme.withBackground(background: Color?): ColorScheme {
    if (background == null) return this
    val on = if (background.luminance() > 0.5f) Color(0xFF15171A) else Color(0xFFE6E6E6)
    return copy(background = background, onBackground = on)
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
