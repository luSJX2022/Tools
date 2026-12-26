package com.qzkt.timetable.ui.anime

import com.qzkt.timetable.data.anime.AnimeSearchGroup
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qzkt.timetable.data.anime.animeLog
import com.qzkt.timetable.data.anime.AnimeCategories
import com.qzkt.timetable.data.anime.AnimeFavorite
import com.qzkt.timetable.data.anime.AnimePlayRequest
import com.qzkt.timetable.data.anime.AnimeProgress
import com.qzkt.timetable.data.anime.AnimeDetail
import com.qzkt.timetable.data.anime.AnimeItem
import com.qzkt.timetable.data.anime.AnimeItemList
import com.qzkt.timetable.data.anime.AnimePage
import com.qzkt.timetable.data.anime.AnimeStore
import com.qzkt.timetable.data.anime.AnimeSource
import com.qzkt.timetable.data.anime.CustomAnimeSource
import com.qzkt.timetable.data.anime.MacCmsSource
import com.qzkt.timetable.data.anime.VideoSources
import com.qzkt.timetable.data.anime.asPage
import com.qzkt.timetable.data.anime.searchAllAnimeSources
import com.qzkt.timetable.data.anime.AnimeFeedSourceResult
import com.qzkt.timetable.data.anime.fetchAnimeSourcePage
import com.qzkt.timetable.data.anime.fetchAnimeCategoryPage
import com.qzkt.timetable.data.anime.AnimeAdProbe
import com.qzkt.timetable.data.anime.mergeAnimeFeedPages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import com.qzkt.timetable.data.anime.animeLog
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 搜索结果的状态。
 *
 * 搜索是**独立的一页**，跟「筛选」页签各有一套状态：
 * 搜完回到筛选，筛选原来的内容还在，不会被搜索结果顶掉。
 */
data class AnimeSearchState(
    val query: String = "",
    /** 已加载到第几页；0 = 还没加载。 */
    val page: Int = 0,
    val totalPages: Int = 1,
    val items: List<AnimeItem> = emptyList(),
    /** 按源分组的结果（左侧源列 + 右侧网格要用）。 */
    val searchGroups: List<AnimeSearchGroup> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean get() = error != null || page in 1 until totalPages

    /** 搜索命中的总条数（各源之和）——标题上的「N 条结果」用。 */
    val searchTotal: Int get() = searchGroups.sumOf { it.total }
}

/** 详情页状态。 */
data class AnimeDetailState(
    val loading: Boolean = false,
    val detail: AnimeDetail? = null,
    val error: String? = null,
)

/**
 * 首页「推荐」「排行」和「筛选」三个页签共用的分页状态。
 * 三个页签各自翻页互不干扰。
 */
data class AnimeFeedState(
    /** 已加载到第几页；0 = 还没加载。 */
    val page: Int = 0,
    val totalPages: Int = 1,
    val items: List<AnimeItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /**
     * 还有源可以继续翻页。
     *
     * 全源 feed 的页码是**各源独立**的（有的源 3 页就没了，有的源有几十页），
     * 合并之后没法拿 page / totalPages 判断，所以单独记一个标记。
     */
    val hasMore: Boolean = true,
)

class AnimeViewModel(private val store: AnimeStore) : ViewModel() {

    private val _sourceKey = MutableStateFlow(VideoSources.all.first().key)

    /** 当前选中的影视源 key（源管理页里可以切换）。 */
    val sourceKey: StateFlow<String> = _sourceKey

    private val _customSources = MutableStateFlow<List<CustomAnimeSource>>(emptyList())
    private val _disabledKeys = MutableStateFlow<Set<String>>(emptySet())

    /**
     * 可用源列表 = 内置源（去掉停用的）+ 自定义源（去掉停用的）。
     * 影视页的分类页签、源管理页都读这个。
     */
    val sources: StateFlow<List<AnimeSource>> = combine(_customSources, _disabledKeys) { customs, disabled ->
        VideoSources.all.filter { it.key !in disabled } +
            customs.filter { it.key !in disabled }.map { custom ->
                MacCmsSource(
                    key = custom.key,
                    name = custom.name,
                    baseUrl = custom.baseUrl,
                    // 自定义源不知道分类 id，给一个「全部」：苹果 CMS 不带 t 就是全站最新
                    categories = listOf("全部" to ""),
                )
            }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VideoSources.all.toList())

