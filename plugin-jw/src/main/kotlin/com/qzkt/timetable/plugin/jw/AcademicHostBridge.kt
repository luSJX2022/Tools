package com.qzkt.timetable.plugin.jw

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qzkt.timetable.jw.JwCredentials
import com.qzkt.timetable.ui.academic.AcademicScreen
import com.qzkt.timetable.ui.academic.ExamsScreen
import com.qzkt.timetable.ui.academic.ExamsViewModel
import com.qzkt.timetable.ui.academic.ExamsViewModelFactory
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassIcons
import com.qzkt.timetable.ui.grades.GradesScreen
import com.qzkt.timetable.ui.grades.GradesViewModel
import com.qzkt.timetable.ui.grades.GradesViewModelFactory

/**
 * 宿主交给教务插件的能力。
 *
 * 为什么是接口而不是插件自己实现：课表与选课的数据层（课表快照、设置、
 * 选课轮次）留在宿主，依赖方向只能是宿主 → 插件，插件不能反向依赖宿主。
 * 所以插件定义接口，宿主实现它，插件在组合时把宿主给的槽位摆进四个页签。
 */
interface AcademicHost {

    /** 课表页签的内容（宿主提供：课表快照 + 设置 + 同步动作）。 */
    @Composable
    fun TimetableContent()

    /** 选课页签的内容（宿主提供：选课轮次状态）。 */
    @Composable
    fun CourseSelectContent()

    /** 打开宿主的「应用内登录」页（成绩 / 考试页的错误出口）。 */
    fun OpenWebLogin()

    /** 登录态快照（插件不碰宿主的设置存储，只认这一份快照）。 */
    suspend fun LoadCredentials(): JwCredentials

    /** 自动登录换到新会话后，插件把 cookie 交回宿主续进设置。 */
    suspend fun SaveSessionCookie(cookie: String, savedAt: Long)
}

/**
 * 宿主注入的桥。
 *
 * 插件在 setup() 里注册工具工件，工件被组合时才取这里的宿主实现 ——
 * 插件装载早于界面组合，setup 那会儿拿不到宿主的界面与导航。
 * 宿主在自己的页面组合期写入这个引用（见 QzktApp）。
 */
var academicHostBridge: AcademicHost? = null

/**
 * 教务工具页：插件提供的完整页面（页签壳 + 成绩 / 考试页 + 宿主给的课表 / 选课）。
 *
 * 返回键由宿主路由传入：教务现在是工具页里的一个入口，返回键回工具页，
 * 与其它插件工具一致。
 */
@Composable
fun AcademicToolRoot(onBack: () -> Unit) {
    val host = academicHostBridge
    if (host == null) {
        // 宿主还没注入桥（插件单独被装载时）：给一句说明，别白屏。
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassEmptyState(
                icon = GlassIcons.School,
                title = "教务数据还没接上",
                message = "教务工具需要宿主提供课表与选课数据，请在 App 里从工具页进入。",
            )
        }
        return
    }
    AcademicScreen(
        timetableContent = { host.TimetableContent() },
        gradesContent = { GradesTab(host, onBack) },
        examsContent = { ExamsTab(host, onBack) },
        courseSelectContent = { host.CourseSelectContent() },
    )
}

/**
 * 成绩页签。
 *
 * ViewModel 在插件里自己建：登录态读取与 cookie 回写由宿主通过
 * [AcademicHost] 提供，插件不碰宿主的设置存储。
 */
@Composable
private fun GradesTab(host: AcademicHost, onBack: () -> Unit) {
    val factory = remember(host) {
        GradesViewModelFactory(
            loadSession = { host.LoadCredentials() },
            saveSessionCookie = { cookie, savedAt -> host.SaveSessionCookie(cookie, savedAt) },
        )
    }
    val gradesViewModel: GradesViewModel = viewModel(factory = factory)
    GradesScreen(
        viewModel = gradesViewModel,
        onBack = onBack,
        onOpenWebLogin = host::OpenWebLogin,
    )
}

/** 考试页签：与成绩页签同理，ViewModel 由插件自己持有。 */
@Composable
private fun ExamsTab(host: AcademicHost, onBack: () -> Unit) {
    val factory = remember(host) {
        ExamsViewModelFactory(
            loadSession = { host.LoadCredentials() },
            saveSessionCookie = { cookie, savedAt -> host.SaveSessionCookie(cookie, savedAt) },
        )
    }
    val examsViewModel: ExamsViewModel = viewModel(factory = factory)
    ExamsScreen(
        viewModel = examsViewModel,
        onBack = onBack,
        onOpenWebLogin = host::OpenWebLogin,
    )
}
