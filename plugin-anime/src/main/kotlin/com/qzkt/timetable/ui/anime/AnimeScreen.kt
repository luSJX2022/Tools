package com.qzkt.timetable.ui.anime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.text.style.TextAlign
import com.qzkt.timetable.data.anime.AnimeSearchGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.qzkt.timetable.data.anime.AnimeCategories
import com.qzkt.timetable.data.anime.AnimeAdFilter
import com.qzkt.timetable.data.anime.AnimeFavorite
import com.qzkt.timetable.data.anime.AnimeItem
import com.qzkt.timetable.data.anime.AnimeProgress
import com.qzkt.timetable.ui.player.VideoDownloadManager
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.common.FloatingTabItem
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.LiquidGlassCard
import com.qzkt.timetable.ui.common.glassSurface
import com.qzkt.timetable.ui.common.liquidSurfaceTint
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 影视中心的页签。
 *
 * [inBottomBar] 决定它出不出现底部导航：观看历史只留右上角那个入口，
 * 底栏放 4 项更宽松（5 项时字号和点击区都挤）。
 */
private enum class AnimeTab(val label: String, val inBottomBar: Boolean) {
    HOME("推荐", true),
    FILTER("筛选", true),
    FAVORITES("收藏", true),
    RANK("排行", true),
    SETTINGS("设置", true),
    HISTORY("历史", false),
    SEARCH("搜索", false),
}

/** 底栏实际显示的页签（顺序即显示顺序）。 */
private val ANIME_BOTTOM_TABS = AnimeTab.entries.filter { it.inBottomBar }

private fun AnimeTab.icon(): ImageVector = when (this) {
    AnimeTab.HOME -> GlassIcons.Home
    AnimeTab.FILTER -> GlassIcons.Tune
    AnimeTab.FAVORITES -> GlassIcons.Bookmark
    AnimeTab.RANK -> GlassIcons.EmojiEvents
    AnimeTab.SETTINGS -> GlassIcons.Settings
    AnimeTab.HISTORY -> GlassIcons.History
    AnimeTab.SEARCH -> GlassIcons.Search
}

/** 底栏用的页签清单。 */
private val ANIME_TABS = ANIME_BOTTOM_TABS.map { FloatingTabItem(it.label, it.icon()) }

/** 顶栏副标题：当前页签名的更详细说法。 */
private fun tabLabel(tab: AnimeTab): String = when (tab) {
    AnimeTab.HOME -> "推荐 · 热门与最近更新"
    AnimeTab.FILTER -> "筛选 · 全部分类，全部资源站"
    AnimeTab.FAVORITES -> "收藏 · 我的片单"
    AnimeTab.RANK -> "排行 · 最近更新"
    AnimeTab.SETTINGS -> "设置 · 播放与影视源"
    AnimeTab.HISTORY -> "观看历史"
    AnimeTab.SEARCH -> "搜索 · 全部资源站"
}

/* ---------------- 排版基线：全部取自设计令牌，避免各处 padding 不一致 ---------------- */
private val PagePadding = UiTokens.spaceMd
private val GridGapH = UiTokens.spaceSm
private val GridGapV = UiTokens.spaceMd

/** 海报卡圆角（令牌 12dp）。 */
private val PosterShape = AbsoluteRoundedCornerShape(UiTokens.radiusSm)

/** 轮播图圆角（令牌 20dp）。 */
private val BannerShape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)
/**
 * 各网格统一的留白。
 *
 * 底部再加一段给悬浮底栏让位：底栏浮在内容之上，内容要从它底下穿过去，
 * 所以这段留白必须加在**滚动内容**里，不能加在容器上。
 */
@Composable
private fun gridPadding(): PaddingValues = PaddingValues(
    start = PagePadding,
    end = PagePadding,
    top = 8.dp,
    bottom = 8.dp + floatingTabBarBottomInset(),
)

/**
 * 影视中心：首页推荐（banner + 观看历史 + 推荐网格）、筛选搜索、收藏、排行，共四个底部页签，
 * 底部悬浮液态玻璃导航条。内容衬在 [LiquidGlassBackdrop] 上。
 *
 * 观看历史**不进底栏**，只从右上角那个时钟图标进 —— 底栏放 4 项更宽松。
 * 顶部固定是：返回 + 搜索 / 历史 / 更多。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AnimeScreen(
    viewModel: AnimeViewModel,
    onBack: () -> Unit,
    onOpenDetail: (id: String) -> Unit,
    onManageSources: () -> Unit,
    /** 「自动连播」：设置在影视自己的设置页里，存 AppSettings。 */
    autoPlayNext: Boolean = true,
    onAutoPlayNextChange: (Boolean) -> Unit = {},
) {
    val filterState by viewModel.filter.collectAsStateWithLifecycle()
    val filterCategory by viewModel.filterCategory.collectAsStateWithLifecycle()
    val searchState by viewModel.search.collectAsStateWithLifecycle()
    val homeFeed by viewModel.home.collectAsStateWithLifecycle()
    val latestFeed by viewModel.latest.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val filterAiContent by viewModel.filterAiContent.collectAsStateWithLifecycle()
    val filterAdContent by viewModel.filterAdContent.collectAsStateWithLifecycle()
    val adMarked by viewModel.adMarked.collectAsStateWithLifecycle()
    // 源 key → 源名：推荐 / 排行是全源混排，卡片上要标出这条来自哪个站
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    val sourceNames = remember(sources) { sources.associate { it.key to it.name } }
    val keyboard = LocalSoftwareKeyboardController.current
    var queryInput by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(AnimeTab.HOME) }

    // 排行 / 筛选页签第一次打开时才发请求
    LaunchedEffect(tab) {
        if (tab == AnimeTab.RANK) viewModel.ensureLatestLoaded()
        if (tab == AnimeTab.FILTER) viewModel.ensureFilterLoaded()
    }

    Box(Modifier.fillMaxSize()) {
        AnimeScaffoldContent(
            viewModel = viewModel,
            filterState = filterState,
            filterCategory = filterCategory,
            searchState = searchState,
            homeFeed = homeFeed,
            latestFeed = latestFeed,
            favorites = favorites,
            searchHistory = searchHistory,
            progress = progress,
            filterAiContent = filterAiContent,
            filterAdContent = filterAdContent,
            adMarked = adMarked,
            sourceNames = sourceNames,
            queryInput = queryInput,
            onQueryChange = { queryInput = it },
            tab = tab,
            onTabChange = { tab = it },
            onManageSources = onManageSources,
            autoPlayNext = autoPlayNext,
            onAutoPlayNextChange = onAutoPlayNextChange,
            onBack = onBack,
            onOpenDetail = onOpenDetail,
        )
    }
}

