package com.qzkt.timetable.ui.book

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qzkt.timetable.data.book.Book
import com.qzkt.timetable.data.book.Bookmark
import com.qzkt.timetable.data.book.ChapterParser
import com.qzkt.timetable.data.book.DocxText
import com.qzkt.timetable.data.book.OnlineChapter
import com.qzkt.timetable.ui.common.GlassIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ---------------- 夜间配色 ---------------- */

/**
 * 夜间阅读配色：正文纯中性黑（不带任何蓝味），顶栏 / 底栏与正文**同色**。
 *
 * 以前正文 #121212、顶栏 #1D1D1D 还带 8dp 投影，正文一滚到顶栏下面就出现
 * 「分界处不是一个色」的观感 —— 那是两条灰度差 + 投影叠出来的线。
 * 现在正文、顶栏、底栏统一 #0D0D0D，只剩一条细分隔线。
 */
private val READER_NIGHT_BG = Color(0xFF0D0D0D)
private val READER_NIGHT_TEXT = Color(0xFFC8C8C8)

/**
 * 阅读页。kind = local：整本 txt 读入内存按段落滚；
 * kind = online：按章节从书源拉正文，菜单里有上一章 / 目录 / 下一章。
 * 进度：local 记段落下标，online 记章节下标。
 */
@Composable
fun ReaderScreen(
    bookId: String,
    viewModel: BookViewModel,
    onBack: () -> Unit,
    /** 从书签跳转过来时的起始位置（段落 / 章节下标）；null = 按上次进度。 */
    initialIndex: Int? = null,
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val book = books.firstOrNull { it.id == bookId }

    when {
        book == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        book.kind == "online" -> {
            OnlineReader(book = book, viewModel = viewModel, onBack = onBack, initialIndex = initialIndex)
        }
        else -> {
            LocalReader(book = book, viewModel = viewModel, onBack = onBack, initialIndex = initialIndex)
        }
    }
}

// ---------- 本地 TXT ----------

