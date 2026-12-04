package com.qzkt.timetable.ui.book

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.Paragraph
import androidx.compose.ui.text.ParagraphIntrinsics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.ceil

/**
 * 分页阅读（平移 / 覆盖 / 无动画三种模式共用）。
 *
 * 分页不是估行数：用 Compose 自己的 [ParagraphIntrinsics] 按当前字号 / 行高 /
 * 字体和**实测容器宽度**折行，得到每个段落的真实行数，再逐行装进一页 ——
 * 页里的行和实际渲染一一对应，不会出现「最后一行被切一半」。
 *
 * 翻页交互（照主流阅读器）：
 * - 点右侧 1/3 下一页，点左侧 1/3 上一页，点中间不动（顶栏 / 底栏常驻，不需要呼出菜单）；
 * - 横向拖动跟手，松手超过 1/4 屏宽就翻页，否则弹回。
 *
 * 进度：页 → 段落下标对外回调，和滚动模式记的是同一种进度，两种模式随时互换。
 */

/** 折好行的一行正文。isLast 时段后距才计入。 */
internal data class PageLine(
    val text: String,
    val heightPx: Float,
    val isHeading: Boolean,
    val isLast: Boolean,
)

/** 一页：若干整行 + 本页第一段的下标（定位 / 进度用）。 */
internal data class ReaderPage(val lines: List<PageLine>, val firstParagraph: Int)

/**
 * 按容器尺寸把段落分页。宽或高还没量出来（<=0）时返回空列表。
 * 行高 / 段距 / 缩进与滚动模式同一套参数，空白段落同样压成半个段距。
 */
internal fun paginateLines(
    paragraphs: List<String>,
    headingIndices: Set<Int>,
    typography: ReaderTypography,
    fontSizeSp: Int,
    widthPx: Int,
    heightPx: Int,
    density: Density,
    resolver: FontFamily.Resolver,
    indent: Boolean,
    headingGap: Dp,
    horizontalPad: Dp,
    verticalPad: Dp,
): List<ReaderPage> {
    if (widthPx <= 0 || heightPx <= 0 || paragraphs.isEmpty()) return emptyList()
    // 正文最宽 720dp（和滚动模式一致），平板 / 横屏按它折行
    val contentWidth = minOf(widthPx.toFloat(), 720f * density.density)
    val textWidth = contentWidth - horizontalPad.value * density.density * 2
    val pageHeight = heightPx - verticalPad.value * density.density * 2
    if (textWidth <= 0f || pageHeight <= 0f) return emptyList()

    val bodyStyle = TextStyle(
        fontSize = typography.fontSize,
        lineHeight = typography.lineHeight,
        fontFamily = if (typography.serif) FontFamily.Serif else FontFamily.Default,
    )
    val headingStyle = TextStyle(
        fontSize = (fontSizeSp + 2).sp,
        lineHeight = (fontSizeSp * 1.5f).sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Default,
        textAlign = TextAlign.Center,
    )
    val gapPx = typography.paragraphGap.value * density.density
    val headingGapPx = headingGap.value * density.density

    val pages = mutableListOf<ReaderPage>()
    var current = mutableListOf<PageLine>()
    var firstParagraph = 0
    var used = 0f

    fun flush() {
        if (current.isNotEmpty()) {
            pages += ReaderPage(current.toList(), firstParagraph)
            current = mutableListOf()
            used = 0f
        }
    }

    paragraphs.forEachIndexed { index, raw ->
        if (raw.isBlank()) {
            // 空段落：半个段距的占位行，跟滚动模式一致
            val h = gapPx / 2f
            if (used + h > pageHeight && current.isNotEmpty()) flush()
            if (current.isEmpty()) firstParagraph = index
            current += PageLine("", h, isHeading = false, isLast = true)
            used += h
            return@forEachIndexed
        }
        val heading = index in headingIndices
        val text = if (heading || !indent) raw else "　　" + raw
        val style = if (heading) headingStyle else bodyStyle
        val intrinsics = ParagraphIntrinsics(
            text = text,
            style = style,
            annotations = emptyList(),
            density = density,
            fontFamilyResolver = resolver,
            placeholders = emptyList(),
            softWrap = true,
        )
        val paragraph = Paragraph(
            paragraphIntrinsics = intrinsics,
            constraints = Constraints(maxWidth = ceil(textWidth).toInt().coerceAtLeast(1)),
        )
        val lineCount = paragraph.lineCount.coerceAtLeast(1)
        val gap = if (heading) headingGapPx else gapPx
        for (line in 0 until lineCount) {
            val start = paragraph.getLineStart(line)
            val end = paragraph.getLineEnd(line, visibleEnd = true)
            val lineText = text.substring(start, end).trimEnd('\n', '\r')
            val isLast = line == lineCount - 1
            // 行高取实测折行结果，段后距只记在段尾行
            val lineHeightPx = paragraph.getLineBottom(line) - paragraph.getLineTop(line)
            val h = lineHeightPx + if (isLast) gap else 0f
            if (used + h > pageHeight && current.isNotEmpty()) flush()
            if (current.isEmpty()) firstParagraph = index
            current += PageLine(lineText, h, heading, isLast)
            used += h
        }
    }
    flush()
    return pages
}

