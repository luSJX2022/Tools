package com.qzkt.timetable.ui.book

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.qzkt.timetable.data.book.Book
import com.qzkt.timetable.data.book.Bookmark
import com.qzkt.timetable.data.book.bookLog
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.floatingBarOverlay
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.common.FloatingTabItem
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassIconBadge
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons

/** 图书的三个页签：书架 / 书城 / 设置。 */
private val BOOK_TABS = listOf(
    FloatingTabItem("书架", GlassIcons.MenuBook),
    FloatingTabItem("书城", GlassIcons.Search),
    FloatingTabItem("设置", GlassIcons.Settings),
)

/** 图书工具：书架（本地 TXT / DOCX）+ 书城（在线书源）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(
    viewModel: BookViewModel,
    onBack: () -> Unit,
    onOpenBook: (id: String) -> Unit,
    /** 从书架的书签跳进阅读页（带上目标位置）。 */
    onOpenBookmark: (bookId: String, index: Int) -> Unit = { _, _ -> },
    /** 跳到「图书源管理」独立页（和影视的工具设置一个路子）。 */
    onManageSources: () -> Unit,
) {
    val context = LocalContext.current
    val books by viewModel.books.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val categoryState by viewModel.category.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    // 三个页签和别的工具一样是常驻的：书架 / 书城 / 设置，点哪个切哪个，不弹窗
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ShelfFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                // 拿持久化读权限：重启之后还能读这个文件
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val name = queryDisplayName(context, uri)
                ?: if (uri.lastPathSegment?.endsWith(".docx", ignoreCase = true) == true) "未命名.docx" else "未命名.txt"
            viewModel.addBook(name, uri.toString())
        }
    }

    Scaffold(
        // 玻璃要采样 App 的渐变背景，Scaffold 自身必须透明，否则会盖住背景
        containerColor = Color.Transparent,
        topBar = {
            // 玻璃顶栏自带副标题位：这里给「这页在干什么 + 关键状态」
            GlassTopBar(
                masked = false,
                title = when (tab) {
                    0 -> "我的书架"
                    1 -> "发现好书"
                    else -> "图书设置"
                },
                subtitle = when (tab) {
                    0 -> "${books.size} 本藏书 · 接着上次阅读"
                    1 -> "从开放书源探索更多作品"
                    else -> "阅读偏好 · 在线书源 · 书架数据"
                },
                onBack = onBack,
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                FloatingActionButton(
                    onClick = {
                        // TXT / DOCX 都收：docx 的 MIME 不统一，有些文件管理器报 octet-stream，
                        // 所以三个都列上，真正的类型由 DocxText 按内容再判一次
                        importLauncher.launch(
                            arrayOf(
                                "text/*",
                                "application/octet-stream",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            ),
                        )
                    },
                    shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    // 悬浮底栏浮在内容之上，FAB 抬到胶囊上方
                    modifier = Modifier.padding(bottom = floatingTabBarBottomInset()),
                ) {
                    Icon(GlassIcons.FileOpen, contentDescription = "导入 TXT / DOCX")
                }
            }
        },
        bottomBar = {
            // floatingBarOverlay：底栏不占布局，浮在内容之上，内容从胶囊底下穿过去
            FloatingTabBar(
                items = BOOK_TABS,
                selectedIndex = tab,
                onSelect = { index -> tab = index },
                modifier = Modifier.floatingBarOverlay(),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 底部不垫：悬浮底栏浮在内容之上，内容要能滚到胶囊底下
                .padding(top = padding.calculateTopPadding())
                .padding(start = UiTokens.spaceLg, end = UiTokens.spaceLg, top = UiTokens.spaceSm),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceLg),
        ) {
            when (tab) {
                1 -> {
                    // 进书城时什么都不做就空着不好看：没有搜索结果也没选分类时，自动加载第一个分类
                    LaunchedEffect(categoryState.categoryId, searchResults, tab) {
                        if (viewModel.categories.isNotEmpty() && categoryState.categoryId.isEmpty() &&
                            searchResults == null && searchError == null && !searching
                        ) {
                            viewModel.categories.firstOrNull()?.second?.let { viewModel.openCategory(it) }
                        }
                    }
                    StoreTab(
                        query = query,
                        onQueryChange = { query = it },
                        searching = searching,
                        searchError = searchError,
                        results = searchResults,
                        onSearch = { viewModel.search(query) },
                        category = categoryState,
                        categories = viewModel.categories,
                        currentSourceName = viewModel.onlineSource.name,
                        onOpenCategory = { viewModel.openCategory(it) },
                        onCategoryNextPage = { viewModel.categoryNextPage() },
                        onOpenBook = { onlineBook ->
                            viewModel.addOnlineBook(onlineBook) { id -> onOpenBook(id) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                2 -> BookSettingsTab(
                    viewModel = viewModel,
                    onManageSources = onManageSources,
                    modifier = Modifier.weight(1f),
                )
                else -> ShelfTab(
                    books = books,
                    bookmarks = bookmarks,
                    onOpenBook = { onOpenBook(it.id) },
                    onDelete = { pendingDelete = it },
                    onOpenBookmark = { onOpenBookmark(it.bookId, it.index) },
                    onDeleteBookmark = { viewModel.removeBookmark(it.id) },
                    query = query,
                    onQueryChange = { query = it },
                    filter = filter,
                    onFilterChange = { filter = it },
                    onImport = {
                        importLauncher.launch(
                            arrayOf(
                                "text/*",
                                "application/octet-stream",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    pendingDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("移出书架？") },
            text = { Text("「${book.name}」会从书架移除，阅读进度一并清掉；${if (book.kind == "online") "在线书随时能重新搜到" else "txt 文件本体不受影响"}。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeBook(book.id)
                    pendingDelete = null
                }) { Text("移出") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }

}

/**
 * 图书设置页签：在线书源 + 阅读偏好（字号 / 夜间 / 翻页）+ 书架数据。
 *
 * 原来是底栏第三个页签点开后弹出的 AlertDialog —— 点一下弹个框、框里的内容
 * 还得滚动、关掉后页签也不高亮。现在改成和密钥守护 / 影视一样的常驻页签：
 * 点「设置」直接切到这一页，内容就在页面里，页签一直高亮。
 * 书源那块内容多（内置 + 自定义），单独拆到「图书源管理」页，和影视的源管理一致。
 */
@Composable
private fun BookSettingsTab(
    viewModel: BookViewModel,
    onManageSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontSize by viewModel.fontSize.collectAsStateWithLifecycle()
    val night by viewModel.night.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val serif by viewModel.serif.collectAsStateWithLifecycle()
    val pageMode by viewModel.pageMode.collectAsStateWithLifecycle()
    val selectedSourceKey by viewModel.sourceKey.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val customSources by viewModel.customSources.collectAsStateWithLifecycle()
    var confirmClearBooks by remember { mutableStateOf(false) }

    val currentSource = viewModel.availableSources.firstOrNull { it.key == selectedSourceKey }

    // 内容比屏幕高，必须给滚动容器
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
            .padding(bottom = floatingTabBarBottomInset()),
    ) {
        Spacer(Modifier.height(UiTokens.spaceXs))

        // 在线书源：只显示当前用的那个，切换和自定义源都到「源管理」页去做
        GlassSectionHeader(
            title = "在线书源",
            subtitle = "共 " + viewModel.availableSources.size + " 个可用书源",
            icon = GlassIcons.MenuBook,
        )
        Spacer(Modifier.height(UiTokens.spaceXs))
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onManageSources() },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentSource?.name ?: "无可用书源",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "点这里管理内置与自定义书源",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    GlassIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = UiTokens.spaceSm),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )

        // 阅读主题：五套配色（纸白 / 米黄 / 护眼 / 夜间 / 素灰）
        GlassSectionHeader(title = "阅读主题", subtitle = "阅读页的底色与主色")
        Spacer(Modifier.height(UiTokens.spaceXs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            // 用 for 遍历枚举：forEach 会解析成 Java 的 Iterable.forEach(Consumer)（非 inline），
            // 里面就不能调 @Composable
            for (option in ReaderTheme.entries) {
                val selected = theme == option
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(AbsoluteRoundedCornerShape(UiTokens.radiusSm))
                        .clickable { viewModel.setTheme(option) }
                        .padding(vertical = UiTokens.spaceXs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 色块预览：用主题自己的底色和主色，一眼看出长什么样
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(AbsoluteRoundedCornerShape(UiTokens.radiusXs))
                            .background(option.bg)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) option.accent else MaterialTheme.colorScheme.outlineVariant,
                                shape = AbsoluteRoundedCornerShape(UiTokens.radiusXs),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "文",
                            color = option.text,
                            fontSize = UiTokens.textBodyLarge,
                            fontFamily = FontFamily.Serif,
                        )
                    }
                    Spacer(Modifier.height(UiTokens.spaceXxs))
                    Text(
                        option.label,
                        fontSize = UiTokens.textMicro,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(UiTokens.spaceSm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "衬线字体",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "正文字体用宋体（更像纸书）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = serif, onCheckedChange = { viewModel.setSerif(it) })
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = UiTokens.spaceSm),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )

        GlassSectionHeader(title = "阅读偏好")
        Spacer(Modifier.height(UiTokens.spaceXs))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("正文字号", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { viewModel.setFontSize(fontSize - 1) }, enabled = fontSize > 14) {
                Text("A-")
            }
            Text(fontSize.toString() + " sp", style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { viewModel.setFontSize(fontSize + 1) }, enabled = fontSize < 30) {
                Text("A+")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("夜间模式", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "阅读页用深色底（阅读页内也能切）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = night,
                onCheckedChange = { viewModel.setNight(it) },
            )
        }
        Spacer(Modifier.height(UiTokens.spaceSm))
        // 翻页方式：上下滚动（原样）/ 平移 / 覆盖 / 无动画
        GlassSectionHeader(title = "翻页方式")
        Spacer(Modifier.height(UiTokens.spaceXs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            for (option in PageMode.entries) {
                val selected = pageMode == option
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(AbsoluteRoundedCornerShape(UiTokens.radiusSm))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = AbsoluteRoundedCornerShape(UiTokens.radiusSm),
                        )
                        .clickable { viewModel.setPageMode(option) }
                        .padding(vertical = UiTokens.spaceSm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        option.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        option.desc,
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = UiTokens.spaceSm),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )

        // 图书数据
        GlassSectionHeader(
            title = "书架数据",
            subtitle = if (books.isEmpty()) "书架是空的" else "书架 ${books.size} 本",
            trailing = {
                TextButton(
                    onClick = { confirmClearBooks = true },
                    enabled = books.isNotEmpty(),
                ) { Text("清空书架") }
            },
        )

        Spacer(Modifier.height(UiTokens.spaceLg))
    }

    if (confirmClearBooks) {
        AlertDialog(
            onDismissRequest = { confirmClearBooks = false },
            title = { Text("清空书架？") },
            text = { Text("会移除全部书籍（本地 TXT / DOCX 和在线书）与阅读进度，不影响阅读偏好设置。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAllBooks()
                    confirmClearBooks = false
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearBooks = false }) { Text("取消") }
            },
        )
    }
}
/** 书架的筛选：全部 / 在读 / 未读 / 读完（对应「墨阅」的分段筛选）。 */
private enum class ShelfFilter(val label: String) {
    ALL("全部"),
    READING("在读"),
    UNREAD("未读"),
    DONE("读完"),
}

/**
 * 书架：网格书卡 + 搜索 + 分段筛选。
 *
 * 结构照「墨阅」重做：每张卡是「封面 / 书名 / 进度条 / 状态」四层，
 * 进度条只在读过时出现 —— 没读过就显示「未读」，不摆一条空条骗人。
 */
@Composable
private fun ShelfTab(
    books: List<Book>,
    bookmarks: List<Bookmark>,
    onOpenBook: (Book) -> Unit,
    onDelete: (Book) -> Unit,
    onOpenBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Bookmark) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    filter: ShelfFilter,
    onFilterChange: (ShelfFilter) -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 先按筛选和搜索过滤，再渲染 —— 统计数字也用过滤后的数量
    val visible = remember(books, query, filter) {
        val q = query.trim().lowercase()
        books.filter { book ->
            val matchesQuery = q.isEmpty() ||
                book.name.lowercase().contains(q) ||
                book.author.lowercase().contains(q)
            if (!matchesQuery) return@filter false
            when (filter) {
                ShelfFilter.ALL -> true
                ShelfFilter.READING -> book.lastIndex > 0 && !isFinished(book)
                ShelfFilter.UNREAD -> book.lastIndex == 0
                ShelfFilter.DONE -> isFinished(book)
            }
        }
    }

    var showBookmarks by remember { mutableStateOf(false) }

    if (books.isEmpty()) {
        EmptyShelf(onImport = onImport, modifier = modifier)
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 搜索框
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜索书名或作者", style = MaterialTheme.typography.bodySmall) },
            leadingIcon = { Icon(GlassIcons.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(GlassIcons.Close, contentDescription = "清空")
                    }
                }
            },
            singleLine = true,
            shape = AbsoluteRoundedCornerShape(UiTokens.radiusSm),
        )
        Spacer(Modifier.height(UiTokens.spaceSm))

        // 分段筛选：全部 / 在读 / 未读 / 读完
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            for (option in ShelfFilter.entries) {
                FilterChip(
                    selected = filter == option,
                    onClick = { onFilterChange(option) },
                    label = { Text(option.label, fontSize = UiTokens.textCaption) },
                )
            }
        }
        Spacer(Modifier.height(UiTokens.spaceMd))

        // 书签入口：有书签才露出来，没书签不占地方
        if (bookmarks.isNotEmpty()) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showBookmarks = true },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceMd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconBadge(icon = GlassIcons.Bookmark)
                    Spacer(Modifier.width(UiTokens.spaceMd))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "书签",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = bookmarks.firstOrNull()?.let {
                                "${bookmarks.size} 条 · 最近：${it.title.ifBlank { it.bookName }}"
                            }.orEmpty(),
                            fontSize = UiTokens.textCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Icon(
                        GlassIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(UiTokens.spaceMd))
        }

        if (visible.isEmpty()) {
            // 空态统一走公共玻璃组件
            GlassEmptyState(
                icon = GlassIcons.MenuBook,
                title = if (query.isNotBlank()) "没有匹配的书" else "这个分类下还没有书",
                message = if (query.isNotBlank()) "换个关键词试试" else "切回「全部」，或者导入一本新书",
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
                verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
                // 底部留白：悬浮底栏 + 右下角 FAB 都浮在内容之上，最后一行要能滑到它们上方
                contentPadding = PaddingValues(bottom = floatingTabBarBottomInset() + 64.dp),
            ) {
                items(visible, key = { it.id }) { book ->
                    BookCard(
                        book = book,
                        onClick = { onOpenBook(book) },
                        onDelete = { onDelete(book) },
                    )
                }
            }
        }
    }

    if (showBookmarks) {
        AlertDialog(
            onDismissRequest = { showBookmarks = false },
            title = { Text("书签（${bookmarks.size}）") },
            text = {
                BookmarkList(
                    bookmarks = bookmarks,
                    modifier = Modifier.heightIn(max = 380.dp),
                    onSelect = { bookmark ->
                        showBookmarks = false
                        onOpenBookmark(bookmark)
                    },
                    onDelete = onDeleteBookmark,
                )
            },
            confirmButton = {
                TextButton(onClick = { showBookmarks = false }) { Text("关闭") }
            },
        )
    }
}

