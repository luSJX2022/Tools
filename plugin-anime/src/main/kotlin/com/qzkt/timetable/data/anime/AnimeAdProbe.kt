package com.qzkt.timetable.data.anime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 播放流里的第三方广告探测。
 *
 * HLS 插广告的正规做法是 SCTE-35（广告插入点），manifest 上会留下痕迹：
 *
 * - `#EXT-X-CUE-OUT` / `#EXT-X-CUE-IN`：广告开始 / 结束
 * - `#EXT-X-DATERANGE` + SCTE35：广告时间段
 * - `CLASS="com.apple.hls.interstitial"`：Apple 插播广告
 * - `#EXT-X-SPLITPOINT`：另一套广告标记（部分采集站在用）
 *
 * 探测到就说明这条片子带贴片广告，可以从列表里隐藏。
 * 拉不到 manifest 就当没有 —— 宁可漏判也不误伤。
 */
object AnimeAdProbe {

    private val adMarker = Regex(
        """#EXT-X-CUE-OUT|#EXT-X-CUE-IN|#EXT-X-SPLITPOINT|""" +
            """#EXT-X-DATERANGE[^\n]*(?:SCTE35|com\.apple\.hls\.interstitial|sc=\d+|ID="[^"]*ad)""",
        RegexOption.IGNORE_CASE,
    )

    /** manifest 文本里有没有广告标记。 */
    fun manifestHasAd(manifest: String): Boolean = adMarker.containsMatchIn(manifest)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(animeDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 拉一次 manifest，看这个播放地址有没有广告标记。
     *
     * 只看 manifest（几 KB），不下载视频片段。
     */
    suspend fun urlHasAd(url: String): Boolean = withContext(Dispatchers.IO) {
        if (!url.contains(".m3u8", ignoreCase = true)) return@withContext false
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body?.string() ?: return@use false
                manifestHasAd(body)
            }
        }.getOrElse { error ->
            animeLog("WARN", "广告探测失败：" + error.message, error)
            false
        }
    }
}
