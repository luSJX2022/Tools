package com.qzkt.timetable.ui.player

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.qzkt.timetable.anime.R
import com.qzkt.timetable.data.anime.AnimePlayRequest
import com.qzkt.timetable.ui.player.link.MediaDownloader
import com.qzkt.timetable.ui.player.link.canDownloadDirectly
import com.qzkt.timetable.ui.player.link.downloadableDashFileName
import com.qzkt.timetable.ui.player.link.downloadableFileName
import com.qzkt.timetable.ui.player.link.isDashManifest
import com.qzkt.timetable.ui.player.link.isHlsPlaylist
import com.qzkt.timetable.ui.player.link.readableSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.qzkt.timetable.ui.player.link.MediaLinkResolver
import com.qzkt.timetable.ui.player.link.MediaPart
import com.qzkt.timetable.ui.player.link.MediaQuality
import com.qzkt.timetable.ui.common.GlassIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * 让 [MediaQuality] 扛得住 Activity 重建（进全屏会旋转屏幕）。
 *
 * 不直接 `remember`：旋转后列表会清空，清晰度面板就变成空的 —— 这正是
 * 「进全屏后调不了清晰度」的根因。
 *
 * Savable 只接受 Bundle 能装的基本类型，所以把每个字段摊平成字符串。
 */
private val storedQualitiesSaver = listSaver<List<MediaQuality>, String>(
    save = { list ->
        list.flatMap { q ->
            listOf(
                q.key, q.label, q.url,
                q.height.toString(), q.bandwidth.toString(),
                (q.size ?: -1L).toString(), q.note.orEmpty(),
                // 请求头编码成 k=v 用换行分隔（消息头里不会有换行）
                q.headers.entries.joinToString("\n") { it.key + "=" + it.value },
            )
        }
    },
    restore = { flat ->
        flat.chunked(8).mapNotNull { c ->
            if (c.size < 8) return@mapNotNull null
            MediaQuality(
                key = c[0],
                label = c[1],
                url = c[2],
                headers = c[7].split("\n").filter { it.isNotBlank() }
                    .associate { it.substringBefore("=") to it.substringAfter("=") },
                height = c[3].toIntOrNull() ?: 0,
                bandwidth = c[4].toLongOrNull() ?: 0L,
                size = c[5].toLongOrNull()?.takeIf { it >= 0 },
                note = c[6].ifBlank { null },
            )
        }
    },
)

/**
 * 让 [MediaPart] 扛得住 Activity 重建。
 *
 * 同样重要：进全屏旋转后分P列表会清空，选集面板就没了。
 */
private val storedPartsSaver = listSaver<List<MediaPart>, String>(
    save = { list ->
        list.flatMap { p ->
            listOf(
                p.label,
                p.page.toString(),
                p.link,
                p.resolvedUrl.orEmpty(),
                p.videoUrl.orEmpty(),
                p.audioUrl.orEmpty(),
            )
        }
    },
    restore = { flat ->
        flat.chunked(6).mapNotNull { c ->
            if (c.size < 6) return@mapNotNull null
            MediaPart(
                label = c[0],
                page = c[1].toIntOrNull() ?: 0,
                link = c[2],
                resolvedUrl = c[3].ifBlank { null },
                videoUrl = c[4].ifBlank { null },
                audioUrl = c[5].ifBlank { null },
            )
        }
    },
)

