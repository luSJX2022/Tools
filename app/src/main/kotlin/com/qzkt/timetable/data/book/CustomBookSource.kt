package com.qzkt.timetable.data.book

import com.qzkt.timetable.data.PluginLog
import com.qzkt.timetable.data.net.ipv4First
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 用户自己加的在线书源：**配置驱动**，不用改代码。
 *
 * 影视站有统一的苹果CMS接口，直接填域名就能用；小说站没有这种标准，每家的
 * HTML 结构都不一样。所以这里让用户填三条 CSS 选择器 + 一个搜索地址模板，
 * 由 [ConfigBookSource] 按配置去抓。
 *
 * 选择器规则（照抄常见书站的写法，界面上有说明）：
 * - **搜索地址**：`{kw}` 会被替换成关键词，如 `https://example.com/search/{kw}`
 * - **搜索结果**：每条结果的选择器，如 `.bookbox`
 * - **书名 / 链接**：在结果块里取书名和书籍页链接的**子选择器**，如 `h4 a`（书名取文字、href 取链接）
 * - **章节目录**：书籍页里章节链接的选择器，如 `.listmain a`
 * - **正文**：章节页里正文容器的选择器，如 `#content`
 *
 * 支持「选择器, 选择器」这种逗号并列写法（Jsoup 原生支持），所以站点改版时
 * 用户自己补一个备选就行，不用等 App 更新。
 */
@Serializable
data class CustomBookSource(
    val name: String,
    val baseUrl: String,
    /** 搜索地址模板，`{kw}` 占位。留空表示这个源不支持搜索（只能靠目录）。 */
    val searchUrl: String = "",
    /** 搜索结果每一条的选择器。 */
    val resultSelector: String = "",
    /** 结果块里取书名的子选择器（取文字）。 */
    val titleSelector: String = "a",
    /** 结果块里取书籍页链接的子选择器（取 href）。留空则用 titleSelector 那个元素的 href。 */
    val linkSelector: String = "",
    /** 书籍页里章节链接的选择器。 */
    val chapterSelector: String = "",
    /** 章节页正文容器的选择器。 */
    val contentSelector: String = "",
) {
    /** 稳定 key：用 baseUrl 派生，避免用户改名后书签失效。 */
    val key: String get() = "custom:" + baseUrl.trim().trimEnd('/').lowercase()
}

/** 用 [CustomBookSource] 配置驱动抓取的在线书源。 */
class ConfigBookSource(
    private val config: CustomBookSource,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .ipv4First()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) : BookSource {

    override val key: String = config.key
    override val name: String = config.name

    override suspend fun search(keyword: String): List<OnlineBook> = withContext(Dispatchers.IO) {
        val template = config.searchUrl.trim()
        if (template.isEmpty()) {
            throw BookSourceException("这个自定义源没有配置搜索地址，只能从「分类」或直接用它的网站搜")
        }
        val kw = keyword.trim()
        if (kw.isEmpty()) throw BookSourceException("请输入书名或作者")
        val url = template.replace("{kw}", URLEncoder.encode(kw, "UTF-8"))
        val doc = fetch(url)

        val selector = config.resultSelector.trim().ifEmpty { "a[href]" }
        val blocks = doc.select(selector)
        if (blocks.isEmpty()) {
            // 选择器没命中：可能是搜索无结果，也可能是站点改版。
            // 区分不了就别骗用户「没找到」—— 直接提示按选择器排查。
            throw BookSourceException(
                "没在搜索结果里找到条目（选择器 " + selector + " 匹配到 0 个）。" +
                    "如果这个站确实搜到东西了，多半是页面结构变了，改一下「搜索结果」选择器",
            )
        }

        blocks.mapNotNull { block ->
            val titleEl = block.selectFirst(config.titleSelector.trim().ifEmpty { "a" })
                ?: return@mapNotNull null
            val title = titleEl.text().trim()
            if (title.isEmpty()) return@mapNotNull null
            val href = (config.linkSelector.trim().ifEmpty { null }
                ?.let { block.selectFirst(it) }
                ?: titleEl
                ).attr("href").trim()
            if (href.isEmpty()) return@mapNotNull null
            OnlineBook(
                sourceKey = key,
                bookUrl = absolute(baseUrlOf(url), href),
                name = title,
            )
        }
    }

    override suspend fun catalog(bookUrl: String): List<OnlineChapter> = withContext(Dispatchers.IO) {
        val selector = config.chapterSelector.trim()
        if (selector.isEmpty()) {
            throw BookSourceException("这个自定义源没配置章节选择器，看不了目录")
        }
        val doc = fetch(bookUrl)
        val chapters = doc.select(selector).mapNotNull { a ->
            val title = a.text().trim()
            val href = a.attr("href").trim()
            if (title.isEmpty() || href.isEmpty()) return@mapNotNull null
            OnlineChapter(title, absolute(baseUrlOf(bookUrl), href))
        }
        if (chapters.isEmpty()) {
            throw BookSourceException(
                "没在书籍页找到章节（选择器 " + selector + " 匹配到 0 个），" +
                    "检查「章节目录」选择器是不是这个站真实的结构",
            )
        }
        chapters
    }

    override suspend fun content(chapter: OnlineChapter): String = withContext(Dispatchers.IO) {
        val selector = config.contentSelector.trim()
        if (selector.isEmpty()) {
            throw BookSourceException("这个自定义源没配置正文选择器，看不了正文")
        }
        val doc = fetch(chapter.url)
        val element = doc.selectFirst(selector)
            ?: throw BookSourceException(
                "没在章节页找到正文（选择器 " + selector + " 没命中），检查「正文」选择器",
            )
        element.textWithBreaks()
    }

    private suspend fun fetch(url: String): Document {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", config.baseUrl.trim())
            .build()
        val (body, finalUrl) = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw BookSourceException("HTTP " + resp.code + "：" + url)
                (resp.body?.string().orEmpty()) to resp.request.url.toString()
            }
        }
        PluginLog.i("图书", "自定义源 " + config.name + " → " + url + "，" + body.length + " 字符")
        return Jsoup.parse(body, finalUrl)
    }

    /** 相对链接转绝对：书站的 href 经常是 `/book/123/` 这种。 */
    private fun absolute(base: String, href: String): String =
        if (href.startsWith("http://") || href.startsWith("https://")) href
        else runCatching { java.net.URI(base).resolve(href).toString() }.getOrDefault(href)

    /** 取页面的 scheme://host 作为相对链接的基准。 */
    private fun baseUrlOf(url: String): String =
        runCatching { java.net.URI(url).let { it.scheme + "://" + it.host } }.getOrDefault(config.baseUrl)

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; U; Mobile; Android 13; zh-cn) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
    }
}

/** 书源层的错误：message 直接当成给用户看的中文原因。 */
class BookSourceException(message: String) : Exception(message)