    val source: AnimeSource
        get() = sources.value.firstOrNull { it.key == _sourceKey.value }
            ?: sources.value.firstOrNull()
            ?: VideoSources.byKey(_sourceKey.value)

    /**
     * 筛选页的分类页签：用 App 自己定的分类规则（见 [AnimeCategories]），不再跟着影视站变。
     */
    val categories: List<Pair<String, String>> get() = AnimeCategories.chips()

    /** 自定义源（源管理页展示 / 删除用），含被停用的。 */
    val customSources: StateFlow<List<CustomAnimeSource>> = _customSources

    /** 被停用的源 key（源管理页开关用）。 */
    val disabledSources: StateFlow<Set<String>> = _disabledKeys
    val filterAiContent: StateFlow<Boolean> = store.filterAiContent
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** 被标记成「带第三方广告」的条目 key（"source:id"）。 */
    val adMarked: StateFlow<Set<String>> = store.adMarked
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** 是否过滤带第三方广告的影视。 */
    val filterAdContent: StateFlow<Boolean> = store.filterAdContent
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** 搜索分组结果：在 loadSearchPage 里算好，onSuccess 写进 state。 */
    private var latestSearchGroups: List<AnimeSearchGroup> = emptyList()

    /** 搜索结果：跟「筛选」页签各有一套状态，搜完回到筛选不会把筛选的内容顶掉。 */
    private val _search = MutableStateFlow(AnimeSearchState())
    val search: StateFlow<AnimeSearchState> = _search

    /**
     * 搜索代数：换关键词时自增。晚到的旧请求（代数不一致）直接丢弃，
     * 否则上一个词的结果会追加进新列表，造成重复 key 闪退。
     */
    private var searchEpoch = 0

    /** 当前搜索请求；换关键词时取消上一个。 */
    private var searchJob: kotlinx.coroutines.Job? = null

    /** 「筛选」页签：全源混排（和推荐 / 排行一样是所有启用源）。 */
    private val _filter = MutableStateFlow(AnimeFeedState())
    val filter: StateFlow<AnimeFeedState> = _filter

    /** 筛选页当前选中的本地分类（key 见 [AnimeCategories]）。 */
    private val _filterCategory = MutableStateFlow(AnimeCategories.ALL_KEY)
    val filterCategory: StateFlow<String> = _filterCategory

    /** 筛选里每个源下一次要请求的页码。 */
    private val filterNextPages = mutableMapOf<String, Int>()

    /** 筛选的代数：换分类时自增，晚到的旧请求直接丢弃。 */
    private var filterEpoch = 0

    /** 筛选页是否已经加载过（源集合变化时据此决定要不要重拉）。 */
    private var filterLoaded = false

    /** 全源搜索里每个源下一次请求的页码；搜索切换时清空。 */
    private var searchNextPages: Map<String, Int> = emptyMap()

    /** 首页「推荐」feed：全部启用源的推荐位混排（banner 也从这里取前几部）。 */
    private val _home = MutableStateFlow(AnimeFeedState())
    val home: StateFlow<AnimeFeedState> = _home

    /** 「排行」feed：各源没有排行接口，用「不限分类的最新更新」代替（全部启用源混排）。 */
    private val _latest = MutableStateFlow(AnimeFeedState())
    val latest: StateFlow<AnimeFeedState> = _latest

    /** 「推荐」里每个源下一次要请求的页码；0 = 该源翻完了。 */
    private val homeNextPages = mutableMapOf<String, Int>()

    /** 「排行」里每个源下一次要请求的页码。 */
    private val latestNextPages = mutableMapOf<String, Int>()

    /**
     * feed 的代数：源集合变了就自增，晚到的旧请求直接丢弃 ——
     * 否则停用某个源之后，它那一批结果还会被追加进推荐列表。
     */
    private var feedEpoch = 0

