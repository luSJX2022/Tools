package com.qzkt.timetable.ui.market

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qzkt.kotion.v2.KVersion
import com.qzkt.kotion.v2.PluginEntry
import com.qzkt.kotion.v2.RepoSelect
import com.qzkt.kotion.v2.RepoTrust
import com.qzkt.kotion.v2.ReleaseVersion
import com.qzkt.timetable.data.AppSettings
import com.qzkt.timetable.data.market.MarketStore
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassIconBadge
import com.qzkt.timetable.ui.common.GlassIcons
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens

/**
 * 插件市场页。
 *
 * 三件事：选仓库 → 看信任结论 → 装插件。
 * 信任结论一直摆在明面上（索引签过没有、用的哪把公钥、有哪些警告），
 * 不做成「点进去才看得到」的黑箱——用户要能自己判断这个仓库值不值得信。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginMarketScreen(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
    viewModel: PluginMarketViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var repoInput by remember { mutableStateOf(settings.pluginRepoUrl) }
    var expandedPlugin by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.load(
            settings.pluginRepoUrl,
            RepoTrust.Mode.from(settings.pluginRepoTrust),
        )
    }
    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    val mode = state.trustMode
    val snapshot = state.snapshot
    val error = state.error

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "插件市场",
                // 顶栏一眼看出这份列表是现拉的还是本地缓存的
                subtitle = when {
                    snapshot == null -> "从插件仓库安装"
                    snapshot.cachedAt != null -> "本地缓存 · " + snapshot.source.label
                    else -> snapshot.source.label
                },
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { viewModel.refresh(repoInput.trim(), mode) },
                        enabled = !state.loading,
                    ) {
                        Icon(GlassIcons.Refresh, contentDescription = "刷新仓库")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = UiTokens.spaceMd,
                end = UiTokens.spaceMd,
                top = UiTokens.spaceSm,
                bottom = UiTokens.spaceXl,
            ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            item {
                RepoCard(
                    state = state,
                    repoInput = repoInput,
                    onRepoInputChange = { repoInput = it },
                    onApply = {
                        val url = repoInput.trim()
                        onUpdate { it.copy(pluginRepoUrl = url) }
                        viewModel.refresh(url, mode)
                    },
                    onModeChange = { newMode ->
                        onUpdate { it.copy(pluginRepoTrust = newMode.id) }
                        viewModel.refresh(repoInput.trim(), newMode)
                    },
                    onPinKey = viewModel::pinKey,
                    onUnpinKey = viewModel::unpinKey,
                )
            }

            when {
                state.loading && snapshot == null -> item {
                    GlassLoadingState(message = "正在拉取仓库…")
                }

                error != null && snapshot == null -> item {
                    GlassErrorState(
                        message = error,
                        onRetry = { viewModel.refresh(repoInput.trim(), mode) },
                    )
                }

                snapshot != null && snapshot.index.plugins.isEmpty() -> item {
                    GlassEmptyState(
                        icon = GlassIcons.Extension,
                        title = "仓库里还没有插件",
                        message = "换一个仓库地址，或者确认这个仓库的 index.json 是不是空的",
                    )
                }

                snapshot != null -> {
                    item {
                        GlassSectionHeader(
                            title = "插件",
                            subtitle = "共 " + snapshot.index.plugins.size + " 个 · 安装前会校验签名与 sha256",
                            icon = GlassIcons.Extension,
                        )
                    }
                    items(snapshot.index.plugins, key = { it.name }) { plugin ->
                        PluginCard(
                            plugin = plugin,
                            state = state,
                            expanded = expandedPlugin == plugin.name,
                            onToggle = {
                                expandedPlugin = if (expandedPlugin == plugin.name) null else plugin.name
                            },
                            onInstall = viewModel::install,
                            onUninstall = viewModel::uninstall,
                        )
                    }
                }
            }
        }
    }
}

// ── 仓库卡片 ──────────────────────────────────────────────

@Composable
private fun RepoCard(
    state: MarketUiState,
    repoInput: String,
    onRepoInputChange: (String) -> Unit,
    onApply: () -> Unit,
    onModeChange: (RepoTrust.Mode) -> Unit,
    onPinKey: (String, String) -> Unit,
    onUnpinKey: (String) -> Unit,
) {
    val snapshot = state.snapshot
    val trust = snapshot?.trust

    GlassSectionHeader(
        title = "仓库",
        subtitle = "插件来源与信任方式",
        icon = GlassIcons.Folder,
    )
    GlassCard {
        Column(
            modifier = Modifier.padding(UiTokens.spaceLg),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            state.fallbackNotice?.let { notice ->
                Text(
                    "⚠ " + notice,
                    fontSize = UiTokens.textCaption,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            OutlinedTextField(
                value = repoInput,
                onValueChange = onRepoInputChange,
                label = { Text("仓库地址") },
                placeholder = { Text("留空 = 内置示例仓库") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("信任方式", fontSize = UiTokens.textBody)
                Spacer(Modifier.width(UiTokens.spaceXs))
                for (option in RepoTrust.Mode.entries) {
                    FilterChip(
                        selected = state.trustMode == option,
                        onClick = { onModeChange(option) },
                        label = { Text(option.label, fontSize = UiTokens.textCaption) },
                    )
                }
            }
            Text(
                state.trustMode.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onApply, enabled = !state.loading) {
                    Text("应用并刷新")
                }
                if (state.loading) {
                    Text(
                        "拉取中…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (snapshot != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            snapshot.meta.name.ifBlank { "未命名仓库" },
                            fontSize = UiTokens.textBody,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            listOf(
                                snapshot.meta.owner,
                                snapshot.index.plugins.size.toString() + " 个插件",
                                snapshot.meta.keys.size.toString() + " 把公钥",
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TrustBadge(trust)
                }

                if (snapshot.source is com.qzkt.timetable.data.market.MarketService.Source.Builtin) {
                    // 内置仓库的制品是占位文件，说清楚免得用户以为装坏了
                    Text(
                        "内置示例仓库的插件包是占位制品（里面的 classes.dex 不是真实 dex），" +
                            "装上后插件管理页会显示加载失败——这里演示的是下载、验签与落盘链路。",
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val warnings = trust?.warnings.orEmpty()
                if (warnings.isNotEmpty()) {
                    for (warning in warnings) {
                        Text(
                            "⚠ " + warning,
                            fontSize = UiTokens.textCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                // 固定公钥：PINNED 模式下只有这里列出来的公钥算数
                if (state.trustMode == RepoTrust.Mode.PINNED) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        "已固定的公钥",
                        fontSize = UiTokens.textBody,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (state.pinnedKeys.isEmpty()) {
                        Text(
                            "还没有固定公钥，索引与插件都会因为无法验签而被拒绝。" +
                                "可以从下面的仓库公钥里挑一把固定下来。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        for (key in state.pinnedKeys) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    key.id,
                                    fontSize = UiTokens.textCaption,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onUnpinKey(key.id) }) { Text("取消固定") }
                            }
                        }
                    }
                    val repoKeys = snapshot.meta.keys
                    if (repoKeys.isNotEmpty()) {
                        Text(
                            "仓库自述的公钥",
                            fontSize = UiTokens.textBody,
                            fontWeight = FontWeight.SemiBold,
                        )
                        for (key in repoKeys) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(key.id, fontSize = UiTokens.textCaption)
                                    Text(
                                        key.publicKey.take(16) + "…",
                                        fontSize = UiTokens.textMicro,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = { onPinKey(key.id, key.publicKey) },
                                    enabled = state.pinnedKeys.none { it.id == key.id },
                                ) { Text("固定") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 索引签名结论徽标。 */
