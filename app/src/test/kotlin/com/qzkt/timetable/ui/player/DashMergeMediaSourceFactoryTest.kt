package com.qzkt.timetable.ui.player

import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.MergingMediaSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DashMergeMediaSourceFactoryTest {

    @Test
    fun `带音频地址的媒体项会生成合并源`() {
        val context = RuntimeEnvironment.getApplication()
        val factory = DashMergeMediaSourceFactory(DefaultDataSource.Factory(context))
        val item = dashMediaItem("https://cdn.example/video.m4s", "https://cdn.example/audio.m4s")

        assertEquals("https://cdn.example/audio.m4s", item.mediaMetadata.extras?.getString(EXTRA_DASH_AUDIO_URI))
        assertTrue(factory.createMediaSource(item) is MergingMediaSource)
    }

    @Test
    fun `普通媒体项仍走默认媒体源`() {
        val context = RuntimeEnvironment.getApplication()
        val factory = DashMergeMediaSourceFactory(DefaultDataSource.Factory(context))

        assertFalse(factory.createMediaSource(MediaItem.fromUri("https://cdn.example/video.mp4")) is MergingMediaSource)
    }
}
