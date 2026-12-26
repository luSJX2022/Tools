package com.qzkt.timetable.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
import com.qzkt.kotion.Command
import com.qzkt.kotion.PluginHost
import com.qzkt.kotion.PluginInfo
import com.qzkt.kotion.PluginState
import com.qzkt.timetable.data.AppSettings
import com.qzkt.timetable.data.update.UpdateChecker
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassIcons
import com.qzkt.timetable.ui.common.GlassListRow
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.player.PlaybackService
import com.qzkt.timetable.ui.theme.ColorChoice
import com.qzkt.timetable.ui.theme.ThemePalettes
import com.qzkt.timetable.ui.theme.UiTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * 设置的二级子页。
 *
 * 每一类设置一个独立页面，从设置首页点进来、返回键回首页。
 * 内容就是原来平铺在设置首页里的那些分区，只是拆成了单独的路由：
 * 个性化 / 存储与缓存 / 数据备份 / 插件管理 / 关于。
 *
 * 插件市场与应用日志本来就是独立路由（见 QzktApp 的 Routes），
 * 这里不重复造页，设置首页直接跳过去。
 */

// ── 个性化 ────────────────────────────────────────────────

/** 个性化：主题模式、动态取色、强调色与浅色 / 深色背景。 */
@Composable
fun PersonalizationSettingsScreen(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsSubPage(
        title = "个性化",
        subtitle = "主题、配色与壁纸取色",
        onBack = onBack,
    ) {
        GlassSectionHeader(
            title = "主题",
            subtitle = "跟随系统或强制浅色 / 深色",
        )
        GlassCard {
            Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                Text("主题模式", fontSize = UiTokens.textBody)
                Spacer(Modifier.height(UiTokens.spaceXs))
                Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm)) {
                    for ((value, label) in listOf("SYSTEM" to "跟随系统", "LIGHT" to "浅色", "DARK" to "深色")) {
                        FilterChip(
                            selected = settings.themeMode == value,
                            onClick = { onUpdate { it.copy(themeMode = value) } },
                            label = { Text(label, fontSize = UiTokens.textCaption) },
                        )
                    }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            SwitchRow(
                title = "动态取色",
                subtitle = "用系统壁纸配色（Android 12+）",
                checked = settings.dynamicColor,
                onCheckedChange = { on -> onUpdate { it.copy(dynamicColor = on) } },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            // 主题色 / 背景色从工具页「编辑首页」挪过来：那块编辑模式已删除，这里是个性化的唯一入口
            Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                Text("主题色", fontSize = UiTokens.textBody, fontWeight = FontWeight.Medium)
                Text(
                    "按钮、选中态和背景光晕的颜色",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(UiTokens.spaceSm))
                ColorPaletteRow(ThemePalettes.accent, settings.accentColor) { hex ->
                    onUpdate { it.copy(accentColor = hex) }
                }
                Spacer(Modifier.height(UiTokens.spaceMd))
                Text("浅色背景", fontSize = UiTokens.textBody, fontWeight = FontWeight.Medium)
                Text(
                    "跟随系统或浅色模式下的底色",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(UiTokens.spaceSm))
                ColorPaletteRow(ThemePalettes.lightBackground, settings.lightBackgroundColor) { hex ->
                    onUpdate { it.copy(lightBackgroundColor = hex) }
                }
                Spacer(Modifier.height(UiTokens.spaceMd))
                Text("深色背景", fontSize = UiTokens.textBody, fontWeight = FontWeight.Medium)
                Text(
                    "深色模式下的底色（深浅两套分开配，避免浅底配浅字看不清）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(UiTokens.spaceSm))
                ColorPaletteRow(ThemePalettes.darkBackground, settings.darkBackgroundColor) { hex ->
                    onUpdate { it.copy(darkBackgroundColor = hex) }
                }
            }
        }
    }
}

// ── 存储与缓存 ────────────────────────────────────────────

