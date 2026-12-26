package com.qzkt.timetable.ui.grades

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qzkt.timetable.jw.GradeInfo
import com.qzkt.timetable.jw.JwConfig
import com.qzkt.timetable.jw.JwCredentials
import com.qzkt.timetable.jw.qz.QzHttp
import com.qzkt.timetable.jw.qz.QzJsxsdAdapter
import com.qzkt.timetable.jw.qz.QzJsxsdAutoLogin
import com.qzkt.timetable.jw.qz.QzJsxsdDirect
import com.qzkt.timetable.jw.qz.SmartQzAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GradesUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val grades: List<GradeInfo> = emptyList(),
    val studentName: String? = null,
    /**
     * 是不是「该去应用内登录一次」这一类错误（学校有反自动化校验，或会话已过期）。
     *
     * 为 true 时界面除了「重试」再给一个「去应用内登录」的按钮，直接把用户送进
     * WebView 登录页 —— 不然错误文案里说的那个按钮在这个页面上根本不存在。
     */
    val needsRelogin: Boolean = false,
)

class GradesViewModel(
    /** 宿主桥接的登录态读取（baseUrl / 账号密码 / 应用内登录的会话 cookie）。 */
    private val loadSession: suspend () -> JwCredentials,
    /** 自动登录换到新会话后，宿主把 cookie 续进自己的设置存储。 */
    private val saveSessionCookie: suspend (cookie: String, savedAt: Long) -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(GradesUiState())
    val state: StateFlow<GradesUiState> = _state

    /** 用户点「查询」时才发起网络请求，不自动加载。 */
    fun refresh() {
        if (_state.value.loading) return
        viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) {
                loadSession()
            }
            if (settings.baseUrl.isBlank() || settings.username.isBlank()) {
                _state.value = GradesUiState(error = "还没有配置教务系统账号，请先在课表页配置")
                return@launch
            }
            _state.value = GradesUiState(loading = true)

            // 有应用内登录留下的会话就先走会话：学校有反自动化校验时账号密码必败，
            // 和课表同步的选路逻辑（SyncEngine）保持一致。
            var sessionExpired = false
            var rateLimited = false
            if (settings.hasSession) {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) {
                        QzJsxsdDirect().fetchGrades(settings.baseUrl, settings.sessionCookie)
                    }
                }.getOrNull()
                if (outcome?.grades?.isNotEmpty() == true) {
                    _state.value = GradesUiState(grades = outcome.grades)
                    return@launch
                }
                // 会话还在但解析不出成绩（排版不同）也留给密码路兜底；
                // 只有「被打回登录页」才记成过期，密码路也失败时用来决定提示语
                sessionExpired = outcome != null && !outcome.loggedIn
                rateLimited = outcome?.rateLimited == true
            }

            // 已经被学校判定高频注销：别再走密码路重登，那会立刻又被打回，只会更糟
            if (rateLimited) {
                _state.value = GradesUiState(
                    error = "教务系统提示操作过于频繁，已经把登录注销了。请先「去应用内登录」重新登录，并等一会儿再查。",
                    needsRelogin = true,
                )
                return@launch
            }

            // 会话过期就用账号密码自动登录换新会话（新一代强智登录纯 HTTP 能过，见 QzJsxsdAutoLogin），
            // 成功后把会话续进设置，下次查询直接走会话这条路，不用再手动「应用内登录」
            val autoCookie = if (settings.username.isNotBlank() && settings.password.isNotBlank()) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val base = QzJsxsdAdapter.resolveBase(settings.baseUrl)
                        QzJsxsdAutoLogin.login(QzHttp.defaultClient(), base, settings.username, settings.password)
                    }
                }.getOrNull()
            } else {
                null
            }
            if (autoCookie != null) {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) { QzJsxsdDirect().fetchGrades(settings.baseUrl, autoCookie) }
                }.getOrNull()
                if (outcome?.grades?.isNotEmpty() == true) {
                    withContext(Dispatchers.IO) {
                        saveSessionCookie(autoCookie, System.currentTimeMillis())
                    }
                    _state.value = GradesUiState(grades = outcome.grades)
                    return@launch
                }
            }

            try {
                val config = JwConfig(
                    baseUrl = settings.baseUrl,
                    username = settings.username,
                    password = settings.password,
                )
                val adapter = SmartQzAdapter()
                val session = withContext(Dispatchers.IO) { adapter.connect(config) }
                val grades = withContext(Dispatchers.IO) { session.loadGrades() }
                session.close()
                _state.value = GradesUiState(
                    grades = grades.orEmpty(),
                    studentName = session.studentName,
                )
            } catch (e: com.qzkt.timetable.jw.JwException) {
                _state.value = GradesUiState(
                    error = e.message ?: "教务系统连接失败",
                    needsRelogin = e.gateBlocked || sessionExpired,
                )
            } catch (e: Exception) {
                _state.value = GradesUiState(error = e.message ?: "连接失败")
            }
        }
    }
}

class GradesViewModelFactory(
    private val loadSession: suspend () -> JwCredentials,
    private val saveSessionCookie: suspend (cookie: String, savedAt: Long) -> Unit,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = GradesViewModel(loadSession, saveSessionCookie) as T
}