@Composable
private fun TrustBadge(trust: com.qzkt.timetable.data.market.MarketService.TrustReport?) {
    if (trust == null) return
    if (!trust.signatureChecked) {
        GlassIconBadge(icon = GlassIcons.Warning, size = 32.dp, tint = MaterialTheme.colorScheme.tertiary)
        return
    }
    val ok = trust.indexVerdict?.ok == true
    GlassIconBadge(
        icon = if (ok) GlassIcons.CheckCircle else GlassIcons.ErrorOutline,
        size = 32.dp,
        tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
    )
}

// ── 插件卡片 ──────────────────────────────────────────────

@Composable
private fun PluginCard(
    plugin: PluginEntry,
    state: MarketUiState,
    expanded: Boolean,
    onToggle: () -> Unit,
    onInstall: (String, String) -> Unit,
    onUninstall: (String) -> Unit,
) {
    val snapshot = state.snapshot
    val selection = snapshot?.index?.let { RepoSelect.select(it, plugin.name) }
    val release = selection?.release
    val installed = state.installed.firstOrNull { it.name == plugin.name }
    val installing = state.installing == plugin.name + "@" + release?.version
    val upToDate = installed != null && release != null && installed.version == release.version
    val newer = installed != null && release != null && isNewer(release.version, installed.version)

    GlassCard {
        Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconBadge(icon = GlassIcons.Extension)
                Spacer(Modifier.width(UiTokens.spaceMd))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        plugin.displayName.ifBlank { plugin.name },
                        fontSize = UiTokens.textBody,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        plugin.name + (release?.let { " · v" + it.version } ?: ""),
                        fontSize = UiTokens.textCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (release != null) {
                    when {
                        installing -> Text(
                            "安装中…",
                            fontSize = UiTokens.textCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        upToDate -> TextButton(onClick = { onUninstall(plugin.name) }) {
                            Text("卸载")
                        }

                        else -> Button(
                            onClick = { onInstall(plugin.name, release.version) },
                        ) {
                            Text(if (newer) "更新" else "安装")
                        }
                    }
                }
            }

            if (plugin.description.isNotBlank()) {
                Spacer(Modifier.height(UiTokens.spaceSm))
                Text(
                    plugin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (plugin.tags.isNotEmpty()) {
                Spacer(Modifier.height(UiTokens.spaceXs))
                Text(
                    plugin.tags.joinToString(" · "),
                    fontSize = UiTokens.textMicro,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (installed != null) {
                Spacer(Modifier.height(UiTokens.spaceXs))
                Text(
                    "已安装 v" + installed.version + " · " + formatBytes(installed.size),
                    fontSize = UiTokens.textMicro,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (release == null && snapshot != null) {
                Spacer(Modifier.height(UiTokens.spaceXs))
                Text(
                    "没有可用版本" + reasonSummary(selection),
                    fontSize = UiTokens.textMicro,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            TextButton(onClick = onToggle) {
                Text(if (expanded) "收起版本" else "查看版本", fontSize = UiTokens.textCaption)
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(UiTokens.spaceSm))
                for (version in plugin.versions) {
                    VersionRow(
                        plugin = plugin,
                        version = version,
                        state = state,
                        onInstall = onInstall,
                    )
                }
                val rejected = selection?.rejected.orEmpty()
                if (rejected.isNotEmpty()) {
                    Spacer(Modifier.height(UiTokens.spaceXs))
                    Text(
                        "部分版本装不上：" + rejected.joinToString("；") {
                            it.version + "（" + it.reason + "）"
                        },
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 一个版本的行：版本号、大小、验签结论、安装按钮。 */
@Composable
private fun VersionRow(
    plugin: PluginEntry,
    version: ReleaseVersion,
    state: MarketUiState,
    onInstall: (String, String) -> Unit,
) {
    val reason = RepoSelect.check(version)
    val verdict = state.snapshot?.trust?.entryVerdicts?.get(plugin.name + "@" + version.version)
    val installing = state.installing == plugin.name + "@" + version.version
    val signed = state.snapshot?.trust?.signatureChecked == true

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UiTokens.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("v" + version.version, fontSize = UiTokens.textBody)
                Spacer(Modifier.width(UiTokens.spaceSm))
                when {
                    !signed -> Text(
                        "未验签",
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.tertiary,
                    )

                    verdict?.ok == true -> Text(
                        "签名有效",
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    else -> Text(
                        "签名无效",
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Text(
                listOfNotNull(
                    formatBytes(version.size).takeIf { version.size > 0 },
                    "API " + version.apiMin + (version.apiMax?.let { ".." + it } ?: ".."),
                    reason,
                ).joinToString(" · "),
                fontSize = UiTokens.textMicro,
                color = if (reason == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        TextButton(
            onClick = { onInstall(plugin.name, version.version) },
            enabled = reason == null && !installing,
        ) {
            Text(if (installing) "安装中…" else "安装", fontSize = UiTokens.textCaption)
        }
    }
}

// ── 小工具 ────────────────────────────────────────────────

/** 版本是否更新。 */
private fun isNewer(candidate: String, current: String): Boolean {
    val left = KVersion.parseOrNull(candidate) ?: return false
    val right = KVersion.parseOrNull(current) ?: return false
    return left > right
}

private fun reasonSummary(selection: RepoSelect.Selection?): String {
    val rejected = selection?.rejected.orEmpty()
    if (rejected.isEmpty()) return ""
    return "：" + rejected.joinToString("；") { it.version + "（" + it.reason + "）" }
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1024 -> bytes.toString() + " B"
    bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
}