/** 存储与缓存：软件占用一目了然，播放 / 图片缓存合并成一项统一清理。 */
@Composable
fun StorageSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var appSize by remember { mutableStateOf<Long?>(null) }
    var cacheSize by remember { mutableStateOf<Long?>(null) }

    fun refreshSizes() {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val image = runCatching {
                    context.imageLoader.diskCache?.directory?.let { dirSize(File(it.toString())) }
                }.getOrNull() ?: 0L
                (dirSize(File(context.cacheDir, "media_cache")) + image) to appFootprint(context)
            }
            cacheSize = result.first
            appSize = result.second
        }
    }
    LaunchedEffect(Unit) { refreshSizes() }

    SettingsSubPage(
        title = "存储与缓存",
        subtitle = "软件占用与缓存清理",
        onBack = onBack,
    ) {
        GlassCard {
            StorageRow(
                title = "软件占用",
                desc = "应用本体和数据（不含缓存）",
                size = formatBytes(appSize),
                action = "",
                onAction = {},
            )
            // 分隔线留出和列表行一样的左右内边距，别贴着卡片边
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            StorageRow(
                title = "缓存",
                desc = "播放分片 + 图片",
                size = formatBytes(cacheSize),
                action = "清理",
                onAction = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val playback = PlaybackService.playbackCache(context)
                                playback.keys.forEach { key -> playback.removeResource(key) }
                                context.imageLoader.diskCache?.clear()
                                context.imageLoader.memoryCache?.clear()
                            }
                        }
                        refreshSizes()
                    }
                },
            )
        }
    }
}

// ── 数据备份 ──────────────────────────────────────────────

/** 数据备份：设置 + 书架 + 追番导出一个 JSON 文件，换机 / 重装后导入恢复。 */
@Composable
fun BackupSettingsScreen(
    onExport: (Uri) -> Unit,
    onImport: (Uri) -> Unit,
    onBack: () -> Unit,
) {
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(onExport) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImport) }

    SettingsSubPage(
        title = "数据备份",
        subtitle = "设置、书架与追番进度",
        onBack = onBack,
    ) {
        GlassCard {
            StorageRow(
                title = "导出数据",
                desc = "设置、书架、追番收藏和进度存成文件",
                size = "",
                action = "导出",
                onAction = {
                    exportLauncher.launch("Tools-备份-" + LocalDate.now() + ".json")
                },
            )
            // 分隔线留出和列表行一样的左右内边距，别贴着卡片边
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            StorageRow(
                title = "导入数据",
                desc = "从备份文件恢复（覆盖现有数据）",
                size = "",
                action = "导入",
                onAction = { importLauncher.launch(arrayOf("application/json", "text/*")) },
            )
        }
    }
}

// ── 插件管理 ──────────────────────────────────────────────

/**
 * 插件管理分区（方案五.2 配置式加载 + 方案八.4 禁用失败插件的落地 UI）：
 * 列出全部插件的加载状态，开关切换即时生效（写回 plugins.json 并重建宿主）；
 * 工具不注册旧入口兜底：禁用/失败的工具型插件入口不可用（路由显示未启用占位页），其余功能不受影响。
 */