    private val _detail = MutableStateFlow(AnimeDetailState())
    val detail: StateFlow<AnimeDetailState> = _detail

    val favorites: StateFlow<List<AnimeFavorite>> = store.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _progress = MutableStateFlow<Map<String, AnimeProgress>>(emptyMap())
    val progress: StateFlow<Map<String, AnimeProgress>> = _progress

    /** 搜索历史（最新的在前），影视页搜索框为空时展示。 */
    val searchHistory: StateFlow<List<String>> = store.searchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 详情页点下的那一集，等 QzktApp 跳到播放器页时交给 [com.qzkt.timetable.ui.player.PlayerScreen] 消费。 */
    var pendingPlay: AnimePlayRequest? = null
        private set

    /** 最近一次番剧播放的上下文（含整部番的剧集）。放在 VM 里跨页面存活，
     *  退出播放器再从工具页进来，「选集」里还是这部番。 */
    private val _animeSession = MutableStateFlow<AnimePlayRequest?>(null)
    val animeSession: StateFlow<AnimePlayRequest?> = _animeSession

    init {
        viewModelScope.launch {
            // 切源不再影响任何列表：筛选 / 推荐 / 排行都是全源的
            store.selectedSource.collect { key -> _sourceKey.value = key }
        }
        // 推荐 / 排行取的是**全部启用源**：启用、停用、增删源之后都要重新拉一遍
        viewModelScope.launch {
            var lastKeys: Set<String> = emptySet()
            var reloadJob: kotlinx.coroutines.Job? = null
            sources.collect { list ->
                val keys = list.map { it.key }.toSet()
                if (keys != lastKeys) {
                    lastKeys = keys
                    reloadJob?.cancel()
                    // 稍等一下：自定义源和停用列表是从本地存储读的，
                    // 等它们到齐再拉，免得启动时把推荐页拉两遍
                    reloadJob = viewModelScope.launch {
                        kotlinx.coroutines.delay(300)
                        resetFeeds()
                        // 筛选页也是全源的：源集合变了要重来一遍（还没打开过就不拉）
                        resetFilterFeed(reload = filterLoaded)
                    }
                }
            }
        }
        viewModelScope.launch { store.progress.collect { _progress.value = it } }
        viewModelScope.launch { store.customSources.collect { _customSources.value = it } }
        viewModelScope.launch { store.disabledSources.collect { _disabledKeys.value = it } }
        // 当前源被停用 / 删掉时，回退到第一个可用源
        viewModelScope.launch {
            sources.collect { list ->
                if (list.isNotEmpty() && list.none { it.key == _sourceKey.value }) {
                    store.selectSource(list.first().key)
                }
            }
        }
    }

    /**
     * 选一个本地分类（筛选页签的 chips）。
     *
     * 筛选是全源的，所以换分类等于整页重来：清掉各源的页码和已加载的条目再拉一遍。
     */
    fun selectCategory(categoryKey: String) {
        if (_filterCategory.value == categoryKey && _filter.value.items.isNotEmpty()) return
        _filterCategory.value = categoryKey
        resetFilterFeed(reload = true)
    }

    /** 筛选页签第一次打开时才加载，省一次启动请求。 */
    fun ensureFilterLoaded() {
        if (!filterLoaded && !_filter.value.loading && _filter.value.error == null) loadMoreFilter()
    }

    /**
     * 筛选页触底翻页：**全部启用源**。
     *
     * 每个源从自己的「全部」流里往后翻，命中 App 本地分类的条目才留下，
     * 合并去重后一起显示 —— 和推荐 / 排行是同一套全源机制。
     */
    fun loadMoreFilter() {
        filterLoaded = true
        val categoryKey = _filterCategory.value
        loadFeed(_filter, filterNextPages, { filterEpoch }) { src, page ->
            fetchAnimeCategoryPage(src, categoryKey, page)
        }
    }

    /** 筛选重来一遍：清空条目和各源页码（源集合变了、或换了分类时用）。 */
    private fun resetFilterFeed(reload: Boolean) {
        filterEpoch++
        filterNextPages.clear()
        _filter.value = AnimeFeedState()
        if (reload) loadMoreFilter()
    }