/**
 * 分页正文。容器尺寸 / 字号 / 字体变化时重新分页，并尽量停在原来那一段。
 *
 * @param firstIndex 外部要求的定位段落下标（进度恢复 / 目录 / 上一章下一章）。
 * @param jumpTick 每次外部定位递增；重分页（换字号 / 转屏）不递增，位置就地保留。
 * @param onIndexChanged 当前页第一段的下标，交给外面记进度。
 */
@Composable
internal fun PagedReaderContent(
    paragraphs: List<String>,
    headingIndices: Set<Int>,
    typography: ReaderTypography,
    fontSizeSp: Int,
    bg: Color,
    textColor: Color,
    mode: PageMode,
    firstIndex: Int,
    jumpTick: Int,
    onIndexChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    indent: Boolean = true,
    headingGap: Dp = 18.dp,
    horizontalPad: Dp = 22.dp,
    verticalPad: Dp = 18.dp,
) {
    val density = LocalDensity.current
    val resolver = LocalFontFamilyResolver.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val pages = remember(paragraphs, headingIndices, typography, fontSizeSp, size, density, resolver, indent, headingGap, horizontalPad, verticalPad) {
        paginateLines(paragraphs, headingIndices, typography, fontSizeSp, size.width, size.height, density, resolver, indent, headingGap, horizontalPad, verticalPad)
    }
    val pageStarts = remember(pages) { pages.map { it.firstParagraph } }

    var pageIndex by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // 跟手偏移（px）：0 = 停在当前页；负 = 正在往后翻，正 = 正在往前翻
    val dragOffset = remember { Animatable(0f) }
    var animJob by remember { mutableStateOf<Job?>(null) }

    // 重新分页后停回原来那一段（换字号 / 转屏都不丢位置）。
    // 锚点必须取【旧分页】里当前页的段落号：pageStarts 已经跟着 pages 重算了，
    // 拿旧 pageIndex 去查新表会锚到别的段落，位置前后乱跳（真机 bug）。
    val prevPages = remember { mutableStateOf<List<ReaderPage>?>(null) }
    LaunchedEffect(pages) {
        if (pages.isEmpty()) return@LaunchedEffect
        val anchor = prevPages.value?.getOrNull(pageIndex)?.firstParagraph ?: firstIndex
        prevPages.value = pages
        val target = pageStarts.indexOfLast { it <= anchor }.coerceAtLeast(0)
        // 页数变少时旧页号可能越界，渲染那侧已按 lastIndex 钳制，这里直接落到新目标
        if (target != pageIndex || pageIndex > pages.lastIndex) {
            animJob?.cancel()
            dragOffset.snapTo(0f)
            pageIndex = target
        }
    }
    // 外部定位（进度恢复 / 目录 / 章节跳转）：只认跳转序号，重分页不会把位置拉回去。
    // 首次组合时 pages 往往还没量出来（空），这里不能直接放弃 —— 记下待跳目标，
    // 等分页就绪后补跳，否则进度恢复会丢（在线书切章同理）。
    var pendingJump by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(jumpTick) {
        pendingJump = firstIndex
        if (pages.isEmpty()) return@LaunchedEffect
        val target = pageStarts.indexOfLast { it <= firstIndex }.coerceAtLeast(0)
        animJob?.cancel()
        dragOffset.snapTo(0f)
        pageIndex = target
        pendingJump = null
    }
    LaunchedEffect(pages) {
        val jump = pendingJump ?: return@LaunchedEffect
        if (pages.isEmpty()) return@LaunchedEffect
        val target = pageStarts.indexOfLast { it <= jump }.coerceAtLeast(0)
        animJob?.cancel()
        dragOffset.snapTo(0f)
        pageIndex = target
        pendingJump = null
    }
    // 当前页第一段 → 对外记进度
    LaunchedEffect(pageIndex, pages) {
        pageStarts.getOrNull(pageIndex)?.let(onIndexChanged)
    }

    fun settleTo(target: Int) {
        val width = size.width.toFloat().coerceAtLeast(1f)
        val end = if (target > pageIndex) -width else if (target < pageIndex) width else 0f
        animJob?.cancel()
        animJob = scope.launch {
            if (mode != PageMode.NONE && end != 0f) {
                dragOffset.animateTo(end, animationSpec = tween(durationMillis = 220))
            }
            pageIndex = target
            dragOffset.snapTo(0f)
        }
    }

    fun goNext() {
        if (pageIndex < pages.lastIndex && animJob?.isActive != true) settleTo(pageIndex + 1)
    }

    fun goPrev() {
        if (pageIndex > 0 && animJob?.isActive != true) settleTo(pageIndex - 1)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(bg)
            .onSizeChanged { size = it }
            .pointerInput(pages, mode) {
                if (pages.isEmpty()) return@pointerInput
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        animJob?.cancel()
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        totalDrag += amount
                        // 边界阻尼：第一页往回 / 最后一页往后只让拖 1/4
                        val atEdge = (pageIndex == 0 && totalDrag > 0) ||
                            (pageIndex == pages.lastIndex && totalDrag < 0)
                        val target = if (atEdge) totalDrag / 4f else totalDrag
                        val clamped = target.coerceIn(-size.width.toFloat(), size.width.toFloat())
                        scope.launch { dragOffset.snapTo(clamped) }
                    },
                    onDragEnd = {
                        val threshold = size.width / 4f
                        when {
                            totalDrag < -threshold && pageIndex < pages.lastIndex -> settleTo(pageIndex + 1)
                            totalDrag > threshold && pageIndex > 0 -> settleTo(pageIndex - 1)
                            else -> settleTo(pageIndex)
                        }
                    },
                    onDragCancel = { settleTo(pageIndex) },
                )
            }
            .pointerInput(pages, mode) {
                if (pages.isEmpty()) return@pointerInput
                detectTapGestures { offset ->
                    val third = size.width / 3f
                    when {
                        offset.x < third -> goPrev()
                        offset.x > third * 2 -> goNext()
                    }
                }
            },
    ) {
        if (pages.isEmpty()) return@Box
        val offset = dragOffset.value
        val width = size.width.toFloat().coerceAtLeast(1f)
        // 缩小字号 / 转屏让页数变少时，组合先于重定位效果执行，旧页号可能越界 —— 先钳制
        val safeIndex = pageIndex.coerceIn(0, pages.lastIndex)
        val currentPage = pages[safeIndex]

        when {
            // 覆盖模式往回翻：上一页垫底，当前页向右滑走
            mode == PageMode.COVER && offset > 0f && safeIndex > 0 -> {
                PageSurface(pages[safeIndex - 1], typography, fontSizeSp, bg, textColor, indent, headingGap, horizontalPad, verticalPad, Modifier.fillMaxSize())
                PageSurface(
                    currentPage, typography, fontSizeSp, bg, textColor, indent, headingGap, horizontalPad, verticalPad,
                    Modifier.fillMaxSize().graphicsLayer { translationX = offset }.shadow(12.dp),
                )
            }
            else -> {
                // 平移 / 无动画：当前页跟手移动；覆盖模式往前翻时当前页不动
                val currentShift = if (mode == PageMode.COVER) 0f else offset
                PageSurface(
                    currentPage, typography, fontSizeSp, bg, textColor, indent, headingGap, horizontalPad, verticalPad,
                    Modifier.fillMaxSize().graphicsLayer { translationX = currentShift },
                )
                if (offset < 0f && safeIndex < pages.lastIndex) {
                    // 下一页从右进：覆盖模式带投影盖上来，平移模式并排滑入
                    val cover = mode == PageMode.COVER
                    PageSurface(
                        pages[safeIndex + 1], typography, fontSizeSp, bg, textColor, indent, headingGap, horizontalPad, verticalPad,
                        Modifier.fillMaxSize()
                            .graphicsLayer { translationX = width + offset }
                            .then(if (cover) Modifier.shadow(12.dp) else Modifier),
                    )
                } else if (offset > 0f && safeIndex > 0 && mode != PageMode.COVER) {
                    PageSurface(
                        pages[safeIndex - 1], typography, fontSizeSp, bg, textColor, indent, headingGap, horizontalPad, verticalPad,
                        Modifier.fillMaxSize().graphicsLayer { translationX = offset - width },
                    )
                }
            }
        }
    }
}

