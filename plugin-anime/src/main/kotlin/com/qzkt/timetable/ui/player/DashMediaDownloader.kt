package com.qzkt.timetable.ui.player

import com.qzkt.timetable.ui.player.link.MediaDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/** DASH 双流下载：先分别落临时文件，再封装成 MP4，最后复制到系统下载目标。 */
internal class DashMediaDownloader(
    private val downloader: MediaDownloader = MediaDownloader(),
    private val mux: (File, File, File, (Float) -> Unit) -> Unit = DashMediaMuxer::mux,
) {

    /**
     * @param onProgress 0..1；服务端没给总长度时为 -1。
     * @return 最终 MP4 的字节数。
     */
    suspend fun download(
        videoUrl: String,
        audioUrl: String,
        headers: Map<String, String>,
        cacheDir: File,
        sink: OutputStream,
        onProgress: (Float) -> Unit = {},
    ): Long = withContext(Dispatchers.IO) {
        val tempDir = File(cacheDir, "dash_download").apply {
            if (!exists() && !mkdirs()) throw IllegalStateException("无法创建 DASH 下载临时目录")
        }
        var videoFile: File? = null
        var audioFile: File? = null
        var mergedFile: File? = null
        try {
            val video = File.createTempFile("dash-video-", ".mp4", tempDir).also { videoFile = it }
            val audio = File.createTempFile("dash-audio-", ".m4a", tempDir).also { audioFile = it }
            val merged = File.createTempFile("dash-merged-", ".mp4", tempDir).also { mergedFile = it }

            onProgress(-1f)
            video.outputStream().use { output ->
                downloader.download(videoUrl, headers, output) { written, total ->
                    val progress = if (total != null && total > 0) {
                        0.45f * (written.toFloat() / total)
                    } else {
                        -1f
                    }
                    onProgress(progress.coerceIn(0f, 0.45f))
                }
            }
            onProgress(0.45f)

            audio.outputStream().use { output ->
                downloader.download(audioUrl, headers, output) { written, total ->
                    val progress = if (total != null && total > 0) {
                        0.45f + 0.45f * (written.toFloat() / total)
                    } else {
                        -1f
                    }
                    onProgress(progress.coerceIn(0.45f, 0.9f))
                }
            }
            onProgress(0.9f)

            mux(video, audio, merged) { fraction ->
                onProgress(0.9f + 0.09f * fraction.coerceIn(0f, 1f))
            }

            val total = merged.length()
            if (total <= 0) error("DASH 音视频封装结果为空")
            merged.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                    copied += read
                    onProgress(0.99f + 0.01f * (copied.toFloat() / total))
                }
            }
            sink.flush()
            onProgress(1f)
            total
        } catch (e: CancellationException) {
            throw e
        } finally {
            videoFile?.delete()
            audioFile?.delete()
            mergedFile?.delete()
        }
    }
}
