package com.qzkt.timetable.ui.player.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolveTaskCenterTest {

    @Test
    fun `DASH 任务保留双流地址并使用百分比进度`() {
        val task = ResolveTaskCenter.Task(
            id = 1L,
            title = "测试",
            url = "https://cdn.example/video.m4s",
            headers = emptyMap(),
            videoUrl = "https://cdn.example/video.m4s",
            audioUrl = "https://cdn.example/audio.m4s",
            audio = false,
            status = ResolveTaskCenter.Status.RUNNING,
            progressFraction = 0.42f,
        )

        assertTrue(task.isDashPair)
        assertEquals(0.42f, task.progress!!, 0.001f)
    }

    @Test
    fun `普通直链和音频任务不会误判为 DASH 双流`() {
        val video = ResolveTaskCenter.Task(
            id = 1L,
            title = "视频",
            url = "https://cdn.example/video.mp4",
            headers = emptyMap(),
            audio = false,
            status = ResolveTaskCenter.Status.RUNNING,
            written = 50,
            total = 100,
        )
        val audio = ResolveTaskCenter.Task(
            id = 2L,
            title = "音频",
            url = "https://cdn.example/audio.m4a",
            headers = emptyMap(),
            videoUrl = "https://cdn.example/video.m4s",
            audioUrl = "https://cdn.example/audio.m4s",
            audio = true,
            status = ResolveTaskCenter.Status.RUNNING,
        )

        assertFalse(video.isDashPair)
        assertFalse(audio.isDashPair)
        assertEquals(0.5f, video.progress!!, 0.001f)
        assertNull(audio.progress)
    }
}