/** 读完了没有：进度到最后 2% 以内算读完（不同书的段落总数差很大，不能用绝对值）。 */
private fun isFinished(book: Book): Boolean {
    if (book.lastParagraphTotal <= 0) return false
    return book.lastIndex.toFloat() / book.lastParagraphTotal >= 0.98f
}

/** 空书架：走公共玻璃空态 —— 图标 + 说明 + 一个明确的导入按钮。 */
@Composable
private fun EmptyShelf(onImport: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = UiTokens.spaceXl, vertical = UiTokens.spaceXl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        GlassEmptyState(
            icon = GlassIcons.MenuBook,
            title = "书架还是空的",
            message = "导入 TXT 或 DOCX 即可开读。书籍、进度全部保存在本机，不上传任何服务器。",
            action = {
                Button(onClick = onImport) {
                    Icon(GlassIcons.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(UiTokens.spaceXs))
                    Text("导入书籍")
                }
            },
        )
        Spacer(Modifier.height(UiTokens.spaceSm))
        Text(
            "也可以去「书城」在线找书",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 书城：分类浏览 + 搜索在线书源，点结果直接入库并进阅读页。 */
@Composable
private fun StoreTab(
    query: String,
    onQueryChange: (String) -> Unit,
    searching: Boolean,
    searchError: String?,
    results: List<com.qzkt.timetable.data.book.OnlineBook>?,
    onSearch: () -> Unit,
    category: StoreCategoryState,
    categories: List<Pair<String, String>>,
    currentSourceName: String,
    onOpenCategory: (String) -> Unit,
    onCategoryNextPage: () -> Unit,
    onOpenBook: (com.qzkt.timetable.data.book.OnlineBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        modifier = modifier.fillMaxSize(),
        // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = UiTokens.spaceXl + floatingTabBarBottomInset(),
        ),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("书名 / 作者 / 关键词", style = MaterialTheme.typography.bodySmall) },
                        leadingIcon = { Icon(GlassIcons.Search, contentDescription = null) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(UiTokens.spaceSm))
                    IconButton(onClick = onSearch, enabled = query.isNotBlank() && !searching) {
                        if (searching) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(GlassIcons.Search, contentDescription = "搜索")
                        }
                    }
                }

                if (categories.isNotEmpty()) {
                    Text(
                        "分类浏览",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = UiTokens.spaceXs),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        // for 而不是 forEach：forEach 会走 Java 的 Iterable.forEach(Consumer)，
                        // 非 inline，里面不能调 @Composable 的 FilterChip
                        for ((label, id) in categories) {
                            FilterChip(
                                selected = category.categoryId == id,
                                onClick = { onOpenCategory(id) },
                                label = { Text(label, fontSize = UiTokens.textBody) },
                            )
                        }
                    }
                }

                Text(
                    text = "书源：$currentSourceName（搜作者 / 题材关键词更容易命中）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when {
            // 分类浏览中
            category.categoryId.isNotEmpty() -> {
                if (category.books.isEmpty() && category.loading) {
                    item { GlassLoadingState(message = "正在加载分类…") }
                } else if (category.error != null && category.books.isEmpty()) {
                    item {
                        GlassErrorState(
                            message = "加载失败：${category.error}\n书源「$currentSourceName」连不上时，点底栏「设置」换一个书源再试",
                            onRetry = { onOpenCategory(category.categoryId) },
                        )
                    }
                } else {
                    items(category.books, key = { it.sourceKey + it.bookUrl }) { onlineBook ->
                        OnlineBookRow(onlineBook = onlineBook, onClick = { onOpenBook(onlineBook) })
                    }
                    if (category.loading && category.books.isNotEmpty()) {
                        item { StoreHint("加载中…", center = false) }
                    } else if (!category.hasNext && category.books.isNotEmpty()) {
                        item { StoreHint("没有更多了", center = true) }
                    } else if (category.hasNext) {
                        item {
                            TextButton(onClick = onCategoryNextPage, modifier = Modifier.fillMaxWidth()) {
                                Text("加载更多")
                            }
                        }
                    }
                }
            }
            // 搜索结果
            category.categoryId.isEmpty() && results == null && searchError == null && !searching ->
                item {
                    GlassEmptyState(
                        icon = GlassIcons.Search,
                        title = "输入关键词搜索",
                        message = "或者点上方分类浏览",
                    )
                }
            searching -> item { GlassLoadingState(message = "正在搜索…") }
            searchError != null -> item {
                GlassErrorState(
                    message = "搜索失败：$searchError",
                    onRetry = { onSearch() },
                )
            }
            results != null && results.isEmpty() -> item {
                GlassEmptyState(
                    icon = GlassIcons.Search,
                    title = "没有搜到",
                    message = "换个关键词（作者名 / 题材词更容易命中）",
                )
            }
            results != null -> items(results, key = { it.sourceKey + it.bookUrl }) { onlineBook ->
                OnlineBookRow(onlineBook = onlineBook, onClick = { onOpenBook(onlineBook) })
            }
        }
    }
}

