package com.qzkt.timetable.ui.academic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.qzkt.timetable.data.SettingsStore
import com.qzkt.timetable.jw.JwCredentials
import com.qzkt.timetable.plugin.jw.AcademicHost
import com.qzkt.timetable.ui.MainViewModel
import com.qzkt.timetable.ui.Routes
import com.qzkt.timetable.ui.grid.TimetableScreen
import kotlinx.coroutines.flow.first

/**
 * 宿主侧的教务桥实现：把宿主的数据层接到插件的四个页签上。
 *
 * 为什么实现放在宿主而不是插件：课表快照、设置、选课轮次都在宿主的数据层，
 * 依赖方向必须是宿主 → 插件。插件只负责页签壳与成绩 / 考试页。
 */
class HostAcademicHost(
    private val viewModel: MainViewModel,
    private val navController: NavHostController,
    private val settingsStore: SettingsStore,
) : AcademicHost {

    @Composable
    override fun TimetableContent() {
        // 在这里取状态而不是在构造时取：宿主的数据会变（同步完课表要立刻刷新）
        val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val displayWeek by viewModel.displayWeek.collectAsStateWithLifecycle()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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

    @Composable
    override fun CourseSelectContent() {
        val courseRounds by viewModel.courseRounds.collectAsStateWithLifecycle()
        CourseSelectScreen(
            state = courseRounds,
            onRefresh = viewModel::refreshCourseRounds,
            onSaveEntryUrl = viewModel::saveCourseSelectUrl,
            onBack = { navController.popBackStack() },
            onOpenWebLogin = { navController.navigate(Routes.WEB) },
        )
    }

    override fun OpenWebLogin() {
        navController.navigate(Routes.WEB)
    }

    /** 登录态快照给插件：插件只认这份快照，不直接读宿主的设置存储。 */
    override suspend fun LoadCredentials(): JwCredentials {
        val settings = settingsStore.current()
        return JwCredentials(
            baseUrl = settings.baseUrl,
            username = settings.username,
            password = settings.password,
            sessionCookie = settings.sessionCookie,
            hasSession = settings.hasSession,
        )
    }

    /** 自动登录换到新会话后，插件把 cookie 交回来续进设置。 */
    override suspend fun SaveSessionCookie(cookie: String, savedAt: Long) {
        settingsStore.update { it.copy(sessionCookie = cookie, sessionSavedAt = savedAt) }
    }
}
