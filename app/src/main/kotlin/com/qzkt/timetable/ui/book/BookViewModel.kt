package com.qzkt.timetable.ui.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qzkt.timetable.AppContainer
import com.qzkt.timetable.data.book.Book
import com.qzkt.timetable.data.book.BookSource
import com.qzkt.timetable.data.book.BookSources
import com.qzkt.timetable.data.book.BookStore
import com.qzkt.timetable.data.book.ConfigBookSource
import com.qzkt.timetable.data.book.CustomBookSource
import com.qzkt.timetable.ui.book.ReaderTheme
import com.qzkt.timetable.data.book.CategorizedBookSource
import com.qzkt.timetable.data.book.OnlineBook
import com.qzkt.timetable.data.PluginLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 书城分类浏览的状态。 */
data class StoreCategoryState(
    val categoryId: String = "",
    val page: Int = 0,
    val books: List<OnlineBook> = emptyList(),
    val hasNext: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    /** 翻页时 true：新页追加到已有列表后面。 */
    val append: Boolean = false,
)

class BookViewModel(private val store: BookStore) : ViewModel() {

    private val _books = MutableStateFlow<List<Book>>(emptyList())
    val books: StateFlow<List<Book>> = _books

    private val _fontSize = MutableStateFlow(18)
    val fontSize: StateFlow<Int> = _fontSize

    private val _night = MutableStateFlow(false)
    val night: StateFlow<Boolean> = _night

    /** 阅读主题（五套：纸白 / 米黄 / 护眼 / 夜间 / 素灰）。 */
    private val _theme = MutableStateFlow(ReaderTheme.PAPER)
    val theme: StateFlow<ReaderTheme> = _theme

    /** 正文字体：衬线 / 无衬线。 */
    private val _serif = MutableStateFlow(true)
    val serif: StateFlow<Boolean> = _serif

    /** 翻页方式（上下滚动 / 平移 / 覆盖 / 无动画）。 */
    private val _pageMode = MutableStateFlow(PageMode.SCROLL)
    val pageMode: StateFlow<PageMode> = _pageMode

    /** 在线书源 key（设置页可切换）。 */
    private val _sourceKey = MutableStateFlow("gutenberg-zh")
    val sourceKey: StateFlow<String> = _sourceKey

    val onlineSource: CategorizedBookSource
        get() = sourceOf(_sourceKey.value) as? CategorizedBookSource
            ?: BookSources.all.filterIsInstance<CategorizedBookSource>().first()

    /** 用户自定义书源（配置驱动），来自 BookStore。 */
    private val _customSources = MutableStateFlow<List<CustomBookSource>>(emptyList())
    val customSources: StateFlow<List<CustomBookSource>> = _customSources

    /**
     * 全部可用的在线书源：内置的 + 用户自己加的。
     *
     * 自定义源用 [ConfigBookSource] 包一层，接口上和内置源完全一样，
     * 书城 / 搜索 / 阅读页都不用区分来源。
     */
    val availableSources: List<BookSource>
        get() = BookSources.all + _customSources.value.map { ConfigBookSource(it) }

    /** 按 key 找源：先内置、再自定义（custom: 前缀）。 */
    private fun sourceOf(key: String): BookSource =
        BookSources.all.firstOrNull { it.key == key }
            ?: _customSources.value.firstOrNull { it.key == key }?.let { ConfigBookSource(it) }
            ?: BookSources.all.first()

    /** 添加自定义源；返回错误信息，null = 成功。 */
    fun addCustomSource(source: CustomBookSource): String? {
        val clean = source.copy(
            name = source.name.trim().ifBlank { "我的书源" },
            baseUrl = source.baseUrl.trim().trimEnd('/'),
        )
        if (!clean.baseUrl.startsWith("http://") && !clean.baseUrl.startsWith("https://")) {
            return "站点地址要以 http:// 或 https:// 开头"
        }
        if (clean.searchUrl.isNotBlank() && clean.resultSelector.isBlank()) {
            return "填了搜索地址，就得同时填「搜索结果」选择器"
        }
        if (clean.chapterSelector.isBlank()) return "「章节目录」选择器不能为空"
        if (clean.contentSelector.isBlank()) return "「正文」选择器不能为空"
        viewModelScope.launch { store.addCustomSource(clean) }
        return null
    }

    fun removeCustomSource(key: String) {
        viewModelScope.launch { store.removeCustomSource(key) }
    }

    /** 分类页签（显示名），书城分类栏用。 */
    val categories: List<Pair<String, String>> get() = onlineSource.categories

    /** 书城分类浏览状态。 */
    private val _category = MutableStateFlow(StoreCategoryState())
    val category: StateFlow<StoreCategoryState> = _category

    /** 书城搜索状态。 */
    private val _searchResults = MutableStateFlow<List<OnlineBook>?>(null)
    val searchResults: StateFlow<List<OnlineBook>?> = _searchResults

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError

