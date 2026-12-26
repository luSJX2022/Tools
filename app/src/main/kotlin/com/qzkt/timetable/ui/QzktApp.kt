package com.qzkt.timetable.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.qzkt.timetable.data.anime.AnimeFavorite
import com.qzkt.timetable.ui.account.AccountScreen
import com.qzkt.timetable.ui.anime.AnimeDetailScreen
import com.qzkt.timetable.ui.anime.AnimeScreen
import com.qzkt.timetable.ui.anime.AnimeSourceScreen
import com.qzkt.timetable.ui.anime.AnimeViewModel
import com.qzkt.timetable.ui.debug.DebugScreen
import com.qzkt.timetable.ui.grid.TimetableScreen
import com.qzkt.timetable.ui.player.PlayerScreen
import com.qzkt.timetable.ui.player.ResolveBatchScreen
import com.qzkt.timetable.ui.player.ResolveLoginScreen
import com.qzkt.timetable.ui.player.ResolveScreen
import com.qzkt.timetable.ui.player.ResolveSettingsScreen
import com.qzkt.timetable.ui.player.ResolveTab
import com.qzkt.timetable.ui.player.ResolveTasksScreen
import com.qzkt.timetable.ui.player.link.MediaPlatform
import com.qzkt.timetable.ui.settings.AboutSettingsScreen
import com.qzkt.timetable.ui.settings.BackupSettingsScreen
import com.qzkt.timetable.ui.settings.PersonalizationSettingsScreen
import com.qzkt.timetable.ui.settings.PluginsSettingsScreen
import com.qzkt.timetable.ui.settings.SettingsScreen
import com.qzkt.timetable.ui.settings.StorageSettingsScreen
import com.qzkt.timetable.ui.market.PluginMarketScreen
import com.qzkt.timetable.ui.settings.AppLogsScreen
import com.qzkt.timetable.ui.setup.SetupScreen
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.anime.AnimeViewModelFactory
import com.qzkt.timetable.ui.book.BookSourceScreen
import com.qzkt.timetable.ui.book.BookViewModel
import com.qzkt.timetable.ui.book.BookViewModelFactory
import com.qzkt.timetable.ui.book.ReaderScreen
import com.qzkt.timetable.ui.tools.ToolsModel
import com.qzkt.timetable.ui.tools.ToolsScreen
import com.qzkt.timetable.ui.web.WebImportScreen
import com.qzkt.timetable.ui.common.GlassIcons
import com.qzkt.timetable.appContainer
import com.qzkt.timetable.plugin.ComposableToolScreen
import com.qzkt.timetable.plugin.jw.academicHostBridge
import com.qzkt.timetable.ui.academic.HostAcademicHost
import com.qzkt.kotion.PluginHost
import com.qzkt.kotion.Events
import androidx.compose.ui.platform.LocalContext