    /** 并发搜索所有已启用源；结果按「源 + id」去重，各源独立翻页。 */
    fun search(keyword: String) {
        val query = keyword.trim()
        if (query.isEmpty()) return
        animeLog("INFO", "搜索「" + query + "」", null)
        viewModelScope.launch { store.addSearchHistory(query) }
        searchNextPages = emptyMap()
        _search.value = AnimeSearchState(query = query)
        loadSearchPage(reset = true)
    }

    fun clearSearchHistory() {
        viewModelScope.launch { store.clearSearchHistory() }
    }

    /** 清空搜索：回到「还没搜」的状态（搜索历史照旧留着）。 */
    fun clearSearch() {
        searchEpoch++
        searchJob?.cancel()
        searchNextPages = emptyMap()
        _search.value = AnimeSearchState()
    }

    /**
     * 源管理页切换影视源：写本地。
     *
     * 切源不再重置任何列表 —— 筛选 / 推荐 / 排行都是全源的，本来就不跟着当前源变。
     * 当前源只影响「打开详情时没指定来源用哪个源」这个兜底。
     */
    fun selectSource(key: String) {
        if (key == _sourceKey.value) return
        viewModelScope.launch { store.selectSource(key) }
    }

    /** 启用 / 停用某个源（停用的源不在影视页出现）。 */
    fun setSourceEnabled(key: String, enabled: Boolean) {
        viewModelScope.launch { store.setSourceEnabled(key, enabled) }
    }

    fun setAiContentFilterEnabled(enabled: Boolean) {
        viewModelScope.launch { store.setAiContentFilterEnabled(enabled) }
    }

    fun setAdContentFilterEnabled(enabled: Boolean) {
        viewModelScope.launch { store.setAdContentFilterEnabled(enabled) }
    }

    /** 标记「这条带第三方广告」—— 之后它不会再出现在列表里。 */
    fun markAd(source: String, id: String) {
        viewModelScope.launch { store.setAdMarked(source + ":" + id, true) }
    }

    /** 取消标记（探测误判时用）。 */
    fun unmarkAd(source: String, id: String) {
        viewModelScope.launch { store.setAdMarked(source + ":" + id, false) }
    }

    /** 添加自定义采集站。返回错误信息，null = 成功。 */
    fun addCustomSource(name: String, baseUrl: String): String? {
        val cleanName = name.trim()
        val cleanUrl = normalizeCustomSourceUrl(baseUrl) ?: return "请输入有效的 API 地址"
        if (cleanName.isEmpty()) return "请输入源名称"
        viewModelScope.launch { store.addCustomSource(CustomAnimeSource(cleanName, cleanUrl)) }
        return null
    }

    fun removeCustomSource(baseUrl: String) {
        viewModelScope.launch { store.removeCustomSource(baseUrl) }
    }

    /** 搜索触底加载下一页。 */
    fun loadMoreSearch() {
        val state = _search.value
        if (state.loading || !state.hasMore) return
        loadSearchPage(reset = false)
    }

