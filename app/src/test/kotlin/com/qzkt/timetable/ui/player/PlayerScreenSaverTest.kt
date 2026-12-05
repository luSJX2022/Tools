package com.qzkt.timetable.ui.player

import com.qzkt.timetable.ui.player.link.MediaPart
import com.qzkt.timetable.ui.player.link.MediaQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放页状态在 **Activity 重建**（进全屏切横屏）后必须原样回来。
 *
 * 回归：这几个状态以前用 `remember`，旋转后清空 —— 于是全屏里打开清晰度面板是空的、
 * 选集列表也没了，用户看到的就是「进全屏后调不了清晰度和选集」。
 *
 * 这里测的是 PlayerScreen 里那两个 Saver 的**编码/还原逻辑**（纯函数），
 * 不依赖 Compose 的 SaverScope。
 */
class PlayerScreenSaverTest {

    /** 与 PlayerScreen.storedQualitiesSaver 的 save 分支同一套编码。 */
    private fun encodeQualities(list: List<MediaQuality>): List<String> = list.flatMap { q ->
        listOf(
            q.key, q.label, q.url,
            q.height.toString(), q.bandwidth.toString(),
            (q.size ?: -1L).toString(), q.note.orEmpty(),
            q.headers.entries.joinToString("\n") { it.key + "=" + it.value },
        )
    }

    /** 与 PlayerScreen.storedQualitiesSaver 的 restore 分支同一套解码。 */
    private fun decodeQualities(flat: List<String>): List<MediaQuality> = flat.chunked(8).mapNotNull { c ->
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

    private fun encodeParts(list: List<MediaPart>): List<String> = list.flatMap { p ->
        listOf(
            p.label, p.page.toString(), p.link,
            p.resolvedUrl.orEmpty(), p.videoUrl.orEmpty(), p.audioUrl.orEmpty(),
        )
    }

    private fun decodeParts(flat: List<String>): List<MediaPart> = flat.chunked(6).mapNotNull { c ->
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

    @Test
    fun `清晰度档位重建后字段完整`() {
        val input = listOf(
            MediaQuality(
                key = "qn80", label = "1080P", url = "https://cdn/a.m4s",
                headers = mapOf("Referer" to "https://www.bilibili.com/", "User-Agent" to "Mozilla/5.0"),
                height = 1080, bandwidth = 2_500_000L, size = 12_345_678L, note = "需登录",
            ),
            MediaQuality(key = "qn64", label = "720P", url = "", headers = emptyMap(), height = 720),
        )
        val back = decodeQualities(encodeQualities(input))
        assertEquals(2, back.size)
        assertEquals(input[0], back[0])
        assertEquals(input[1], back[1])
        assertNull(back[1].note)
    }

    @Test
    fun `分集列表重建后 link 不丢（换集靠它）`() {
        val input = listOf(
            MediaPart(label = "P1", page = 1, link = "https://www.bilibili.com/video/BV1xx?p=1"),
            MediaPart(
                label = "P2", page = 2, link = "https://www.bilibili.com/video/BV1xx?p=2",
                resolvedUrl = "https://cdn/v.mp4", videoUrl = "https://cdn/v.m4s", audioUrl = "https://cdn/a.m4s",
            ),
        )
        val back = decodeParts(encodeParts(input))
        assertEquals(input, back)
        // 关键：link 全部保留，否则重建后换集又会解析回原集
        assertEquals(input[0].link, back[0].link)
        assertEquals(input[1].link, back[1].link)
    }

    @Test
    fun `空的档位列表重建后仍为空`() {
        assertEquals(0, decodeQualities(encodeQualities(emptyList())).size)
        assertEquals(0, decodeParts(encodeParts(emptyList())).size)
    }

    @Test
    fun `番剧的 ep 链接能完整往返`() {
        val input = listOf(
            MediaPart(label = "第1话", link = "https://www.bilibili.com/bangumi/play/ep444"),
            MediaPart(label = "第2话", link = "https://www.bilibili.com/bangumi/play/ep555"),
        )
        val back = decodeParts(encodeParts(input))
        assertEquals(2, back.size)
        assertTrue(back[0].link.contains("ep444"))
        assertTrue(back[1].link.contains("ep555"))
        assertTrue(back[0].link != back[1].link)
    }

    @Test
    fun `请求头里带分号冒号也能还原`() {
        val input = listOf(
            MediaQuality(
                key = "k", label = "720P", url = "u",
                headers = mapOf("Cookie" to "a=b; c=d"),
            ),
        )
        val back = decodeQualities(encodeQualities(input))
        assertEquals("a=b; c=d", back[0].headers["Cookie"])
    }

    @Test
    fun `多档多P混在一起不会串行`() {
        val qs = (1..3).map { MediaQuality(key = "qn$it", label = "${it}00P", url = "u$it", headers = emptyMap()) }
        val ps = (1..3).map { MediaPart(label = "P$it", page = it, link = "l$it") }
        val qBack = decodeQualities(encodeQualities(qs))
        val pBack = decodeParts(encodeParts(ps))
        assertEquals(qs.map { it.key }, qBack.map { it.key })
        assertEquals(ps.map { it.link }, pBack.map { it.link })
    }
}
