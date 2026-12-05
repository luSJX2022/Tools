package com.qzkt.timetable.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import com.qzkt.timetable.data.AppSettings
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
import com.qzkt.timetable.ui.tools.ParcelPickupScreen
import com.qzkt.timetable.ui.tools.KeyGuardScreen
import com.qzkt.timetable.ui.tools.RiziScreen
import com.qzkt.timetable.ui.settings.SettingsScreen
import com.qzkt.timetable.ui.settings.AppLogsScreen
import com.qzkt.timetable.ui.setup.SetupScreen
import com.qzkt.timetable.ui.academic.AcademicScreen
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem
import com.qzkt.timetable.ui.academic.CourseSelectScreen
import com.qzkt.timetable.ui.academic.ExamsScreen
import com.qzkt.timetable.ui.academic.ExamsViewModel
import com.qzkt.timetable.ui.anime.AnimeViewModelFactory
import com.qzkt.timetable.ui.book.BookshelfScreen
import com.qzkt.timetable.ui.book.BookViewModel
import com.qzkt.timetable.ui.book.BookViewModelFactory
import com.qzkt.timetable.ui.book.ReaderScreen
import com.qzkt.timetable.ui.grades.GradesScreen
import com.qzkt.timetable.ui.grades.GradesViewModel
import com.qzkt.timetable.ui.grades.GradesViewModelFactory
import com.qzkt.timetable.cidaren.CidarenScreen
import com.qzkt.timetable.ui.tools.ToolsScreen
import com.qzkt.timetable.ui.web.WebImportScreen
import com.qzkt.timetable.yxy.YxyScreen

private object Routes {
    /** 工具页：起始页，课表和播放器的入口都在这里。 */
    const val TOOLS = "tools"
    const val TIMETABLE = "timetable"
    const val PLAYER = "player"
    /** 影视：浏览、收藏、选集播放。 */
    const val ANIME = "anime"
    /** 链接解析：B站 / 抖音分享链接换真实地址后交给播放器。 */
    const val RESOLVE = "resolve"
    /** 链接解析模块的底栏页签：批量解析 / 收藏 / 下载任务 / 模块设置，都是模块内独立页面。 */
    const val RESOLVE_BATCH = "resolve_batch"
    const val RESOLVE_COLLECTION = "resolve_collection"
    const val RESOLVE_TASKS = "resolve_tasks"
    const val RESOLVE_SETTINGS = "resolve_settings"
    /** 参数是平台（BILIBILI / DOUYIN）：应用内网页登录拿账号 Cookie。 */
    const val RESOLVE_LOGIN = "resolve_login/{platform}"
    /** 图书：本地 TXT 书架。 */
    const val BOOK = "book"
    /** 参数是书籍 id。 */
    const val BOOK_READ = "book_read/{bookId}"
    /** 成绩页。 */
    const val GRADES = "grades"
    /** 教务页：课表 + 成绩聚合入口，底部页签切换。 */
    const val ACADEMIC = "academic"
    /** 参数是资源站里的番剧 id。 */
    const val ANIME_DETAIL = "anime_detail/{vodId}"
    /** 影视源管理：开关启停、添加自定义采集站。 */
    const val ANIME_SOURCE = "anime_source"
    const val SETTINGS = "settings"
    const val APP_LOGS = "app_logs"
    const val DEBUG = "debug"
    const val SETUP = "setup"
    const val WEB = "web"
    /** 四级词库与练习（原生 Compose 实现），见 cidaren/CidarenScreen.kt。 */
    const val CIDAREN = "cidaren"
    /** 易校园：校园卡余额与消费明细。 */
    const val YXY = "yxy"
    /** 拼多多包裹取件页面。 */
    const val PARCEL = "parcel"
    /** 离线 P2P / WireGuard 密钥校验工具。 */
    const val KEYCHECK = "keycheck"
    /** 倒数日：纪念日 / 生日 / 出行的天数倒数。 */
    const val RIZI = "rizi"
    const val ACCOUNT = "account"
}

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

// 教务页占据原设置页签位置，设置从侧边抽屉进入。
private val TABS = listOf(
    BottomTab(Routes.TOOLS, "工具", Icons.Default.Widgets),
    BottomTab(Routes.ACADEMIC, "教务", Icons.Default.CalendarMonth),
)

