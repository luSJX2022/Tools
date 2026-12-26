package com.qzkt.timetable.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.SectionCard
import com.qzkt.timetable.ui.common.floatingBarOverlay
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.player.link.MediaDownloader
import com.qzkt.timetable.ui.player.link.MediaLinkResolver
import com.qzkt.timetable.ui.player.link.MediaQuality
import com.qzkt.timetable.ui.player.link.ResolveAccountStore
import com.qzkt.timetable.ui.player.link.ResolveHistoryStore
import com.qzkt.timetable.ui.player.link.ResolveSettingsStore
import com.qzkt.timetable.ui.player.link.ResolveTaskCenter
import com.qzkt.timetable.ui.player.link.ResolvedMedia
import com.qzkt.timetable.ui.player.link.canDownloadDirectly
import com.qzkt.timetable.ui.player.link.detectShareLink
import com.qzkt.timetable.ui.player.link.isDashManifest
import com.qzkt.timetable.ui.player.link.isHlsPlaylist
import com.qzkt.timetable.ui.player.link.pickQuality
import com.qzkt.timetable.ui.player.link.withQuality
import com.qzkt.timetable.ui.common.GlassIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 批量解析里的一条结果。 */
private data class BatchItem(
    val input: String,
    val status: String,
    val media: ResolvedMedia? = null,
    val error: String? = null,
    /** 解析时用的请求头：换清晰度（B站要重新取流）时复用。 */
    val headers: Map<String, String> = emptyMap(),
    /** 正在换清晰度。 */
    val switching: Boolean = false,
)