/** 顶栏 + 页签内容 + 悬浮底栏；Scaffold 全透明，底下垫着液态玻璃背景。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnimeScaffoldContent(
    viewModel: AnimeViewModel,
    filterState: AnimeFeedState,
    filterCategory: String,
    searchState: AnimeSearchState,
    homeFeed: AnimeFeedState,
    latestFeed: AnimeFeedState,
    favorites: List<AnimeFavorite>,
    searchHistory: List<String>,
    progress: Map<String, AnimeProgress>,
    filterAiContent: Boolean,
    /** 是否过滤带第三方广告的影视。 */
    filterAdContent: Boolean,
    /** 被标记成带广告的条目 key。 */
    adMarked: Set<String>,
    /** 源 key → 源名（推荐 / 排行的卡片角标）。 */
    sourceNames: Map<String, String>,
    queryInput: String,
    onQueryChange: (String) -> Unit,
    tab: AnimeTab,
    onTabChange: (AnimeTab) -> Unit,
    onManageSources: () -> Unit,
    autoPlayNext: Boolean,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenDetail: (id: String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            GlassTopBar(
                masked = false,
                title = "影视中心",
                subtitle = tabLabel(tab),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { onTabChange(AnimeTab.SEARCH) }) {
                        Icon(GlassIcons.Search, contentDescription = "搜索")
                    }
                    IconButton(onClick = { onTabChange(AnimeTab.HISTORY) }) {
                        Icon(GlassIcons.History, contentDescription = "观看历史")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 底部不垫：悬浮底栏浮在内容之上，内容要能滚到胶囊底下
                .padding(top = padding.calculateTopPadding()),
        ) {
            Box(Modifier.fillMaxSize()) {
                when (tab) {
                    AnimeTab.HOME -> HomeTab(
                        feed = homeFeed,
                        favorites = favorites,
                        progress = progress,
                        filterAiContent = filterAiContent,
                        filterAdContent = filterAdContent,
                        adMarked = adMarked,
                        sourceNames = sourceNames,
                        // 推荐是全源混排：点哪条就用那条自己的源打开详情
                        onOpenDetail = { item ->
                            viewModel.openDetail(item.id, item.source)
                            onOpenDetail(item.id)
                        },
                        onOpenProgress = { item ->
                            viewModel.openDetail(item.id, item.source)
                            onOpenDetail(item.id)
                        },
                        onLoadMore = { viewModel.loadMoreHome() },
                    )

                    AnimeTab.FILTER -> FilterTab(
                        viewModel = viewModel,
                        feed = filterState,
                        categoryKey = filterCategory,
                        filterAiContent = filterAiContent,
                        filterAdContent = filterAdContent,
                        adMarked = adMarked,
                        sourceNames = sourceNames,
                        onOpenDetail = onOpenDetail,
                    )

                    AnimeTab.SEARCH -> SearchTab(
                        viewModel = viewModel,
                        searchState = searchState,
                        searchHistory = searchHistory,
                        queryInput = queryInput,
                        onQueryChange = onQueryChange,
                        keyboard = keyboard,
                        filterAiContent = filterAiContent,
                        filterAdContent = filterAdContent,
                        adMarked = adMarked,
                        sourceNames = sourceNames,
                        onOpenDetail = onOpenDetail,
                    )

                    AnimeTab.FAVORITES -> FavoritesGrid(
                        favorites = favorites,
                        progress = progress,
                        onOpenDetail = onOpenDetail,
                    )

                    AnimeTab.RANK -> RankTab(
                        feed = latestFeed,
                        filterAiContent = filterAiContent,
                        filterAdContent = filterAdContent,
                        adMarked = adMarked,
                        sourceNames = sourceNames,
                        // 排行是全源混排：点哪条就用那条自己的源打开详情
                        onOpenDetail = { item ->
                            viewModel.openDetail(item.id, item.source)
                            onOpenDetail(item.id)
                        },
                        onLoadMore = { viewModel.loadMoreLatest() },
                    )

                    AnimeTab.SETTINGS -> AnimeSettingsTab(
                        viewModel = viewModel,
                        favoriteCount = favorites.size,
                        autoPlayNext = autoPlayNext,
                        onAutoPlayNextChange = onAutoPlayNextChange,
                        onManageSources = onManageSources,
                    )

                    AnimeTab.HISTORY -> HistoryGrid(
                        progress = progress,
                        favorites = favorites,
                        onOpenDetail = { item ->
                            viewModel.openDetail(item.id, item.source)
                            onOpenDetail(item.id)
                        },
                        onClearHistory = viewModel::clearWatchHistory,
                    )
                }
            }

            FloatingTabBar(
                items = ANIME_TABS,
                // 停在「历史」时底栏没有对应项（-1 表示全不选中），点一项就离开
                selectedIndex = ANIME_BOTTOM_TABS.indexOf(tab),
                onSelect = { onTabChange(ANIME_BOTTOM_TABS[it]) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * 首页「推荐」：轮播 banner、合规提示条、观看历史横滑、推荐网格一个 LazyVerticalGrid 串到底，
 * 翻页逻辑跟筛选页一致（触底前 6 项预取）。
 */
@Composable
private fun HomeTab(
    feed: AnimeFeedState,
    favorites: List<AnimeFavorite>,
    progress: Map<String, AnimeProgress>,
    filterAiContent: Boolean,
    /** 是否过滤带第三方广告的影视。 */
    filterAdContent: Boolean,
    /** 被标记成带广告的条目 key。 */
    adMarked: Set<String>,
    /** 源 key → 源名（卡片角标用；推荐是全源混排，得标出每条来自哪个站）。 */
    sourceNames: Map<String, String>,
    onOpenDetail: (item: AnimeItem) -> Unit,
    onOpenProgress: (AnimeProgress) -> Unit,
    onLoadMore: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    val visibleItems = remember(feed.items, filterAiContent, filterAdContent, adMarked) {
        AnimeAdFilter.visible(feed.items, filterAiContent, filterAdContent, adMarked)
    }

    LaunchedEffect(gridState, feed, visibleItems) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                val total = gridState.layoutInfo.totalItemsCount
                if (!feed.loading && feed.hasMore && visibleItems.isNotEmpty() && last >= total - 6) {
                    onLoadMore()
                }
            }
    }

    // 首页「观看历史」展示最近播放过的作品，不要求先收藏。
    val favoriteByKey = favorites.associateBy { AnimeViewModel.progressKey(it.source, it.id) }
    val continueWatching = progress.values
        .sortedByDescending { it.updatedAt }
        .take(12)
    // 横滑卡片宽度 = 下面 3 列网格的单格宽度，左右和纵向网格对齐
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val historyCardWidth = (screenWidth - PagePadding * 2 - GridGapH * 2) / 3

    var noticeVisible by rememberSaveable { mutableStateOf(true) }

    when {
        visibleItems.isEmpty() && feed.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassLoadingState(message = "正在加载推荐…")
        }
        visibleItems.isEmpty() && feed.error != null -> ErrorHint(
            message = feed.error,
            onRetry = onLoadMore,
        )
        visibleItems.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = UiTokens.spaceXl),
            contentAlignment = Alignment.Center,
        ) {
            GlassEmptyState(
                icon = GlassIcons.Movie,
                title = if ((filterAiContent || filterAdContent) && feed.items.isNotEmpty()) {
                    "本页内容被过滤规则隐藏"
                } else {
                    "暂时没有内容"
                },
                message = if ((filterAiContent || filterAdContent) && feed.items.isNotEmpty()) {
                    "关掉「过滤 AI 影视」「过滤第三方广告」就能看到全部内容"
                } else {
                    "换个资源站试试"
                },
                action = if (filterAiContent && feed.hasMore) {
                    { TextButton(onClick = onLoadMore) { Text("继续筛选后续内容") } }
                } else {
                    null
                },
            )
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            contentPadding = gridPadding(),
            horizontalArrangement = Arrangement.spacedBy(GridGapH),
            verticalArrangement = Arrangement.spacedBy(GridGapV),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "banner", span = { GridItemSpan(3) }) {
                BannerPager(items = visibleItems.take(5), onOpenDetail = onOpenDetail)
            }
            if (noticeVisible) {
                item(key = "notice", span = { GridItemSpan(3) }) {
                    NoticeBar(onClose = { noticeVisible = false })
                }
            }
            if (continueWatching.isNotEmpty()) {
                item(key = "history_title", span = { GridItemSpan(3) }) {
                    SectionHeader("观看历史")
                }
                item(key = "history_row", span = { GridItemSpan(3) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(GridGapH)) {
                        items(continueWatching, key = { it.source + it.id }) { item ->
                            val favorite = favoriteByKey[AnimeViewModel.progressKey(item.source, item.id)]
                            ContinueCard(
                                name = item.name.ifBlank { favorite?.name ?: "影视记录" },
                                pic = item.pic.ifBlank { favorite?.pic.orEmpty() },
                                progressLabel = item.episodeLabel,
                                onClick = { onOpenProgress(item) },
                                width = historyCardWidth,
                            )
                        }
                    }
                }
            }
            item(key = "recommend_title", span = { GridItemSpan(3) }) {
                SectionHeader("推荐")
            }
            items(visibleItems, key = { it.source + it.id }) { item ->
                PosterCard(
                    name = item.name,
                    pic = item.pic,
                    remark = item.remark.takeIf { it.isNotBlank() },
                    // 全源混排，角标标出这条来自哪个站（同名片子才分得清）
                    sourceLabel = sourceNames[item.source],
                    onClick = { onOpenDetail(item) },
                )
            }
            if (feed.loading && feed.items.isNotEmpty()) {
                item(key = "loading_more", span = { GridItemSpan(3) }) {
                    LoadingMoreBar()
                }
            }
        }
    }
}

