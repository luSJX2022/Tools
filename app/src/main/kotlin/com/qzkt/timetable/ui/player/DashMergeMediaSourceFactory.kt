package com.qzkt.timetable.ui.player

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

internal const val EXTRA_DASH_AUDIO_URI = "qzkt.dash.audio_uri"

/** 把一对 DASH 音视频地址装进 MediaItem；真正的合并由播放服务的 MediaSource.Factory 完成。 */
internal fun dashMediaItem(videoUrl: String, audioUrl: String): MediaItem =
    MediaItem.Builder()
        .setUri(videoUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setExtras(Bundle().apply { putString(EXTRA_DASH_AUDIO_URI, audioUrl) })
                .build(),
        )
        .build()

/**
 * 默认媒体源工厂外面包一层：遇到带音频地址的 MediaItem 就用 MergingMediaSource 合并。
 *
 * MediaController 只能设置 MediaItem，不能直接传 MediaSource，所以合并必须发生在
 * PlaybackService 的 ExoPlayer 这一层。其余普通直链、HLS、DASH 播放列表仍交给
 * DefaultMediaSourceFactory，行为保持不变。
 */
internal class DashMergeMediaSourceFactory(dataSourceFactory: DataSource.Factory) : MediaSource.Factory {
    private val fallback = DefaultMediaSourceFactory(dataSourceFactory)
    private val progressive = ProgressiveMediaSource.Factory(dataSourceFactory)

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: androidx.media3.exoplayer.drm.DrmSessionManagerProvider): MediaSource.Factory =
        fallback.setDrmSessionManagerProvider(drmSessionManagerProvider).let { this }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy): MediaSource.Factory =
        fallback.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy).let { this }

    override fun getSupportedTypes(): IntArray = fallback.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val audioUri = mediaItem.mediaMetadata.extras?.getString(EXTRA_DASH_AUDIO_URI)
        if (audioUri.isNullOrBlank()) return fallback.createMediaSource(mediaItem)
        return MergingMediaSource(
            progressive.createMediaSource(mediaItem),
            progressive.createMediaSource(MediaItem.fromUri(audioUri)),
        )
    }
}