@Composable
private fun LocalReader(
    book: Book,
    viewModel: BookViewModel,
    onBack: () -> Unit,
    initialIndex: Int? = null,
) {
    val context = LocalContext.current
    val fontSize by viewModel.fontSize.collectAsStateWithLifecycle()
    val serif by viewModel.serif.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val pageMode by viewModel.pageMode.collectAsStateWithLifecycle()

    var text by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var lastIndex by remember { mutableIntStateOf(book.lastIndex) }
    var showCatalog by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    // 分页模式的定位目标（进度恢复 / 目录 / 章节跳转都写它），jumpTick 每次定位递增
    var jumpIndex by remember { mutableIntStateOf(book.lastIndex) }
    var jumpTick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    // 阅读页只认自己的阅读主题，不跟 App 全局深浅走 ——
    // 读小说时想要的是米黄 / 护眼绿，这跟 UI 主题是两回事。
    val typography = remember(fontSize, serif) { ReaderTypography.ofFontSize(fontSize, serif) }
    // 底部章节操作条改成浮层（正文一路铺到屏幕底），正文要给它留出等高空白，
    // 否则最后一行会被盖掉一半（真机截图里就是这个毛病）。
    val bottomBarInset = READER_BAR_HEIGHT +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(book.uri) {
        text = null
        loadError = null
        text = withContext(Dispatchers.IO) {
            runCatching { readBookText(context, Uri.parse(book.uri)) }
                .onFailure { loadError = it.message ?: "打不开这个文件" }
                .getOrNull()
        }
    }

    val paragraphs = remember(text) {
        text?.replace("\r\n", "\n")?.split('\n').orEmpty()
    }
    // 章节目录：从正文里认「第一章 / 序章 / Chapter 1」这类标题
    val chapters = remember(paragraphs) { ChapterParser.parse(paragraphs) }
    val headingIndices = remember(chapters) { chapters.map { it.index }.toSet() }
    val listState = rememberLazyListState()
    // 章节跳转：两种模式各走各的定位通道
    fun jumpTo(index: Int) {
        jumpIndex = index
        jumpTick++
        scope.launch { listState.scrollToItem(index) }
    }

    // 恢复上次进度：段落总数和记录时一致才跳（文件被改过就不乱跳）
    //
    // 没读过（lastIndex == 0）时**不能停在段落 0** —— 很多书前面是一整块目录，
    // 段落 0 就是「目录」那一行，看起来像「打开书停在目录页」。
    // 这种情况直接定位到第一个章节的位置，让用户一打开就是正文。
    LaunchedEffect(paragraphs, book.lastIndex, book.lastParagraphTotal, chapters, initialIndex) {
        val total = paragraphs.size
        if (total == 0) {
            lastIndex = 0
            return@LaunchedEffect
        }
        val saved = book.lastIndex
        val hasProgress = saved > 0 && book.lastParagraphTotal == total && saved in 0 until total
        val target = when {
            // 从书签跳进来：先落在书签那一段
            initialIndex != null && initialIndex in 0 until total -> initialIndex
            hasProgress -> saved
            // 没进度：跳到第一个章节（目录块已经被 ChapterParser 剔掉，这里的就是正文首章）
            chapters.isNotEmpty() -> chapters.first().index
            else -> 0
        }
        if (target in 0 until total) listState.scrollToItem(target)
        jumpIndex = target
        jumpTick++
        lastIndex = target
    }

    LaunchedEffect(paragraphs) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .drop(1)
            .collect { lastIndex = it }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (paragraphs.isNotEmpty()) {
                viewModel.saveProgress(book.id, lastIndex, paragraphs.size)
            }
        }
    }

    // 「刚读完当前章」判定：当前段落前进到下一章标题之后就算换章了
    val currentChapter = remember(chapters, lastIndex) {
        chapters.indexOfLast { it.index <= lastIndex }.coerceAtLeast(0)
    }
    val currentChapterTitle = chapters.getOrNull(currentChapter)?.title

    ReaderScaffold(
        bookName = book.name,
        chapterTitle = currentChapterTitle,
        progress = if (paragraphs.isEmpty()) 0f else (lastIndex + 1).toFloat() / paragraphs.size,
        theme = theme,
        onBack = onBack,
        topActions = {
            if (chapters.isNotEmpty()) {
                IconButton(onClick = { showCatalog = true }) {
                    Icon(GlassIcons.List, contentDescription = "目录", tint = theme.text2)
                }
            }
            IconButton(onClick = { showBookmarks = true }) {
                Icon(GlassIcons.Bookmark, contentDescription = "书签", tint = theme.text2)
            }
            IconButton(onClick = { viewModel.setFontSize((fontSize + 2).coerceAtMost(30)) }) {
                Icon(GlassIcons.TextIncrease, contentDescription = "放大字号", tint = theme.text2)
            }
            IconButton(onClick = { viewModel.setFontSize((fontSize - 2).coerceAtLeast(14)) }) {
                Icon(GlassIcons.TextDecrease, contentDescription = "缩小字号", tint = theme.text2)
            }
        },
        bottomBar = {
            // 上一章 / 页码 / 下一章：照「墨阅」排版
            val prevChapter = chapters.getOrNull(currentChapter - 1)
            val nextChapter = chapters.getOrNull(currentChapter + 1)
            TextButton(
                onClick = { prevChapter?.let { jumpTo(it.index) } },
                enabled = prevChapter != null,
            ) {
                Text("上一章", color = if (prevChapter != null) theme.text2 else theme.muted, fontSize = 13.sp)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = progressLabel(lastIndex, paragraphs.size),
                    color = theme.muted,
                    fontSize = 12.sp,
                )
            }
            TextButton(
                onClick = { nextChapter?.let { jumpTo(it.index) } },
                enabled = nextChapter != null,
            ) {
                Text("下一章", color = if (nextChapter != null) theme.text2 else theme.muted, fontSize = 13.sp)
            }
        },
    ) { padding ->
        when {
            text == null && loadError == null -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = theme.accent)
            }
            loadError != null -> Text(
                text = "打不开这本书：$loadError",
                color = Color(0xFFD95440),
                modifier = Modifier.align(Alignment.Center).padding(padding).padding(24.dp),
            )
            pageMode.paged -> PagedReaderContent(
                paragraphs = paragraphs,
                headingIndices = headingIndices,
                typography = typography,
                fontSizeSp = fontSize,
                bg = theme.bg,
                textColor = theme.text,
                mode = pageMode,
                firstIndex = jumpIndex,
                jumpTick = jumpTick,
                onIndexChanged = { lastIndex = it },
                modifier = Modifier.fillMaxSize().padding(padding),
                // 底部浮着的章节条盖住的高度，分页时让出来
                bottomPad = bottomBarInset,
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    // 正文最大宽度 720dp（对应墨阅 --reader-width-px），平板/横屏不铺太开
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 22.dp,
                    end = 22.dp,
                    top = 18.dp,
                    // 底部浮着的章节条：留出等高空白，末行不被切一半
                    bottom = bottomBarInset + 18.dp,
                ),
            ) {
                items(paragraphs.size) { index ->
                    val paragraph = paragraphs[index]
                    if (paragraph.isBlank()) {
                        // 空段落压成半个段距，别留一整行空白（墨阅 p.is-empty { display:none }）
                        Spacer(Modifier.height(typography.paragraphGap / 2))
                    } else {
                        val isHeading = index in headingIndices
                        Text(
                            text = if (isHeading) paragraph else "　　" + paragraph,
                            // 显式给样式：不传 style 会合并 Material3 的 LocalTextStyle（带 0.5sp 字距），
                            // 和分页模式的正文对不上
                            style = if (isHeading) {
                                readerHeadingStyle(fontSize, readingFontFamily(false))
                            } else {
                                readerBodyStyle(typography, readingFontFamily(typography.serif))
                            },
                            color = theme.text,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (isHeading) 18.dp else typography.paragraphGap),
                        )
                    }
                }
            }
        }
    }

    if (showCatalog) {
        CatalogDialog(
            chapters = chapters,
            currentIndex = currentChapter,
            textColor = theme.text2,
            onSelect = { chapter ->
                showCatalog = false
                jumpTo(chapter.index)
            },
            onDismiss = { showCatalog = false },
        )
    }

    if (showBookmarks) {
        BookmarkDialog(
            bookmarks = viewModel.bookmarksOf(book.id),
            onAdd = {
                viewModel.addBookmark(
                    bookId = book.id,
                    bookName = book.name,
                    index = lastIndex,
                    title = currentChapterTitle.orEmpty(),
                    excerpt = paragraphs.getOrNull(lastIndex)?.trim()?.take(40).orEmpty(),
                )
            },
            onSelect = { bookmark ->
                showBookmarks = false
                jumpTo(bookmark.index)
            },
            onDelete = { bookmark -> viewModel.removeBookmark(bookmark.id) },
            onDismiss = { showBookmarks = false },
        )
    }
}

