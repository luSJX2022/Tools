package com.qzkt.timetable.ui.book

import androidx.compose.ui.text.Paragraph
import androidx.compose.ui.text.ParagraphIntrinsics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 分页测量和渲染必须是同一套样式。
 *
 * 以前两边不是一套样式：分页测量时字距是 0，渲染时 Text 没传 style，合并了 Material3 的
 * LocalTextStyle（bodyLarge 带 0.5sp 字距）—— 每段都比测量时宽一点，一页就多出一行，
 * 末行正好被底部的章节条切掉一半（真机截图就是这个毛病）。
 *
 * 这里把「渲染的那一行」也按同样样式量一遍，确认行高对得上、一页装得下。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PagingStyleConsistencyTest {

    /** Robolectric 提供真实安卓字体环境，折行度量与真机同一套实现。 */
    private val resolver: FontFamily.Resolver =
        createFontFamilyResolver(org.robolectric.RuntimeEnvironment.getApplication())

    private val density = Density(2.5f)
    private val widthPx = 780
    private val heightPx = 1600
    private val verticalPad = 12.dp
    private val bottomPad = 48.dp
    private val headingGap = 12.dp

    @Test
    fun `分页的行高与渲染的行高一致且装得下一页`() {
        val typography = ReaderTypography(
            fontSize = 28.sp,
            lineHeight = 42.sp,
            paragraphGap = 10.dp,
            serif = false,
        )
        val fontFamily = readingFontFamily(false)
        val bodyStyle = readerBodyStyle(typography, fontFamily)
        val headingStyle = readerHeadingStyle(28, readingFontFamily(false))
        val paragraphs = (0 until 40).map { index ->
            "第${index}段：淅沥沥的小雨从灰色苍穹之上坠落，轻飘飘的淋在城市街道上。" +
                "时值秋季，时不时还能看到没打伞的行人，用手挡着雨匆匆走过。"
        }

        val pages = paginateLines(
            paragraphs = paragraphs,
            headingIndices = setOf(0),
            typography = typography,
            fontSizeSp = 28,
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
            resolver = resolver,
            indent = false,
            headingGap = headingGap,
            horizontalPad = 18.dp,
            verticalPad = verticalPad,
            bottomPad = bottomPad,
        )

        assertTrue("分页结果不该为空", pages.isNotEmpty())
        val pageHeight = heightPx - (verticalPad.value * 2 + bottomPad.value) * density.density
        pages.forEachIndexed { index, page ->
            val rendered = page.lines.sumOf { line -> renderedHeight(line, bodyStyle, headingStyle, typography) }
            assertTrue(
                "第 ${index + 1} 页按渲染算超高：$rendered > $pageHeight",
                rendered <= pageHeight + 0.5,
            )
            // 分页记录的行高（含段后距）必须和渲染量出来的高度一致
            page.lines.forEach { line ->
                assertEquals(
                    "行「${line.text.take(10)}」的分页行高和渲染行高对不上",
                    line.heightPx.toDouble(),
                    renderedHeight(line, bodyStyle, headingStyle, typography),
                    0.5,
                )
            }
        }
    }

    /**
     * 一行渲染出来的高度：文字本身的高度 + 段后距（段尾行才有）。
     *
     * 和分页时算的行高口径一致 —— 两边对不上，一页就会多出一行，末行被章节条切掉。
     */
    private fun renderedHeight(
        line: PageLine,
        bodyStyle: androidx.compose.ui.text.TextStyle,
        headingStyle: androidx.compose.ui.text.TextStyle,
        typography: ReaderTypography,
    ): Double {
        if (line.text.isEmpty()) return line.heightPx.toDouble()
        val style = if (line.isHeading) headingStyle else bodyStyle
        val textHeight = Paragraph(
            ParagraphIntrinsics(line.text, style, emptyList(), density, resolver, emptyList(), false),
            Constraints(maxWidth = widthPx),
            maxLines = 1,
        ).height.toDouble()
        val gap = if (line.isLast) {
            (if (line.isHeading) headingGap else typography.paragraphGap).value.toDouble() * density.density
        } else {
            0.0
        }
        return textHeight + gap
    }

    /**
     * 正文字距必须显式写 0：渲染的 Text 不传 style 时会合并 Material3 的 LocalTextStyle
     * （bodyLarge 带 0.5sp 字距），和分页测量对不上就会每页多出一行。
     */
    @Test
    fun `正文样式不带LocalTextStyle的字距`() {
        val style = readerBodyStyle(ReaderTypography(), readingFontFamily(false))
        assertEquals(0.sp, style.letterSpacing)
        assertEquals(0.sp, readerHeadingStyle(18, readingFontFamily(false)).letterSpacing)
    }
}