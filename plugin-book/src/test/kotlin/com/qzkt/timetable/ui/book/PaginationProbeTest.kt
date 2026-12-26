package com.qzkt.timetable.ui.book

import androidx.compose.ui.text.Paragraph
import androidx.compose.ui.text.ParagraphIntrinsics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PaginationProbeTest {

    private val resolver: FontFamily.Resolver =
        createFontFamilyResolver(org.robolectric.RuntimeEnvironment.getApplication())

    @Test
    fun probe() {
        val paragraph = "淅沥沥的小雨从灰色苍穹之上坠落，轻飘飘的淋在城市街道上。时值秋季，时不时还能看到没打伞的行人，用手挡着雨匆匆走过。"
        for (fontSize in listOf(18, 24, 30)) {
            val typo = ReaderTypography(
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.7f).sp,
                paragraphGap = 12.dp,
                serif = false,
            )
            val density = Density(3f)
            val style = TextStyle(
                fontSize = typo.fontSize,
                lineHeight = typo.lineHeight,
                fontFamily = FontFamily.Default,
            )
            val width = 1080 - (18 * 3 * 2)
            val intrinsics = ParagraphIntrinsics(paragraph, style, emptyList(), density, resolver, emptyList(), true)
            val p = Paragraph(intrinsics, Constraints(maxWidth = width), maxLines = 100)
            val line = 0
            val lh = p.getLineBottom(line) - p.getLineTop(line)
            val text = paragraph.substring(p.getLineStart(line), p.getLineEnd(line, visibleEnd = true))
            // 渲染侧：单行 Text（softWrap=false）对应一个 Paragraph，约束宽度=width，行数不限
            val single = Paragraph(
                ParagraphIntrinsics(text, style, emptyList(), density, resolver, emptyList(), false),
                Constraints(maxWidth = width),
                maxLines = 1,
            )
            println(
                "[probe] fs=$fontSize lineHeight=${typo.lineHeight} measuredLineH=$lh " +
                    "singleTextH=${single.height} singleLineCount=${single.lineCount} " +
                    "lineTop=${p.getLineTop(line)} lineBottom=${p.getLineBottom(line)} " +
                    "height=${p.height} lines=${p.lineCount} text=${text.take(10)}"
            )
            // 逐行拼成页：paginate 的算法 vs 每行实际按单行 Text 排版的高度
            val total = (0 until p.lineCount).sumOf { i ->
                (p.getLineBottom(i) - p.getLineTop(i)).toDouble()
            }
            val totalSingle = (0 until p.lineCount).sumOf { i ->
                val t = paragraph.substring(p.getLineStart(i), p.getLineEnd(i, visibleEnd = true))
                Paragraph(
                    ParagraphIntrinsics(t, style, emptyList(), density, resolver, emptyList(), false),
                    Constraints(maxWidth = width),
                    maxLines = 1,
                ).height.toDouble()
            }
            println("[probe] fs=$fontSize paragraphHeight=${p.height} sumLines=$total sumSingleText=$totalSingle")
        }

        // 直接跑 paginateLines，看一页里行高总和与 pageHeight 的边界
        val longText = (0 until 200).joinToString("\n") { i ->
            "第${i}段：" + paragraph + paragraph
        }
        val paras = longText.split('\n')
        val pages = paginateLines(
            paragraphs = paras,
            headingIndices = emptySet(),
            typography = ReaderTypography(fontSize = 30.sp, lineHeight = 51.sp, paragraphGap = 12.dp, serif = false),
            fontSizeSp = 30,
            widthPx = 1080,
            heightPx = 2392 - 414,
            density = Density(3f),
            resolver = resolver,
            indent = false,
            headingGap = 12.dp,
            horizontalPad = 18.dp,
            verticalPad = 12.dp,
            bottomPad = 48.dp,
        )
        val page = pages.first()
        val used = page.lines.sumOf { it.heightPx.toDouble() }
        val pageHeight = (2392 - 414) - (12 * 2 + 48) * 3
        println("[probe] paginate page lines=${page.lines.size} used=$used pageHeight=$pageHeight overflow=${used - pageHeight}")
        page.lines.takeLast(3).forEach { println("[probe] tail line h=${it.heightPx} last=${it.isLast} text=${it.text.take(12)}") }
    }
}