/** 一页的静态排版：与滚动模式同一套字号 / 行高 / 段距 / 缩进规则。 */
@Composable
private fun PageSurface(
    page: ReaderPage,
    typography: ReaderTypography,
    fontSizeSp: Int,
    bg: Color,
    textColor: Color,
    indent: Boolean,
    headingGap: Dp,
    horizontalPad: Dp,
    verticalPad: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .padding(horizontal = horizontalPad, vertical = verticalPad),
        ) {
            page.lines.forEach { line ->
                if (line.text.isEmpty()) {
                    Spacer(Modifier.height(typography.paragraphGap / 2))
                } else {
                    Text(
                        text = line.text,
                        fontSize = if (line.isHeading) (fontSizeSp + 2).sp else typography.fontSize,
                        lineHeight = if (line.isHeading) (fontSizeSp * 1.5f).sp else typography.lineHeight,
                        color = textColor,
                        fontWeight = if (line.isHeading) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = if (typography.serif && !line.isHeading) FontFamily.Serif else FontFamily.Default,
                        textAlign = if (line.isHeading) TextAlign.Center else TextAlign.Start,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (line.isLast) {
                                if (line.isHeading) headingGap else typography.paragraphGap
                            } else 0.dp),
                    )
                }
            }
        }
    }
}