/**
 * 播放器页面（不在工具页显示，由「影视」选集和「链接解析」跳进来）。
 *
 * 解码用 Android 自带的媒体框架（Media3/ExoPlayer），走系统解码器，常见格式都能放。
 *
 * **播放器不在这个页面里**，而在 [PlaybackService] 里；这里通过 [MediaController] 连上去控制它。
 * 这样切后台 / 锁屏 / 页面被回收都还能继续放，通知栏和蓝牙耳机也能控制。
 *
 * 需要防盗链的站可以在解析页的「请求头」里补 Referer / User-Agent，见 [StreamHeaders]。
 *
 * 正在播的那一路也能**下载到本地**（Android 10+ 落在 `Movies/qzkt/`，见 [VideoDownloadStore]），
 * 用的是和播放完全相同的请求头 —— 少了 Referer/UA，CDN 会给 403。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    /** 是否全屏。状态由外层持有，这样全屏时外层能把底部页签一起收起来。 */
    fullscreen: Boolean = false,
    onFullscreenChange: (Boolean) -> Unit = {},
    /** 番剧页交过来的播放请求；组合时消费一次。 */
    playRequest: AnimePlayRequest? = null,
    onPlayRequestConsumed: () -> Unit = {},
    /** 番剧播放会话（含整部番剧集列表），放在 AnimeViewModel 里跨页面存活 ——
     *  退出播放器再从工具页进来，「选集」还是这部番。 */
    animeSession: AnimePlayRequest? = null,
    /** 播放器里选集换集后：更新会话并记进度。 */
    onEpisodeSwitched: (AnimePlayRequest) -> Unit = {},
    /**
     * 播放位置有变化时上报（毫秒）。
     *
     * 历史页要显示「00:42 / 23:40」和断点进度条，光存集数不够。
     * 节流在调用方做（这里每次轮询都会调），避免频繁写盘。
     */
    onProgressTick: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    /** 一集放完是否自动接着放下一集（设置 → 个性化里开关）。 */
    autoPlayNext: Boolean = false,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    /** 返回封面页（影视详情 / 解析结果）；简介顶部的封面行点下去走这里。 */
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current

    var controller by remember { mutableStateOf<MediaController?>(null) }
    // 待播地址必须扛得住 Activity 重建（进全屏会旋转屏幕 → 重建）
    var pendingUriText by rememberSaveable { mutableStateOf<String?>(null) }
    // 正在播的那一路。标题和歌词都从它派生，所以它自己也必须能扛重建 ——
    // 否则进一次全屏回来，标题就空了、歌词也没了（下面两个 val 就是干这个的）。
    var currentSource by rememberSaveable { mutableStateOf<String?>(null) }
    // DASH 音视频分离流（B站高清）：两个都非空时合并播放，否则按单地址播。
    // rememberSaveable 是为了进全屏重建后不悄悄掉回 MP4 兜底画质。
    var dashVideoUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var dashAudioUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var lastError by remember { mutableStateOf<String?>(null) }
    var lyricIndex by remember { mutableStateOf(-1) }
    var positionMs by remember { mutableStateOf(0L) }
    // 番剧播放上下文：有它播放器里才显示「选集」。
    // 解析出来的标题（B站/抖音的地址是 CDN 直链，光看地址看不出是什么视频）
    var resolvedTitle by rememberSaveable { mutableStateOf<String?>(null) }
    // 下载：进度、结果提示，以及下完之后那条本地地址（可以直接接着播）
    val downloader = remember { MediaDownloader() }
    val dashDownloader = remember { DashMediaDownloader() }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf<Float?>(null) }
    var downloadStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }

    var showEpisodes by rememberSaveable { mutableStateOf(false) }
    var showQuality by rememberSaveable { mutableStateOf(false) }
    // 简介在 playRequest 被消费（置 null）后就没了，用 rememberSaveable 存一份常驻显示
    var savedDescription by rememberSaveable { mutableStateOf<String?>(null) }
    // 快捷手势的提示气泡（横滑快进/快退、亮度、音量拖动时显示）
    var gestureHint by remember { mutableStateOf<String?>(null) }
    // 当前正在播的分辨率高（清晰度按钮文案 + 菜单标题用）
    // 也要扛重建：全屏回来按钮上还该写着 1080P，而不是变回「清晰度」
    var videoHeight by rememberSaveable { mutableIntStateOf(0) }
    val qualityLabel = if (videoHeight > 0) "${videoHeight}P" else "清晰度"

    // ── 链接解析进来的可切换信息 ──
    // 清晰度档位、可播条目（B站分P / 番剧剧集）、原始解析输入。
    // 以前播放页只有裸地址，所以只能在**当前这一路流内**选轨道，
    // 拿不到更高画质，也没有分P选集。
    //
    // **必须 rememberSaveable**：进全屏 = 切横屏 = Activity 重建。
    // 以前这几个用 remember，旋转后全部清空 —— 于是全屏里打开清晰度面板是空的、
    // 选集列表也没了，表现就是「进全屏后调不了清晰度和选集」。
    // MediaQuality / MediaPart 不是 Parcelable，所以用可序列化的轻量镜像存。
    var mediaQualities by rememberSaveable(stateSaver = storedQualitiesSaver) {
        mutableStateOf<List<MediaQuality>>(emptyList())
    }
    var currentQualityKey by rememberSaveable { mutableStateOf<String?>(null) }
    var mediaParts by rememberSaveable(stateSaver = storedPartsSaver) {
        mutableStateOf<List<MediaPart>>(emptyList())
    }
    var currentPart by rememberSaveable { mutableIntStateOf(0) }
    var resolveInput by rememberSaveable { mutableStateOf<String?>(null) }
    // 换清晰度 / 换集时要不要挡一层 loading（重新解析要几秒）
    var switchingQuality by remember { mutableStateOf(false) }
    var switchError by remember { mutableStateOf<String?>(null) }
    // 正在播放时给窗口加 FLAG_KEEP_SCREEN_ON，看视频不自动息屏；暂停就恢复
    var isPlaying by remember { mutableStateOf(false) }

    val currentName = remember(context, currentSource, resolvedTitle) {
        resolvedTitle ?: currentSource?.let { nameOf(context, it) }
    }
    val lyrics = remember(currentSource) {
        currentSource?.let { loadLyricsFor(Uri.parse(it)) } ?: emptyList()
    }

    // 全屏时先把返回键吃掉：这时按返回是"退出全屏"，不是离开播放器
    BackHandler(enabled = fullscreen) { onFullscreenChange(false) }
    BackHandler(enabled = !fullscreen) { onBack() }

    // 全屏 = 横屏 + 隐藏状态栏/导航栏；退出时原样还回去
    LaunchedEffect(fullscreen, activity) {
        activity?.requestedOrientation =
            if (fullscreen) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        val view = activity?.window?.decorView ?: return@LaunchedEffect
        val bars = WindowCompat.getInsetsController(activity.window, view)
        if (fullscreen) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 离开播放器页时恢复屏幕方向（暂停在连接层的 onDispose 里做）
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.decorView?.let {
                WindowCompat.getInsetsController(activity.window, it).show(WindowInsetsCompat.Type.systemBars())
            }
            // 页面不在了，「保持常亮」的旗标也得跟着撤，不能留到别的页面
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 播放中不自动息屏：跟住播放状态加/撤 FLAG_KEEP_SCREEN_ON。
    // 暂停、播完、报错都撤掉，息屏交给系统，免得停在暂停页把电量耗光。
    DisposableEffect(controller) {
        val c = controller ?: return@DisposableEffect onDispose { }
        isPlaying = c.isPlaying
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        c.addListener(listener)
        onDispose { c.removeListener(listener) }
    }
    LaunchedEffect(isPlaying, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        if (isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 离开播放器页时暂停播放（后台服务还在，回来接着看；不是停止）
    DisposableEffect(controller) {
        onDispose { controller?.pause() }
    }

    // 连到后台服务里的播放会话
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            // 退出播放页时暂停（连接层的 onDispose 最后执行，controller 还没被清掉）
            controller?.pause()
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    // 番剧页选集跳过来的：直接当流媒体播，标题用「番名 · 集名」
    LaunchedEffect(playRequest) {
        val request = playRequest ?: return@LaunchedEffect
        // 注意：这里**不能**清 StreamHeaders。解析页在跳过来之前刚把 B站 / 抖音
        // CDN 必需的请求头（Referer、桌面 UA、Cookie）设好，清掉就是 403 →
        // 播放页显示「播放失败：Source error」（DASH 音视频流尤其敏感）。
        // 请求头由解析侧负责设置与切换，播放页只消费。
        // 解析页过来的普通流地址不带标题（title 为空），回退用地址末段当标题
        resolvedTitle = request.title.ifBlank { null }
        savedDescription = request.description?.takeIf { it.isNotBlank() }
        currentSource = request.url
        // DASH 音视频分离流（B站高清）：成对才用，缺一路就当普通地址播
        dashVideoUrl = request.videoUrl?.takeIf { it.isNotBlank() }
        dashAudioUrl = request.audioUrl?.takeIf { it.isNotBlank() }
        if (dashVideoUrl == null || dashAudioUrl == null) {
            dashVideoUrl = null
            dashAudioUrl = null
        }
        lastError = null
        pendingUriText = request.url
        // 可切换信息一并记下来（换清晰度 / 换集要用）
        mediaQualities = request.qualities
        currentQualityKey = request.qualityKey
        mediaParts = request.parts
        currentPart = request.partIndex
        resolveInput = request.resolveInput
        switchError = null
        onPlayRequestConsumed()
    }

    /**
     * 换清晰度：带 qn 重新解析一次，拿到新地址后接着放，并保持播放位置。
     *
     * 为什么不能只改 ExoPlayer 的轨道限高：那只能在**当前这一路流内**换分辨率。
     * B站 MP4 直链常只给 720P，1080P 在 DASH 里；不重新取流根本拿不到。
     */
    fun switchQuality(key: String) {
        val input = resolveInput ?: return
        if (switchingQuality || key == currentQualityKey) return
        scope.launch {
            switchingQuality = true
            switchError = null
            val keepPosition = positionMs.coerceAtLeast(0L)
            try {
                val resolver = MediaLinkResolver()
                val headers = StreamHeaders.current
                val media = withContext(Dispatchers.IO) { resolver.resolve(input, headers, key) }
                currentQualityKey = media.qualityKey ?: key
                mediaQualities = media.qualities.ifEmpty { mediaQualities }
                // 当前这一P的直链也跟着换档更新，否则再切回来会播旧档位的地址。
                // 其它P的直链一律作废（它们还是旧档位的），切过去时重新解析。
                mediaParts = mediaParts.mapIndexed { index, part ->
                    if (index == currentPart) {
                        part.copy(
                            resolvedUrl = media.url,
                            videoUrl = media.videoUrl,
                            audioUrl = media.audioUrl,
                        )
                    } else {
                        part.copy(resolvedUrl = null, videoUrl = null, audioUrl = null)
                    }
                }
                // 换档后地址变了：用新地址重放，位置接上
                resolvedTitle = media.title ?: resolvedTitle
                currentSource = media.url
                dashVideoUrl = media.videoUrl?.takeIf { it.isNotBlank() }
                dashAudioUrl = media.audioUrl?.takeIf { it.isNotBlank() }
                if (dashVideoUrl == null || dashAudioUrl == null) {
                    dashVideoUrl = null
                    dashAudioUrl = null
                }
                lastError = null
                // 先把位置写进 positionMs，setMediaItem 时用它定位
                positionMs = keepPosition
                pendingUriText = media.url
                showQuality = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                switchError = "换清晰度失败：" + (e.message ?: "接口没给这一档")
            } finally {
                switchingQuality = false
            }
        }
    }

    /**
     * 换分集（B站分P / 番剧剧集）。
     *
     * 已解析好的那一集（[MediaPart.resolvedUrl] 非空）直接播，不用再请求；
     * 其余的带 page / epId 重新解析 —— 分P 靠 cid，番剧靠 epId，只有原始输入在这里。
     */
    fun switchPart(index: Int) {
        val input = resolveInput
        val part = mediaParts.getOrNull(index) ?: return
        if (index == currentPart) return
        // 已经拿到直链：直接切，省一次接口
        if (!part.resolvedUrl.isNullOrBlank()) {
            currentPart = index
            currentSource = part.resolvedUrl
            dashVideoUrl = part.videoUrl?.takeIf { it.isNotBlank() }
            dashAudioUrl = part.audioUrl?.takeIf { it.isNotBlank() }
            if (dashVideoUrl == null || dashAudioUrl == null) {
                dashVideoUrl = null
                dashAudioUrl = null
            }
            resolvedTitle = part.label
            lastError = null
            positionMs = 0L
            pendingUriText = part.resolvedUrl
            showEpisodes = false
            return
        }
        if (input == null) return
        scope.launch {
            switchingQuality = true
            switchError = null
            try {
                val resolver = MediaLinkResolver()
                val headers = StreamHeaders.current
                // **必须用 part.link 而不是 resolveInput**：原链接指向的还是原来那一集，
                // 拿它重新解析会解析回同一集，「换集」等于没换。
                // 分P 的 link 带 ?p=N，番剧的 link 是 /bangumi/play/ep{id}。
                val target = part.link.ifBlank { input }
                val media = withContext(Dispatchers.IO) { resolver.resolve(target, headers) }
                currentPart = index
                currentSource = media.url
                dashVideoUrl = media.videoUrl?.takeIf { it.isNotBlank() }
                dashAudioUrl = media.audioUrl?.takeIf { it.isNotBlank() }
                if (dashVideoUrl == null || dashAudioUrl == null) {
                    dashVideoUrl = null
                    dashAudioUrl = null
                }
                resolvedTitle = part.label
                lastError = null
                positionMs = 0L
                pendingUriText = media.url
                showEpisodes = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                switchError = "换集失败：" + (e.message ?: "解析没给这一集")
            } finally {
                switchingQuality = false
            }
        }
    }

    // 有控制器 + 有待播地址时才真正开始放
    LaunchedEffect(controller, pendingUriText) {
        val media = pendingUriText ?: return@LaunchedEffect
        val c = controller ?: return@LaunchedEffect
        val video = dashVideoUrl
        val audio = dashAudioUrl
        if (video != null && audio != null) {
            // DASH：视频流 + 音频流各自是一个 ProgressHolder，用 MergingMediaSource
            // 合成一路 —— 这样画面和声音都在，画质也不再被 MP4 直链的档位上限卡住。
            // MediaController 只能接收 MediaItem；音频地址随 Metadata 传给 PlaybackService，
            // 由 DashMergeMediaSourceFactory 在 ExoPlayer 层用 MergingMediaSource 合并。
            c.setMediaItem(
                dashMediaItem(video, audio),
                positionMs.coerceAtLeast(0L),
            )
        } else {
            c.setMediaItem(MediaItem.fromUri(media))
        }
        c.prepare()
        c.playWhenReady = true
        pendingUriText = null   // 消费掉，重建时不会再放一遍
    }

    // 推进歌词（Media3 没有逐帧回调，轮询取位置）。
    // 没歌词（看视频/番剧）时不碰任何状态 —— 全页每 200ms 重组一遍纯属浪费，
    // 也是播放时页面卡顿的来源之一。
    LaunchedEffect(controller, lyrics) {
        while (true) {
            if (lyrics.isNotEmpty()) {
                controller?.let {
                    positionMs = it.currentPosition
                    lyricIndex = LrcParser.lineAt(lyrics, positionMs)
                }
                delay(200)
            } else {
                delay(1_000)
            }
            // 顺手把位置报出去（历史页要用）。节流交给调用方，这里只保证每秒最多一次。
            controller?.let { c ->
                val dur = c.duration
                if (c.currentPosition > 0 && dur > 0) {
                    onProgressTick(c.currentPosition, dur)
                }
            }
        }
    }

    DisposableEffect(controller) {
        val c = controller ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // DASH 音视频合并失败（编码不兼容 / 某一路取流被拒）时，退回单地址再试一次 ——
                // 宁可画质低一点，也别让用户对着「播放失败：Source error」没法看。
                val source = currentSource
                if (dashVideoUrl != null && source != null) {
                    dashVideoUrl = null
                    dashAudioUrl = null
                    lastError = null
                    runCatching {
                        c.setMediaItem(MediaItem.fromUri(source))
                        c.prepare()
                        c.playWhenReady = true
                    }.onFailure { lastError = error.message ?: error.errorCodeName }
                    return
                }
                lastError = error.message ?: error.errorCodeName
            }
        }
        c.addListener(listener)
        onDispose { c.removeListener(listener) }
    }

    // 当前播放分辨率：清晰度按钮的文案和菜单标题都跟着它走
    DisposableEffect(controller) {
        val c = controller ?: return@DisposableEffect onDispose { }
        videoHeight = c.videoSize.height
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoHeight = videoSize.height
            }
        }
        c.addListener(listener)
        onDispose { c.removeListener(listener) }
    }

    // 下载当前这一路到 Movies/qzkt/；DASH 先下两路轨道，再用 MediaMuxer 合成 MP4。
    fun downloadCurrent() {
        val source = currentSource ?: return
        if (downloading) return
        val video = dashVideoUrl?.takeIf { it.isNotBlank() }
        val audio = dashAudioUrl?.takeIf { it.isNotBlank() }
        val isDashPair = video != null && audio != null
        if (!isDashPair && isDashManifest(source)) {
            downloadStatus = "DASH 播放列表需要先解析出视频流和音频流"
            return
        }
        if (!isDashPair && !canDownloadDirectly(source) && !isHlsPlaylist(source)) {
            downloadStatus = "暂不支持该播放列表下载"
            return
        }
        scope.launch {
            downloading = true
            downloadProgress = null
            // target 声明在 try 外面：catch 里要拿它回滚（删掉半截文件）
            var target: VideoDownloadStore.Target? = null
            try {
                // HLS 要先看一眼容器：普通分片合并出来是 MPEG-TS，fMP4 是 MP4。
                // 扩展名写错的话系统相册认不出来，播放器也可能挑错解封装器。
                val hlsContainer = if (!isDashPair && isHlsPlaylist(source)) {
                    runCatching { downloader.hlsContainer(source, StreamHeaders.current) }.getOrNull()
                } else {
                    null
                }
                val fileName = if (isDashPair) {
                    downloadableDashFileName(resolvedTitle ?: currentName, video.orEmpty())
                } else {
                    downloadableFileName(resolvedTitle ?: currentName, source, hlsContainer = hlsContainer)
                }
                try {
                    target = VideoDownloadStore(context).prepare(fileName)
                } catch (e: Exception) {
                    downloadStatus = "下载失败：无法创建文件（${e.message ?: e.javaClass.simpleName}）"
                    return@launch
                }
                val file = target ?: return@launch
                downloadStatus = when {
                    isDashPair -> "正在下载 DASH 音视频并合并 " + fileName + "…"
                    isHlsPlaylist(source) -> "正在下载并合并 HLS 分片 " + fileName + "…"
                    else -> "正在下载 " + fileName + "…"
                }
                val bytes = if (isDashPair) {
                    val reportProgress: (Float) -> Unit = { progress ->
                        scope.launch { downloadProgress = progress }
                    }
                    dashDownloader.download(
                        videoUrl = video.orEmpty(),
                        audioUrl = audio.orEmpty(),
                        headers = StreamHeaders.current,
                        cacheDir = context.cacheDir,
                        sink = file.open(),
                        onProgress = reportProgress,
                    )
                } else {
                    val reportProgress: (Long, Long?) -> Unit = { written, total ->
                        val progress = total?.let { (written.toFloat() / it).coerceIn(0f, 1f) } ?: -1f
                        scope.launch { downloadProgress = progress }
                    }
                    if (isHlsPlaylist(source)) {
                        downloader.downloadHls(source, StreamHeaders.current, file.open(), reportProgress)
                    } else {
                        downloader.download(source, StreamHeaders.current, file.open(), reportProgress)
                    }
                }
                file.finish()
                downloadStatus = "已保存到 " + file.location + "（" + readableSize(bytes) + "）"
            } catch (e: CancellationException) {
                target?.abort()
                throw e
            } catch (e: Exception) {
                target?.abort()
                downloadStatus = "下载失败：" + (e.message ?: e.toString())
            } finally {
                downloading = false
                downloadProgress = null
            }
        }
    }

    // 播放器里直接换集：本地切源 + 更新会话/记进度，不用退出播放器回详情页
    fun playEpisode(index: Int) {        val session = animeSession ?: return
        val episode = session.episodes.getOrNull(index) ?: return
        val updated = session.copy(
            url = episode.url,
            title = "${session.name} · ${episode.label}",
            currentIndex = index,
        )
        onEpisodeSwitched(updated)
        StreamHeaders.clear()
        resolvedTitle = updated.title
        currentSource = updated.url
        dashVideoUrl = null
        dashAudioUrl = null
        lastError = null
        pendingUriText = updated.url
        showEpisodes = false
    }

    // 自动连播：一集放完（STATE_ENDED）切下一集；解析直链没有剧集列表，不动作。
    // 换集会重建会话，key 带上 currentIndex 让监听器闭包里的 animeSession 始终是新的。
    DisposableEffect(controller, autoPlayNext, animeSession?.currentIndex) {
        val c = controller ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_ENDED || !autoPlayNext) return
                val session = animeSession ?: return
                val next = session.currentIndex + 1
                if (next < session.episodes.size) playEpisode(next)
            }
        }
        c.addListener(listener)
        onDispose { c.removeListener(listener) }
    }

    // 两个画面（小窗 / 全屏）共用一套控制条；清晰度和选集按钮打开各自的面板。
    fun PlayerView.wireControls() {
        useController = true
        // 重缓冲/重新准备时保留最后一帧，别闪黑屏
        setKeepContentOnPlayerReset(true)
        findViewById<TextView>(R.id.player_quality)?.setOnClickListener { showQuality = true }
        findViewById<TextView>(R.id.player_episodes)?.setOnClickListener { showEpisodes = true }
    }

    // 两个面板必须放在全屏分支之前 —— 全屏分支是提前 return 的，
    // 放在后面的话全屏时永远走不到，按钮就「调不出来」了。

    if (fullscreen) {
        Box(modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.view_player_video, null, false) as PlayerView)
                        .apply {
                            wireControls()
                            PlayerGestures(this, activity, { controller }, { gestureHint = it }).attach()
                        }
                },
                update = { view ->
                    view.player = controller
                    // 清晰度按钮的文案跟着实际播放的分辨率走
                    view.findViewById<TextView>(R.id.player_quality)?.text = qualityLabel
                },
            )
            if (showEpisodes) {
                EpisodesOverlay(
                    session = animeSession,
                    parts = mediaParts,
                    currentPart = currentPart,
                    modifier = Modifier.matchParentSize().zIndex(2f),
                    onDismiss = { showEpisodes = false },
                    onSelect = { playEpisode(it) },
                    onSelectPart = { index -> switchPart(index) },
                )
            }
            if (showQuality) {
                QualityOverlay(
                    controller = controller,
                    videoHeight = videoHeight,
                    qualities = mediaQualities,
                    selectedKey = currentQualityKey,
                    switching = switchingQuality,
                    error = switchError,
                    onPick = { key -> switchQuality(key) },
                    modifier = Modifier.matchParentSize().zIndex(2f),
                    onDismiss = { showQuality = false },
                )
            }
            gestureHint?.let { hint -> GestureHintOverlay(hint, Modifier.matchParentSize()) }
            IconButton(
                onClick = { onFullscreenChange(false) },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Icon(
                    GlassIcons.FullscreenExit,
                    contentDescription = "退出全屏",
                    tint = androidx.compose.ui.graphics.Color.White,
                )
            }
        }
        return
    }

    Scaffold(
        topBar = {
            // 顶部只留返回键：播放页的标题在窗口内已经能看清（封面行 / 简介区），
            // 再顶一条常驻标题只是白占屏幕高度。
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(GlassIcons.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        // 横屏时这一列放不下，能滚才不至于把下面的按钮推出屏幕外
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 104.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        // 从 XML 而不是代码 new：要带上自定义控制条 view_player_controls.xml，
                        // 让视频表面可被 Compose 选集 / 清晰度面板覆盖
                        (LayoutInflater.from(ctx).inflate(R.layout.view_player_video, null, false) as PlayerView)
                            .apply {
                                wireControls()
                                setShowNextButton(false)
                                setShowPreviousButton(false)
                                PlayerGestures(this, activity, { controller }, { gestureHint = it }).attach()
                            }
                    },
                    update = { view ->
                        view.player = controller
                        // 清晰度按钮的文案跟着实际播放的分辨率走
                        view.findViewById<TextView>(R.id.player_quality)?.text = qualityLabel
                    },
                )
                if (showEpisodes) {
                    EpisodesOverlay(
                        session = animeSession,
                        parts = mediaParts,
                        currentPart = currentPart,
                        modifier = Modifier.matchParentSize(),
                        onDismiss = { showEpisodes = false },
                        onSelect = { playEpisode(it) },
                        onSelectPart = { index -> switchPart(index) },
                    )
                }
                if (showQuality) {
                    QualityOverlay(
                        controller = controller,
                        videoHeight = videoHeight,
                        qualities = mediaQualities,
                        selectedKey = currentQualityKey,
                        switching = switchingQuality,
                        error = switchError,
                        onPick = { key -> switchQuality(key) },
                        modifier = Modifier.matchParentSize(),
                        onDismiss = { showQuality = false },
                    )
                }
                gestureHint?.let { hint -> GestureHintOverlay(hint, Modifier.matchParentSize()) }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (animeSession == null && !resolvedTitle.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onBack)
                            .padding(horizontal = 18.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = resolvedTitle.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "返回解析",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            GlassIcons.ChevronRight,
                            contentDescription = "返回解析",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                animeSession?.let { session ->
                    Text(
                        text = session.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                    val currentEpisode = session.episodes.getOrNull(session.currentIndex)
                    if (currentEpisode != null) {
                        Text(
                            text = "正在播放  ${currentEpisode.label}  ·  共 ${session.episodes.size} 集",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            session.episodes.forEachIndexed { index, episode ->
                                FilterChip(
                                    selected = index == session.currentIndex,
                                    onClick = { playEpisode(index) },
                                    label = { Text(episode.label, maxLines = 1) },
                                )
                            }
                        }
                    }
                }

                // 没找到同名歌词时整块收起来，别占地方
                if (lyrics.isNotEmpty()) LyricsPanel(lines = lyrics, index = lyricIndex)

                lastError?.let { message ->
                Text(
                    text = "播放失败：$message",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                }

                if (downloading) {
                val progress = downloadProgress
                if (progress != null && progress >= 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    }
            }

                downloadStatus?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                }

            // 解析 / 选集跳过来时的作品简介（保存在 savedDescription，不随 playRequest 消费而消失）
                savedDescription?.takeIf { it.isNotBlank() }?.let { description ->
                Spacer(Modifier.height(12.dp))

                animeSession?.let { session ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onBack)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        session.pic?.takeIf { it.isNotBlank() }?.let { cover ->
                            AsyncImage(
                                model = cover,
                                contentDescription = "封面",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(46.dp)
                                    .aspectRatio(3f / 4f)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "点这里返回封面",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Icon(
                            GlassIcons.ChevronRight,
                            contentDescription = "返回封面",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                var expanded by remember { mutableStateOf(false) }
                Text(
                    text = "简介",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            }

            FloatingPlayerActions(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                isFavorite = isFavorite,
                canFavorite = !animeSession?.id.isNullOrBlank(),
                // 有番剧集列表，或有链接解析出来的分P，就显示选集
        canSelectEpisode = !animeSession?.episodes.isNullOrEmpty() || mediaParts.size > 1,
                canDownload = currentSource != null && !downloading,
                onDownload = { downloadCurrent() },
                onFavorite = onToggleFavorite,
                onEpisodes = { showEpisodes = true },
                onFullscreen = { onFullscreenChange(true) },
            )
        }
    }
}

@Composable
private fun FloatingPlayerActions(
    modifier: Modifier = Modifier,
    isFavorite: Boolean,
    canFavorite: Boolean,
    canSelectEpisode: Boolean,
    canDownload: Boolean,
    onDownload: () -> Unit,
    onFavorite: () -> Unit,
    onEpisodes: () -> Unit,
    onFullscreen: () -> Unit,
) {
    Surface(
        modifier = modifier.shadow(12.dp, RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
        tonalElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerAction(GlassIcons.Download, "下载", canDownload, onDownload)
            if (canFavorite) {
                PlayerAction(
                    if (isFavorite) GlassIcons.Favorite else GlassIcons.FavoriteBorder,
                    if (isFavorite) "已收藏" else "收藏",
                    true,
                    onFavorite,
                )
            }
            PlayerAction(GlassIcons.PlaylistPlay, "选集", canSelectEpisode, onEpisodes)
            PlayerAction(GlassIcons.Fullscreen, "全屏", true, onFullscreen)
        }
    }
}

@Composable
private fun PlayerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(23.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
        )
    }
}

/** 手势提示气泡：横滑快进/快退、亮度、音量拖动时显示在画面中央。 */
@Composable
private fun GestureHintOverlay(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 15.sp,
            color = Color.White,
            modifier = Modifier
                .background(Color(0xB3000000), RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/** 选集面板的空态：播本地文件或直链时没有剧集列表。 */
@Composable
private fun PlayerMenuHint(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        color = Color.White.copy(alpha = 0.7f),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * 模仿 media3 设置菜单（控制条齿轮弹出的那种）样式的暗色面板。
 * **不盖满画面**：面板贴在右下角，四周是一层透明的点击层（点空白收起），画面保持可见。
 * [modifier] 从 BoxScope 传 `Modifier.matchParentSize()`（只做透明点击层）。
 */
@Composable
private fun PlayerMenuOverlay(title: String, modifier: Modifier = Modifier, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss,
        ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 56.dp)
                .widthIn(min = 150.dp, max = 280.dp)
                .background(Color(0xB3000000), RoundedCornerShape(8.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { /* 吃掉面板内部的点击，别落到透明遮罩上 */ },
                ),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            content()
        }
    }
}

@Composable
private fun PlayerMenuRow(text: String, selected: Boolean, dimmed: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).alpha(if (dimmed) 0.5f else 1f),
        )
        if (selected) {
            Icon(
                GlassIcons.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 选集菜单（暗色，样式同设置菜单）。
 *
 * 两套来源，按顺序取：
 * 1. **[parts]** —— 链接解析出来的 B站分P / 番剧剧集。以前解析页只把单集地址交给播放页，
 *    所以从「链接解析」进来的多P视频没有选集按钮；现在 [MediaPart] 会跟过来。
 * 2. **[session.episodes]** —— 影视站番剧的选集（换集要重新取影视源地址）。
 *
 * 两者互斥：从影视页进来只有 episodes，从链接解析进来只有 parts。
 */
@Composable
private fun EpisodesOverlay(
    session: AnimePlayRequest?,
    parts: List<MediaPart>,
    currentPart: Int,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
    onSelectPart: (Int) -> Unit,
) {
    val episodes = session?.episodes.orEmpty()
    // 分P 优先：有它说明这是链接解析进来的多P视频
    val useParts = parts.size > 1
    val count = if (useParts) parts.size else episodes.size
    val current = if (useParts) currentPart else (session?.currentIndex ?: 0)
    PlayerMenuOverlay(
        title = when {
            count == 0 -> "选集"
            useParts -> "选集 · 共 " + count + " P"
            else -> "选集 · 共 " + count + " 集"
        },
        modifier = modifier,
        onDismiss = onDismiss,
    ) {
        when {
            count == 0 -> PlayerMenuHint("当前播放没有剧集列表（播本地文件时没有选集）")
            useParts -> LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                itemsIndexed(parts) { index, part ->
                    PlayerMenuRow(
                        text = part.label,
                        selected = index == current,
                        dimmed = false,
                        onClick = { onSelectPart(index) },
                    )
                }
            }
            else -> LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                itemsIndexed(episodes) { index, episode ->
                    PlayerMenuRow(
                        text = episode.label,
                        selected = index == current,
                        dimmed = index < current,
                        onClick = { onSelect(index) },
                    )
                }
            }
        }
    }
}

/**
 * 清晰度菜单。
 *
 * 两种档位来源，**优先用第一种**：
 *
 * 1. **[qualities]** — 解析结果里带的真实档位（B站 qn / 抖音 bit_rate）。
 *    换档要带 qn 重新解析一次取新地址：ExoPlayer 的轨道限高只能在
 *    **当前这一路流内**换分辨率，拿不到比它更高的画质（MP4 直链常只给 720P，
 *    1080P 只在 DASH 里有）。没有这个列表时说明解析侧没给分档，退回第 2 种。
 * 2. **轨道限高** — 当前流里已经有多条视频轨道时（例如 HLS 变体），
 *    用 [Player.KEY_MAX_VIDEO_HEIGHT] 限高，不重新取流。
 */
@Composable
private fun QualityOverlay(
    controller: Player?,
    videoHeight: Int,
    qualities: List<MediaQuality>,
    selectedKey: String?,
    switching: Boolean,
    error: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val heights = remember(controller) {
        controller?.currentTracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_VIDEO }
            ?.flatMap { group ->
                (0 until group.length).mapNotNull { i ->
                    group.getTrackFormat(i).height.takeIf { h -> h > 0 }
                }
            }
            ?.distinct()
            ?.sortedDescending()
            .orEmpty()
    }
    val currentMaxHeight = controller?.trackSelectionParameters?.maxVideoHeight ?: Int.MAX_VALUE

    PlayerMenuOverlay(
        title = if (videoHeight > 0) "清晰度 · 当前 ${videoHeight}P" else "清晰度",
        modifier = modifier,
        onDismiss = onDismiss,
    ) {
        when {
            switching -> PlayerMenuHint("正在切换清晰度…")
            qualities.size > 1 -> LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                itemsIndexed(qualities) { _, quality ->
                    PlayerMenuRow(
                        text = quality.label,
                        selected = quality.key == selectedKey,
                        onClick = { onPick(quality.key) },
                    )
                }
                error?.let { msg ->
                    item { PlayerMenuHint(msg) }
                }
            }
            heights.isNotEmpty() -> LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                val options: List<Pair<String, Int?>> = listOf("自动" to null) + heights.map { "${it}P" to it }
                itemsIndexed(options) { _, (label, maxHeight) ->
                    val selected = if (maxHeight == null) {
                        currentMaxHeight == Int.MAX_VALUE
                    } else {
                        currentMaxHeight == maxHeight
                    }
                    PlayerMenuRow(
                        text = label,
                        selected = selected,
                        onClick = {
                            controller?.let { c ->
                                c.trackSelectionParameters = c.trackSelectionParameters
                                    .buildUpon()
                                    .setMaxVideoSize(
                                        /* maxVideoWidth = */ Int.MAX_VALUE,
                                        /* maxVideoHeight = */ maxHeight ?: Int.MAX_VALUE,
                                    )
                                    .build()
                            }
                            onDismiss()
                        },
                    )
                }
            }
            else -> PlayerMenuHint("当前播放没有可选清晰度")
        }
    }
}