@Composable
fun QzktApp(
    viewModel: MainViewModel,
    animeViewModel: AnimeViewModel,
    bookViewModel: BookViewModel,
    gradesViewModel: GradesViewModel,
    examsViewModel: ExamsViewModel,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val displayWeek by viewModel.displayWeek.collectAsStateWithLifecycle()
    val webImportResult by viewModel.webImportResult.collectAsStateWithLifecycle()
    val courseRounds by viewModel.courseRounds.collectAsStateWithLifecycle()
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
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    fun openDrawer() {
        scope.launch { drawerState.open() }
    }

    fun navigateTopLevel(route: String) {
        scope.launch { drawerState.close() }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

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
    val installedPlugins = AppSettings.normalizeInstalledToolKeys(settings.installedToolKeys).toSet()
    val currentPlugin = when {
        currentRoute == Routes.ACADEMIC ||
            currentRoute == Routes.TIMETABLE ||
            currentRoute == Routes.GRADES ||
            currentRoute == Routes.ACCOUNT ||
            currentRoute == Routes.SETUP ||
            currentRoute == Routes.WEB -> "academic"
        currentRoute == Routes.BOOK || currentRoute?.startsWith("book_read/") == true -> "book"
        currentRoute == Routes.RESOLVE ||
            currentRoute == Routes.RESOLVE_BATCH ||
            currentRoute == Routes.RESOLVE_TASKS ||
            currentRoute == Routes.RESOLVE_SETTINGS ||
            currentRoute?.startsWith("resolve_login/") == true -> "resolve"
        currentRoute == Routes.ANIME || currentRoute?.startsWith("anime_detail/") == true -> "anime"
        currentRoute == Routes.CIDAREN -> "cidaren"
        currentRoute == Routes.YXY -> "yxy"
        currentRoute == Routes.PARCEL -> "parcel"
        currentRoute == Routes.KEYCHECK -> "keycheck"
        else -> null
    }
    LaunchedEffect(currentRoute, installedPlugins) {
        val pluginMissing = currentPlugin?.let { it !in installedPlugins } == true
        val playerPlugin = if (animeSession != null) "anime" else "resolve"
        val playerDependenciesMissing = currentRoute == Routes.PLAYER && playerPlugin !in installedPlugins
        if (pluginMissing || playerDependenciesMissing) {
            navController.navigate(Routes.TOOLS) {
                popUpTo(Routes.TOOLS) { inclusive = false }
                launchSingleTop = true
            }
        }
    }
    // 全局底栏只在工具首页显示；教务页使用自己的课表 / 成绩 / 选课导航。
    val showBottomBar = currentRoute == Routes.TOOLS

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    "校园工具",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Widgets, contentDescription = null) },
                    label = { Text("工具") },
                    selected = currentRoute == Routes.TOOLS,
                    onClick = { navigateTopLevel(Routes.TOOLS) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.School, contentDescription = null) },
                    label = { Text("教务") },
                    selected = currentRoute == Routes.ACADEMIC,
                    onClick = { navigateTopLevel(Routes.ACADEMIC) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("设置") },
                    selected = currentRoute == Routes.SETTINGS,
                    onClick = { navigateTopLevel(Routes.SETTINGS) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
    ) {
    Scaffold(
        contentWindowInsets = if (playerFullscreen) {
            WindowInsets(0.dp)
        } else {
            ScaffoldDefaults.contentWindowInsets
        },
        bottomBar = {
            if (showBottomBar) {
                // 悬浮胶囊底栏：选中项圆形高亮 + 主题色，与快递信息页共用同一个组件
                FloatingTabBar(
                    items = TABS.map { FloatingTabItem(it.label, it.icon) },
                    // 页签只在顶级页显示，选中即当前路由本身
                    selectedIndex = TABS.indexOfFirst { it.route == currentRoute },
                    onSelect = { index ->
                        val tab = TABS.getOrNull(index) ?: return@FloatingTabBar
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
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
                            if (!navController.popBackStack(Routes.ACADEMIC, inclusive = false)) {
                                navController.popBackStack()
                            }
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
                            if (!navController.popBackStack(Routes.ACADEMIC, inclusive = false)) {
                                navController.popBackStack()
                            }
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
                    ToolsScreen(
                        snapshot = snapshot,
                        animeFavoriteCount = animeFavorites.size,
                        configured = settings.configured,
                        hiddenEntries = settings.hiddenToolKeys.toSet(),
                        installedEntries = installedPlugins,
                        entryOrder = settings.toolOrder,
                        themeMode = settings.themeMode,
                        dynamicColor = settings.dynamicColor,
                        onOpenDrawer = ::openDrawer,
                        onUpdate = viewModel::saveSettings,
                        onInstallPlugin = viewModel::installPlugin,
                        onUninstallPlugin = viewModel::uninstallPlugin,
                        onOpenAcademic = { navController.navigate(Routes.ACADEMIC) },
                        onOpenResolve = { navController.navigate(Routes.RESOLVE) },
                        onOpenBooks = { navController.navigate(Routes.BOOK) },
                        onOpenAnime = { navController.navigate(Routes.ANIME) },
                        onOpenCidaren = { navController.navigate(Routes.CIDAREN) },
                        onOpenYxy = { navController.navigate(Routes.YXY) },
                        onOpenParcel = { navController.navigate(Routes.PARCEL) },
                        onOpenKeyCheck = { navController.navigate(Routes.KEYCHECK) },
                        onOpenRizi = { navController.navigate(Routes.RIZI) },
                    )
                }

                composable(Routes.CIDAREN) {
                    CidarenScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.YXY) {
                    YxyScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.PARCEL) {
                    ParcelPickupScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.KEYCHECK) {
                    KeyGuardScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.RIZI) {
                    RiziScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.GRADES) {
                    GradesScreen(
                        viewModel = gradesViewModel,
                        onBack = { navController.popBackStack() },
                        onOpenWebLogin = { navController.navigate(Routes.WEB) },
                    )
                }

                composable(Routes.ACADEMIC) {
                    AcademicScreen(
                        timetableContent = {
                            TimetableScreen(
                                snapshot = snapshot,
                                settings = settings,
                                displayWeek = displayWeek,
                                busy = uiState.busy,
                                onWeekChange = viewModel::showWeek,
                                onRefresh = viewModel::refresh,
                                onSetFirstMonday = viewModel::setFirstMonday,
                                onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
                                onOpenDrawer = ::openDrawer,
                            )
                        },
                        gradesContent = {
                            GradesScreen(
                                viewModel = gradesViewModel,
                                onBack = { navController.popBackStack() },
                                onOpenWebLogin = { navController.navigate(Routes.WEB) },
                                onOpenDrawer = ::openDrawer,
                            )
                        },
                        examsContent = {
                            ExamsScreen(
                                viewModel = examsViewModel,
                                onBack = { navController.popBackStack() },
                                onOpenWebLogin = { navController.navigate(Routes.WEB) },
                                onOpenDrawer = ::openDrawer,
                            )
                        },
                        courseSelectContent = {
                            CourseSelectScreen(
                                state = courseRounds,
                                onRefresh = viewModel::refreshCourseRounds,
                                onSaveEntryUrl = viewModel::saveCourseSelectUrl,
                                onBack = { navController.popBackStack() },
                                onOpenWebLogin = { navController.navigate(Routes.WEB) },
                                onOpenDrawer = ::openDrawer,
                            )
                        },
                    )
                }

                // 链接解析模块的底栏页签切换：首页=解析页本身，设置=模块自己的设置，
                // 和全局工具页 / 全局设置页无关。回到解析页时弹掉叠在上面的页签，
                // 免得返回键在四个页签里绕圈。
                fun navigateResolveTab(tab: ResolveTab) {
                    when (tab) {
                        ResolveTab.HOME -> navController.popBackStack(Routes.RESOLVE, inclusive = false)
                        ResolveTab.BATCH -> navController.navigate(Routes.RESOLVE_BATCH) { launchSingleTop = true }
                        ResolveTab.COLLECTION -> navController.navigate(Routes.RESOLVE_COLLECTION) { launchSingleTop = true }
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

                // B站登录后的收藏夹 / 追番追剧，点条目直接解析播放
                composable(Routes.RESOLVE_COLLECTION) {
                    com.qzkt.timetable.ui.player.ResolveCollectionScreen(
                        onBack = ::exitResolveModule,
                        onSelectTab = ::navigateResolveTab,
                        onPlay = { request ->
                            animeViewModel.playResolved(request)
                            navController.navigate(Routes.PLAYER)
                        },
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

                composable(Routes.BOOK) {
                    BookshelfScreen(
                        viewModel = bookViewModel,
                        onBack = { navController.popBackStack() },
                        onOpenBook = { id -> navController.navigate("book_read/$id") },
                    )
                }

                composable(Routes.BOOK_READ) { entry ->
                    ReaderScreen(
                        bookId = entry.arguments?.getString("bookId").orEmpty(),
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

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        onUpdate = viewModel::saveSettings,
                        onExportBackup = viewModel::exportBackup,
                        onImportBackup = viewModel::importBackup,
                        onOpenDrawer = ::openDrawer,
                        onOpenLogs = { navController.navigate(Routes.APP_LOGS) },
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
        }
    }
}