@Composable
private fun StoreHint(text: String, center: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UiTokens.spaceLg),
        contentAlignment = if (center) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OnlineBookRow(onlineBook: com.qzkt.timetable.data.book.OnlineBook, onClick: () -> Unit) {
    // 书城结果行也走玻璃卡片，描边交给玻璃组件自己画
    GlassCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(UiTokens.spaceMd),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 100.dp)
                    .clip(AbsoluteRoundedCornerShape(UiTokens.radiusXs))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (onlineBook.cover != null) {
                    AsyncImage(
                        model = onlineBook.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        // 封面加载失败别静默：写进「图书」插件日志，方便定位是网络、证书还是防盗链
                        onError = { state ->
                            bookLog(
                                "WARN",
                                "封面加载失败：「" + onlineBook.name + "」" + onlineBook.cover +
                                    "｜" + (state.result.throwable.message ?: state.result.throwable.javaClass.simpleName),
                                null,
                            )
                        },
                    )
                } else {
                    Text("无封面", fontSize = UiTokens.textMicro, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(UiTokens.spaceMd))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = onlineBook.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                onlineBook.author?.let { author ->
                    Spacer(Modifier.height(UiTokens.spaceXxs))
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                onlineBook.description?.let { description ->
                    Spacer(Modifier.height(UiTokens.spaceXxs))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 书架卡片：竖版封面 + 书名 + 状态 + 进度条。
 *
 * 封面用书名首字做「铅字封面」（渐变底 + 大字），比纯图标更像本书；
 * 有真实封面（在线书）才用图片，加载失败回退到铅字，并记「图书」日志。
 */
@Composable
private fun BookCard(book: Book, onClick: () -> Unit, onDelete: () -> Unit) {
    val progress = bookProgress(book)
    val finished = isFinished(book)
    val statusText = when {
        finished -> "读完"
        book.lastIndex > 0 -> "在读 " + ((progress ?: 0f) * 100).toInt() + "%"
        else -> "未读"
    }

    Column {
        // 书卡外壳走玻璃：封面、书名、状态三层，卡片本体负责折射
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
        ) {
            Box(
                modifier = Modifier
                    .padding(UiTokens.spaceMd)
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(AbsoluteRoundedCornerShape(UiTokens.radiusSm))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.68f),
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (book.kind == "online" && book.cover.isNotEmpty()) {
                    AsyncImage(
                        model = book.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onError = { state ->
                            bookLog(
                                "WARN",
                                "书架封面加载失败：「" + book.name + "」" + book.cover +
                                    "｜" + (state.result.throwable.message ?: state.result.throwable.javaClass.simpleName),
                                null,
                            )
                        },
                    )
                } else {
                    // 铅字封面：书名首字放大居中，像书脊上的题名
                    Text(
                        text = book.name.take(1).ifBlank { "书" },
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }

                // 右上角移出按钮：压在封面上，半透明底保证任何封面下都看得见
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(UiTokens.spaceXs)
                        .size(26.dp)
                        .background(Color.Black.copy(alpha = 0.32f), CircleShape)
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        GlassIcons.Close,
                        contentDescription = "移出书架",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(UiTokens.spaceXs))
        Text(
            text = book.name,
            fontSize = UiTokens.textBody,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(UiTokens.spaceXxs))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (finished) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (book.kind == "online") book.author.ifBlank { "在线" }
                else if (book.name.endsWith(".docx", ignoreCase = true)) "DOCX" else "TXT",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        // 进度条只在真的读过时出现，没读过不摆空条
        if (progress != null && progress > 0f) {
            Spacer(Modifier.height(UiTokens.spaceXs))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
    }
}

private fun bookProgress(book: Book): Float? {
    val total = book.lastParagraphTotal
    if (total <= 0) return null
    val completed = if (book.kind == "online") book.lastIndex + 1 else book.lastIndex
    return (completed.toFloat() / total).coerceIn(0f, 1f)
}

private fun progressText(book: Book): String {
    val prefix = if (book.kind == "online") {
        listOfNotNull(book.author.ifBlank { null }).joinToString(" · ").let { if (it.isEmpty()) "" else "$it · " }
    } else {
        ""
    }
    return prefix + when {
        book.lastParagraphTotal > 0 && book.kind == "online" ->
            "读到第 ${book.lastIndex + 1} 章（共 ${book.lastParagraphTotal} 章）"
        book.lastParagraphTotal > 0 ->
            "读到 " + (book.lastIndex + 1) * 100 / book.lastParagraphTotal + "%"
        else -> "还没开始读"
    }
}

/** 问系统拿导入文件的显示名（通常是文件名）。 */
private fun queryDisplayName(context: android.content.Context, uri: android.net.Uri): String? =
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