@Composable
fun PluginsSettingsScreen(
    kotion: PluginHost,
    onTogglePlugin: (String, Boolean) -> Unit,
    onRemoveExternalPlugin: (String) -> Unit,
    onOpenMarket: () -> Unit,
    onBack: () -> Unit,
) {
    var pendingRemove by remember { mutableStateOf<PluginInfo?>(null) }
    SettingsSubPage(
        title = "插件管理",
        subtitle = "工具型插件禁用后入口不可用；能力型插件禁用仅关闭其插件日志",
        onBack = onBack,
    ) {
        GlassCard {
            Column(
                modifier = Modifier.padding(UiTokens.spaceLg),
                verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
            ) {
                // 插件市场入口放在插件分区最上面：装插件是这里最该被看见的动作
                GlassListRow(
                    title = "插件市场",
                    subtitle = "从插件仓库安装：校验 ed25519 签名与 sha256",
                    icon = GlassIcons.Extension,
                    trailing = {
                        Icon(
                            GlassIcons.KeyboardArrowRight,
                            contentDescription = "打开插件市场",
                        )
                    },
                    onClick = onOpenMarket,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                if (kotion.plugins.isEmpty()) {
                    Text(
                        "还没有安装插件。插件不再随应用内置，去插件市场挑一个装上。",
                        fontSize = UiTokens.textCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for (info in kotion.plugins) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${info.name} · v${info.version}",
                                fontSize = UiTokens.textBody,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(UiTokens.spaceXs))
                            Text(
                                pluginStateLabel(info),
                                fontSize = UiTokens.textCaption,
                                color = pluginStateColor(info.state),
                            )
                        }
                        if (info.external) {
                            TextButton(onClick = { pendingRemove = info }) { Text("移除") }
                        }
                        Switch(
                            checked = info.state != PluginState.SKIPPED_DISABLED,
                            onCheckedChange = { onTogglePlugin(info.name, it) },
                        )
                    }
                }
                if (kotion.pluginErrors.isNotEmpty()) {
                    HorizontalDivider()
                    for (error in kotion.pluginErrors) {
                        Text(
                            "⚠ ${error.plugin}（${error.phase}）：${error.message}",
                            fontSize = UiTokens.textCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (kotion.commands.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        "插件命令（调试）",
                        fontSize = UiTokens.textBody,
                        fontWeight = FontWeight.SemiBold,
                    )
                    for ((name, command) in kotion.commands) {
                        CommandRow(name = name, command = command)
                    }
                }
            }
        }
    }
    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("移除外置插件") },
            text = { Text("将删除「${target.name}」的插件文件（dex 与清单），随后宿主立即重建。内置插件不可移除。") },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveExternalPlugin(target.name)
                    pendingRemove = null
                }) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("取消") }
            },
        )
    }
}

// ── 关于 ──────────────────────────────────────────────────

/** 检查更新在界面上的几种状态。 */
private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val release: UpdateChecker.Release) : UpdateUiState
    data class Failed(val message: String) : UpdateUiState
}

/** 关于：当前版本 + 检查更新（读 GitHub Releases，新版可跳浏览器下载）。 */
@Composable
fun AboutSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }

    SettingsSubPage(
        title = "关于",
        subtitle = "当前版本与检查更新",
        onBack = onBack,
    ) {
        GlassCard {
            Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("当前版本", fontSize = UiTokens.textBody)
                        Text(
                            text = "Tools v$currentVersion",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when (state) {
                        is UpdateUiState.Checking -> CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                        else -> TextButton(onClick = {
                            scope.launch {
                                state = UpdateUiState.Checking
                                state = UpdateChecker.check(currentVersion).fold(
                                    onSuccess = { result ->
                                        when (result) {
                                            is UpdateChecker.CheckResult.UpToDate -> UpdateUiState.UpToDate(result.currentVersion)
                                            is UpdateChecker.CheckResult.NewVersion -> UpdateUiState.Available(result.release)
                                        }
                                    },
                                    onFailure = { UpdateUiState.Failed(it.message ?: "未知错误") },
                                )
                            }
                        }) { Text("检查更新") }
                    }
                }

                when (val s = state) {
                    is UpdateUiState.UpToDate -> Text(
                        text = "已是最新版本（v${s.currentVersion}）",
                        fontSize = UiTokens.textBody,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    is UpdateUiState.Failed -> Text(
                        text = "检查失败：${s.message}",
                        fontSize = UiTokens.textBody,
                        color = MaterialTheme.colorScheme.error,
                    )
                    is UpdateUiState.Available -> {
                        // 分隔线留出和列表行一样的左右内边距，别贴着卡片边
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                        Spacer(Modifier.height(UiTokens.spaceSm))
                        Text(
                            text = "发现新版本 v${s.release.version}" +
                                if (s.release.title.isNotBlank() && s.release.title != "v${s.release.version}") {
                                    "（${s.release.title}）"
                                } else {
                                    ""
                                },
                            fontSize = UiTokens.textBody,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (s.release.notes.isNotBlank()) {
                            var expanded by remember { mutableStateOf(false) }
                            Spacer(Modifier.height(UiTokens.spaceXs))
                            Text(
                                text = s.release.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { expanded = !expanded },
                            )
                        }
                        Spacer(Modifier.height(UiTokens.spaceMd))
                        Button(
                            onClick = {
                                val url = s.release.apkUrl ?: s.release.pageUrl
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (s.release.apkUrl != null) "下载更新" else "打开发布页")
                        }
                    }
                    UpdateUiState.Idle -> Unit
                    UpdateUiState.Checking -> Unit
                }
            }
        }
    }
}