/**
 * 书签列表（弹窗内容）：每条书签一行，点一条跳转，右侧可以删。
 *
 * 阅读页和书架页共用一份 —— 两边展示的东西本来就不该差。
 */
@Composable
internal fun BookmarkList(
    bookmarks: List<Bookmark>,
    modifier: Modifier = Modifier,
    onSelect: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
) {
    LazyColumn(modifier = modifier) {
        items(bookmarks.size) { i ->
            val bookmark = bookmarks[i]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(bookmark) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bookmark.title.ifBlank { bookmark.bookName },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    val sub = buildString {
                        append(bookmark.bookName)
                        if (bookmark.excerpt.isNotBlank()) append(" · ").append(bookmark.excerpt)
                    }
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = { onDelete(bookmark) }) {
                    Icon(
                        GlassIcons.Delete,
                        contentDescription = "删除书签",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 书签弹窗：列出这本书收藏的位置，可跳转 / 删除，并能收藏当前阅读位置。
 */
@Composable
private fun BookmarkDialog(
    bookmarks: List<Bookmark>,
    onAdd: () -> Unit,
    onSelect: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("书签（${bookmarks.size}）") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onAdd) { Text("收藏当前页") }
                if (bookmarks.isEmpty()) {
                    Text(
                        "还没有书签。读到想回头的位置，点顶栏的书签按钮收一个。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    BookmarkList(
                        bookmarks = bookmarks,
                        modifier = Modifier.heightIn(max = 360.dp),
                        onSelect = onSelect,
                        onDelete = onDelete,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

/**
 * 目录弹窗：章节标题列表，点一条跳到那一段。
 *
 * 本地书的目录只有段落下标，没有「第几章」这种结构化信息，所以直接显示原文标题。
 */
@Composable
private fun CatalogDialog(
    chapters: List<ChapterParser.Chapter>,
    currentIndex: Int,
    textColor: Color,
    onSelect: (ChapterParser.Chapter) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("目录（共 ${chapters.size} 章）") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(chapters.size) { i ->
                    val chapter = chapters[i]
                    Text(
                        text = chapter.title,
                        fontSize = 14.sp,
                        fontWeight = if (i == currentIndex) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == currentIndex) MaterialTheme.colorScheme.primary else textColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(chapter) }
                            .padding(vertical = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

// ---------- 在线书源 ----------

@Composable
private fun OnlineReader(
    book: Book,
    viewModel: BookViewModel,
    onBack: () -> Unit,
    initialIndex: Int? = null,
) {
    val fontSize by viewModel.fontSize.collectAsStateWithLifecycle()
    val night by viewModel.night.collectAsStateWithLifecycle()
    // 在线书同样只认阅读主题
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val serif by viewModel.serif.collectAsStateWithLifecycle()
    val pageMode by viewModel.pageMode.collectAsStateWithLifecycle()
    // 底部章节操作条是浮层（正文铺到屏幕底），正文要给它留出等高空白，
    // 否则最后一行会被盖掉一半（真机截图里就是这个毛病）。
    val bottomBarInset = READER_BAR_HEIGHT +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 自定义源的 key 不在内置表里，取源要走 ViewModel（内置 + 自定义都覆盖）
    val source = remember(book.sourceKey) { viewModel.sourceFor(book.sourceKey) }
    // 已下线的源（旧书架里的古腾堡 / 维基文库 / 互联网档案馆的书）：说清楚，别报网络错误
    val sourceRetired = remember(book.sourceKey) {
        !viewModel.isSourceAlive(book.sourceKey)
    }

    var chapters by remember { mutableStateOf<List<OnlineChapter>?>(null) }
    var chapterIndex by remember { mutableIntStateOf(initialIndex ?: book.lastIndex) }
    var content by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var showCatalog by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var lastIndex by remember { mutableIntStateOf(book.lastIndex) }

    // 夜间统一用中性黑：正文与上下栏同色，浮层（目录弹窗）才亮一档
    val bgColor = if (night) READER_NIGHT_BG else MaterialTheme.colorScheme.background
    val textColor = if (night) READER_NIGHT_TEXT else MaterialTheme.colorScheme.onBackground

    // 换章（或重试）时重新拉正文；目录顺路拉一次
    LaunchedEffect(chapterIndex, reloadTick) {
        loadError = null
        content = null
        if (sourceRetired) {
            loadError = "这本书来自「" + source.name + "」，该书源已下线（站点连不通），换书源也读不了这本。"
            return@LaunchedEffect
        }
        try {
            val list = chapters ?: source.catalog(book.bookUrl).also { chapters = it }
            val chapter = list.getOrNull(chapterIndex) ?: error("章节下标超出范围")
            lastIndex = chapterIndex
            content = source.content(chapter)
        } catch (e: Exception) {
            loadError = e.message ?: "加载失败"
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.saveProgress(book.id, lastIndex, chapters?.size ?: 0)
        }
    }

    val chapterTitle = chapters?.getOrNull(chapterIndex)?.title.orEmpty()
    val paragraphs = remember(content) { content?.replace("\r\n", "\n")?.split('\n').orEmpty() }
    // 在线书也要认用户的「衬线」设置（以前写死 false，设置项形同虚设），
    // 行距收到 1.5 倍：1.7 倍时一屏放不下几行，读起来发散
    val onlineTypography = remember(fontSize, serif) {
        ReaderTypography(
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.5f).sp,
            paragraphGap = 10.dp,
            serif = serif,
        )
    }

    ReaderScaffold(
        bookName = book.name,
        chapterTitle = chapterTitle,
        progress = if (chapters.isNullOrEmpty()) 0f else (chapterIndex + 1).toFloat() / chapters!!.size,
        theme = theme,
        onBack = onBack,
        topActions = {
            IconButton(onClick = { showCatalog = true }) {
                Icon(GlassIcons.List, contentDescription = "目录", tint = theme.text2)
            }
            IconButton(onClick = { showBookmarks = true }) {
                Icon(GlassIcons.Bookmark, contentDescription = "书签", tint = theme.text2)
            }
        },
        bottomBar = {
            val chapterCount = chapters?.size ?: 0
            TextButton(
                onClick = { chapterIndex-- },
                enabled = chapterIndex > 0,
            ) { Text("上一章", color = if (chapterIndex > 0) theme.text2 else theme.muted, fontSize = 13.sp) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = if (chapterCount > 0) "${chapterIndex + 1} / $chapterCount" else "…",
                    color = theme.muted,
                    fontSize = 12.sp,
                )
            }
            TextButton(
                onClick = { chapterIndex++ },
                enabled = chapterCount > 0 && chapterIndex < chapterCount - 1,
            ) { Text("下一章", color = if (chapterCount > 0 && chapterIndex < chapterCount - 1) theme.text2 else theme.muted, fontSize = 13.sp) }
        },
    ) { padding ->
        when {
            (content == null || chapters == null) && loadError == null ->
                Box(
                    Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

            loadError != null -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text("加载失败：$loadError", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { reloadTick++ }) { Text("重试") }
            }

            pageMode.paged -> {
                // 章节标题并进第一页；换章（jumpTick = chapterIndex）回到章首
                val pagedParagraphs = remember(paragraphs, chapterTitle) {
                    if (chapterTitle.isNotBlank()) listOf(chapterTitle) + paragraphs else paragraphs
                }
                val pagedHeadings = remember(chapterTitle) {
                    if (chapterTitle.isNotBlank()) setOf(0) else emptySet()
                }
                PagedReaderContent(
                    paragraphs = pagedParagraphs,
                    headingIndices = pagedHeadings,
                    typography = onlineTypography,
                    fontSizeSp = fontSize,
                    bg = bgColor,
                    textColor = textColor,
                    mode = pageMode,
                    firstIndex = 0,
                    jumpTick = chapterIndex,
                    onIndexChanged = { },
                    modifier = Modifier.fillMaxSize().padding(padding),
                    indent = false,
                    headingGap = 12.dp,
                    horizontalPad = 18.dp,
                    verticalPad = 12.dp,
                    // 底部浮着的章节条盖住的高度，分页时让出来
                    bottomPad = bottomBarInset,
                )
            }
            else -> LazyColumn(
                // 顶栏 / 底栏常驻，正文按它们的高度留出空间
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 12.dp,
                    // 底部浮着的章节条：留出等高空白，末行不被切一半
                    bottom = bottomBarInset + 12.dp,
                ),
            ) {
                if (chapterTitle.isNotBlank()) {
                    item {
                        Text(
                            text = chapterTitle,
                            fontSize = (fontSize + 2).sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                }
                items(paragraphs.size) { index ->
                    val paragraph = paragraphs[index]
                    Text(
                        text = paragraph.ifBlank { " " },
                        // 显式给样式：不传 style 会合并 Material3 的 LocalTextStyle（带 0.5sp 字距），
                        // 和分页模式的正文对不上
                        style = readerBodyStyle(onlineTypography, readingFontFamily(onlineTypography.serif)),
                        color = if (paragraph.isBlank()) Color.Transparent else textColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = onlineTypography.paragraphGap / 2),
                    )
                }
            }
        }
    }

    if (showCatalog) {
        val list = chapters
        AlertDialog(
            onDismissRequest = { showCatalog = false },
            title = { Text("目录（共 ${list?.size ?: 0} 章）") },
            text = {
                if (list == null) {
                    Text("目录还在加载…")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(list.size) { index ->
                            Text(
                                text = list[index].title,
                                fontSize = 14.sp,
                                color = if (index == chapterIndex) MaterialTheme.colorScheme.primary else textColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        chapterIndex = index
                                        showCatalog = false
                                    }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCatalog = false }) { Text("关闭") }
            },
        )
    }

    if (showBookmarks) {
        BookmarkDialog(
            bookmarks = viewModel.bookmarksOf(book.id),
            onAdd = {
                viewModel.addBookmark(
                    bookId = book.id,
                    bookName = book.name,
                    index = chapterIndex,
                    title = chapterTitle,
                    excerpt = paragraphs.firstOrNull()?.trim()?.take(40).orEmpty(),
                )
            },
            onSelect = { bookmark ->
                showBookmarks = false
                chapterIndex = bookmark.index
            },
            onDelete = { bookmark -> viewModel.removeBookmark(bookmark.id) },
            onDismiss = { showBookmarks = false },
        )
    }
}

// ---------- 共用骨架 ----------

/** 操作条高度：正文按它上下留白（IconButton 默认 48dp）。 */
private val READER_BAR_HEIGHT = 48.dp

/**
 * 阅读页骨架：背景 + 正文 + **常驻的**顶栏 / 底栏。
 *
 * 以前两条操作条要靠点屏幕中间呼出、再点收回。现在阅读页不再挂 App 的
 * 「工具 / 设置」页签（见 QzktApp 的 showBottomBar），底部这一行就是阅读时唯一的
 * 操作入口（上一章 / 目录 / 下一章），藏起来用户根本找不到 —— 所以改成常驻。
 */
/**
 * 阅读页骨架：主题底色 + 顶栏（书名 · 章节 + 进度线）+ 正文 + 底栏（上一章 / 页码 / 下一章）。
 *
 * 结构照「墨阅」：顶栏中间是「书名 · 章节名」，底部一条 2px 进度线；
 * 底栏左右是上一章 / 下一章，中间是页码百分比。
 * 排版（字号 / 行高 / 段距 / 衬线）由 [ReaderTypography] 决定，底色由 [ReaderTheme] 决定。
 */
@Composable
private fun ReaderScaffold(
    bookName: String,
    chapterTitle: String?,
    progress: Float,
    theme: ReaderTheme,
    onBack: () -> Unit,
    topActions: @Composable RowScope.() -> Unit,
    bottomBar: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
    content: @Composable androidx.compose.foundation.layout.BoxScope.(padding: androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeProgress = progress.coerceIn(0f, 1f)

    Box(modifier = Modifier.fillMaxSize().background(theme.bg)) {
        content(
            androidx.compose.foundation.layout.PaddingValues(
                // 全屏阅读：顶栏仍占位（返回 / 目录按钮要一直可点），
                // 底部章节条改成浮层 —— 正文一路铺到屏幕底部，
                // 正文列表自己再留出底栏高度的下边距，末行不会被切一半。
                top = statusBarHeight + READER_BAR_HEIGHT + 10.dp,
                bottom = 0.dp,
            ),
        )

        // ── 顶栏 ──
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter),
            // 顶栏和正文同色（墨阅也是），靠留白和进度线分隔，不用投影压出暗边
            color = theme.bg,
            shadowElevation = 0.dp,
        ) {
            Column {
                Row(
                    modifier = Modifier.height(READER_BAR_HEIGHT),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            GlassIcons.ArrowBack,
                            contentDescription = "返回书架",
                            tint = theme.text2,
                        )
                    }
                    // 中间：书名 · 章节名
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = bookName,
                            color = theme.text2,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (!chapterTitle.isNullOrBlank()) {
                            Text(
                                text = chapterTitle,
                                color = theme.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                    topActions()
                }
                // 2px 进度线（墨阅 .progress-line）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(theme.lineSoft),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(safeProgress)
                            .background(theme.accent),
                    )
                }
            }
        }

        // ── 底栏（浮层）──
        // 正文铺到屏幕底，章节条浮在上面：底部用「上透明 → 下实色」渐变当蒙版，
        // 正文从底下穿过去也不糊；正文列表另留了等高下边距，末行不被切一半。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, theme.bg),
                        ),
                    ),
            )
            Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                HorizontalDivider(color = theme.lineSoft, thickness = 1.dp)
                Row(
                    modifier = Modifier.navigationBarsPadding().height(READER_BAR_HEIGHT),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    bottomBar()
                }
            }
        }
    }
}
private fun progressLabel(lastIndex: Int, total: Int): String =
    if (total <= 0) "0%" else ((lastIndex + 1) * 100 / total).coerceAtMost(100).toString() + "%"

/**
 * 读入整本书：.docx 走 WordprocessingML 抽文本，其余按纯文本解。
 *
 * 纯文本那条路：先按 UTF-8 解，乱码（替换符）多就退回 GBK —— 中文小说两种编码最常见。
 * docx 判定看内容而不是只看扩展名（有的 ContentProvider 不给文件名）。
 */
internal fun readBookText(context: android.content.Context, uri: Uri): String {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("打不开这个文件")
    // 先认 docx：zip 魔数 + 里面真有 word/document.xml
    if (DocxText.looksLikeDocx(uri.lastPathSegment?.substringAfterLast('/'), bytes)) {
        return runCatching { DocxText.extract(bytes) }
            .getOrElse { error("解析 .docx 失败：" + (it.message ?: "格式不对")) }
    }
    val utf8 = bytes.decodeToString()
    val bad = utf8.count { it == '\uFFFD' }
    return if (bad > utf8.length * 0.01) {
        runCatching { String(bytes, charset("GBK")) }.getOrElse { utf8 }.removePrefix("\uFEFF")
    } else {
        utf8.removePrefix("\uFEFF")
    }
}