/** 全局路由表。 */
internal object Routes {
    /** 工具页：起始页，课表和播放器的入口都在这里。 */
    const val TOOLS = "tools"
    const val TIMETABLE = "timetable"
    const val PLAYER = "player"
    /** 影视：浏览、收藏、选集播放。 */
    const val ANIME = "anime"
    /** 链接解析：B站 / 抖音分享链接换真实地址后交给播放器。 */
    const val RESOLVE = "resolve"
    /** 链接解析模块的底栏页签：批量解析 / 下载任务 / 模块设置，都是模块内独立页面。 */
    const val RESOLVE_BATCH = "resolve_batch"
    const val RESOLVE_TASKS = "resolve_tasks"
    const val RESOLVE_SETTINGS = "resolve_settings"
    /** 参数是平台（BILIBILI / DOUYIN）：应用内网页登录拿账号 Cookie。 */
    const val RESOLVE_LOGIN = "resolve_login/{platform}"
    /** 参数是书籍 id。 */
    const val BOOK_READ = "book_read/{bookId}"
    /** 图书源管理：切换内置 / 自定义在线书源。 */
    const val BOOK_SOURCE = "book_source"
    /**
     * 教务页不再有宿主路由：它已经插件化（市场插件「教务」注册的工具 id = academic），
     * 入口与页面都走通用插件路由（见 PLUGIN_TOOL）。
     */
    /** 参数是资源站里的番剧 id。 */
    const val ANIME_DETAIL = "anime_detail/{vodId}"
    /** 影视源管理：开关启停、添加自定义采集站。 */
    const val ANIME_SOURCE = "anime_source"
    const val SETTINGS = "settings"
    /**
     * 设置的二级子页。
     *
     * 设置首页只列分类入口，具体设置项拆成独立路由：点进去是一页，
     * 返回键回设置首页。路由名统一以 settings_ 开头，底栏选中态靠前缀判断。
     */
    const val SETTINGS_PERSONALIZATION = "settings_personalization"
    const val SETTINGS_STORAGE = "settings_storage"
    const val SETTINGS_BACKUP = "settings_backup"
    const val SETTINGS_PLUGINS = "settings_plugins"
    const val SETTINGS_ABOUT = "settings_about"
    /** 插件市场：从插件仓库安装（设置页进去的独立页面）。 */
    const val PLUGIN_MARKET = "plugin_market"
    const val APP_LOGS = "app_logs"
    const val DEBUG = "debug"
    const val SETUP = "setup"
    const val WEB = "web"
    /**
     * 通用插件工具路由：参数是工具 id。
     *
     * 插件在注册表里注册了工具（带页面工件），工具页就能出它的入口，
     * 点进来走的就是这条路由 —— 宿主不为每个插件写一条路由，第三方插件也免改宿主。
     */
    const val PLUGIN_TOOL = "plugin_tool/{toolId}"
    const val ACCOUNT = "account"
}

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

// 底栏只剩「工具 / 设置」两个页签：教务已插件化，入口在工具页里（装上市场插件才有）。
private val TABS = listOf(
    BottomTab(Routes.TOOLS, "工具", GlassIcons.Widgets),
    BottomTab(Routes.SETTINGS, "设置", GlassIcons.Settings),
)