    /**
     * 加载搜索结果。
     *
     * 搜索是独立的一套状态，跟「筛选」页签互不干扰 —— 搜完切回筛选，筛选的内容还在。
     */
    private fun loadSearchPage(reset: Boolean) {
        if (_search.value.loading) return
        val state = _search.value
        val targetPage = if (reset) 1 else state.page + 1
        if (reset) {
            searchEpoch++
            searchJob?.cancel()
            searchNextPages = emptyMap()
        }
        val epoch = searchEpoch
        _search.update { it.copy(loading = true, error = null) }
        searchJob = viewModelScope.launch {
            runCatching {
                val targets = sources.value
                val batch = searchAllAnimeSources(targets, state.query, searchNextPages)
                if (epoch != searchEpoch) return@launch
                searchNextPages = batch.nextPages
                // 分组结果要带出 when 分支（onSuccess 只拿到 AnimePage）
                if (reset) {
                    latestSearchGroups = batch.grouped
                } else {
                    // 翻页时合并：同一个源的新条目接在后面，别把已有的挤掉
                    latestSearchGroups = mergeSearchGroups(latestSearchGroups, batch.grouped)
                }
                batch.failures.forEach { (key, error) ->
                    animeLog("WARN", "全源搜索中「" + key + "」失败，已保留其他源结果", error)
                }
                if (batch.failures.size == targets.size) {
                    error("所有影视源搜索失败：" + batch.failures.values.first().message)
                }
                batch.asPage()
            }.onSuccess { page ->
                // 期间又换了关键词：这次结果已经过期，丢掉
                if (epoch != searchEpoch) return@launch
                _search.update {
                    it.copy(
                        page = page.page,
                        totalPages = page.totalPages,
                        items = if (reset) {
                            AnimeItemList.distinct(page.items)
                        } else {
                            AnimeItemList.merge(it.items, page.items)
                        },
                        searchGroups = latestSearchGroups,
                        loading = false,
                    )
                }
            }.onFailure { e ->
                if (epoch != searchEpoch) return@launch
                animeLog("ERROR", "搜索加载失败", e)
                _search.update { it.copy(loading = false, error = e.message ?: e.toString()) }
            }
        }
    }

    /**
     * 首页「推荐」触底翻页 —— **全部启用源**。
     *
     * 每个源用它自己的第一个分类（站点的推荐位），合并去重后一起显示。
     */
    fun loadMoreHome() {
        loadFeed(_home, homeNextPages, { feedEpoch }) { src, page ->
            fetchAnimeSourcePage(src, src.categories.firstOrNull()?.second ?: "", page)
        }
    }

    /** 「排行」页签第一次打开时才加载，省一次启动请求。 */
    fun ensureLatestLoaded() {
        val s = _latest.value
        if (s.items.isEmpty() && !s.loading && s.error == null) loadMoreLatest()
    }

    /** 「排行」触底翻页 —— 同样是全部启用源。 */
    fun loadMoreLatest() {
        loadFeed(_latest, latestNextPages, { feedEpoch }) { src, page ->
            // 空分类 = 不限分类 = 全站最新（不认空分类的源由数据层退回第一个分类）
            fetchAnimeSourcePage(src, "", page)
        }
    }

    /** 源集合变了：清空推荐 / 排行重新拉。 */
    private fun resetFeeds() {
        feedEpoch++
        homeNextPages.clear()
        latestNextPages.clear()
        _home.value = AnimeFeedState()
        _latest.value = AnimeFeedState()
        loadMoreHome()
    }

