package com.qzkt.timetable.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qzkt.timetable.data.anime.AnimePlayRequest
import com.qzkt.timetable.ui.common.SectionCard
import com.qzkt.timetable.ui.player.link.MediaDownloader
import com.qzkt.timetable.ui.player.link.MediaLinkResolver
import com.qzkt.timetable.ui.player.link.MediaQuality
import com.qzkt.timetable.ui.player.link.ResolvedMedia
import com.qzkt.timetable.ui.player.link.ResolveAccountStore
import com.qzkt.timetable.ui.player.link.ResolveHistoryStore
import com.qzkt.timetable.ui.player.link.ResolveSettingsStore
import com.qzkt.timetable.ui.player.link.ResolveTaskCenter
import com.qzkt.timetable.ui.player.link.canDownloadDirectly
import com.qzkt.timetable.ui.player.link.detectShareLink
import com.qzkt.timetable.ui.player.link.isDashManifest
import com.qzkt.timetable.ui.player.link.isHlsPlaylist
import com.qzkt.timetable.ui.player.link.pickQuality
import com.qzkt.timetable.ui.player.link.withQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 把用户填的流媒体地址整成能用的 URL。
 *
 * 只填域名/路径时补 https；按后缀在 Media3 那边会自动选解析器
 * （`.m3u8` → HLS、`.mpd` → DASH、其余按普通媒体流）。
 */