/** 「排行」= 不限分类的最新更新（接口没有真排行，见 AnimeViewModel.fetchLatest）。 */
@Composable
private fun RankTab(
    feed: AnimeFeedState,
    filterAiContent: Boolean,
    /** 是否过滤带第三方广告的影视。 */
    filterAdContent: Boolean,
    /** 被标记成带广告的条目 key。 */
    adMarked: Set<String>,
    /** 源 key → 源名（卡片角标用；排行是全源混排）。 */
    sourceNames: Map<String, String>,
    onOpenDetail: (item: AnimeItem) -> Unit,
    onLoadMore: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    val visibleItems = remember(feed.items, filterAiContent, filterAdContent, adMarked) {
        AnimeAdFilter.visible(feed.items, filterAiContent, filterAdContent, adMarked)
    }

    LaunchedEffect(gridState, feed, visibleItems) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                val total = gridState.layoutInfo.totalItemsCount
                if (!feed.loading && feed.hasMore && visibleItems.isNotEmpty() && last >= total - 6) {
                    onLoadMore()
                }
            }
    }

    when {
        visibleItems.isEmpty() && feed.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassLoadingState(message = "正在加载排行…")
        }
        visibleItems.isEmpty() && feed.error != null -> ErrorHint(message = feed.error, onRetry = onLoadMore)
        visibleItems.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = UiTokens.spaceXl),
            contentAlignment = Alignment.Center,
        ) {
            GlassEmptyState(
                icon = GlassIcons.EmojiEvents,
                title = if ((filterAiContent || filterAdContent) && feed.items.isNotEmpty()) {
                    "本页内容被过滤规则隐藏"
                } else {
                    "暂时没有内容"
                },
                message = if ((filterAiContent || filterAdContent) && feed.items.isNotEmpty()) {
                    "关掉「过滤 AI 影视」「过滤第三方广告」就能看到全部内容"
                } else {
                    "过一会儿再看看"
                },
                action = if (filterAiContent && feed.hasMore) {
                    { TextButton(onClick = onLoadMore) { Text("继续筛选后续内容") } }
                } else {
                    null
                },
            )
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            contentPadding = gridPadding(),
            horizontalArrangement = Arrangement.spacedBy(GridGapH),
            verticalArrangement = Arrangement.spacedBy(GridGapV),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "rank_title", span = { GridItemSpan(3) }) {
                SectionHeader("排行 · 最近更新")
            }
            items(visibleItems, key = { it.source + it.id }) { item ->
                PosterCard(
                    name = item.name,
                    pic = item.pic,
                    remark = item.remark.takeIf { it.isNotBlank() },
                    // 全源混排，角标标出这条来自哪个站（同名片子才分得清）
                    sourceLabel = sourceNames[item.source],
                    onClick = { onOpenDetail(item) },
                )
            }
            if (feed.loading && feed.items.isNotEmpty()) {
                item(key = "loading_more", span = { GridItemSpan(3) }) {
                    LoadingMoreBar()
                }
            }
        }
    }
}