// ── 子页外壳与共用小组件 ──────────────────────────────────

/**
 * 设置子页的通用外壳：实心顶栏（带返回）+ 可滚动内容。
 *
 * 子页不是底栏页签，所以**不显示**悬浮胶囊，底部也不用给它让位。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSubPage(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = title,
                subtitle = subtitle,
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = UiTokens.spaceMd,
                    end = UiTokens.spaceMd,
                    top = UiTokens.spaceSm,
                    bottom = UiTokens.spaceXl,
                ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
            content = content,
        )
    }
}

/** 应用占用：APK 本体 + 数据目录（不含缓存，缓存单列在上面）。 */
private fun appFootprint(context: android.content.Context): Long {
    var total = 0L
    runCatching {
        context.dataDir?.listFiles()?.forEach { child ->
            if (child.name != "cache") total += dirSize(child)
        }
    }
    runCatching {
        val ai = context.applicationInfo
        total += File(ai.sourceDir).length()
        ai.splitSourceDirs?.forEach { total += File(it).length() }
    }
    return total
}

@Composable
private fun StorageRow(title: String, desc: String, size: String, action: String, onAction: () -> Unit) {
    GlassListRow(
        title = title,
        subtitle = if (size.isBlank()) desc else "$desc，当前 $size",
        trailing = {
            if (action.isNotEmpty()) {
                TextButton(onClick = onAction) { Text(action) }
            }
        },
    )
}

private fun dirSize(dir: File): Long =
    runCatching { dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)

private fun formatBytes(bytes: Long?): String = when {
    bytes == null -> "统计中…"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    else -> String.format("%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    GlassListRow(
        title = title,
        subtitle = subtitle,
        trailing = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        },
    )
}

/** 一行色板：每个预设一颗圆点，选中的描边加粗并打勾。 */
@Composable
private fun ColorPaletteRow(
    choices: List<ColorChoice>,
    currentHex: String,
    onSelect: (String) -> Unit,
) {
    val current = currentHex.trim().removePrefix("#").uppercase()
    Row(
        horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        for (choice in choices) {
            val selected = choice.hex.uppercase() == current
            val color = choice.color
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(color ?: MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(choice.hex) },
                contentAlignment = Alignment.Center,
            ) {
                if (choice.isDefault) {
                    Text(
                        "默认",
                        fontSize = UiTokens.textMicro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (selected) {
                    Icon(
                        GlassIcons.Check,
                        contentDescription = null,
                        tint = if (color!!.luminance() > 0.55f) {
                            Color(0xFF101114)
                        } else {
                            Color.White
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private fun pluginStateLabel(info: PluginInfo): String = when (info.state) {
    PluginState.LOADED -> "已加载"
    PluginState.SKIPPED_DISABLED -> "已禁用 · 打开开关恢复"
    PluginState.SKIPPED_API_VERSION -> info.message
    PluginState.FAILED -> "加载失败 · " + info.message
}

@Composable
private fun pluginStateColor(state: PluginState) = when (state) {
    PluginState.FAILED, PluginState.SKIPPED_API_VERSION -> MaterialTheme.colorScheme.error
    PluginState.SKIPPED_DISABLED -> MaterialTheme.colorScheme.outline
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** 命令运行器：执行 registerCommand 注册的命令，输出展示在下方（命令扩展点的调用入口）。 */
@Composable
private fun CommandRow(name: String, command: Command) {
    var output by remember(name) { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            fontSize = UiTokens.textCaption,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            output = runCatching { command.execute(emptyList()) }
                .fold({ it }, { "执行失败：" + (it.message ?: it.javaClass.simpleName) })
        }) {
            Text("执行", fontSize = UiTokens.textCaption)
        }
    }
    if (output.isNotBlank()) {
        Text(
            output,
            fontSize = UiTokens.textCaption,
            fontFamily = FontFamily.Monospace,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = UiTokens.spaceXs),
        )
    }
}
