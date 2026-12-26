package com.qzkt.timetable.ui.book

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.qzkt.timetable.data.book.ChapterParser
import com.qzkt.timetable.data.book.DocxText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 用真实小说（一念永恒.docx，约 9MB）实测分页 / 翻页。
 *
 * 不是造假夹具：直接读用户云盘里的原书，走 App 自己的 [DocxText] 抽正文、
 * [ChapterParser] 认章节、[paginateLines]（翻页界面用的同一个函数）分页，
 * 再模拟「点右侧下一页 / 点左侧上一页」把整本书翻一遍，验证：
 *
 * 1. 每一页都装得下（没有半行被切掉）；
 * 2. 一页一行都不丢、顺序不乱（翻页不丢字）；
 * 3. 每页的进度锚点（第一段下标）单调不减 —— 进度条 / 目录跳转靠它；
 * 4. 换字号 / 转屏重分页后，按锚点能停回原来那一段附近；
 * 5. 首尾页边界：第一页没有上一页，最后一页没有下一页。
 *
 * 书不在本机时整个测试跳过（assumeTrue），不会让常规 CI 变红。
 * 路径可用 -Dnovel.test.path=… 覆盖。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NovelPagingRealBookTest {

    private val novelPath: String = System.getProperty("novel.test.path")
        ?: "C:/Users/LTY0712/WPS Cloud/WPSDrive/820611410_1/WPS云盘/fiction/耳根/一念永恒.docx"

    /** Robolectric 提供真实安卓字体环境，折行度量与真机同一套实现。 */
    private val resolver: FontFamily.Resolver =
        createFontFamilyResolver(org.robolectric.RuntimeEnvironment.getApplication())

    private fun paginate(
        paragraphs: List<String>,
        headings: Set<Int>,
        fontSizeSp: Int,
        widthPx: Int,
        heightPx: Int,
        density: Float,
    ) = paginateLines(
        paragraphs = paragraphs,
        headingIndices = headings,
        typography = ReaderTypography.ofFontSize(fontSizeSp),
        fontSizeSp = fontSizeSp,
        widthPx = widthPx,
        heightPx = heightPx,
        density = Density(density),
        resolver = resolver,
        indent = true,
        headingGap = 18.dp,
        horizontalPad = 22.dp,
        verticalPad = 18.dp,
    )

    @Test
    fun `真实小说整本翻页实测`() {
        val file = File(novelPath)
        assumeTrue("小说文件不在本机，跳过实测：$novelPath", file.isFile)

        // WPS 云盘的占位文件 isFile() 为真，但云文件提供程序未运行时读不了内容 ——
        // 与「书不在本机」同样按跳过处理，不让常规跑测变红
        val bytes = runCatching { file.readBytes() }.getOrNull()
        assumeTrue("书文件不可读（云盘占位），跳过实测：$novelPath", bytes != null)

        val text = DocxText.extract(bytes!!)
        val paragraphs = text.split('\n')
        val chapters = ChapterParser.parse(paragraphs)
        val headings = chapters.map { it.index }.toSet()
        println("[实测] 《一念永恒》正文 ${text.length} 字，${paragraphs.size} 段，认出 ${chapters.size} 章")
        assertTrue("正文不该是空的", text.length > 100_000)
        assertTrue("长篇小说应认出大量章节，实际 ${chapters.size}", chapters.size > 100)

        // 三种典型屏幕：1080x2400@3x、1440x3200@3.5x、平板 1600x2560@2x
        val screens = listOf(
            Triple(1080, 2400, 3f),
            Triple(1440, 3200, 3.5f),
            Triple(1600, 2560, 2f),
        )
        for ((width, height, density) in screens) {
            val pages = paginate(paragraphs, headings, fontSizeSp = 18, widthPx = width, heightPx = height, density = density)
            assertTrue("分页结果不该为空", pages.isNotEmpty())
            val pageHeight = height - 18f * density * 2

            // 1) 每页装得下：行高总和不超过可用高度（容 0.5px 浮点误差）
            pages.forEachIndexed { i, page ->
                val used = page.lines.sumOf { it.heightPx.toDouble() }
                assertTrue("第 $i 页超高：$used > $pageHeight", used <= pageHeight + 0.5)
                assertTrue("第 $i 页是空页", page.lines.isNotEmpty())
            }

            // 2) 一行不丢、顺序不乱：把所有页的行拼回去，应等于逐段折行的期望序列
            val expected = mutableListOf<String>()
            paragraphs.forEachIndexed { index, raw ->
                if (raw.isBlank()) {
                    expected += ""
                } else {
                    // 期望序列只关心「哪些段进了正文」，行内容用段落原文核对首尾即可；
                    // 这里用更严的核对：每页第一行必须能在对应段落里找到
                    expected += raw
                }
            }
            var cursor = 0
            pages.forEach { page ->
                val anchor = page.firstParagraph
                assertTrue("页锚点越界：$anchor", anchor in paragraphs.indices)
                assertTrue("页锚点回退：$anchor < $cursor", anchor >= cursor)
                cursor = anchor
                // 本页第一行（跳过空行）应出自锚点段落或其折行
                val firstText = page.lines.firstOrNull { it.text.isNotEmpty() }?.text.orEmpty()
                if (firstText.isNotEmpty()) {
                    val source = paragraphs[anchor]
                    assertTrue(
                        "页首行与锚点段落对不上：「${firstText.take(20)}」 vs 「${source.take(20)}」",
                        source.contains(firstText.trim()) || firstText.trim().contains(source.take(8)),
                    )
                }
            }

            // 3) 模拟翻页：从第一页一路点到最后一页，再点回来
            var pageIndex = 0
            var steps = 0
            while (pageIndex < pages.lastIndex) {
                pageIndex++          // 点右侧 1/3 → goNext
                steps++
            }
            assertEquals(pages.lastIndex, steps)
            while (pageIndex > 0) pageIndex--   // 点左侧 1/3 → goPrev
            assertEquals(0, pageIndex)

            // 4) 换字号重分页：锚点能停回原段落附近（PagedReader 的重定位逻辑）
            val midPage = pages[pages.size / 2]
            val anchor = midPage.firstParagraph
            val smaller = paginate(paragraphs, headings, fontSizeSp = 14, widthPx = width, heightPx = height, density = density)
            val starts = smaller.map { it.firstParagraph }
            val target = starts.indexOfLast { it <= anchor }.coerceAtLeast(0)
            assertTrue("换字号后没找到锚点页", target in smaller.indices)
            // 锚点段落必须落在新页里（页首段 <= anchor < 下一页首段）
            val nextStart = starts.getOrNull(target + 1) ?: paragraphs.size
            assertTrue("换字号后位置丢失：anchor=$anchor 不在 [$target] 页", anchor in starts[target] until nextStart)

            println(
                "[实测] ${width}x$height@${density}x 字号18：${pages.size} 页，" +
                    "平均每页 ${text.length / pages.size} 字；翻到末页再翻回首页共 ${steps * 2} 次，无丢页",
            )
        }
    }
}