/**
 * 筛选页签：分类 chips + 全源网格。
 *
 * 筛选是**全源**的（和推荐 / 排行一样取所有启用源），按 App 自己的分类规则筛。
 * 搜索不在这里 —— 右上角放大镜进独立的搜索页，两边各有一套状态，
 * 搜完切回来筛选的内容还在，不会被搜索结果顶掉。
 */
@Composable
private fun FilterTab(
    viewModel: AnimeViewModel,
    feed: AnimeFeedState,
    categoryKey: String,
    filterAiContent: Boolean,
    /** 是否过滤带第三方广告的影视。 */
    filterAdContent: Boolean,
    /** 被标记成带广告的条目 key。 */
    adMarked: Set<String>,
    /** 源 key → 源名（卡片角标）。 */
    sourceNames: Map<String, String>,
    onOpenDetail: (id: String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = PagePadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            viewModel.categories.forEach { (label, id) ->
                FilterChip(
                    selected = categoryKey == id,
                    onClick = { viewModel.selectCategory(id) },
                    label = { Text(label, fontSize = 13.sp) },
                )
            }
        }

        FilterGrid(
            feed = feed,
            categoryKey = categoryKey,
            filterAiContent = filterAiContent,
            filterAdContent = filterAdContent,
            adMarked = adMarked,
            sourceNames = sourceNames,
            onOpenDetail = { item ->
                viewModel.openDetail(item.id, item.source)
                onOpenDetail(item.id)
            },
            onLoadMore = { viewModel.loadMoreFilter() },
        )
    }
}

/**
 * 搜索页：搜索框 + 搜索历史 + 全源搜索结果。
 *
 * 从右上角放大镜进来，和「筛选」页签分开：搜完切回筛选，筛选的内容不会被顶掉。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchTab(
    viewModel: AnimeViewModel,
    searchState: AnimeSearchState,
    searchHistory: List<String>,
    queryInput: String,
    onQueryChange: (String) -> Unit,
    keyboard: androidx.compose.ui.platform.SoftwareKeyboardController?,
    filterAiContent: Boolean,
    /** 是否过滤带第三方广告的影视。 */
    filterAdContent: Boolean,
    /** 被标记成带广告的条目 key。 */
    adMarked: Set<String>,
    sourceNames: Map<String, String>,
    onOpenDetail: (id: String) -> Unit,
) {
    // 搜索时选中的源（null = 全部混排）。换了关键词就重置，否则会停留在上个词才有的源上。
    var selectedSource by rememberSaveable(searchState.query) { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = queryInput,
            onValueChange = onQueryChange,
            placeholder = { Text("搜索所有源的影视", style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            leadingIcon = { Icon(GlassIcons.Search, contentDescription = null) },
            trailingIcon = {
                if (queryInput.isNotEmpty()) {
                    IconButton(onClick = {
                        onQueryChange("")
                        viewModel.clearSearch()
                    }) {
                        Icon(GlassIcons.Close, contentDescription = "清空")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                viewModel.search(queryInput)
            }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PagePadding, vertical = 4.dp),
        )

        // 还没搜过（输入框是空的）时露出搜索历史：点一下直接搜
        if (queryInput.isEmpty() && searchState.query.isEmpty() && searchHistory.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PagePadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "搜索历史",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.clearSearchHistory() }) { Text("清空", fontSize = 12.sp) }
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PagePadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                searchHistory.forEach { keyword ->
                    SuggestionChip(
                        onClick = {
                            onQueryChange(keyword)
                            keyboard?.hide()
                            viewModel.search(keyword)
                        },
                        label = {
                            Text(keyword, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // 还没搜过：先给一句提示，别直接甩一个「没有找到相关影片」
        if (searchState.query.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = UiTokens.spaceXl),
                contentAlignment = Alignment.Center,
            ) {
                GlassEmptyState(
                    icon = GlassIcons.Search,
                    title = "搜索所有资源站",
                    message = "输入片名后回车，搜到的结果按来源分列在左侧",
                )
            }
        } else {
            SearchGrid(
                state = searchState,
                filterAiContent = filterAiContent,
                filterAdContent = filterAdContent,
                adMarked = adMarked,
                sourceNames = sourceNames,
                onOpenDetail = { item ->
                    viewModel.openDetail(item.id, item.source)
                    onOpenDetail(item.id)
                },
                onLoadMore = { viewModel.loadMoreSearch() },
                selectedSourceKey = selectedSource,
                onSelectSource = { selectedSource = it },
            )
        }
    }
}

/** 首页轮播：推荐 feed 的前几部，4.5 秒自动翻页，点封面进详情。 */
@Composable
private fun BannerPager(items: List<AnimeItem>, onOpenDetail: (item: AnimeItem) -> Unit) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { items.size })

    if (items.size > 1) {
        LaunchedEffect(pagerState) {
            while (true) {
                delay(4500)
                val next = (pagerState.currentPage + 1) % items.size
                runCatching { pagerState.animateScrollToPage(next) }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(BannerShape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), BannerShape),
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val item = items[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpenDetail(item) },
            ) {
                if (item.pic.isNotEmpty()) {
                    AsyncImage(
                        model = item.pic,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomStart)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                            ),
                        ),
                )
                Text(
                    text = item.name,
                    color = Color.White,
                    fontSize = UiTokens.textBodyLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = PagePadding, vertical = UiTokens.spaceMd),
                )
            }
        }
        // 页码小圆点
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items.forEachIndexed { index, _ ->
                Box(
                    Modifier
                        .size(if (index == pagerState.currentPage) 7.dp else 5.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == pagerState.currentPage) Color.White
                            else Color.White.copy(alpha = 0.45f),
                        ),
                )
            }
        }
    }
}