    init {
        viewModelScope.launch {
            store.books.collect { _books.value = it }
        }
        viewModelScope.launch { store.readerFontSize.collect { _fontSize.value = it } }
        viewModelScope.launch { store.readerNight.collect { _night.value = it } }
        viewModelScope.launch {
            store.readerTheme.collect { _theme.value = ReaderTheme.ofName(it) }
        }
        viewModelScope.launch { store.readerSerif.collect { _serif.value = it } }
        viewModelScope.launch {
            store.readerPageMode.collect { _pageMode.value = PageMode.ofName(it) }
        }
        viewModelScope.launch { store.customSources.collect { _customSources.value = it } }
        // 持久化的书源选择要真的生效（否则重启后总用硬编码的那个）
        viewModelScope.launch {
            store.selectedSource.collect { key ->
                if (key.isNotBlank() && key != _sourceKey.value) {
                    _sourceKey.value = key
                    _category.value = StoreCategoryState()   // 换源后分类重新加载
                }
            }
        }
    }

    /** 书城搜书（用当前选中的在线书源）。 */
    fun search(keyword: String) {
        val source: BookSource = sourceOf(_sourceKey.value)
        val query = keyword.trim()
        if (query.isEmpty() || _searching.value) return
        viewModelScope.launch {
            _searching.value = true
            _searchError.value = null
            _category.value = StoreCategoryState()   // 搜索时退出分类浏览，让结果显示出来
            PluginLog.i("图书", "搜索「" + query + "」（源：" + source.name + "）")
            runCatching { source.search(query) }
                .onSuccess {
                    PluginLog.i("图书", "搜索「" + query + "」得到 " + it.size + " 本")
                    _searchResults.value = it
                }
                .onFailure {
                    PluginLog.e("图书", "搜索「" + query + "」失败", it)
                    _searchError.value = it.message ?: "搜索失败"
                }
            _searching.value = false
        }
    }

    /** 书城点开一本书：入库并回调 id（拿到 id 立即跳阅读页）。 */
    fun addOnlineBook(book: OnlineBook, onAdded: (String) -> Unit) {
        viewModelScope.launch { onAdded(store.addOnlineBook(book)) }
    }

    fun addBook(name: String, uri: String) {
        viewModelScope.launch { store.addBook(name, uri) }
    }

    fun removeBook(id: String) {
        viewModelScope.launch { store.removeBook(id) }
    }

    /** 记录阅读进度（滚动时高频调用前先在内存里记，落盘交给离开页面时）。 */
    fun saveProgress(id: String, lastIndex: Int, paragraphTotal: Int) {
        viewModelScope.launch { store.saveProgress(id, lastIndex, paragraphTotal) }
    }

    fun setFontSize(size: Int) {
        viewModelScope.launch { store.setReaderFontSize(size) }
    }

    /** 切阅读主题（会自动同步夜间开关）。 */
    fun setTheme(theme: ReaderTheme) {
        viewModelScope.launch { store.setReaderTheme(theme.name) }
    }

    fun setSerif(serif: Boolean) {
        viewModelScope.launch { store.setReaderSerif(serif) }
    }

    fun setPageMode(mode: PageMode) {
        viewModelScope.launch { store.setReaderPageMode(mode.name) }
    }

    fun setNight(night: Boolean) {
        viewModelScope.launch { store.setReaderNight(night) }
    }

    fun setOnlineSource(key: String) {
        if (key == _sourceKey.value) return
        viewModelScope.launch {
            store.selectSource(key)
            _sourceKey.value = key
            _category.value = StoreCategoryState()   // 换源后分类从头来
        }
    }

    /** 打开一个分类（加载第 1 页），并清掉搜索结果让分类列表显示出来。 */
    fun openCategory(categoryId: String) {
        if (_category.value.categoryId == categoryId && _category.value.books.isNotEmpty()) return
        _searchResults.value = null
        _searchError.value = null
        loadCategoryPage(categoryId, 1)
    }

    /** 分类翻页（追加）。 */
    fun categoryNextPage() {
        val state = _category.value
        if (state.loading || !state.hasNext) return
        loadCategoryPage(state.categoryId, state.page + 1)
    }

    private fun loadCategoryPage(categoryId: String, page: Int) {
        viewModelScope.launch {
            _category.value = _category.value.copy(
                categoryId = categoryId,
                loading = true,
                error = null,
                append = page > 1,
            )
            runCatching { onlineSource.categoryBooks(categoryId, page) }
                .onSuccess { result ->
                    _category.value = _category.value.copy(
                        loading = false,
                        page = page,
                        hasNext = result.hasNext,
                        books = if (page > 1) _category.value.books + result.books else result.books,
                    )
                }
                .onFailure { e ->
                    _category.value = _category.value.copy(loading = false, error = e.message ?: "加载失败")
                }
        }
    }

    /** 设置页「图书数据管理」：清空书架。 */
    fun clearAllBooks() {
        viewModelScope.launch { store.clearAllBooks() }
    }
}

class BookViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = BookViewModel(container.bookStore) as T
}
