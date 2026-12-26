package com.qzkt.timetable.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 全局设计令牌。
 *
 * 改造前的现状（实测统计）：各页面自己写圆角，一共出现 **16 种**（4 / 6 / 8 / 10 / 12 / 14 /
 * 16 / 18 / 19 / 20 / 22 / 24 / 26 / 28 / 34dp），硬编码 83 处；MaterialTheme.shapes 只用了
 * 9 处；间距、字号同理，翻一个页面就会看到另一种圆角和另一种留白。
 *
 * 现在把形状 / 间距 / 字号收敛成一套令牌：新页面照着用，老页面逐步替换，
 * 整体观感才会真的统一，而不是「这个页面好看、那个页面糙」。
 */
object UiTokens {

    // ── 圆角 ──────────────────────────────────────────────
    /** 徽标、小圆点、图标底。 */
    val radiusXs: Dp = 8.dp

    /** 输入框、小按钮、标签。 */
    val radiusSm: Dp = 12.dp

    /** 列表行、小卡片。 */
    val radiusMd: Dp = 16.dp

    /** 卡片（默认圆角）。 */
    val radiusLg: Dp = 20.dp

    /** 大卡片、对话框。 */
    val radiusXl: Dp = 28.dp

    /** 胶囊：按钮、chip、标签。 */
    val radiusPill: Dp = 999.dp

    // ── 间距 ──────────────────────────────────────────────
    /** 行内元素之间。 */
    val spaceXxs: Dp = 2.dp

    /** 图标与文字之间。 */
    val spaceXs: Dp = 4.dp

    /** 卡片内边距（紧凑）。 */
    val spaceSm: Dp = 8.dp

    /** 卡片内边距（默认）、列表项之间。 */
    val spaceMd: Dp = 12.dp

    /** 卡片内边距（宽松）、分组之间。 */
    val spaceLg: Dp = 16.dp

    /** 页面左右留白。 */
    val spaceXl: Dp = 24.dp

    /** 分组之间的大间距。 */
    val spaceXxl: Dp = 32.dp

    // ── 字号 ──────────────────────────────────────────────
    /** 角标、极小标签。 */
    val textMicro = 10.sp

    /** 辅助说明、时间戳。 */
    val textCaption = 12.sp

    /** 列表副标题。 */
    val textBody = 14.sp

    /** 正文、列表主标题。 */
    val textBodyLarge = 16.sp

    /** 卡片标题。 */
    val textTitle = 20.sp

    /** 页面大标题。 */
    val textDisplay = 24.sp
}