/** 合规提示条：可关闭。 */
@Composable
private fun NoticeBar(onClose: () -> Unit) {
    // 合规提示条：走玻璃片，和其他卡片同一套质感
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassSurface(
                shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
                tint = liquidSurfaceTint(),
                blurRadius = 10.dp,
                refractHeight = 12.dp,
                refractAmount = 16.dp,
            )
            .border(1.dp, Color.White.copy(alpha = 0.28f), AbsoluteRoundedCornerShape(UiTokens.radiusMd))
            .padding(
                start = UiTokens.spaceMd,
                end = UiTokens.spaceXs,
                top = UiTokens.spaceSm,
                bottom = UiTokens.spaceSm,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            GlassIcons.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(UiTokens.spaceSm))
        Text(
            text = "请仅观看公有领域或已获授权的内容，上传者提供的许可信息需自行核验",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
            Icon(
                GlassIcons.Close,
                contentDescription = "关闭提示",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: (@Composable () -> Unit)? = null) {
    GlassSectionHeader(
        title = title,
        modifier = Modifier.padding(
            top = UiTokens.spaceMd,
            bottom = UiTokens.spaceXs,
        ),
        trailing = action,
    )
}

/** 分页加载提示：作为网格最后一格，滚到底才出现（之前是叠在内容顶部的，位置是错的）。 */
@Composable
private fun LoadingMoreBar() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = UiTokens.spaceSm),
        contentAlignment = Alignment.Center,
    ) {
        LinearProgressIndicator(Modifier.width(72.dp))
    }
}

/**
 * 「设置」页签：影视源管理入口、内容过滤、收藏数据管理。
 *
 * 原来是右上角「更多」菜单里弹出的对话框，现在提升为独立页签 ——
 * 设置项变多了（源管理 / AI 过滤 / 收藏清理），塞在弹窗里要滚很久。
 */
