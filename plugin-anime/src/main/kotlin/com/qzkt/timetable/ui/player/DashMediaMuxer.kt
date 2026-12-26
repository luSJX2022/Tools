package com.qzkt.timetable.ui.player

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** 把分别下载的 DASH 音视频轨道封装成一个可离线播放的 MP4。 */
internal object DashMediaMuxer {

    /**
     * @param onProgress 0..1；两条轨道都解析不出时长时只报告阶段进度。
     */
    fun mux(videoFile: File, audioFile: File, outputFile: File, onProgress: (Float) -> Unit = {}) {
        require(videoFile.isFile && videoFile.length() > 0) { "DASH 视频流为空或不是文件" }
        require(audioFile.isFile && audioFile.length() > 0) { "DASH 音频流为空或不是文件" }

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val videoTrack = selectTrack(videoExtractor, "video/")
            val audioTrack = selectTrack(audioExtractor, "audio/")
            val videoFormat = videoExtractor.getTrackFormat(videoTrack)
            val audioFormat = audioExtractor.getTrackFormat(audioTrack)

            videoExtractor.selectTrack(videoTrack)
            audioExtractor.selectTrack(audioTrack)
            videoExtractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            audioExtractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            if (videoExtractor.sampleTime < 0 || audioExtractor.sampleTime < 0) {
                error("DASH 音视频流里没有可封装的样本")
            }
            val startTimeUs = minOf(videoExtractor.sampleTime, audioExtractor.sampleTime).coerceAtLeast(0L)

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            // 音轨先加、视频轨后加：部分机型的 MediaMuxer 对轨顺序更敏感。
            val outputAudioTrack = muxer.addTrack(audioFormat)
            val outputVideoTrack = muxer.addTrack(videoFormat)
            muxer.start()
            started = true

            // 按轨道完整拷贝，避免不同 DASH 轨道的时基差异导致某一轨样本被丢弃。
            copyTrack(
                extractor = audioExtractor,
                format = audioFormat,
                muxer = muxer,
                outputTrack = outputAudioTrack,
                startTimeUs = startTimeUs,
                progressStart = 0f,
                progressEnd = 0.5f,
                onProgress = onProgress,
            )
            copyTrack(
                extractor = videoExtractor,
                format = videoFormat,
                muxer = muxer,
                outputTrack = outputVideoTrack,
                startTimeUs = startTimeUs,
                progressStart = 0.5f,
                progressEnd = 1f,
                onProgress = onProgress,
            )

            muxer.stop()
            started = false
            onProgress(1f)
            validateOutput(outputFile)
        } finally {
            if (started) runCatching { muxer?.stop() }
            muxer?.release()
            videoExtractor.release()
            audioExtractor.release()
        }
    }

    private fun copyTrack(
        extractor: MediaExtractor,
        format: MediaFormat,
        muxer: MediaMuxer,
        outputTrack: Int,
        startTimeUs: Long,
        progressStart: Float,
        progressEnd: Float,
        onProgress: (Float) -> Unit,
    ) {
        val durationUs = durationOf(format)
        val buffer = ByteBuffer.allocateDirect(bufferSize(format))
        val info = MediaCodec.BufferInfo()
        var lastPercent = -1
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val sampleTimeUs = extractor.sampleTime
            info.set(
                0,
                size,
                (sampleTimeUs - startTimeUs).coerceAtLeast(0L),
                extractor.sampleFlags,
            )
            muxer.writeSampleData(outputTrack, buffer, info)
            if (!extractor.advance()) break
            if (durationUs > 0) {
                val fraction = ((sampleTimeUs - startTimeUs).toDouble() / durationUs)
                    .coerceIn(0.0, 1.0)
                val percent = (fraction * 100).toInt()
                if (percent != lastPercent) {
                    lastPercent = percent
                    onProgress(progressStart + (progressEnd - progressStart) * fraction.toFloat())
                }
            }
        }
    }

    private fun selectTrack(extractor: MediaExtractor, mimePrefix: String): Int {
        for (index in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix, ignoreCase = true)) return index
        }
        error(if (mimePrefix == "video/") "DASH 视频流里没有视频轨道" else "DASH 音频流里没有音频轨道")
    }

    private fun validateOutput(file: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var hasVideo = false
            var hasAudio = false
            for (index in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                extractor.selectTrack(index)
                extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val hasSample = extractor.sampleTime >= 0
                extractor.unselectTrack(index)
                if (!hasSample) continue
                if (mime.startsWith("video/")) hasVideo = true else hasAudio = true
            }
            if (!hasVideo || !hasAudio) error("DASH 封装结果缺少可播放的音频或视频轨道")
        } finally {
            extractor.release()
        }
    }

    private fun durationOf(format: MediaFormat): Long =
        runCatching { format.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L).coerceAtLeast(0L)

    private fun bufferSize(format: MediaFormat): Int =
        runCatching { format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }
            .getOrDefault(0)
            .coerceIn(1024 * 1024, 16 * 1024 * 1024)
}
