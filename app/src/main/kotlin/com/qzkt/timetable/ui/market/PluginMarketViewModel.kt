package com.qzkt.timetable.ui.market

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qzkt.kotion.v2.RepoTrust
import com.qzkt.timetable.appContainer
import com.qzkt.timetable.data.market.MarketService
import com.qzkt.timetable.data.market.MarketStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 市场页的界面状态。 */
data class MarketUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val snapshot: MarketService.Snapshot? = null,
    /** 当前生效的仓库地址（输入框里的可能还没应用）。 */
    val repoUrl: String = "",
    val trustMode: RepoTrust.Mode = RepoTrust.Mode.TOFU,
    /** 正在安装的插件（name@version）。 */
    val installing: String? = null,
    val message: String? = null,
    val installed: List<MarketStore.InstalledRecord> = emptyList(),
    val pinnedKeys: List<MarketStore.KeyRecord> = emptyList(),
    /** 远程仓库拉不到时回落到内置仓库的说明（正常时为空）。 */
    val fallbackNotice: String? = null,
)

/**
 * 插件市场页的状态机。
 *
 * 拉取、验签、下载安装都在 [MarketService] 里；这里只管把状态喂给界面。
 */
class PluginMarketViewModel(application: Application) : AndroidViewModel(application) {

    private val service = MarketService(application)

    private val _state = MutableStateFlow(MarketUiState())
    val state: StateFlow<MarketUiState> = _state.asStateFlow()

    /** 进入页面时拉一次；已经拉过就不重复拉。 */
    fun load(repoUrl: String, mode: RepoTrust.Mode) {
        if (_state.value.snapshot != null || _state.value.loading) return
        refresh(repoUrl, mode)
    }

    fun refresh(repoUrl: String, mode: RepoTrust.Mode) {
        _state.value = _state.value.copy(
            loading = true,
            error = null,
            repoUrl = repoUrl,
            trustMode = mode,
        )
        viewModelScope.launch {
            runCatching { service.loadWithFallback(repoUrl, mode) }
                .onSuccess { result ->
                    _state.value = _state.value.copy(
                        loading = false,
                        snapshot = result.snapshot,
                        error = null,
                        fallbackNotice = result.fallbackNotice,
                        installed = MarketStore.installed(getApplication()),
                        pinnedKeys = MarketStore.pinnedKeys(getApplication()),
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = error.message ?: "加载仓库失败",
                    )
                }
        }
    }

    /** 安装一个版本；装完重建宿主，新装的外置插件才会被装载。 */
    fun install(name: String, version: String) {
        val snapshot = _state.value.snapshot ?: return
        _state.value = _state.value.copy(installing = name + "@" + version, message = null)
        viewModelScope.launch {
            service.install(snapshot, name, version)
                .onSuccess { outcome ->
                    reloadPlugins()
                    _state.value = _state.value.copy(
                        installing = null,
                        message = "已安装 " + outcome.name + " v" + outcome.version +
                            "（" + outcome.entries.size + " 个入口类）",
                        installed = MarketStore.installed(getApplication()),
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        installing = null,
                        message = "安装失败：" + (error.message ?: "未知错误"),
                    )
                }
        }
    }

    /** 卸载：删插件文件并重建宿主。 */
    fun uninstall(name: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { service.uninstall(name) }
            reloadPlugins()
            _state.value = _state.value.copy(
                installed = MarketStore.installed(getApplication()),
                message = if (removed) "已卸载 " + name else "没有找到 " + name + " 的插件文件",
            )
        }
    }

    /** 固定一把公钥（PINNED 模式下只有固定的公钥算数）。 */
    fun pinKey(id: String, publicKey: String) {
        MarketStore.addPinnedKey(
            getApplication(),
            MarketStore.KeyRecord(id = id, publicKey = publicKey),
        )
        _state.value = _state.value.copy(pinnedKeys = MarketStore.pinnedKeys(getApplication()))
    }

    fun unpinKey(id: String) {
        MarketStore.removePinnedKey(getApplication(), id)
        _state.value = _state.value.copy(pinnedKeys = MarketStore.pinnedKeys(getApplication()))
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private fun reloadPlugins() {
        runCatching { getApplication<Application>().appContainer.reloadPlugins() }
    }
}