@Composable
private fun AnimeSettingsTab(
    viewModel: AnimeViewModel,
    favoriteCount: Int,
    autoPlayNext: Boolean,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onManageSources: () -> Unit,
) {
    var confirmClearFavorites by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    val sourceKey by viewModel.sourceKey.collectAsStateWithLifecycle()
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    val filterAiContent by viewModel.filterAiContent.collectAsStateWithLifecycle()
    val filterAdContent by viewModel.filterAdContent.collectAsStateWithLifecycle()
    val current = sources.firstOrNull { it.key == sourceKey }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
            .padding(start = PagePadding, end = PagePadding, bottom = floatingTabBarBottomInset()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        SectionCard(title = "播放") {
            SettingSwitchRow(
                title = "自动连播",
                subtitle = "一集放完接着放下一集（播放器内也能单独控制）",
                checked = autoPlayNext,
                onCheckedChange = onAutoPlayNextChange,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            SettingSwitchRow(
                title = "过滤 AI 影视",
                subtitle = "按 AI 标签、资源站分类及常见 AI 短剧标题模式过滤内容",
                checked = filterAiContent,
                onCheckedChange = viewModel::setAiContentFilterEnabled,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            SettingSwitchRow(
                title = "过滤第三方广告",
                subtitle = "隐藏站点标注的推广条目、探测到贴片广告的片子，以及你手动标记过的条目",
                checked = filterAdContent,
                onCheckedChange = viewModel::setAdContentFilterEnabled,
            )
        }

        SectionCard(title = "影视源") {
            SettingNavRow(
                title = "源管理",
                subtitle = "当前 " + (current?.name ?: "无可用源") + " · 共 ${sources.size} 个可用源",
                onClick = onManageSources,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "公有领域目录仅收录 API 标注为 Public Domain Mark / CC0 的项目；上传者提供的许可信息仍需自行核验。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(title = "下载管理") {
            DownloadSection()
        }

        SectionCard(title = "数据") {
            SettingActionRow(
                title = "影视收藏",
                subtitle = "本地保存的收藏，观看历史独立管理；" +
                    if (favoriteCount > 0) "当前 $favoriteCount 部" else "当前暂无",
                actionLabel = "清空",
                enabled = favoriteCount > 0,
                onClick = { confirmClearFavorites = true },
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            SettingActionRow(
                title = "观看历史",
                subtitle = "记录看过的影片与进度，首页的「继续观看」用的就是它",
                actionLabel = "清空",
                enabled = true,
                onClick = { confirmClearHistory = true },
            )
        }

        Text(
            text = "影视内容全部来自第三方公开接口，本项目只做浏览与播放客户端，不存储、不转码、不代理任何视频。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
    }

    if (confirmClearFavorites) {
        AlertDialog(
            onDismissRequest = { confirmClearFavorites = false },
            title = { Text("清空收藏？") },
            text = { Text("会删掉全部影视收藏，不影响观看历史和视频缓存。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearFavorites()
                    confirmClearFavorites = false
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearFavorites = false }) { Text("取消") }
            },
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("清空观看历史？") },
            text = { Text("将删除所有影视观看记录，不会影响收藏。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearWatchHistory()
                    confirmClearHistory = false
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 下载管理：列出已下载的视频（Movies/qzkt），显示大小与位置，可单个删除或全部清空。
 *
 * 下载动作本身在播放页（下载当前这一路），这里只做「回头看」。
 */
@Composable
private fun DownloadSection() {
    val context = LocalContext.current
    val manager = remember { VideoDownloadManager(context) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<VideoDownloadManager.Item>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingDeleteAll by remember { mutableStateOf(false) }

    suspend fun refresh() {
        items = withContext(Dispatchers.IO) { manager.list() }
    }
    LaunchedEffect(Unit) { refresh() }

    val list = items
    val totalSize = list?.sumOf { it.sizeBytes } ?: 0L

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text("已下载视频", fontSize = 14.sp)
            Text(
                text = when {
                    list == null -> "正在统计…"
                    list.isEmpty() -> "还没有下载过视频（在播放页点下载按钮）"
                    else -> list.size.toString() + " 个 · 共 " + formatBytesShort(totalSize)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!list.isNullOrEmpty()) {
            TextButton(
                enabled = !busy,
                onClick = { pendingDeleteAll = true },
            ) { Text("全部删除") }
        }
    }

    if (!list.isNullOrEmpty()) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )
        LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
            items(list.size) { index ->
                val item = list[index]
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.readableSize + " · " + item.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                val error = manager.delete(item)
                                busy = false
                                message = error ?: ("已删除 " + item.name)
                                refresh()
                            }
                        },
                    ) { Text("删除") }
                }
            }
        }
    }

    message?.let {
        Spacer(Modifier.height(6.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (pendingDeleteAll) {
        AlertDialog(
            onDismissRequest = { pendingDeleteAll = false },
            title = { Text("删除全部下载？") },
            text = { Text("会删掉全部已下载的视频文件，不影响收藏和观看历史。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteAll = false
                    scope.launch {
                        busy = true
                        var failed = 0
                        // forEach 的 lambda 不是 suspend，不能直接调挂起的 delete
                        val targets = items.orEmpty()
                        for (item in targets) {
                            if (manager.delete(item) != null) failed++
                        }
                        busy = false
                        message = if (failed > 0) {
                            "有 " + failed + " 个文件系统不允许删除，请到相册里手动删除"
                        } else {
                            "已删除全部下载"
                        }
                        refresh()
                    }
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAll = false }) { Text("取消") }
            },
        )
    }
}

/** 把字节数写成 1.2 GB 这种短标签。 */
private fun formatBytesShort(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1L shl 20 -> String.format("%.1f MB", bytes / 1024.0 / 1024)
    bytes >= 1L shl 10 -> String.format("%.0f KB", bytes / 1024.0)
    else -> bytes.toString() + " B"
}

/** 设置页里的一张分组卡（标题 + 内容）。 */
@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    LiquidGlassCard(
        shape = AbsoluteRoundedCornerShape(UiTokens.radiusXl),
    ) {
        Column(
            modifier = Modifier.padding(UiTokens.spaceLg),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

/** 带开关的一行。 */
@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 点进去的导航行（右侧箭头）。 */
@Composable
private fun SettingNavRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AbsoluteRoundedCornerShape(UiTokens.radiusSm))
            .clickable(onClick = onClick)
            .padding(vertical = UiTokens.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = UiTokens.textBody) 
            Text(
                subtitle,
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

/** 带右侧动作按钮的一行（如「清空」）。 */
@Composable
private fun SettingActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (enabled) TextButton(onClick = onClick) { Text(actionLabel) }
    }
}

/**
 * 搜索页左侧的源列：每行「源名 / 条数」，选中项高亮。
 *
 * 第一行「全部源」把各源结果混排（默认），其余每行只看该源的结果 ——
 * 同一部剧常有好几个源都有，分开看才能挑画质/集数最合适的那个。
 */
@Composable
private fun SearchSourceRail(
    groups: List<AnimeSearchGroup>,
    total: Int,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .width(96.dp)
            .fillMaxHeight()
            .padding(start = PagePadding, end = 4.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "rail_all") {
            SourceRailChip(
                name = "全部",
                count = total,
                selected = selectedKey == null,
                onClick = { onSelect(null) },
            )
        }
        items(groups, key = { it.key }) { group ->
            SourceRailChip(
                name = group.name,
                count = group.total,
                selected = selectedKey == group.key,
                onClick = { onSelect(group.key) },
            )
        }
    }
}

/** 源列里的一格：圆角卡片，选中时主色描边 + 高亮。 */
@Composable
private fun SourceRailChip(
    name: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = count.toString() + " 条",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 筛选页的网格：全源混排，卡片右上角标出这条来自哪个站。
 */
@Composable
private fun FilterGrid(
    feed: AnimeFeedState,
    categoryKey: String,
    filterAiContent: Boolean,
    filterAdContent: Boolean,
    adMarked: Set<String>,
    sourceNames: Map<String, String>,
    onOpenDetail: (AnimeItem) -> Unit,
    onLoadMore: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    val visibleItems = remember(feed.items, filterAiContent, filterAdContent, adMarked) {
        AnimeAdFilter.visible(feed.items, filterAiContent, filterAdContent, adMarked)
    }

    // 滑到底部附近自动翻下一页
    LaunchedEffect(gridState, feed, visibleItems) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                val total = gridState.layoutInfo.totalItemsCount
                if (!feed.loading && feed.hasMore && visibleItems.isNotEmpty() && last >= total - 6) {
                    onLoadMore()
                }
            }
    }

    val localCategory = categoryKey.isNotEmpty()
    AnimeGridContent(
        visibleItems = visibleItems,
        loading = feed.loading,
        error = feed.error,
        hasMore = feed.hasMore,
        headerText = "全源筛选 共 " + visibleItems.size + " 部",
        emptyTitle = when {
            localCategory -> "「" + AnimeCategories.labelOf(categoryKey) + "」暂时没命中"
            (filterAiContent || filterAdContent) && feed.items.isNotEmpty() -> "本页内容被过滤规则隐藏"
            else -> "暂时没有内容"
        },
        emptyMessage = if (localCategory) "可以继续往后翻，或换个分类试试" else "换个分类试试",
        emptyActionLabel = "继续筛选后续内容",
        sourceNames = sourceNames,
        gridState = gridState,
        onRetry = onLoadMore,
        onLoadMore = onLoadMore,
        onOpenDetail = onOpenDetail,
    )
}

/**
 * 搜索页的网格：左侧竖排各源（带条数）+ 右侧网格，和主流影视 App 一致。
 */
@Composable
private fun SearchGrid(
    state: AnimeSearchState,
    filterAiContent: Boolean,
    filterAdContent: Boolean,
    adMarked: Set<String>,
    sourceNames: Map<String, String>,
    onOpenDetail: (AnimeItem) -> Unit,
    onLoadMore: () -> Unit,
    /** 选中了哪个源（null = 看全部源混排）。 */
    selectedSourceKey: String? = null,
    onSelectSource: (String?) -> Unit = {},
) {
    val gridState = rememberLazyGridState()
    val isSearch = state.searchGroups.isNotEmpty()
    // 搜索时只看选中源的那一批；没选就还是全部混排
    val sourceItems = remember(state.items, state.searchGroups, selectedSourceKey, isSearch) {
        if (!isSearch) {
            state.items
        } else if (selectedSourceKey == null) {
            state.items
        } else {
            state.searchGroups.firstOrNull { it.key == selectedSourceKey }?.items.orEmpty()
        }
    }
    val visibleItems = remember(sourceItems, filterAiContent, filterAdContent, adMarked) {
        AnimeAdFilter.visible(sourceItems, filterAiContent, filterAdContent, adMarked)
    }

    // 滑到底部附近自动翻下一页
    LaunchedEffect(gridState, state, visibleItems) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (!state.loading && state.hasMore && visibleItems.isNotEmpty() &&
                    last >= gridState.layoutInfo.totalItemsCount - 6
                ) {
                    onLoadMore()
                }
            }
    }

    val content: @Composable () -> Unit = {
        AnimeGridContent(
            visibleItems = visibleItems,
            loading = state.loading,
            error = state.error,
            hasMore = state.hasMore,
            headerText = "全源搜索 共 " + visibleItems.size + " 部",
            emptyTitle = when {
                (filterAiContent || filterAdContent) && state.items.isNotEmpty() -> "本页内容被过滤规则隐藏"
                else -> "没有找到相关影片"
            },
            emptyMessage = "换个关键词或资源站试试",
            emptyActionLabel = "继续筛选后续内容",
            sourceNames = sourceNames,
            gridState = gridState,
            onRetry = onLoadMore,
            onLoadMore = onLoadMore,
            onOpenDetail = onOpenDetail,
        )
    }

    if (isSearch) {
        Row(modifier = Modifier.fillMaxSize()) {
            SearchSourceRail(
                groups = state.searchGroups,
                total = state.searchTotal,
                selectedKey = selectedSourceKey,
                onSelect = onSelectSource,
            )
            Box(modifier = Modifier.weight(1f)) {
                content()
            }
        }
    } else {
        content()
    }
}

