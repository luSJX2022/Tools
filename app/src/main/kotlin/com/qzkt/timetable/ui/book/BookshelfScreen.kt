package com.qzkt.timetable.ui.book

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.qzkt.timetable.data.PluginLog
import com.qzkt.timetable.data.book.BookSources
import com.qzkt.timetable.data.book.CustomBookSource
import com.qzkt.timetable.data.book.OnlineBook
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem

/** 图书的三个页签：书架 / 书城 / 设置。 */
private val BOOK_TABS = listOf(
    FloatingTabItem("书架", Icons.AutoMirrored.Filled.MenuBook),
    FloatingTabItem("书城", Icons.Default.Search),
    FloatingTabItem("设置", Icons.Default.Settings),
)

/** 图书工具：书架（本地 TXT / DOCX）+ 书城（在线书源）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(
    viewModel: BookViewModel,
    onBack: () -> Unit,
    onOpenBook: (id: String) -> Unit,
) {
    val context = LocalContext.current
    val books by viewModel.books.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val categoryState by viewModel.category.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("shelf") }   // shelf：书架，store：书城
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ShelfFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }
    // 图书设置（书源 / 阅读偏好 / 书架数据）：入口在底栏「设置」页签
    var showSettings by rememberSaveable { mutableStateOf(false) }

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
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (tab == "shelf") "我的书架" else "发现好书",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = if (tab == "shelf") "${books.size} 本藏书 · 接着上次阅读"
                            else "从开放书源探索更多作品",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        floatingActionButton = {
            if (tab == "shelf") {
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
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(Icons.Default.FileOpen, contentDescription = "导入 TXT / DOCX")
                }
            }
        },
        bottomBar = {
            FloatingTabBar(
                items = BOOK_TABS,
                selectedIndex = if (tab == "shelf") 0 else 1,
                onSelect = { index ->
                    when (index) {
                        // 设置是动作页签：点开弹窗，不切换书架 / 书城，也不常驻高亮
                        2 -> showSettings = true
                        1 -> tab = "store"
                        else -> tab = "shelf"
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (tab) {
                "store" -> {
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
                else -> ShelfTab(
                    books = books,
                    onOpenBook = { onOpenBook(it.id) },
                    onDelete = { pendingDelete = it },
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

    if (showSettings) {
        BookSettingsDialog(
            viewModel = viewModel,
            onDismiss = { showSettings = false },
        )
    }
}

/** 图书设置：在线书源切换 + 阅读偏好（字号 / 夜间）+ 书架数据（底栏「设置」页签打开）。 */
@Composable
private fun BookSettingsDialog(viewModel: BookViewModel, onDismiss: () -> Unit) {
    val fontSize by viewModel.fontSize.collectAsStateWithLifecycle()
    val night by viewModel.night.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val serif by viewModel.serif.collectAsStateWithLifecycle()
    val pageMode by viewModel.pageMode.collectAsStateWithLifecycle()
    val selectedSourceKey by viewModel.sourceKey.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val customSources by viewModel.customSources.collectAsStateWithLifecycle()
    var confirmClearBooks by remember { mutableStateOf(false) }
    var showCustomSource by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("图书设置") },
        text = {
            // 内容比屏幕高，必须给滚动容器 —— 否则下面的「阅读主题」整块被裁掉
            // （AlertDialog 的 text 插槽不自动滚动）。
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // 在线书源：单选切换（某个源连不上就换一个）
                Text("在线书源", fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                viewModel.availableSources.forEach { source ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setOnlineSource(source.key) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = source.key == selectedSourceKey,
                            onClick = { viewModel.setOnlineSource(source.key) },
                        )
                        Text(
                            text = if (source.key.startsWith("custom:")) source.name + "（自定义）" else source.name,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                        )
                        if (source.key.startsWith("custom:")) {
                            TextButton(onClick = { viewModel.removeCustomSource(source.key) }) {
                                Text("删除", fontSize = 12.sp)
                            }
                        }
                    }
                }
                TextButton(onClick = { showCustomSource = true }) {
                    Text("+ 添加自定义书源", fontSize = 13.sp)
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )

                // 阅读主题：五套配色（纸白 / 米黄 / 护眼 / 夜间 / 素灰）
                Text("阅读主题", fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReaderTheme.entries.forEach { option ->
                        val selected = theme == option
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.setTheme(option) }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // 色块预览：用主题自己的底色和主色，一眼看出长什么样
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(option.bg)
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) option.accent else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(8.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "文",
                                    color = option.text,
                                    fontSize = 15.sp,
                                    fontFamily = FontFamily.Serif,
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                option.label,
                                fontSize = 10.sp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("衬线字体", fontSize = 13.sp)
                        Text(
                            "正文字体用宋体（更像纸书）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = serif, onCheckedChange = { viewModel.setSerif(it) })
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )

                Text("阅读偏好", fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("正文字号", fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.setFontSize(fontSize - 1) }, enabled = fontSize > 14) {
                        Text("A-")
                    }
                    Text(fontSize.toString() + " sp", fontSize = 13.sp)
                    TextButton(onClick = { viewModel.setFontSize(fontSize + 1) }, enabled = fontSize < 30) {
                        Text("A+")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("夜间模式", fontSize = 14.sp)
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
                Spacer(Modifier.height(8.dp))
                // 翻页方式：上下滚动（原样）/ 平移 / 覆盖 / 无动画
                Text("翻页方式", fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PageMode.entries.forEach { option ->
                        val selected = pageMode == option
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable { viewModel.setPageMode(option) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                option.label,
                                fontSize = 13.sp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                option.desc,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )

                // 图书数据
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("书架数据", fontSize = 13.sp)
                        Text(
                            text = if (books.isEmpty()) "书架是空的" else "书架 ${books.size} 本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { confirmClearBooks = true },
                        enabled = books.isNotEmpty(),
                    ) { Text("清空书架") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )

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

    if (showCustomSource) {
        CustomBookSourceDialog(
            onDismiss = { showCustomSource = false },
            onSave = { source ->
                val error = viewModel.addCustomSource(source)
                if (error == null) {
                    showCustomSource = false
                    null
                } else {
                    error
                }
            },
        )
    }
}

/**
 * 添加自定义书源的弹窗：填站点地址 + 几个 CSS 选择器。
 *
 * 小说站没有像影视站那样的统一接口，每家 HTML 都不一样，所以只能让用户
 * 把「哪个选择器是搜索结果 / 目录 / 正文」告诉程序。字段说明直接写在输入框下面，
 * 用户拿着浏览器 F12 就能填对。
 */
@Composable
private fun CustomBookSourceDialog(
    onDismiss: () -> Unit,
    /** 返回 null 表示保存成功，否则是给用户看的错误。 */
    onSave: (CustomBookSource) -> String?,
) {
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var searchUrl by remember { mutableStateOf("") }
    var resultSelector by remember { mutableStateOf("") }
    var titleSelector by remember { mutableStateOf("a") }
    var chapterSelector by remember { mutableStateOf("") }
    var contentSelector by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加自定义书源") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "小说站没有统一接口，需要告诉 App 页面上哪块是搜索结果、目录和正文。" +
                        "用浏览器打开目标站，F12 看元素的 class / id 就能填。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("书源名称") },
                    placeholder = { Text("例如：某某小说") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("站点地址") },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = searchUrl,
                    onValueChange = { searchUrl = it },
                    label = { Text("搜索地址（{kw} 会被替换）") },
                    placeholder = { Text("https://example.com/search/{kw}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = resultSelector,
                    onValueChange = { resultSelector = it },
                    label = { Text("搜索结果选择器") },
                    placeholder = { Text(".bookbox") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = titleSelector,
                    onValueChange = { titleSelector = it },
                    label = { Text("书名 / 链接选择器（结果块内）") },
                    placeholder = { Text("h4 a") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chapterSelector,
                    onValueChange = { chapterSelector = it },
                    label = { Text("章节目录选择器（书籍页内）") },
                    placeholder = { Text(".listmain a") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = contentSelector,
                    onValueChange = { contentSelector = it },
                    label = { Text("正文选择器（章节页内）") },
                    placeholder = { Text("#content") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = onSave(
                    CustomBookSource(
                        name = name,
                        baseUrl = baseUrl,
                        searchUrl = searchUrl,
                        resultSelector = resultSelector,
                        titleSelector = titleSelector,
                        chapterSelector = chapterSelector,
                        contentSelector = contentSelector,
                    ),
                )
                error = result
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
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
    onOpenBook: (Book) -> Unit,
    onDelete: (Book) -> Unit,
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
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "清空")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(10.dp))

        // 分段筛选：全部 / 在读 / 未读 / 读完
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShelfFilter.entries.forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { onFilterChange(option) },
                    label = { Text(option.label, fontSize = 12.sp) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (visible.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = if (query.isNotBlank()) "没有匹配的书" else "这个分类下还没有书",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 92.dp),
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
}

/** 读完了没有：进度到最后 2% 以内算读完（不同书的段落总数差很大，不能用绝对值）。 */
private fun isFinished(book: Book): Boolean {
    if (book.lastParagraphTotal <= 0) return false
    return book.lastIndex.toFloat() / book.lastParagraphTotal >= 0.98f
}

/** 空书架：照着「墨阅」的 dropzone 做 —— 图标 + 说明 + 一个明确的导入按钮。 */
@Composable
private fun EmptyShelf(onImport: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("书架还是空的", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "导入 TXT 或 DOCX 即可开读。书籍、进度全部保存在本机，不上传任何服务器。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onImport) {
            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("导入书籍")
        }
        Spacer(Modifier.height(10.dp))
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("书名 / 作者 / 关键词", style = MaterialTheme.typography.bodySmall) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onSearch, enabled = query.isNotBlank() && !searching) {
                        if (searching) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Search, contentDescription = "搜索")
                        }
                    }
                }

                if (categories.isNotEmpty()) {
                    Text(
                        "分类浏览",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        categories.forEach { (label, id) ->
                            FilterChip(
                                selected = category.categoryId == id,
                                onClick = { onOpenCategory(id) },
                                label = { Text(label, fontSize = 13.sp) },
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
                    item { StoreHint("加载中…", center = true) }
                } else if (category.error != null && category.books.isEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "加载失败：${category.error}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                text = "书源「$currentSourceName」连不上时，点底栏「设置」换一个书源再试",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { onOpenCategory(category.categoryId) }) { Text("重试") }
                        }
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
                item { StoreHint("输入关键词搜索，或点上方分类浏览", center = false) }
            searching -> item { StoreHint("搜索中…", center = true) }
            searchError != null -> item {
                Text(
                    text = "搜索失败：$searchError",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            results != null && results.isEmpty() -> item {
                StoreHint("没有搜到。换个关键词（作者名 / 题材词更容易命中）", center = true)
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
            .padding(vertical = 16.dp),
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
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 100.dp)
                    .clip(MaterialTheme.shapes.small)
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
                            PluginLog.w(
                                "图书",
                                "封面加载失败：「" + onlineBook.name + "」" + onlineBook.cover +
                                    "｜" + (state.result.throwable.message ?: state.result.throwable.javaClass.simpleName),
                            )
                        },
                    )
                } else {
                    Text("无封面", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = onlineBook.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                onlineBook.author?.let { author ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                onlineBook.description?.let { description ->
                    Spacer(Modifier.height(2.dp))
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
        Card(
            onClick = onClick,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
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
                            PluginLog.w(
                                "图书",
                                "书架封面加载失败：「" + book.name + "」" + book.cover +
                                    "｜" + (state.result.throwable.message ?: state.result.throwable.javaClass.simpleName),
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
                        .padding(4.dp)
                        .size(26.dp)
                        .background(Color.Black.copy(alpha = 0.32f), CircleShape)
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "移出书架",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = book.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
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
            Spacer(Modifier.height(5.dp))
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
