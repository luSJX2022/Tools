package com.qzkt.timetable.ui.player

import com.qzkt.timetable.ui.player.link.LinkResolveException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class DashMediaDownloaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val requested = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/") { exchange ->
            requested += exchange.requestURI.path
            when (exchange.requestURI.path) {
                "/video" -> respond(exchange, "video-bytes")
                "/audio" -> respond(exchange, "audio-bytes")
                else -> {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    @Test
    fun `分别下载两路再封装并清理临时文件`() = runBlocking {
        val cacheDir = temp.newFolder("cache")
        val sink = ByteArrayOutputStream()
        val progress = mutableListOf<Float>()
        val downloader = DashMediaDownloader(
            mux = { video, audio, output, onMuxProgress ->
                assertEquals("video-bytes", video.readText())
                assertEquals("audio-bytes", audio.readText())
                output.writeBytes("merged-mp4".toByteArray())
                onMuxProgress(1f)
            },
        )

        val bytes = downloader.download(
            videoUrl = "$base/video",
            audioUrl = "$base/audio",
            headers = mapOf("Referer" to "https://www.bilibili.com/"),
            cacheDir = cacheDir,
            sink = sink,
            onProgress = { progress += it },
        )

        assertEquals(setOf("/video", "/audio"), requested.toSet())
        assertEquals("merged-mp4", sink.toString(Charsets.UTF_8.name()))
        assertEquals(10L, bytes)
        assertEquals(1f, progress.last())
        assertTrue(tempFiles(cacheDir).isEmpty())
    }

    @Test
    fun `下载失败时也清理临时文件`() = runBlocking {
        val cacheDir = temp.newFolder("cache")
        val error = runCatching {
            DashMediaDownloader().download(
                videoUrl = "$base/video",
                audioUrl = "$base/missing",
                headers = emptyMap(),
                cacheDir = cacheDir,
                sink = ByteArrayOutputStream(),
            )
        }.exceptionOrNull() as LinkResolveException

        assertTrue(error.message.orEmpty().contains("404"))
        assertTrue(tempFiles(cacheDir).isEmpty())
    }

    private fun tempFiles(cacheDir: java.io.File): List<java.io.File> =
        java.io.File(cacheDir, "dash_download").listFiles()?.toList().orEmpty()

    private fun respond(exchange: HttpExchange, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/octet-stream")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