/** 网格本体（含空态 / 错误态 / 触底加载条）。搜索与分类共用，只是外层容器不同。 */
@Composable
private fun FavoritesGrid(
    favorites: List<AnimeFavorite>,
    progress: Map<String, AnimeProgress>,
    onOpenDetail: (id: String) -> Unit,
) {
    if (favorites.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = UiTokens.spaceXl),
            contentAlignment = Alignment.Center,
        ) {
            GlassEmptyState(
                icon = GlassIcons.Bookmark,
                title = "还没有收藏",
                message = "搜索一部影片，进详情页点「收藏」",
            )
        }
        return
    }
    // 继续观看：看到一半的收藏按最近观看排序，点一下直接回到详情页（会话记得看到哪集）
    val continueWatching = favorites
        .mapNotNull { fav ->
            progress[AnimeViewModel.progressKey(fav.source, fav.id)]?.let { fav to it }
        }
        .sortedByDescending { it.second.updatedAt }
        .take(12)
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val historyCardWidth = (screenWidth - PagePadding * 2 - GridGapH * 2) / 3

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = gridPadding(),
        horizontalArrangement = Arrangement.spacedBy(GridGapH),
        verticalArrangement = Arrangement.spacedBy(GridGapV),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (continueWatching.isNotEmpty()) {
            item(key = "continue_title", span = { GridItemSpan(3) }) {
                SectionHeader("继续观看")
            }
            item(key = "continue_row", span = { GridItemSpan(3) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(GridGapH)) {
                    items(continueWatching, key = { it.first.source + it.first.id }) { (fav, prog) ->
                        ContinueCard(
                            name = fav.name,
                            pic = fav.pic,
                            progressLabel = prog.episodeLabel,
                            onClick = { onOpenDetail(fav.id) },
                            width = historyCardWidth,
                        )
                    }
                }
            }
        }
        item(key = "favorites_header", span = { GridItemSpan(3) }) {
            SectionHeader("我的收藏 · " + favorites.size + " 部")
        }
        items(favorites, key = { it.source + it.id }) { fav ->
            // 有观看进度时把「看到第几集」并进角标，跟更新信息一起显示
            val seen = progress[AnimeViewModel.progressKey(fav.source, fav.id)]
                ?.episodeLabel?.takeIf { it.isNotBlank() }
            PosterCard(
                name = fav.name,
                pic = fav.pic,
                remark = listOfNotNull(fav.remark.takeIf { it.isNotBlank() }, seen?.let { "看到 " + it })
                    .joinToString(" · ")
                    .ifBlank { null },
                onClick = { onOpenDetail(fav.id) },
            )
        }
    }
}

