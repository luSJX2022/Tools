package com.qzkt.timetable.ui.anime

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.qzkt.timetable.data.anime.AnimeDetail
import com.qzkt.timetable.data.anime.AnimeFavorite
import com.qzkt.timetable.data.anime.AnimeSynopsisSource
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 番剧详情：封面 + 简介 + 收藏 + 剧集列表。
 *
 * 点剧集 = 记进度 + 跳播放器页；看过的那几集变淡，正在看的那集高亮。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AnimeDetailScreen(
    vodId: String,
    viewModel: AnimeViewModel,
    onBack: () -> Unit,
    onPlay: () -> Unit,
) {
    val detailState by viewModel.detail.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val progressMap by viewModel.progress.collectAsStateWithLifecycle()
    val adMarked by viewModel.adMarked.collectAsStateWithLifecycle()

    LaunchedEffect(vodId) { viewModel.openDetail(vodId) }

    val detail = detailState.detail

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = detail?.name ?: "影视详情",
                subtitle = detail?.let {
                    listOfNotNull(
                        it.year.takeIf { year -> year.isNotBlank() },
                        it.area.takeIf { area -> area.isNotBlank() },
                        it.remark.takeIf { remark -> remark.isNotBlank() },
                    ).joinToString(" · ").ifBlank { null }
                },
                onBack = onBack,
            )
        },
    ) { padding ->
        when {
            detailState.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                GlassLoadingState(message = "正在加载详情…")
            }
            detailState.error != null && detail == null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = UiTokens.spaceXl),
                contentAlignment = Alignment.Center,
            ) {
                GlassErrorState(
                    message = "加载失败：${detailState.error}",
                    onRetry = { viewModel.openDetail(vodId) },
                )
            }
            detail != null -> DetailContent(
                detail = detail,
                isFavorite = favorites.any { it.source == detail.source && it.id == detail.id },
                isAdMarked = adMarked.contains(detail.source + ":" + detail.id),
                onToggleAdMark = {
                    val key = detail.source + ":" + detail.id
                    if (adMarked.contains(key)) {
                        viewModel.unmarkAd(detail.source, detail.id)
                    } else {
                        viewModel.markAd(detail.source, detail.id)
                    }
                },
                progress = progressMap[AnimeViewModel.progressKey(detail.source, detail.id)],
                onToggleFavorite = {
                    viewModel.toggleFavorite(
                        AnimeFavorite(
                            source = detail.source,
                            id = detail.id,
                            name = detail.name,
                            pic = detail.pic,
                            remark = detail.remark,
                            addedAt = System.currentTimeMillis(),
                        ),
                    )
                },
                onPlayEpisode = { index ->
                    viewModel.requestPlay(detail, index)
                    onPlay()
                },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    detail: AnimeDetail,
    isFavorite: Boolean,
    progress: com.qzkt.timetable.data.anime.AnimeProgress?,
    /** 是否已标记为「带第三方广告」。 */
    isAdMarked: Boolean = false,
    onToggleFavorite: () -> Unit,
    /** 标记 / 取消标记「带第三方广告」。 */
    onToggleAdMark: () -> Unit = {},
    onPlayEpisode: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(detail.content) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceSm),
    ) {
        Row {
            Box(
                modifier = Modifier
                    .width(110.dp)
                    .aspectRatio(3f / 4f)
                    .clip(AbsoluteRoundedCornerShape(UiTokens.radiusSm))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (detail.pic.isNotEmpty()) {
                    AsyncImage(
                        model = detail.pic,
                        contentDescription = detail.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(UiTokens.spaceMd))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(UiTokens.spaceXs))
                val meta = listOfNotNull(
                    detail.year.takeIf { it.isNotBlank() },
                    detail.area.takeIf { it.isNotBlank() },
                    detail.remark.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (detail.genre.isNotBlank()) {
                    Spacer(Modifier.height(UiTokens.spaceXxs))
                    Text(
                        text = detail.genre,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(UiTokens.spaceSm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) GlassIcons.Favorite else GlassIcons.FavoriteBorder,
                            contentDescription = if (isFavorite) "取消收藏" else "收藏",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = if (isFavorite) "已收藏" else "收藏",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.width(UiTokens.spaceMd))
                    // 片子里的广告只有用户自己看得见，所以给一个手动标记的入口
                    IconButton(onClick = onToggleAdMark) {
                        Icon(
                            imageVector = if (isAdMarked) GlassIcons.VisibilityOff else GlassIcons.Warning,
                            contentDescription = if (isAdMarked) "取消含广告标记" else "标记含广告",
                            tint = if (isAdMarked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        text = if (isAdMarked) "已标记含广告" else "含广告",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isAdMarked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                if (isAdMarked) {
                    Spacer(Modifier.height(UiTokens.spaceXs))
                    Text(
                        text = "已标记为带第三方广告，之后不会再出现在列表里",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                progress?.let {
                    Text(
                        text = "看到 ${it.episodeLabel}" + if (it.episodeCount > 0) "（共 ${it.episodeCount} 集）" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Spacer(Modifier.height(UiTokens.spaceMd))
        Text(
            text = when (detail.synopsisSource) {
                AnimeSynopsisSource.DOUBAN -> "豆瓣简介"
                AnimeSynopsisSource.SOURCE_FALLBACK -> "豆瓣简介暂不可用，以下为资源站简介"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (detail.content.isNotEmpty()) {
            Spacer(Modifier.height(UiTokens.spaceXs))
            Text(
                text = detail.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { expanded = !expanded },
            )
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(vertical = 0.dp)) {
                Text(if (expanded) "收起" else "展开")
            }
        } else if (detail.synopsisSource == AnimeSynopsisSource.SOURCE_FALLBACK) {
            Text(
                text = "资源站也没有提供简介",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(UiTokens.spaceSm))
        Text(
            text = if (detail.episodes.isEmpty()) "播放列表" else "播放列表（共 ${detail.episodes.size} 集）",
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(UiTokens.spaceSm))

        if (detail.episodes.isEmpty()) {
            Text(
                text = "这个源没有可播的分集",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm)) {
                detail.episodes.forEachIndexed { index, episode ->
                    val watched = progress != null && index < progress.episodeIndex
                    val current = progress?.episodeIndex == index
                    FilterChip(
                        selected = current,
                        onClick = { onPlayEpisode(index) },
                        label = { Text(episode.label, fontSize = UiTokens.textBody) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.alpha(if (watched) 0.55f else 1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(UiTokens.spaceXl))
    }
}