/**
 * 歌词区：当前一句高亮，下面跟一句下文。只在真的找到歌词时才显示。
 */
@Composable
private fun LyricsPanel(lines: List<LrcLine>, index: Int) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        val current = lines.getOrNull(index)
        val next = lines.getOrNull(index + 1)
        Text(
            text = current?.text.orEmpty().ifEmpty { "…" },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = next?.text.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 从 Compose 的 Context 里掏出 Activity（改屏幕方向、控制系统栏都要用它）。 */
private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 标题上显示什么：`content://` 问系统要文件名，网络地址取最后一段。
 */
private fun nameOf(context: Context, source: String): String {
    val uri = Uri.parse(source)
    return displayNameOf(context, uri) ?: source.take(60)
}

/**
 * 找同名的 .lrc 并解析。
 *
 * 只对 file:// 这种能算出兄弟路径的地址有效；content:// 是 SAF 给的不透明地址，
 * 拿不到同目录（系统限制，不是没做）。
 */
private fun loadLyricsFor(uri: Uri): List<LrcLine> {
    if (uri.scheme != "file") return emptyList()
    val path = uri.path ?: return emptyList()
    val dot = path.lastIndexOf('.')
    if (dot <= 0) return emptyList()
    return runCatching {
        val file = java.io.File(path.substring(0, dot) + ".lrc")
        if (!file.exists()) return emptyList()
        LrcParser.parse(file.readText())
    }.getOrDefault(emptyList())
}

/**
 * 从 content:// URI 里问出文件名，显示在标题上。
 */
private fun displayNameOf(context: android.content.Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
