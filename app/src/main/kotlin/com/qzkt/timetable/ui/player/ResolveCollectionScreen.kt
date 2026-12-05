package com.qzkt.timetable.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qzkt.timetable.data.anime.AnimePlayRequest
import com.qzkt.timetable.ui.common.SectionCard
import com.qzkt.timetable.ui.player.link.BilibiliCollection
import com.qzkt.timetable.ui.player.link.BilibiliResolver
import com.qzkt.timetable.ui.player.link.MediaLink
import com.qzkt.timetable.ui.player.link.MediaPlatform
import com.qzkt.timetable.ui.player.link.ResolveAccountStore
import com.qzkt.timetable.ui.player.link.ResolveTaskCenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * B站账号的收藏与追番 / 追剧。
 *
 * 登录后从这里直接点开就能播：收藏夹里的视频按 bvid 走解析器（带账号 Cookie，
 * 所以会员能拿到 1080P+），追的番按 ss 链接走同一条链路。
 *
 * 数据都是 B站 自己的列表，接口只认 SESSDATA，不需要额外签名。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolveCollectionScreen(
    onBack: () -> Unit,
    onPlay: (AnimePlayRequest) -> Unit,
    onSelectTab: (ResolveTab) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val accountStore = remember { ResolveAccountStore(context) }
    val collection = remember { BilibiliCollection() }
    val resolver = remember { BilibiliResolver() }
    val taskCenter = remember { ResolveTaskCenter.get(context) }
    val taskBadge by taskCenter.activeCount.collectAsState()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var account by remember { mutableStateOf<BilibiliCollection.Account?>(null) }
    var folders by remember { mutableStateOf<List<BilibiliCollection.Folder>>(emptyList()) }
    var follows by remember { mutableStateOf<List<BilibiliCollection.Bangumi>>(emptyList()) }
    var videos by remember { mutableStateOf<List<BilibiliCollection.FavVideo>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf<BilibiliCollection.Folder?>(null) }
    var section by remember { mutableStateOf(CollectionSection.FOLLOW) }
    // 正在取流（点某一条后要先解析才有播放地址）的那一条的标识
    var opening by remember { mutableStateOf<String?>(null) }
    // 收藏夹内容分页：接口每页 20 条，靠 has_more 决定还让不让再取
    var videoPage by remember { mutableStateOf(1) }
    var videoHasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var followPagination by remember { mutableStateOf<Map<Int, FollowPageState>>(emptyMap()) }
    var loadingMoreFollows by remember { mutableStateOf(false) }

    /**
     * 追番 / 追剧取前几页就够了。
     *
     * 接口一次最多 20 条，全量拉完一个几百部番的账号要几十次请求；
     * 这里先取 3 页（60 条），要更多往下翻页再说。
     */
    val followPages = 3

    BackHandler(onBack = onBack)

    /** 取某个收藏夹的一页；append 时接在已有内容后面（用于「加载更多」）。 */
    fun loadFolderPage(folder: BilibiliCollection.Folder, page: Int, append: Boolean) {
        val cookie = accountStore.cookieFor(MediaPlatform.BILIBILI).orEmpty()
        if (cookie.isBlank()) return
        scope.launch {
            if (append) loadingMore = true
            error = null
            try {
                val result = collection.folderVideos(cookie, folder.id, page)
                videos = if (append) videos + result.items else result.items
                videoPage = page
                videoHasMore = result.hasMore
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "收藏夹读取失败：" + (e.message ?: e.toString())
            } finally {
                if (append) loadingMore = false
            }
        }
    }

    fun loadMoreFollows() {
        val mid = account?.mid ?: return
        if (loadingMoreFollows) return
        val cookie = accountStore.cookieFor(MediaPlatform.BILIBILI).orEmpty()
        if (cookie.isBlank()) return
        scope.launch {
            loadingMoreFollows = true
            error = null
            val additions = mutableListOf<BilibiliCollection.Bangumi>()
            val updated = followPagination.toMutableMap()
            val errors = mutableListOf<String>()
            for ((type, state) in followPagination) {
                if (!state.hasMore) continue
                try {
                    val result = collection.follows(cookie, mid, type, state.nextPage)
                    additions += result.items
                    updated[type] = FollowPageState(state.nextPage + 1, result.hasMore)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors += (if (type == 1) "追番" else "追剧") + "：" + (e.message ?: e.toString())
                }
            }
            follows = (follows + additions).distinctBy { it.seasonId }
            followPagination = updated
            error = errors.joinToString("\n").ifBlank { null }
            loadingMoreFollows = false
        }
    }

    fun reload() {
        loading = true
        error = null
        scope.launch {
            val cookie = accountStore.cookieFor(MediaPlatform.BILIBILI).orEmpty()
            if (cookie.isBlank()) {
                loading = false
                error = "还没有登录 B站。到「设置 → 账号」添加 B站账号后再来看收藏和追番。"
                return@launch
            }
            val who = collection.account(cookie)
            if (who == null || who.mid <= 0L) {
                loading = false
                error = "B站没认出这个登录状态（Cookie 可能已过期），到「设置 → 账号」重新登录。"
                return@launch
            }
            account = who
            // 追番 + 追剧各取前几页合并（接口没有「全部」这个 type，也没法一次取完）
            val all = mutableListOf<BilibiliCollection.Bangumi>()
            val loadErrors = mutableListOf<String>()
            val pagination = mutableMapOf<Int, FollowPageState>()
            for (type in intArrayOf(1, 2)) {
                var nextPage = 1
                var hasMore = false
                for (page in 1..followPages) {
                    nextPage = page + 1
                    try {
                        val result = collection.follows(cookie, who.mid, type, page)
                        all += result.items
                        hasMore = result.hasMore
                        if (!hasMore || result.items.isEmpty()) break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        hasMore = false
                        loadErrors += (if (type == 1) "追番" else "追剧") + "：" + (e.message ?: e.toString())
                        break
                    }
                }
                pagination[type] = FollowPageState(nextPage, hasMore)
            }
            follows = all.distinctBy { it.seasonId }
            followPagination = pagination
            folders = try {
                collection.folders(cookie, who.mid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadErrors += "收藏夹：" + (e.message ?: e.toString())
                emptyList()
            }
            val keep = selectedFolder?.let { current -> folders.firstOrNull { it.id == current.id } }
                ?: folders.firstOrNull()
            selectedFolder = keep
            videos = emptyList()
            videoPage = 1
            videoHasMore = false
            if (keep != null) {
                try {
                    val result = collection.folderVideos(cookie, keep.id, 1)
                    videos = result.items
                    videoHasMore = result.hasMore
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    loadErrors += "收藏夹内容：" + (e.message ?: e.toString())
                }
            }
            error = loadErrors.joinToString("\n").ifBlank { null }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    LaunchedEffect(selectedFolder?.id) {
        val folder = selectedFolder ?: return@LaunchedEffect
        if (videos.isNotEmpty()) return@LaunchedEffect   // reload 已经取过第一页
        loadFolderPage(folder, 1, append = false)
    }

    /**
     * 按 bvid / season_id 解析出真实地址（带账号 Cookie，会员能拿到高清）再交给播放器。
     *
     * 不从文案里认 URL —— 收藏夹返回的标题可能带各种符号，文本识别容易挑错东西。
     */
    fun openLink(link: MediaLink.Bilibili, label: String) {
        val cookie = accountStore.cookieFor(MediaPlatform.BILIBILI).orEmpty()
        if (cookie.isBlank()) {
            error = "请先在「设置 → 账号」登录 B站"
            return
        }
        scope.launch {
            opening = label
            error = null
            try {
                val media = resolver.resolve(link, mapOf("Cookie" to cookie))
                StreamHeaders.set(media.headers)
                onPlay(
                    AnimePlayRequest(
                        url = media.url,
                        title = media.title ?: label,
                        description = media.description,
                        pic = media.cover,
                        videoUrl = media.videoUrl,
                        audioUrl = media.audioUrl,
                        // 清晰度 / 分P / 重新解析用的输入：
                        // 收藏夹这条路径以前没带，所以播放页里既不能切清晰度也不能选集。
                        // link.url 是标准化的 B站链接，可以直接喂回 resolver 重新解析。
                        qualities = media.qualities,
                        qualityKey = media.qualityKey,
                        resolveInput = link.url,
                        parts = media.parts,
                        partIndex = media.partIndex,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "打不开：" + (e.message ?: e.toString())
            } finally {
                opening = null
            }
        }
    }

    fun openVideo(video: BilibiliCollection.FavVideo) {
        openLink(MediaLink.Bilibili(url = "https://www.bilibili.com/video/${video.bvid}", bvid = video.bvid), video.title)
    }

    fun openBangumi(item: BilibiliCollection.Bangumi) {
        openLink(MediaLink.Bilibili(url = item.url, ssId = item.seasonId), item.title)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (account == null) "B站收藏与追番" else "${account?.name}的收藏与追番") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { reload() }, enabled = !loading) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top),
        bottomBar = {
            ResolveTabBar(selected = ResolveTab.COLLECTION, onSelect = onSelectTab, taskBadge = taskBadge)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp),
        ) {
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            error?.let {
                SectionCard("看不了") {
                    Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { reload() }) { Text("再试一次") }
                }
                if (account == null) return@Column
                Spacer(Modifier.height(8.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CollectionSection.entries.forEach { option ->
                    FilterChip(
                        selected = section == option,
                        onClick = { section = option },
                        label = {
                            Text(
                                when (option) {
                                    CollectionSection.FOLLOW -> "追番追剧 ${follows.size}"
                                    CollectionSection.FAVORITE -> "收藏夹 ${folders.size}"
                                },
                            )
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            when (section) {
                CollectionSection.FOLLOW -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (follows.isEmpty()) {
                        item { EmptyHint("没读到追的番剧（账号里没追过，或接口没返回）") }
                    }
                    items(follows, key = { it.seasonId }) { item ->
                        BangumiRow(item, busy = opening == item.title) { openBangumi(item) }
                    }
                    if (followPagination.values.any { it.hasMore }) {
                        item {
                            TextButton(
                                onClick = { loadMoreFollows() },
                                enabled = !loadingMoreFollows,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (loadingMoreFollows) "加载中…" else "加载更多追番追剧")
                            }
                        }
                    }
                }

                CollectionSection.FAVORITE -> {
                    if (folders.isEmpty()) {
                        EmptyHint("没有收藏夹")
                        return@Column
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        folders.forEach { folder ->
                            FilterChip(
                                selected = selectedFolder?.id == folder.id,
                                onClick = {
                                    if (selectedFolder?.id != folder.id) {
                                        videos = emptyList()
                                        selectedFolder = folder
                                    }
                                },
                                label = { Text(folder.title + "·" + folder.mediaCount) },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (videos.isEmpty()) {
                            item { EmptyHint("这个收藏夹是空的，或内容读不到") }
                        }
                        items(videos, key = { it.bvid }) { video ->
                            VideoRow(video, busy = opening == video.title) { openVideo(video) }
                        }
                        if (videoHasMore) {
                            item {
                                TextButton(
                                    onClick = { selectedFolder?.let { loadFolderPage(it, videoPage + 1, append = true) } },
                                    enabled = !loadingMore,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (loadingMore) "加载中…" else "加载更多")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class CollectionSection { FOLLOW, FAVORITE }

private data class FollowPageState(val nextPage: Int, val hasMore: Boolean)

@Composable
private fun EmptyHint(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Cover(url: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(6.dp)),
    )
}

@Composable
private fun BangumiRow(item: BilibiliCollection.Bangumi, busy: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Cover(item.cover, Modifier.width(64.dp).aspectRatio(3f / 4f))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.indexShow.isNotBlank()) {
                Text(item.indexShow, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                busy -> Text("正在取播放地址…", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                item.badge.isNotBlank() -> Text(item.badge, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun VideoRow(item: BilibiliCollection.FavVideo, busy: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy && !item.invalid, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Cover(item.cover, Modifier.width(96.dp).aspectRatio(16f / 9f))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.upper.isNotBlank()) {
                Text(item.upper, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                item.invalid -> Text("原视频已失效", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                busy -> Text("正在取播放地址…", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                item.duration > 0 -> Text(
                    text = "${item.duration / 60}:${"%02d".format(item.duration % 60)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (busy) {
            Spacer(Modifier.width(6.dp))
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        }
    }
}