/** 网格本体（含空态 / 错误态 / 触底加载条）。筛选和搜索共用，只是外层容器不同。 */
@Composable
private fun AnimeGridContent(
    visibleItems: List<AnimeItem>,
    loading: Boolean,
    error: String?,
    hasMore: Boolean,
    headerText: String,
    emptyTitle: String,
    emptyMessage: String,
    emptyActionLabel: String,
    /** 源 key → 源名（卡片角标）。 */
    sourceNames: Map<String, String>,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (AnimeItem) -> Unit,
) {
    when {
        visibleItems.isEmpty() && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassLoadingState(message = "正在加载…")
        }
        visibleItems.isEmpty() && error != null -> ErrorHint(
            message = error,
            onRetry = onRetry,
        )
        visibleItems.isEmpty() -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = UiTokens.spaceXl),
                contentAlignment = Alignment.Center,
            ) {
                GlassEmptyState(
                    icon = GlassIcons.Search,
                    title = emptyTitle,
                    message = emptyMessage,
                    action = if (hasMore) {
                        {
                            TextButton(onClick = onLoadMore) {
                                Text(emptyActionLabel)
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            contentPadding = gridPadding(),
            horizontalArrangement = Arrangement.spacedBy(GridGapH),
            verticalArrangement = Arrangement.spacedBy(GridGapV),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "browse_header", span = { GridItemSpan(3) }) {
                SectionHeader(headerText)
            }
            items(visibleItems, key = { it.source + it.id }) { item ->
                PosterCard(
                    name = item.name,
                    pic = item.pic,
                    remark = item.remark.takeIf { it.isNotBlank() },
                    sourceLabel = sourceNames[item.source],
                    onClick = { onOpenDetail(item) },
                )
            }
            if (loading && visibleItems.isNotEmpty()) {
                item(key = "loading_more", span = { GridItemSpan(3) }) {
                    LoadingMoreBar()
                }
            }
        }
    }
}

/**
 * 观看历史：时间线布局（参考主流影视 App 的做法）。
 *
 * 结构：左侧一条竖轴 + 时间点，按「天」分组（今天 / 昨天 / N天前 + 具体日期），
 * 每条记录是「横版缩略图 + 剧名 + 集数 + 断点信息」，缩略图上叠播放图标和进度条。
 *
 * 断点信息（00:42 / 23:40 · 源名）来自 AnimeProgress 的 positionMs / durationMs / playFrom；
 * 旧记录没有这几个字段时退化成只显示集数，不显示假的 0:00。
 */
@Composable
private fun HistoryGrid(
    progress: Map<String, AnimeProgress>,
    favorites: List<AnimeFavorite>,
    onOpenDetail: (AnimeProgress) -> Unit,
    onClearHistory: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    val favoriteByKey = favorites.associateBy { AnimeViewModel.progressKey(it.source, it.id) }
    val history = progress.values.sortedByDescending { it.updatedAt }

    if (history.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "还没有观看记录，播放一集后会显示在这里",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    // 按自然日分组（本地时区），组内按时间倒序
    val groups = remember(history) { groupHistoryByDay(history) }

    LazyColumn(
        // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
        contentPadding = PaddingValues(
            start = PagePadding,
            end = PagePadding,
            top = 8.dp,
            bottom = 8.dp + floatingTabBarBottomInset(),
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "history_header") {
            SectionHeader("最近观看 · " + history.size + " 条") {
                TextButton(onClick = { confirmClear = true }) { Text("清空") }
            }
        }
        groups.forEach { group ->
            item(key = "day_" + group.dayKey) {
                HistoryDayHeader(group.dayStartMillis)
            }
            itemsIndexed(group.items, key = { _, item -> item.source + item.id }) { index, item ->
                val favorite = favoriteByKey[AnimeViewModel.progressKey(item.source, item.id)]
                HistoryTimelineRow(
                    item = item,
                    name = item.name.ifBlank { favorite?.name ?: "影视记录" },
                    pic = item.pic.ifBlank { favorite?.pic.orEmpty() },
                    isLastInGroup = index == group.items.lastIndex,
                    onClick = { onOpenDetail(item) },
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空观看历史？") },
            text = { Text("将删除所有影视观看记录，不会影响收藏。") },
            confirmButton = {
                TextButton(onClick = {
                    onClearHistory()
                    confirmClear = false
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

/** 一天的历史记录。 */
private data class HistoryDayGroup(
    val dayKey: String,
    val dayStartMillis: Long,
    val items: List<AnimeProgress>,
)

/**
 * 按自然日分组并保持组内时间倒序。
 *
 * 用本地时区的当天 0 点做 key，跨月跨年都正确（不像「按 86400 整除」那样在夏令时出错）。
 */
private fun groupHistoryByDay(items: List<AnimeProgress>): List<HistoryDayGroup> {
    val zone = java.time.ZoneId.systemDefault()
    val formatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
    return items.sortedByDescending { it.updatedAt }
        .groupBy { progress ->
            java.time.Instant.ofEpochMilli(progress.updatedAt).atZone(zone)
                .toLocalDate().format(formatter)
        }
        .map { (dayKey, list) ->
            val start = java.time.LocalDate.parse(dayKey).atStartOfDay(zone)
                .toInstant().toEpochMilli()
            HistoryDayGroup(dayKey, start, list)
        }
        .sortedByDescending { it.dayStartMillis }
}

/** 「18天前 11月17日」这样的分组标题。 */
@Composable
private fun HistoryDayHeader(dayStartMillis: Long) {
    val zone = java.time.ZoneId.systemDefault()
    val date = java.time.Instant.ofEpochMilli(dayStartMillis).atZone(zone).toLocalDate()
    val today = java.time.LocalDate.now(zone)
    val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(date, today)
    val relative = when (daysAgo) {
        0L -> "今天"
        1L -> "昨天"
        else -> daysAgo.toString() + "天前"
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = relative,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = date.monthValue.toString() + "月" + date.dayOfMonth + "日",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 时间线的一行：左侧「时刻 + 圆点 + 竖线」，右侧内容卡片。
 *
 * 竖轴只在组内画：最后一条不画向下延伸的线，否则会拖出一条悬空的尾巴。
 */
@Composable
private fun HistoryTimelineRow(
    item: AnimeProgress,
    name: String,
    pic: String,
    isLastInGroup: Boolean,
    onClick: () -> Unit,
) {
    val zone = java.time.ZoneId.systemDefault()
    val time = java.time.Instant.ofEpochMilli(item.updatedAt).atZone(zone)
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    val hasPosition = item.durationMs > 0
    val fraction = if (hasPosition) {
        (item.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(bottom = 14.dp),
    ) {
        // 左侧时间轴
        Column(
            modifier = Modifier.width(52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = time,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .background(
                        if (isLastInGroup) Color.Transparent
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
            )
        }
        Spacer(Modifier.width(10.dp))

        // 右侧内容
        Column(modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(AbsoluteRoundedCornerShape(UiTokens.radiusMd))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (pic.isNotEmpty()) {
                    AsyncImage(
                        model = pic,
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (hasPosition) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.55f),
                                    ),
                                ),
                            ),
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.28f),
                    )
                }
                Icon(
                    GlassIcons.PlayArrow,
                    contentDescription = "继续观看",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                        .background(Color.Black.copy(alpha = 0.42f), CircleShape)
                        .padding(6.dp),
                )
                if (hasPosition) {
                    Text(
                        text = formatClock(item.positionMs) + " / " + formatClock(item.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.episodeLabel.ifBlank { "第 1 集" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val detailLine = buildString {
                if (hasPosition) {
                    append(formatClock(item.positionMs))
                    append(" / ")
                    append(formatClock(item.durationMs))
                }
                if (item.playFrom.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(item.playFrom)
                }
            }
            if (detailLine.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detailLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 毫秒 → 00:42 或 1:23:40。 */
private fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }
}

/** 继续观看的小卡片：固定宽度的封面 + 片名 + 看到哪集。 */
@Composable
private fun ContinueCard(
    name: String,
    pic: String,
    progressLabel: String,
    onClick: () -> Unit,
    width: Dp = 106.dp,
) {
    Column(
        modifier = Modifier
            .width(width)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(PosterShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (pic.isNotEmpty()) {
                AsyncImage(
                    model = pic,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .align(Alignment.BottomStart)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f)),
                        ),
                    ),
            )
            if (progressLabel.isNotBlank()) {
                Text(
                    text = "看到 $progressLabel",
                    fontSize = UiTokens.textMicro,
                    maxLines = 1,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = UiTokens.spaceXs, vertical = UiTokens.spaceXxs),
                )
            }
        }
        Spacer(Modifier.height(UiTokens.spaceXs))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
/**
 * 海报卡片。
 *
 * @param sourceLabel 源名角标；推荐 / 排行是全源混排，得标出这条来自哪个站。
 */
private fun PosterCard(
    name: String,
    pic: String,
    remark: String?,
    sourceLabel: String? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(PosterShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (pic.isNotEmpty()) {
                AsyncImage(
                    model = pic,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // 底部渐变 + 角标：纯黑底条压在图上很脏，改成渐变过渡
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.BottomStart)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f)),
                        ),
                    ),
            )
            if (!remark.isNullOrEmpty()) {
                Text(
                    text = remark,
                    fontSize = UiTokens.textMicro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = UiTokens.spaceXs, vertical = UiTokens.spaceXxs),
                )
            }
            // 源名角标：全源混排时同名片子很多，不标出来分不清是哪一站的内容
            if (!sourceLabel.isNullOrEmpty()) {
                Text(
                    text = sourceLabel,
                    fontSize = UiTokens.textMicro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(UiTokens.spaceXs)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(UiTokens.spaceXs))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ErrorHint(message: String?, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        GlassErrorState(
            message = "加载失败：${message ?: "未知错误"}",
            onRetry = onRetry,
        )
    }
}