@Composable
fun QzktApp(
    viewModel: MainViewModel,
    animeViewModel: AnimeViewModel,
    bookViewModel: BookViewModel,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val displayWeek by viewModel.displayWeek.collectAsStateWithLifecycle()
    val webImportResult by viewModel.webImportResult.collectAsStateWithLifecycle()
    val animeFavorites by animeViewModel.favorites.collectAsStateWithLifecycle()
    val animeSession by animeViewModel.animeSession.collectAsStateWithLifecycle()

    val snackbarHost = remember { SnackbarHostState() }

    // 播放器全屏时把底部页签一起收起来，才是真的沉浸式。
    // 状态放在这一层是因为底部条属于外层外壳，播放器页管不到它。
    // 一律从 false 起步：不管怎么进来的（包括「打开方式」）都不要一上来就全屏，
    // 全屏交给播放器页右上角那个按钮。
    var playerFullscreen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHost.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    // 导航栈不随 configured 重建：首次启动直接落到工具页，配置教务账号是从课表页进去的
    // （配置成功后由 Routes.SETUP 那段自己退回上一页，见下面的 LaunchedEffect）。
    val navController = rememberNavController()
    val appContext = LocalContext.current
    // 教务页由插件提供：宿主把自己的数据层与路由通过桥交给插件（组合期注入）。
    // 插件装载早于界面组合，setup 那会儿拿不到宿主的界面与导航，所以只能在这里写。
    val academicHost = remember(viewModel, navController, appContext) {
        HostAcademicHost(viewModel, navController, appContext.appContainer.settingsStore)
    }
    // 直接写在组合期（不是 remember 里）：插件页第一次组合时桥就必须已经有值，
    // 否则它会先渲染「数据还没接上」的空状态，而那不是可观察状态、不会自己刷新。
    academicHostBridge = academicHost
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    fun returnToAnimeCover() {
        val session = animeSession
        if (session == null || session.id.isBlank()) {
            navController.popBackStack()
            return
        }
        val previousEntry = navController.previousBackStackEntry
        if (
            previousEntry?.destination?.route == Routes.ANIME_DETAIL &&
            previousEntry.arguments?.getString("vodId") == session.id
        ) {
            navController.popBackStack()
        } else {
            navController.navigate("anime_detail/${Uri.encode(session.id)}") {
                popUpTo(Routes.PLAYER) { inclusive = true }
                launchSingleTop = true
            }
        }
    }
    // 全局底栏在工具首页和设置页显示；教务页使用自己的课表 / 成绩 / 选课导航。
    val showBottomBar = currentRoute == Routes.TOOLS || currentRoute == Routes.SETTINGS

Scaffold(
    contentWindowInsets = if (playerFullscreen) {
        WindowInsets(0.dp)
    } else {
        ScaffoldDefaults.contentWindowInsets
    },
    snackbarHost = {
        // 提示条浮在胶囊之上，别被胶囊压住
        Box(
            modifier = if (showBottomBar) {
                Modifier.padding(bottom = floatingTabBarBottomInset())
            } else {
                Modifier
            },
        ) { SnackbarHost(snackbarHost) }
    },
) { padding ->
    Box(modifier = Modifier.fillMaxSize()) {
        // 只吃顶部的 inset：底部不垫 —— 悬浮底栏浮在内容之上，
        // 内容一路铺到屏幕底部、从胶囊底下穿过去，底部留白由各页自己的滚动内容让出来。
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (uiState.busy) {
                if (uiState.progressTotal > 0) {
                    LinearProgressIndicator(
                        progress = { uiState.progressDone.toFloat() / uiState.progressTotal.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (uiState.busyLabel.isNotBlank()) {
                    Text(
                        text = uiState.busyLabel,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }

            NavHost(
                navController = navController,
                // 起点永远是工具页（主页）：首次使用也是先进主页，
                // 用户进课表页之后从右上角「教务账号」去配置（课表页有引导）。
                startDestination = Routes.TOOLS,
                modifier = Modifier.weight(1f),
            ) {
                composable(Routes.SETUP) {
                    // 配置成功（抓课表成功）后直接回教务页，中间的账号页一并退掉；
                    // 教务页不在栈里就退回上一页兜底。
                    // 只认「进来时没配置、后来变成已配置」，免得已配置状态下进错页面被立刻弹走。
                    // rememberSaveable：从「在应用内登录」那张网页页（WEB）返回时，
                    // SETUP 会重新进组合，普通 remember 会丢，导致配置成功后不自动退回。
                    var wasUnconfigured by rememberSaveable { mutableStateOf(!settings.configured) }
                    LaunchedEffect(settings.configured) {
                        if (!settings.configured) {
                            wasUnconfigured = true
                        } else if (wasUnconfigured) {
                            wasUnconfigured = false
                            navController.popBackToPluginTool()
                        }
                    }

                    SetupScreen(
                        settings = settings,
                        uiState = uiState,
                        onTest = viewModel::saveAndTest,
                        onImport = viewModel::saveAndImport,
                        onSave = viewModel::saveConfig,
                        onOpenWebImport = { navController.navigate(Routes.WEB) },
                    )
                }

                composable(Routes.WEB) {
                    // 用登录会话抓课表成功（会话随之存进设置、成绩查询也能用了）：
                    // 直接回教务页，课表已经刷好、成绩切个页签就能查。
                    LaunchedEffect(webImportResult) {
                        if (webImportResult?.ok == true) {
                            navController.popBackToPluginTool()
                        }
                    }
                    WebImportScreen(
                        baseUrl = settings.baseUrl,
                        busy = uiState.busy,
                        lastResult = webImportResult,
                        onBack = { navController.popBackStack() },
                        onDocuments = viewModel::importFromHtml,
                        onDirectFetch = viewModel::importWithSession,
                    )
                }

                composable(Routes.TOOLS) {
                    // 插件入口全部来自插件注册表：已装 + 有页面工件的插件工具都会出现在工具页，
                    // 第三方插件装上即显示，宿主不需要为它加任何代码。
                    val host = LocalContext.current.appContainer.kotion
                    val pluginTools = remember(host) {
                        ToolsModel.pluginEntries(
                            host.tools.filter { it.artifact is ComposableToolScreen },
                        )
                    }
                    ToolsScreen(
                        animeFavoriteCount = animeFavorites.size,
                        pluginTools = pluginTools,
                        onOpenMarket = { navController.navigate(Routes.PLUGIN_MARKET) },
                        onOpenResolve = { navController.navigate(Routes.RESOLVE) },
                        onOpenAnime = { navController.navigate(Routes.ANIME) },
                        onOpenPluginTool = { toolId ->
                            navController.navigate("plugin_tool/${Uri.encode(toolId)}")
                        },
                    )
                }

                // 通用插件工具路由：插件注册了工具就有这条路，宿主不为每个插件各写一条。
                composable(
                    route = Routes.PLUGIN_TOOL,
                    arguments = listOf(navArgument("toolId") { type = NavType.StringType }),
                ) { entry ->
                    val toolId = entry.arguments?.getString("toolId").orEmpty()
                    val kotion = LocalContext.current.appContainer.kotion
                    LaunchedEffect(toolId) {
                        kotion.emit(Events.ON_TOOL_OPEN, source = "导航", data = mapOf("toolId" to toolId))
                    }
                    val descriptor = kotion.tool(toolId)
                    val screen = descriptor?.artifact as? ComposableToolScreen
                    if (screen != null) {
                        val factory = screen.factory
                        factory { navController.popBackStack() }
                    } else {
                        PluginUnavailableScreen(
                            descriptor?.title ?: "插件工具",
                            onBack = { navController.popBackStack() },
                        )
                    }
                }

                // 链接解析模块的底栏页签切换：首页=解析页本身，设置=模块自己的设置，
                // 和全局工具页 / 全局设置页无关。回到解析页时弹掉叠在上面的页签，
                // 免得返回键在几个页签里绕圈。
                fun navigateResolveTab(tab: ResolveTab) {
                    when (tab) {
                        ResolveTab.HOME -> navController.popBackStack(Routes.RESOLVE, inclusive = false)
                        ResolveTab.BATCH -> navController.navigate(Routes.RESOLVE_BATCH) { launchSingleTop = true }
                        ResolveTab.TASKS -> navController.navigate(Routes.RESOLVE_TASKS) { launchSingleTop = true }
                        ResolveTab.SETTINGS -> navController.navigate(Routes.RESOLVE_SETTINGS) { launchSingleTop = true }
                    }
                }

                // 页签页（批量 / 任务 / 设置）的返回与其他工具统一：教务 / 取快递的子页签
                // 都是页内状态，返回一律退出整个工具回工具页。解析模块的页签是独立路由，
                // 这里把返回按钮和系统返回键都接到「退出整个模块」，不在页签间绕圈。
                // 登录页是设置里打开的子页面（不是页签），返回仍回设置页，保持默认弹栈。
                fun exitResolveModule() {
                    if (!navController.popBackStack(Routes.RESOLVE, inclusive = true)) {
                        navController.popBackStack()
                    }
                }

                composable(Routes.RESOLVE) {
                    ResolveScreen(
                        onBack = { navController.popBackStack() },
                        onPlay = { request ->
                            animeViewModel.playResolved(request)
                            navController.navigate(Routes.PLAYER)
                        },
                        onSelectTab = ::navigateResolveTab,
                    )
                }

                composable(Routes.RESOLVE_BATCH) {
                    ResolveBatchScreen(
                        onBack = ::exitResolveModule,
                        onPlay = { request ->
                            animeViewModel.playResolved(request)
                            navController.navigate(Routes.PLAYER)
                        },
                        onSelectTab = ::navigateResolveTab,
                    )
                }

                composable(Routes.RESOLVE_TASKS) {
                    ResolveTasksScreen(
                        onBack = ::exitResolveModule,
                        onSelectTab = ::navigateResolveTab,
                    )
                }

                composable(Routes.RESOLVE_SETTINGS) {
                    ResolveSettingsScreen(
                        onBack = ::exitResolveModule,
                        onSelectTab = ::navigateResolveTab,
                        onOpenWebLogin = { platform ->
                            navController.navigate("resolve_login/${platform.name}")
                        },
                    )
                }

                composable(Routes.RESOLVE_LOGIN) { entry ->
                    val platform = runCatching {
                        MediaPlatform.valueOf(entry.arguments?.getString("platform").orEmpty())
                    }.getOrDefault(MediaPlatform.BILIBILI)
                    ResolveLoginScreen(
                        platform = platform,
                        onBack = { navController.popBackStack() },
                        // 账号已存好，回设置页就能看到
                        onSaved = { navController.popBackStack() },
                    )
                }

                composable(Routes.BOOK_SOURCE) {
                    BookSourceScreen(
                        viewModel = bookViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.BOOK_READ) { entry ->
                    ReaderScreen(
                        bookId = entry.arguments?.getString("bookId").orEmpty(),
                        // 书签跳转带的起始位置（查询参数是字符串，要自己转）
                        initialIndex = entry.arguments?.getString("index")?.toIntOrNull()?.takeIf { it >= 0 },
                        viewModel = bookViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.ANIME) {
                    AnimeScreen(
                        viewModel = animeViewModel,
                        onBack = { navController.popBackStack() },
                        onOpenDetail = { id -> navController.navigate("anime_detail/$id") },
                        onManageSources = { navController.navigate(Routes.ANIME_SOURCE) },
                        autoPlayNext = settings.autoPlayNext,
                        onAutoPlayNextChange = { on -> viewModel.saveSettings { it.copy(autoPlayNext = on) } },
                    )
                }

                composable(Routes.ANIME_SOURCE) {
                    AnimeSourceScreen(
                        viewModel = animeViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.ANIME_DETAIL) { entry ->
                    AnimeDetailScreen(
                        vodId = entry.arguments?.getString("vodId").orEmpty(),
                        viewModel = animeViewModel,
                        onBack = { navController.popBackStack() },
                        onPlay = { navController.navigate(Routes.PLAYER) },
                    )
                }

                composable(Routes.TIMETABLE) {
                    TimetableScreen(
                        snapshot = snapshot,
                        settings = settings,
                        displayWeek = displayWeek,
                        busy = uiState.busy,
                        onWeekChange = viewModel::showWeek,
                        onRefresh = viewModel::refresh,
                        onSetFirstMonday = viewModel::setFirstMonday,
                        onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
                    )
                }

                composable(Routes.ACCOUNT) {
                    AccountScreen(
                        settings = settings,
                        snapshot = snapshot,
                        onUpdate = viewModel::saveSettings,
                        onClearTimetable = viewModel::clearTimetable,
                        onOpenDebug = { navController.navigate(Routes.DEBUG) },
                        onBack = { navController.popBackStack() },
                        onConfigure = { navController.navigate(Routes.SETUP) },
                    )
                }

                composable(Routes.PLAYER) {
                    PlayerScreen(
                        fullscreen = playerFullscreen,
                        onFullscreenChange = { playerFullscreen = it },
                        // 番剧页点进来的一路：PlayerScreen 组合时消费
                        playRequest = animeViewModel.pendingPlay,
                        onPlayRequestConsumed = { animeViewModel.consumePlayRequest() },
                        // 播放会话放 VM 里：退出播放器再进来，选集内容还在
                        animeSession = animeSession,
                        onEpisodeSwitched = { animeViewModel.switchEpisode(it) },
                        onProgressTick = { pos, dur -> animeViewModel.onProgressTick(pos, dur) },
                        autoPlayNext = settings.autoPlayNext,
                        isFavorite = animeSession?.let { session ->
                            animeFavorites.any { it.source == session.source && it.id == session.id }
                        } == true,
                        onToggleFavorite = {
                            animeSession?.takeIf { it.id.isNotBlank() }?.let { session ->
                                animeViewModel.toggleFavorite(
                                    AnimeFavorite(
                                        source = session.source,
                                        id = session.id,
                                        name = session.name,
                                        pic = session.pic.orEmpty(),
                                        addedAt = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        },
                        onBack = ::returnToAnimeCover,
                    )
                }

                // 设置首页：只列分类入口。设置项本身在下面的二级子页里，
                // 这样首页一眼看清有哪几类设置，不用滚一条长列表。
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onOpenPersonalization = { navController.navigate(Routes.SETTINGS_PERSONALIZATION) },
                        onOpenStorage = { navController.navigate(Routes.SETTINGS_STORAGE) },
                        onOpenBackup = { navController.navigate(Routes.SETTINGS_BACKUP) },
                        onOpenPlugins = { navController.navigate(Routes.SETTINGS_PLUGINS) },
                        onOpenLogs = { navController.navigate(Routes.APP_LOGS) },
                        onOpenAbout = { navController.navigate(Routes.SETTINGS_ABOUT) },
                    )
                }

                composable(Routes.SETTINGS_PERSONALIZATION) {
                    PersonalizationSettingsScreen(
                        settings = settings,
                        onUpdate = viewModel::saveSettings,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_STORAGE) {
                    StorageSettingsScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.SETTINGS_BACKUP) {
                    BackupSettingsScreen(
                        onExport = viewModel::exportBackup,
                        onImport = viewModel::importBackup,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_PLUGINS) {
                    val container = LocalContext.current.appContainer
                    PluginsSettingsScreen(
                        kotion = container.kotion,
                        onTogglePlugin = { name, enabled ->
                            container.setPluginEnabled(name, enabled)
                        },
                        // 外置插件的移除：以前这里没接上，按了「移除」按钮没反应
                        onRemoveExternalPlugin = { name ->
                            container.removeExternalPlugin(name)
                        },
                        onOpenMarket = { navController.navigate(Routes.PLUGIN_MARKET) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_ABOUT) {
                    AboutSettingsScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.PLUGIN_MARKET) {
                    PluginMarketScreen(
                        settings = settings,
                        onUpdate = viewModel::saveSettings,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.APP_LOGS) {
                    AppLogsScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.DEBUG) {
                    DebugScreen(
                        exchanges = viewModel.diagnostics,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
        // 悬浮底栏：浮在内容之上，内容从胶囊底下穿过去
        if (showBottomBar) {
            FloatingTabBar(
                items = TABS.map { FloatingTabItem(it.label, it.icon) },
                // 页签只在顶级页显示
                selectedIndex = TABS.indexOfFirst { tab ->
                    currentRoute.startsWith(tab.route) || currentRoute == tab.route
                },
                onSelect = { index ->
                    val tab = TABS.getOrNull(index) ?: return@FloatingTabBar
                    navController.navigate(tab.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
}

/**
 * 退回到最近的插件工具页（教务页现在由插件提供，走通用插件路由）。
 *
 * 配置向导 / 应用内登录成功后要回到教务页，但它的路由带参数（plugin_tool/{toolId}），
 * 没法按路由名直接 pop，这里按栈回退：直到下一层是插件工具页为止。
 */
private fun NavHostController.popBackToPluginTool(): Boolean {
    var guard = 0
    while (guard++ < 4) {
        val previous = previousBackStackEntry?.destination?.route
        if (previous == Routes.PLUGIN_TOOL) return popBackStack()
        if (!popBackStack()) return false
    }
    return false
}

/**
 * 插件未启用的路由占位页（方案七.5 兼容层已移除，禁用 / 加载失败的插件不再回退旧入口）：
 * 工具列表的入口仍在；去 设置 → 插件 打开插件后，路由会自动换回插件页面。
 */
@Composable
private fun PluginUnavailableScreen(toolTitle: String, onBack: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp),
        ) {
            Text(toolTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                "该工具由插件提供，当前未启用。可在 设置 → 插件 中开启。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) {
                Text("返回")
            }
        }
    }
}
