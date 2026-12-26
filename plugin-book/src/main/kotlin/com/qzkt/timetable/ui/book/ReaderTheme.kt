package com.qzkt.timetable.ui.book

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit

/**
 * 阅读主题 —— 移植自「墨阅」的五套配色（assets/css/tokens.css）。
 *
 * 设计取向和一般 App 不同：**底色是纸张而不是纯白**，主色是低饱和的赤陶色系，
 * 正文用衬线字体 + 1.6 行高 + 首行缩进两字 —— 这些都是为了「读长文不累」。
 * 每套主题的取值是原样搬过来的，没有凭感觉调。
 *
 * 和 App 全局深色模式的关系：阅读页**不看** App 主题，只认自己的阅读主题
 * （读小说时用户往往想要米黄或护眼绿，跟 UI 深浅是两回事）。
 */
@Immutable
enum class ReaderTheme(
    val label: String,
    val bg: Color,
    val bg2: Color,
    val surface: Color,
    val text: Color,
    val text2: Color,
    val muted: Color,
    val line: Color,
    val lineSoft: Color,
    val accent: Color,
    val accentInk: Color,
    /** 是否属于「深色」——用于状态栏图标与系统栏。 */
    val dark: Boolean,
) {
    /** 纸白（默认）。 */
    PAPER(
        label = "纸白",
        bg = Color(0xFFF6F4EE),
        bg2 = Color(0xFFEFECE3),
        surface = Color(0xFFFFFFFF),
        text = Color(0xFF23201B),
        text2 = Color(0xFF575044),
        muted = Color(0xFF8B8477),
        line = Color(0xFFE3DED1),
        lineSoft = Color(0xFFEEEADF),
        accent = Color(0xFFB3543F),
        accentInk = Color(0xFFFFFFFF),
        dark = false,
    ),

    /** 米黄（暖光下最舒服）。 */
    CREAM(
        label = "米黄",
        bg = Color(0xFFF2E7CF),
        bg2 = Color(0xFFE9DCC0),
        surface = Color(0xFFFBF4E3),
        text = Color(0xFF3B3122),
        text2 = Color(0xFF6A5D45),
        muted = Color(0xFF93866A),
        line = Color(0xFFDED0B0),
        lineSoft = Color(0xFFE8DCBF),
        accent = Color(0xFF9D5731),
        accentInk = Color(0xFFFFFAF0),
        dark = false,
    ),

    /** 护眼绿。 */
    GREEN(
        label = "护眼",
        bg = Color(0xFFCFE3C1),
        bg2 = Color(0xFFC2D8B3),
        surface = Color(0xFFDCEBD0),
        text = Color(0xFF2A3326),
        text2 = Color(0xFF4F5B45),
        muted = Color(0xFF7B8A70),
        line = Color(0xFFB6CBA7),
        lineSoft = Color(0xFFC5D7B7),
        accent = Color(0xFF4C6A37),
        accentInk = Color(0xFFF3F8EE),
        dark = false,
    ),

    /** 夜间。 */
    NIGHT(
        label = "夜间",
        bg = Color(0xFF16181B),
        bg2 = Color(0xFF1B1E22),
        surface = Color(0xFF1E2126),
        text = Color(0xFFC4C0B6),
        text2 = Color(0xFF9A958B),
        muted = Color(0xFF6D6A63),
        line = Color(0xFF2F343B),
        lineSoft = Color(0xFF262A30),
        accent = Color(0xFFCF8F6C),
        accentInk = Color(0xFF1A1C1F),
        dark = true,
    ),

    /** 素灰。 */
    ASH(
        label = "素灰",
        bg = Color(0xFFE8E8E8),
        bg2 = Color(0xFFDEDEDE),
        surface = Color(0xFFF4F4F4),
        text = Color(0xFF2B2B2B),
        text2 = Color(0xFF545454),
        muted = Color(0xFF858585),
        line = Color(0xFFD3D3D3),
        lineSoft = Color(0xFFE0E0E0),
        accent = Color(0xFF4A6A85),
        accentInk = Color(0xFFFFFFFF),
        dark = false,
    );

    companion object {
        /** 按存储的 name 取主题，非法值回退纸白（老数据缺字段也走这里）。 */
        fun ofName(name: String?): ReaderTheme =
            entries.firstOrNull { it.name == name } ?: PAPER
    }
}

/**
 * 正文排版参数 —— 也能被设置覆盖（字号 / 行高 / 段距 / 缩进）。
 *
 * 默认值取自「墨阅」：18px 字号、1.6 行高、10px 段距、首行缩进两字。
 */
@Immutable
data class ReaderTypography(
    val fontSize: TextUnit = 18.sp,
    val lineHeight: TextUnit = 29.sp,     // 18 * 1.6 ≈ 28.8
    val paragraphGap: Dp = 10.dp,
    /** 首行缩进几个字。0 = 不缩进。 */
    val indentChars: Int = 2,
    /** true 用衬线（宋体），false 用无衬线（苹方）。 */
    val serif: Boolean = true,
) {
    companion object {
        /**
         * 由字号推默认行高（1.6 倍），设置页改字号时用它。
         *
         * 原来是 1.9 倍（照搬「墨阅」），真机看下来行距过大：一屏放不下几行，
         * 读起来发散。1.6 倍是中文阅读器常见的行距，长文读着不挤。
         */
        fun ofFontSize(sp: Int, serif: Boolean = true): ReaderTypography = ReaderTypography(
            fontSize = sp.sp,
            lineHeight = (sp * 1.6f).sp,
            serif = serif,
        )
    }
}

/**
 * 阅读页用的字体族。
 *
 * 显式用 [FontFamily.SansSerif] / [FontFamily.Serif]，**不用** [FontFamily.Default]：
 * Default 走的是系统字族的回退链，中文常常落到 Noto CJK 的变体上，那套字把标点
 * （。，、）排在字框正中间，看上去就像每个字之间都夹了一个空格（真机截图就是这个观感）。
 * SansSerif / Serif 是按字族名去系统里取的，中文用的是系统自带的中文字体。
 *
 * 分页测量和真正渲染都要用这个字体族：字族不一样，折出来的行数就不一样。
 */
internal fun readingFontFamily(serif: Boolean): FontFamily =
    if (serif) FontFamily.Serif else FontFamily.SansSerif