private fun normalizeStreamUrl(raw: String): String? {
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

/**
 * 链接解析：从播放器里单独拆出来的入口。
 *
 * B站 / 抖音的**分享链接**（短链、或者夹在一堆说明文字里的地址）先联网换成一条
 * 真实地址再交给播放器；普通流地址（`.m3u8` / 直链）不走解析直接播。
 * 防盗链站可以在「请求头」里补 Referer / User-Agent，见 [StreamHeaders]。
 *
 * 解析成功后**停留在本页**展示作品信息（封面 / 作者 / 发布时间 / 播放量 / 简介 / 直链），
 * 点「播放」才跳到播放器页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolveScreen(
    onBack: () -> Unit,
    onPlay: (AnimePlayRequest) -> Unit,
    onSelectTab: (ResolveTab) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val linkResolver = remember { MediaLinkResolver() }
    val historyStore = remember { ResolveHistoryStore(context) }
    val settingsStore = remember { ResolveSettingsStore(context) }
    val accountStore = remember { ResolveAccountStore(context) }
    val taskCenter = remember { ResolveTaskCenter.get(context) }
    val taskBadge by taskCenter.activeCount.collectAsState()
    // 最近解析：输入为空时列出来，点一下直接重新解析
    var history by remember { mutableStateOf(historyStore.entries()) }
    val keyboard = LocalSoftwareKeyboardController.current

    var urlInput by rememberSaveable { mutableStateOf("") }
    var headersInput by rememberSaveable { mutableStateOf("") }
    var headersExpanded by rememberSaveable { mutableStateOf(false) }
    // 分享链接要先联网才能换到真实地址，解析期间按钮显示「解析中…」，防止重复点
    var resolving by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf<String?>(null) }
    var resolved by remember { mutableStateOf<ResolvedMedia?>(null) }
    // 解析时用的原文和请求头：换清晰度要拿它重新解析一次（B站换档得再问接口）
    var lastInput by remember { mutableStateOf("") }
    var lastHeaders by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 正在换清晰度（重新解析中）
    var switchingQuality by remember { mutableStateOf(false) }
    // 「已加入下载任务」之类的轻提示
    val snackbarHost = remember { SnackbarHostState() }

    /**
     * 按设置里的默认清晰度预选一档。
     *
     * 各档地址已经在手（抖音 / HLS）时直接换；B站其它档要再问一次接口，
     * 这里顺手换好，换不到（接口失败 / 平台只给这一档）就退回原结果。
     */
    suspend fun applyDefaultQuality(
        media: ResolvedMedia,
        maxHeight: Int,
        input: String,
        headers: Map<String, String>,
    ): ResolvedMedia {
        if (maxHeight <= 0 || !hasChoice(media.qualities)) return media
        val picked = pickQuality(media.qualities, maxHeight) ?: return media
        if (picked.key == media.qualityKey) return media
        if (picked.url.isNotBlank()) return media.withQuality(picked.key)
        return runCatching { linkResolver.resolve(input, headers, picked.key) }.getOrDefault(media)
    }

    /** 换到指定档位：地址在手就本地换，否则带着档位重新解析一次。 */
    fun switchQuality(option: MediaQuality) {
        val current = resolved ?: return
        if (option.key == current.qualityKey || switchingQuality) return
        if (option.url.isNotBlank()) {
            val switched = current.withQuality(option.key)
            resolved = switched
            StreamHeaders.set(switched.headers)
            return
        }
        if (lastInput.isBlank()) return
        scope.launch {
            switchingQuality = true
            lastError = null
            try {
                val media = linkResolver.resolve(lastInput, lastHeaders, option.key)
                StreamHeaders.set(media.headers)
                resolved = media
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = "换清晰度失败：" + (e.message ?: e.toString())
            } finally {
                switchingQuality = false
            }
        }
    }

    fun resolve() {
        if (urlInput.isBlank() || resolving) return
        val raw = urlInput.trim()
        val settings = settingsStore.load()
        // 没手填请求头时用模块设置里的默认值兜底
        val userHeaders = parseHeaderBlock(headersInput).ifEmpty { parseHeaderBlock(settings.defaultHeaders) }
        keyboard?.hide()

        val link = detectShareLink(raw)
        if (link == null) {
            // 不是分享链接，就当普通流地址处理：没有平台信息，直接给直链结果
            val url = normalizeStreamUrl(raw)
            if (url == null) {
                lastError = "看不出来这是个链接，检查一下再试"
                return
            }
            StreamHeaders.set(userHeaders)
            urlInput = ""
            lastInput = raw
            lastHeaders = userHeaders
            val plain = ResolvedMedia(
                url = url,
                title = null,
                headers = userHeaders,
                platform = null,
            )
            resolved = plain
            // HLS 主列表里有多档变体：列出来让用户选清晰度（拿不到就按单档处理）
            if (isHlsPlaylist(url)) {
                scope.launch {
                    val qualities = MediaDownloader().hlsQualities(url, userHeaders)
                    if (hasChoice(qualities)) {
                        val withQualities = plain.copy(qualities = qualities, qualityKey = qualities.first().key)
                        resolved = applyDefaultQuality(withQualities, settings.downloadMaxHeight, raw, userHeaders)
                        StreamHeaders.set(resolved?.headers ?: userHeaders)
                    }
                }
            }
            return
        }

        // 设置里存了对应平台的账号就自动带 Cookie；手填 / 默认头里已有 Cookie 时不覆盖
        val headersWithAccount = if (userHeaders.containsKey("Cookie")) {
            userHeaders
        } else {
            accountStore.cookieFor(link.platform)?.let { userHeaders + ("Cookie" to it) } ?: userHeaders
        }

        // 分享链接：先联网换成一条真实地址，再把平台要求的请求头一起交给播放器
        scope.launch {
            resolving = true
            lastError = null
            try {
                val media = linkResolver.resolve(raw, headersWithAccount)
                val picked = applyDefaultQuality(media, settings.downloadMaxHeight, raw, headersWithAccount)
                StreamHeaders.set(picked.headers)
                urlInput = ""
                lastInput = raw
                lastHeaders = headersWithAccount
                resolved = picked
                // 记进解析历史：标题拿不到的用地址顶一下；设置里关了就不记
                if (settings.saveHistory) {
                    historyStore.add(link.platform.label, media.title ?: raw.take(40), raw)
                    history = historyStore.entries()
                }
            } catch (e: CancellationException) {
                throw e   // 页面被销毁时的正常取消，不算解析失败
            } catch (e: Exception) {
                lastError = "解析失败：" + (e.message ?: e.toString())
            } finally {
                resolving = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("链接解析") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        bottomBar = {
            // 模块专属底栏：首页就是本页，批量 / 任务 / 设置都是模块内独立页面
            ResolveTabBar(selected = ResolveTab.HOME, onSelect = onSelectTab, taskBadge = taskBadge)
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
        // 底部手势条留白交给悬浮底栏自己处理，内容区只吃顶部 insets，避免重复垫高
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("视频链接 / 分享链接", style = MaterialTheme.typography.bodySmall) },
                placeholder = {
                    Text(
                        "B站、抖音、芒果 TV 的分享链接，或 https://…/index.m3u8",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { resolve() }),
                modifier = Modifier.fillMaxWidth(),
            )

            // 防盗链：不少站要带 Referer / User-Agent 才给数据，默认收起
            val headerCount = remember(headersInput) { parseHeaderBlock(headersInput).size }
            TextButton(
                onClick = { headersExpanded = !headersExpanded },
                modifier = Modifier.padding(start = 12.dp),
            ) {
                Text(
                    text = if (headerCount == 0) "请求头（防盗链用）" else "请求头（已填 $headerCount 条）",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (headersExpanded) {
                OutlinedTextField(
                    value = headersInput,
                    onValueChange = { headersInput = it },
                    label = { Text("每行一个「名称: 值」", style = MaterialTheme.typography.bodySmall) },
                    placeholder = {
                        Text(
                            "Referer: https://www.example.com/\n" +
                                "User-Agent: Mozilla/5.0 (Linux; Android 16)\n" +
                                "Cookie: SESSDATA=…（B站 1080P 需要）",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Button(
                onClick = { resolve() },
                enabled = urlInput.isNotBlank() && !resolving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (resolving) "解析中…" else if (resolved != null) "重新解析" else "解析")
            }

            Text(
                text = "支持 B站 / 抖音 / 芒果 TV 的分享链接（短链、带说明文字都行）和抖音音乐链接，图集会列出每张图，" +
                    "图文 / 视频带的 BGM 能播能下；普通流地址（.m3u8 / 直链）不走解析直接给直链。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            lastError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // 输入为空时露出最近解析：点一下直接把当时的原文填回去解析
            if (urlInput.isBlank() && history.isNotEmpty()) {
                SectionCard("最近解析") {
                    history.take(8).forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    urlInput = entry.input
                                    resolve()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title ?: entry.input,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = entry.platform +
                                        " · " + formatDate(entry.at / 1000),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            historyStore.clear()
                            history = emptyList()
                        },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("清空历史") }
                }
            }

            resolved?.let { media ->
                ResolvedCard(
                    media = media,
                    onPlay = onPlay,
                    onMessage = { message -> scope.launch { snackbarHost.showSnackbar(message) } },
                    resolveInput = lastInput,
                    switchingQuality = switchingQuality,
                    onPickQuality = { option -> switchQuality(option) },
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * 解析结果卡：封面 / 标题 / 作者 / 发布时间 / 播放量 / 简介 / 直链（可复制）+ 播放按钮。
 *
 * 有多档清晰度时在直链上方给一个「清晰度」按钮，选中的那一档决定播放和下载用的地址。
 */
@Composable
private fun ResolvedCard(
    media: ResolvedMedia,
    onPlay: (AnimePlayRequest) -> Unit,
    onMessage: (String) -> Unit,
    /** 原始解析输入：换清晰度 / 换集时重新解析要用，所以要一路带到播放页。 */
    resolveInput: String = "",
    switchingQuality: Boolean = false,
    onPickQuality: (MediaQuality) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val taskCenter = remember { ResolveTaskCenter.get(context) }
    // 图集 / 图文的图片查看器：null = 关闭，非空 = 打开并定位到这一张
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    var copiedMusic by remember { mutableStateOf(false) }
    LaunchedEffect(copiedMusic) {
        if (copiedMusic) {
            delay(1500)
            copiedMusic = false
        }
    }
    // 背景音乐下载状态：null = 空闲，"下载中" / 完成或失败的结果文本
    var musicDownloadStatus by remember { mutableStateOf<String?>(null) }

    SectionCard("解析结果") {
        Row {
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(enabled = media.images.isNotEmpty()) { viewerIndex = 0 },
                contentAlignment = Alignment.Center,
            ) {
                if (media.cover != null) {
                    AsyncImage(
                        model = media.cover,
                        contentDescription = "封面",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "无封面",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = media.title ?: "未命名视频",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                media.author?.let { author ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val metaLine = listOfNotNull(
                    media.publishTime?.let { "发布于 ${formatDate(it)}" },
                    media.playCount?.let { "播放 ${formatCount(it)}" },
                ).joinToString(" · ")
                if (metaLine.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        media.description?.let { description ->
            Spacer(Modifier.height(10.dp))
            var expanded by remember(description) { mutableStateOf(false) }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { expanded = !expanded },
            )
        }

        Spacer(Modifier.height(10.dp))

        if (media.images.isNotEmpty()) {
            // 抖音图集：直接渲染缩略图网格，点图看大图，每张右上角单独下载
            Text(
                text = "图集（共 ${media.images.size} 张）",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            // 每张的下载状态：index → 「下载中」/「已保存」/「失败」，没在表里就是未下载
            val imageStatus = remember { mutableStateMapOf<Int, String>() }
            val imageDownloader = remember { MediaDownloader() }
            val baseName = (media.title ?: "抖音图集")
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(40)

            fun downloadOne(index: Int, imageUrl: String) {
                if (imageStatus[index] == "下载中") return
                scope.launch {
                    imageStatus[index] = "下载中"
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val target = VideoDownloadStore(context).prepare("$baseName-${index + 1}.jpg")
                            try {
                                imageDownloader.download(imageUrl, emptyMap(), target.open()) { _, _ -> }
                                target.finish()
                                "已保存"
                            } catch (e: CancellationException) {
                                target.abort()
                                throw e
                            } catch (e: Exception) {
                                target.abort()
                                throw e
                            }
                        }.getOrElse { if (it is CancellationException) throw it else "失败" }
                    }
                    imageStatus[index] = result
                }
            }

            media.images.chunked(3).forEachIndexed { rowIndex, rowImages ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowImages.forEachIndexed { colIndex, imageUrl ->
                        val index = rowIndex * 3 + colIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(3f / 4f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { viewerIndex = index },
                        ) {
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = "图 ${index + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            // 单张下载按钮（下载中换成进度圈，结果盖个小角标）
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                when (imageStatus[index]) {
                                    "下载中" -> CircularProgressIndicator(
                                        modifier = Modifier.padding(7.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White,
                                    )
                                    else -> IconButton(
                                        onClick = { downloadOne(index, imageUrl) },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Download,
                                            contentDescription = "下载图 ${index + 1}",
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            }
                            imageStatus[index]?.takeIf { it != "下载中" }?.let { status ->
                                Text(
                                    text = status,
                                    fontSize = 10.sp,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (status == "已保存") Color(0xFF2E7D32) else Color(0xFFB3261E),
                                        )
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    // 最后一行不满 3 张时用空占位补齐，weight 才对得齐
                    repeat(3 - rowImages.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = "点图片看大图，右上角图标单张下载，保存到相册（Movies 目录）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(6.dp))
            var galleryStatus by remember(media.images) { mutableStateOf<String?>(null) }
            var downloadingImages by remember(media.images) { mutableStateOf(false) }
            Button(
                onClick = {
                    if (downloadingImages) return@Button
                    scope.launch {
                        downloadingImages = true
                        var ok = 0
                        var fail = 0
                        withContext(Dispatchers.IO) {
                            media.images.forEachIndexed { index, imageUrl ->
                                galleryStatus = "正在下载 ${index + 1}/${media.images.size} 张…"
                                val target = runCatching {
                                    VideoDownloadStore(context).prepare("$baseName-${index + 1}.jpg")
                                }.getOrNull()
                                if (target == null) {
                                    fail++
                                    return@forEachIndexed
                                }
                                try {
                                    imageDownloader.download(imageUrl, emptyMap(), target.open()) { _, _ -> }
                                    target.finish()
                                    ok++
                                } catch (e: CancellationException) {
                                    target.abort()
                                    throw e
                                } catch (e: Exception) {
                                    target.abort()
                                    fail++
                                }
                            }
                        }
                        galleryStatus = "完成：成功 $ok 张" + if (fail > 0) "，失败 $fail 张" else ""
                        downloadingImages = false
                    }
                },
                enabled = !downloadingImages,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (downloadingImages) "下载中…" else "下载全部图片") }
            galleryStatus?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            if (hasChoice(media.qualities)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("清晰度", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    QualityPicker(
                        qualities = media.qualities,
                        selectedKey = media.qualityKey,
                        switching = switchingQuality,
                        onPick = onPickQuality,
                        hint = "选中后播放和下载都用这一档；B站换档要重新取一次地址，" +
                            "1080P 及以上需要在设置里登录账号。",
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            Text("视频直链", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = media.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(media.url))
                    copied = true
                }) { Text(if (copied) "已复制" else "复制") }
                if (canDownloadDirectly(media.url) || isHlsPlaylist(media.url)) {
                    TextButton(onClick = {
                        val added = taskCenter.enqueue(
                            title = media.title ?: "视频",
                            url = media.url,
                            headers = media.headers,
                            videoUrl = media.videoUrl,
                            audioUrl = media.audioUrl,
                        )
                        onMessage(if (added) "已加入下载任务，去「任务」页看进度" else "这条已经在下载队列里了")
                    }) { Text("下载") }
                }
            }
            if (isDashManifest(media.url)) {
                Text(
                    text = "DASH 播放列表暂不支持下载，可直接播放",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 图集 / 图文：内置查看器（点封面或任意一条图链打开，左右翻页）
        if (viewerIndex != null && media.images.isNotEmpty()) {
            ImageViewerDialog(
                images = media.images,
                initialIndex = viewerIndex ?: 0,
                onDismiss = { viewerIndex = null },
            )
        }

        media.musicUrl?.let { musicUrl ->
            Spacer(Modifier.height(10.dp))
            Text("背景音乐", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = media.musicTitle ?: "未命名音乐",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(musicUrl))
                    copiedMusic = true
                }) { Text(if (copiedMusic) "已复制" else "复制") }
                // 下载存到音乐库 Music/qzkt/；抖音的地址常常没有后缀，按 m4a 存
                val musicDownloading = musicDownloadStatus == "下载中"
                TextButton(
                    onClick = {
                        if (musicDownloading) return@TextButton
                        scope.launch {
                            musicDownloadStatus = "下载中"
                            musicDownloadStatus = withContext(Dispatchers.IO) {
                                runCatching {
                                    val ext = musicUrl.substringAfterLast('.', "")
                                        .lowercase().takeIf { it in listOf("mp3", "m4a", "aac") } ?: "m4a"
                                    val base = (media.musicTitle ?: media.title ?: "抖音BGM")
                                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                        .take(40)
                                    val target = VideoDownloadStore(context).prepareAudio("$base.$ext")
                                    try {
                                        MediaDownloader().download(musicUrl, emptyMap(), target.open()) { _, _ -> }
                                        target.finish()
                                        "已保存到 " + target.location
                                    } catch (e: CancellationException) {
                                        target.abort()
                                        throw e
                                    } catch (e: Exception) {
                                        target.abort()
                                        "下载失败"
                                    }
                                }.getOrElse { if (it is CancellationException) throw it else "下载失败" }
                            }
                        }
                    },
                    enabled = !musicDownloading,
                ) { Text(if (musicDownloading) "下载中…" else "下载") }
                TextButton(onClick = {
                    val added = taskCenter.enqueue(
                        media.musicTitle ?: media.title ?: "BGM",
                        musicUrl,
                        media.headers,
                        audio = true,
                    )
                    onMessage(if (added) "BGM 已加入下载任务" else "这条已经在下载队列里了")
                }) { Text("加入任务") }
            }
            musicDownloadStatus?.takeIf { it != "下载中" }?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // 图文作品没有视频，BGM 是它唯一能直接播的；视频作品也能单独听 BGM
            Button(
                onClick = {
                    onPlay(
                        AnimePlayRequest(
                            url = musicUrl,
                            title = "BGM · " + (media.musicTitle ?: media.title ?: ""),
                            description = media.description,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("播放 BGM") }
        }

        media.warning?.let { warning ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = warning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 图集没有视频可播，不放播放按钮
        if (media.url.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    onPlay(
                        AnimePlayRequest(
                            url = media.url,
                            title = media.title ?: "",
                            description = media.description,
                            pic = media.cover,
                            // DASH 音视频分离流：播放器合并播放，画质不再受 MP4 档位限制
                            videoUrl = media.videoUrl,
                            audioUrl = media.audioUrl,
                            // 清晰度 / 分集：播放页要拿这些才能切档、切集
                            qualities = media.qualities,
                            qualityKey = media.qualityKey,
                            // 原始输入留着，换清晰度 / 换集时重新解析要用
                            resolveInput = resolveInput,
                            parts = media.parts,
                            partIndex = media.partIndex,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("播放")
            }
        }
    }
}

/** 全屏图片查看器：左右翻页看大图。 */
@Composable
private fun ImageViewerDialog(images: List<String>, initialIndex: Int, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pagerState = androidx.compose.foundation.pager.rememberPagerState(
            initialPage = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        ) { images.size }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            androidx.compose.foundation.pager.HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                AsyncImage(
                    model = images[page],
                    contentDescription = "图 ${page + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                text = "${pagerState.currentPage + 1}/${images.size}",
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
            }
        }
    }
}

/** epoch 秒 → 「2026年10月1日」。 */
private fun formatDate(epochSeconds: Long): String =
    java.time.Instant.ofEpochSecond(epochSeconds).atZone(java.time.ZoneId.systemDefault())
        .let { "${it.year}年${it.monthValue}月${it.dayOfMonth}日" }

/** 播放量按中文习惯缩写：1.2亿 / 45.6万 / 789。 */
private fun formatCount(count: Long): String = when {
    count >= 100_000_000L -> String.format("%.1f亿", count / 100_000_000.0)
    count >= 10_000L -> String.format("%.1f万", count / 10_000.0)
    else -> count.toString()
}