/**
 * 批量解析：一次贴多条链接（一行一条，分享文案整段贴也行），逐条解析。
 *
 * 成功的列出标题和直链，可单条播放、单条加入下载，也能一键全部加入下载任务；
 * 图集没有视频直链，只计入解析成功，下载请到首页单条处理。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolveBatchScreen(
    onBack: () -> Unit,
    onPlay: (com.qzkt.timetable.data.anime.AnimePlayRequest) -> Unit,
    onSelectTab: (ResolveTab) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolver = remember { MediaLinkResolver() }
    val historyStore = remember { ResolveHistoryStore(context) }
    val settingsStore = remember { ResolveSettingsStore(context) }
    val accountStore = remember { ResolveAccountStore(context) }
    val taskCenter = remember { ResolveTaskCenter.get(context) }
    val taskBadge by taskCenter.activeCount.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }

    // 返回（按钮 / 系统返回键）与其他工具统一：退出整个解析模块回工具页，不在页签间绕圈
    BackHandler(onBack = onBack)

    var input by rememberSaveable { mutableStateOf("") }
    var headersInput by rememberSaveable { mutableStateOf("") }
    var headersExpanded by rememberSaveable { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var doneCount by remember { mutableStateOf(0) }
    val items = remember { mutableStateListOf<BatchItem>() }
    // 本次批量下载的清晰度上限（0=最高画质）；初值取设置里的默认值
    var maxHeight by rememberSaveable { mutableStateOf(settingsStore.load().downloadMaxHeight) }

    /**
     * 按限高挑一档并拿到它的地址。
     *
     * 地址已在手（抖音各档 / HLS 变体）直接换；B站其它档要按 qn 重新解析一次。
     * 换不到（接口失败 / 平台只给这一档）就退回原结果，不让整条解析失败。
     */
    suspend fun pickForBatch(
        line: String,
        headers: Map<String, String>,
        media: ResolvedMedia,
        limit: Int,
    ): ResolvedMedia {
        if (limit <= 0 || !hasChoice(media.qualities)) return media
        val option = pickQuality(media.qualities, limit) ?: return media
        if (option.key == media.qualityKey) return media
        if (option.url.isNotBlank()) return media.withQuality(option.key)
        return runCatching { resolver.resolve(line, headers, option.key) }.getOrDefault(media)
    }

    fun startBatch() {
        if (running) return
        val lines = input.lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (lines.isEmpty()) return
        val settings = settingsStore.load()
        val userHeaders = parseHeaderBlock(headersInput).ifEmpty { parseHeaderBlock(settings.defaultHeaders) }
        val limit = maxHeight
        items.clear()
        items.addAll(lines.map { BatchItem(it, "等待中") })
        doneCount = 0
        running = true
        scope.launch {
            lines.forEachIndexed { index, line ->
                items[index] = items[index].copy(status = "解析中")
                val item = try {
                    val link = detectShareLink(line)
                    if (link != null) {
                        // 对应平台存了账号就自动带 Cookie；手填 / 默认头里已有 Cookie 时不覆盖
                        val headers = if (userHeaders.containsKey("Cookie")) {
                            userHeaders
                        } else {
                            accountStore.cookieFor(link.platform)?.let { userHeaders + ("Cookie" to it) } ?: userHeaders
                        }
                        val media = pickForBatch(line, headers, resolver.resolve(line, headers), limit)
                        if (settings.saveHistory) {
                            historyStore.add(link.platform.label, media.title ?: line.take(40), line)
                        }
                        BatchItem(line, "成功", media = media, headers = headers)
                    } else {
                        val url = normalizeBatchUrl(line)
                        if (url == null) {
                            BatchItem(line, "失败", error = "看不出来这是个链接")
                        } else {
                            val plain = ResolvedMedia(url = url, title = null, headers = userHeaders, platform = null)
                            val media = if (isHlsPlaylist(url)) {
                                val qualities = MediaDownloader().hlsQualities(url, userHeaders)
                                if (hasChoice(qualities)) {
                                    val withQualities = plain.copy(qualities = qualities, qualityKey = qualities.first().key)
                                    pickForBatch(line, userHeaders, withQualities, limit)
                                } else {
                                    plain
                                }
                            } else {
                                plain
                            }
                            BatchItem(line, "成功", media = media, headers = userHeaders)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    BatchItem(line, "失败", error = e.message ?: e.toString())
                }
                items[index] = item
                doneCount = index + 1
            }
            running = false
        }
    }

    /** 单条换清晰度：地址在手就本地换，B站其它档带着 qn 重新解析。 */
    fun switchItemQuality(index: Int, option: MediaQuality) {
        val item = items.getOrNull(index) ?: return
        val media = item.media ?: return
        if (item.switching || option.key == media.qualityKey) return
        if (option.url.isNotBlank()) {
            items[index] = item.copy(media = media.withQuality(option.key))
            return
        }
        scope.launch {
            items[index] = item.copy(switching = true)
            val switched = runCatching { resolver.resolve(item.input, item.headers, option.key) }.getOrNull()
            items[index] = items[index].copy(
                media = switched ?: media,
                switching = false,
                error = if (switched == null) "换清晰度失败，仍用原来那一档" else null,
            )
        }
    }

    fun enqueueOne(item: BatchItem) {
        val media = item.media ?: return
        if (media.url.isBlank()) return
        val added = taskCenter.enqueue(
            title = media.title ?: item.input.take(40),
            url = media.url,
            headers = media.headers,
            videoUrl = media.videoUrl,
            audioUrl = media.audioUrl,
        )
        scope.launch {
            snackbarHost.showSnackbar(if (added) "已加入下载任务" else "这条已经在下载队列里了")
        }
    }

    Scaffold(
        topBar = {
            // 玻璃顶栏：副标题报这次批量解析的进度 / 条数
            GlassTopBar(
                masked = false,
                title = "批量解析",
                subtitle = when {
                    running -> "正在解析 $doneCount/${items.size} 条"
                    items.isNotEmpty() -> "共 ${items.size} 条链接"
                    else -> "一次贴多条链接，逐条解析"
                },
                onBack = onBack,
            )
        },
        bottomBar = {
            // floatingBarOverlay：底栏不占布局，浮在内容之上，内容从胶囊底下穿过去
            ResolveTabBar(
                selected = ResolveTab.BATCH,
                onSelect = onSelectTab,
                taskBadge = taskBadge,
                modifier = Modifier.floatingBarOverlay(),
            )
        },
        snackbarHost = {
            // 提示条浮在胶囊之上，别被胶囊压住
            Box(modifier = Modifier.padding(bottom = floatingTabBarBottomInset())) {
                SnackbarHost(snackbarHost)
            }
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
                .padding(
                    start = UiTokens.spaceMd,
                    end = UiTokens.spaceMd,
                    top = UiTokens.spaceSm,
                    bottom = UiTokens.spaceSm + floatingTabBarBottomInset(),
                ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            // 输入区也收进一张玻璃卡：长文本、请求头折叠、清晰度、主按钮不再散落一列
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(UiTokens.spaceLg),
                    verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = {
                            Text("一行一条链接，分享文案整段贴也行", style = MaterialTheme.typography.bodySmall)
                        },
                        textStyle = MaterialTheme.typography.bodySmall,
                        minLines = 4,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    val headerCount = remember(headersInput) { parseHeaderBlock(headersInput).size }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AbsoluteRoundedCornerShape(UiTokens.radiusSm))
                            .clickable { headersExpanded = !headersExpanded }
                            .padding(horizontal = UiTokens.spaceXs, vertical = UiTokens.spaceSm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            GlassIcons.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(UiTokens.spaceSm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "请求头（防盗链用）",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (headerCount == 0) "不填就用设置里的默认值" else "已填 $headerCount 条",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            if (headersExpanded) GlassIcons.KeyboardArrowUp else GlassIcons.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (headersExpanded) {
                        OutlinedTextField(
                            value = headersInput,
                            onValueChange = { headersInput = it },
                            label = { Text("每行一个「名称: 值」", style = MaterialTheme.typography.bodySmall) },
                            textStyle = MaterialTheme.typography.bodySmall,
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "下载清晰度",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MaxHeightPicker(value = maxHeight, onChange = { maxHeight = it })
                    }
                    Text(
                        text = "按这个上限取每条链接不超过它的最高一档；解析完还能逐条改。B站 1080P 需要登录账号。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        onClick = { startBatch() },
                        enabled = input.isNotBlank() && !running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (running) "解析中 $doneCount/${items.size}…" else "开始批量解析")
                    }
                }
            }

            if (items.isEmpty()) {
                GlassEmptyState(
                    icon = GlassIcons.Link,
                    title = "还没有解析结果",
                    message = "一次贴多条链接（分享文案整段贴也行），这里会逐条列出解析结果。",
                )
            }

            if (items.isNotEmpty()) {
                val okItems = items.filter { it.status == "成功" && it.media != null }
                val downloadable = okItems.filter {
                    val url = it.media!!.url
                    url.isNotBlank() && (canDownloadDirectly(url) || isHlsPlaylist(url)) && !isDashManifest(url)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "成功 ${okItems.size} 条 / 共 ${items.size} 条",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (downloadable.isNotEmpty() && !running) {
                        TextButton(onClick = {
                            var added = 0
                            for (item in downloadable) {
                                val media = item.media!!
                                val addedOne = taskCenter.enqueue(
                                    title = media.title ?: item.input.take(40),
                                    url = media.url,
                                    headers = media.headers,
                                    videoUrl = media.videoUrl,
                                    audioUrl = media.audioUrl,
                                )
                                if (addedOne) added++
                            }
                            scope.launch {
                                snackbarHost.showSnackbar(
                                    if (added > 0) "已加入 $added 条下载任务，去「任务」页看进度" else "这些链接都已在下载队列里",
                                )
                            }
                        }) { Text("全部下载") }
                    }
                }
                if (running) {
                    LinearProgressIndicator(
                        progress = { doneCount.toFloat() / items.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                for (itemIndex in items.indices) {
                    val item = items[itemIndex]
                    SectionCard(item.input.take(60)) {
                        when (item.status) {
                            "等待中", "解析中" -> GlassLoadingState(message = item.status)
                            "失败" -> Text(
                                text = "解析失败：" + (item.error ?: "未知原因"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            else -> {
                                val media = item.media
                                if (media != null) {
                                    Text(
                                        text = media.title ?: media.url,
                                        fontSize = UiTokens.textBody,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = listOfNotNull(
                                        media.platform?.label,
                                        media.author,
                                        if (media.images.isNotEmpty()) "图集 ${media.images.size} 张" else null,
                                    ).joinToString(" · ")
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (media.url.isNotBlank()) {
                                            TextButton(onClick = {
                                                StreamHeaders.set(media.headers)
                                                onPlay(
                                                    com.qzkt.timetable.data.anime.AnimePlayRequest(
                                                        url = media.url,
                                                        title = media.title ?: "",
                                                        description = media.description,
                                                        pic = media.cover,
                                                        videoUrl = media.videoUrl,
                                                        audioUrl = media.audioUrl,
                                                        // 同收藏夹那条：把可切换信息带过去，
                                                        // 否则从批量页进播放器同样切不了清晰度 / 选集
                                                        qualities = media.qualities,
                                                        qualityKey = media.qualityKey,
                                                        resolveInput = item.input,
                                                        parts = media.parts,
                                                        partIndex = media.partIndex,
                                                    ),
                                                )
                                            }) { Text("播放") }
                                            val url = media.url
                                            if (canDownloadDirectly(url) || isHlsPlaylist(url)) {
                                                TextButton(onClick = { enqueueOne(item) }) { Text("下载") }
                                            }
                                            if (hasChoice(media.qualities)) {
                                                QualityPicker(
                                                    qualities = media.qualities,
                                                    selectedKey = media.qualityKey,
                                                    switching = item.switching,
                                                    onPick = { option -> switchItemQuality(itemIndex, option) },
                                                    hint = "换档后这条的播放和下载都用新地址；B站换档要重新取一次地址。",
                                                )
                                            }
                                        } else if (media.images.isNotEmpty()) {
                                            Text(
                                                text = "图集请到首页单条解析后下载",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 和首页一致的地址补全：没写协议时补 https。 */
private fun normalizeBatchUrl(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    return if (text.startsWith("http://", true) || text.startsWith("https://", true) ||
        text.startsWith("rtsp://", true) || text.startsWith("rtmp://", true)
    ) {
        text
    } else {
        "https://$text"
    }
}