    /**
     * 全源 feed：每个源自己一个协程，谁先回来谁先显示。
     *
     * 不用「等所有源都回来再一起显示」：内置源有十来个，慢的那一个会把整页拖到十几秒
     * 才出内容。某个源失败只记日志，不影响其他源的结果；全都失败才报错给用户。
     *
     * 每个源独立翻页：失败的源保留页码下次重试，翻完的源记 0。
     */
    private fun loadFeed(
        feed: MutableStateFlow<AnimeFeedState>,
        nextPages: MutableMap<String, Int>,
        /** 这套 feed 当前的代数：变了就说明结果过期，丢掉。 */
        epochOf: () -> Int,
        fetch: suspend (AnimeSource, Int) -> AnimeFeedSourceResult,
    ) {
        val targets = sources.value.filter { (nextPages[it.key] ?: 1) > 0 }
        if (targets.isEmpty()) {
            feed.update { it.copy(loading = false, hasMore = false) }
            return
        }
        val epoch = epochOf()
        feed.update { it.copy(loading = true, error = null) }
        var failed = 0
        var pending = targets.size
        targets.forEach { src ->
            viewModelScope.launch {
                val pageNo = nextPages[src.key] ?: 1
                when (val result = fetch(src, pageNo)) {
                    is AnimeFeedSourceResult.Success -> {
                        if (epoch != epochOf()) return@launch
                        // 页码更新与去重都交给数据层那套（各源独立翻页）
                        val merged = mergeAnimeFeedPages(listOf(result), nextPages)
                        nextPages.clear()
                        nextPages.putAll(merged.nextPages)
                        feed.update { state ->
                            state.copy(
                                items = AnimeItemList.merge(state.items, merged.items),
                                page = maxOf(state.page, result.page.page),
                                totalPages = maxOf(state.totalPages, result.page.totalPages),
                            )
                        }
                    }
                    is AnimeFeedSourceResult.Failure -> {
                        if (epoch != epochOf()) return@launch
                        failed++
                        animeLog("WARN", "源「" + src.name + "」取数据失败，已保留其他源结果", result.error)
                    }
                }
                pending--
                if (epoch == epochOf() && pending == 0) {
                    feed.update { state ->
                        state.copy(
                            loading = false,
                            hasMore = nextPages.values.any { page -> page > 0 },
                            error = if (failed == targets.size) {
                                "所有影视源都取不到数据，请检查网络，或在「源管理」里换个源"
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
    }

    fun openDetail(id: String, sourceKey: String? = null) {
        val currentDetail = _detail.value.detail
        if (_detail.value.loading ||
            (currentDetail?.id == id && (sourceKey == null || currentDetail.source == sourceKey))
        ) return
        animeLog("INFO", "打开详情 id=" + id + (sourceKey?.let { key -> " 源=" + key } ?: ""), null)
        val target = sourceKey?.let { key ->
            sources.value.firstOrNull { it.key == key }
                ?: _customSources.value.firstOrNull { it.key == key }?.let { custom ->
                    MacCmsSource(
                        key = custom.key,
                        name = custom.name,
                        baseUrl = custom.baseUrl,
                        categories = listOf("全部" to ""),
                    )
                }
                ?: VideoSources.byKey(key).takeIf { it.key == key }
        } ?: source
        _detail.value = AnimeDetailState(loading = true)
        viewModelScope.launch {
            runCatching { target.detail(id) }
                .onSuccess { detail ->
                    _detail.value = AnimeDetailState(detail = detail)
                    probeAd(detail)
                }
                .onFailure { e ->
                    animeLog("ERROR", "详情加载失败", e)
                    _detail.value = AnimeDetailState(error = e.message ?: e.toString())
                }
        }
    }

    /**
     * 打开详情后顺手探一次播放流。
     *
     * manifest 里带 SCTE-35 广告标记（CUE-OUT / DATERANGE 等）的片子，
     * 说明正片里插了第三方广告 —— 记下来，列表里就不再见它了。
     */
    private fun probeAd(detail: AnimeDetail) {
        val url = detail.episodes.firstOrNull()?.url ?: return
        viewModelScope.launch {
            if (!AnimeAdProbe.urlHasAd(url)) return@launch
            animeLog("INFO", "「" + detail.name + "」的播放流带广告标记，已标记", null)
            markAd(detail.source, detail.id)
        }
    }

    fun toggleFavorite(item: AnimeFavorite) {
        viewModelScope.launch { store.toggleFavorite(item) }
    }

    /** 设置页「存储管理」里清空追番。 */
    fun clearFavorites() {
        viewModelScope.launch { store.clearFavorites() }
    }

    fun clearWatchHistory() {
        viewModelScope.launch { store.clearProgress() }
    }

    /** 点下一集：记进度 + 准备播放请求（带整部番的剧集，播放器页里可以直接选集）。 */
    fun requestPlay(detail: AnimeDetail, episodeIndex: Int) {
        val episode = detail.episodes.getOrNull(episodeIndex) ?: return
        viewModelScope.launch {
            store.saveProgress(
                AnimeProgress(
                    source = detail.source,
                    id = detail.id,
                    name = detail.name,
                    pic = detail.pic,
                    episodeIndex = episodeIndex,
                    episodeLabel = episode.label,
                    episodeCount = detail.episodes.size,
                    updatedAt = System.currentTimeMillis(),
                    playFrom = detail.playFrom,
                ),
            )
        }
        val request = AnimePlayRequest(
            url = episode.url,
            title = "${detail.name} · ${episode.label}",
            source = detail.source,
            id = detail.id,
            name = detail.name,
            episodes = detail.episodes,
            currentIndex = episodeIndex,
            description = detail.content.ifBlank { null },
            pic = detail.pic,
            playFrom = detail.playFrom.ifBlank { null },
        )
        _animeSession.value = request
        pendingPlay = request
    }

    /** 上次把播放位置写盘的时间（节流用：每 5 秒最多一次）。 */
    private var lastTickSavedAt = 0L

    /**
     * 播放位置回调：把「看到第几秒 / 这一集多长」记进进度，历史页才能显示断点和时长。
     *
     * **节流 5 秒**：播放器每秒都会调进来，每次都写 DataStore 会让主线程外的 IO 很吵。
     */
    fun onProgressTick(positionMs: Long, durationMs: Long) {
        val session = _animeSession.value ?: return
        if (session.id.isBlank()) return
        val now = System.currentTimeMillis()
        if (now - lastTickSavedAt < 5_000) return
        lastTickSavedAt = now
        val label = session.episodes.getOrNull(session.currentIndex)?.label
            ?: session.title.substringAfter(" · ", "")
        viewModelScope.launch {
            store.saveProgress(
                AnimeProgress(
                    source = session.source,
                    id = session.id,
                    name = session.name,
                    pic = session.pic.orEmpty(),
                    episodeIndex = session.currentIndex,
                    episodeLabel = label,
                    episodeCount = session.episodes.size,
                    updatedAt = now,
                    positionMs = positionMs.coerceAtLeast(0),
                    durationMs = durationMs.coerceAtLeast(0),
                    playFrom = session.playFrom.orEmpty(),
                ),
            )
        }
    }

    /** 播放器页里换集：更新会话（选集列表的当前位置）并记进度。 */
    fun switchEpisode(request: AnimePlayRequest) {
        _animeSession.value = request
        val label = request.episodes.getOrNull(request.currentIndex)?.label ?: return
        viewModelScope.launch {
            store.saveProgress(
                AnimeProgress(
                    source = request.source,
                    id = request.id,
                    name = request.name,
                    pic = request.pic.orEmpty(),
                    episodeIndex = request.currentIndex,
                    episodeLabel = label,
                    episodeCount = request.episodes.size,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    /** 解析页：解析出来的地址交给播放器。没有剧集列表，清掉旧会话避免「选集」串台。 */
    fun playResolved(request: AnimePlayRequest) {
        _animeSession.value = null
        pendingPlay = request
    }

    /** 播放器页取走播放请求。 */
    fun consumePlayRequest(): AnimePlayRequest? = pendingPlay.also { pendingPlay = null }

    companion object {
        /** 进度表里的 key。 */
        fun progressKey(source: String, id: String) = "$source:$id"
    }
}

class AnimeViewModelFactory(private val store: AnimeStore) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AnimeViewModel(store) as T
}

/**
 * 规范化自定义源的 API 地址：补协议、去查询参数和尾斜杠；
 * 用户直接粘贴完整采集地址（…/api.php/provide/vod）时剥掉后缀，只留站点根地址。
 * 返回 null = 输入没法用。
 */
internal fun normalizeCustomSourceUrl(input: String): String? {
    var s = input.trim()
    if (s.isEmpty()) return null
    if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
        s = "https://$s"
    }
    s = s.substringBefore('?').trimEnd('/')
    val marker = s.indexOf("/api.php", startIndex = 9)
    if (marker > 0) s = s.substring(0, marker)
    val host = s.removePrefix("https://").removePrefix("http://").substringBefore('/')
    if (host.isEmpty() || !host.contains('.')) return null
    return s

}

/** 翻页时把新一批分组并进已有分组：同源合并去重，新源追加在后面。 */
private fun mergeSearchGroups(
    existing: List<AnimeSearchGroup>,
    incoming: List<AnimeSearchGroup>,
): List<AnimeSearchGroup> {
    if (incoming.isEmpty()) return existing
    val merged = existing.toMutableList()
    incoming.forEach { group ->
        val at = merged.indexOfFirst { it.key == group.key }
        if (at >= 0) {
            val old = merged[at]
            merged[at] = old.copy(items = AnimeItemList.merge(old.items, group.items))
        } else {
            merged += group
        }
    }
    return merged
}
