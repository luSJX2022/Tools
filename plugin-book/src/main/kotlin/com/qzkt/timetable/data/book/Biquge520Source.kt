package com.qzkt.timetable.data.book

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.concurrent.TimeUnit

/**
 * 笔趣阁小说网（www.biquge520.com）：另一套模板的书站，实测可达。
 *
 * 站点结构（2026-12 实测）：
 * - 搜索：GET /search.php?q={kw}&p=1 —— **p=1 不能省**，不带这个参数会被 Cloudflare 挡成 502。
 *   结果块是 dl：dt a 是书 + 封面，dd h3 a 是书名（书名前带 [历史] 之类的分类前缀），
 *   dd.book_other 里「作者：<span>」是作者。
 * - 分类：/list1/ … /list8/，翻页是 /list1/2.html 这种形式（每页 20 条）。
 * - 书籍页：/{a}/{b}/，章节列表每页 100 章，书籍页上只有第一页，
 *   后面的在 index_2.html / index_3.html …（目录页顶部写着「第X章~Y章/共Z章」）。
 * - 章节页：/{a}/{b}/{c}.html，正文容器是 article.font_max；
 *   长章节会被拆成「第(x/y)页」，后续页是 {c}_2.html / {c}_3.html，要全部拼起来。
 */
class Biquge520Source(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(bookDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = "https://www.biquge520.com",
) : BookSource, CategorizedBookSource {

    override val key = "biquge520"
    override val name = "笔趣阁小说网"

    /** 分类 id 按站点顶部导航实测：list1 玄幻 … list8 其它。 */
    override val categories: List<Pair<String, String>> = listOf(
        "玄幻" to "list1",
        "武侠" to "list2",
        "都市" to "list3",
        "历史" to "list4",
        "网游" to "list5",
        "科幻" to "list6",
        "言情" to "list7",
        "其它" to "list8",
    )

    /** 分类页翻页是 /list1/2.html 这种形式。 */
    override suspend fun categoryBooks(categoryId: String, page: Int): OnlineBookPage =
        withContext(Dispatchers.IO) {
            val path = if (page <= 1) "/$categoryId/" else "/$categoryId/$page.html"
            val doc = fetchDoc(path)
            val books = parseBiquge520BookBlocks(doc, key, baseUrl)
            val hasNext = doc.selectFirst("a[href*=$categoryId/" + (page + 1) + ".html]") != null
            OnlineBookPage(books = books, hasNext = hasNext)
        }

    override suspend fun search(keyword: String): List<OnlineBook> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return@withContext emptyList()
        // p=1 不能省：这个站的搜索页不带 p 参数会被 Cloudflare 拦成 502
        val doc = fetchDoc("/search.php?q=" + Uri.encode(kw) + "&p=1")
        parseBiquge520BookBlocks(doc, key, baseUrl)
    }

    override suspend fun catalog(bookUrl: String): List<OnlineChapter> = withContext(Dispatchers.IO) {
        // 书籍页只带第一页章节（100 章），后面的在 index_2.html / index_3.html …
        // 目录分页文件就放在书籍自己的目录下（/23/23718/index_2.html）
        val bookDir = bookUrl.trimEnd('/')
        val chapters = mutableListOf<OnlineChapter>()
        var index = 1
        while (index <= MAX_CATALOG_PAGES) {
            val path = if (index == 1) bookUrl else "$bookDir/index_$index.html"
            val doc = fetchDoc(path)
            val page = parseBiquge520Chapters(doc)
            if (page.isEmpty()) break
            chapters += page
            // 目录页顶部写着「第X章~Y章/共Z章」，Y 小于 Z 说明后面还有
            if (!hasMoreCatalogPages(doc)) break
            index++
        }
        chapters.ifEmpty { error("没有返回章节列表（页面可能改版）") }
    }

    override suspend fun content(chapter: OnlineChapter): String = withContext(Dispatchers.IO) {
        val first = fetchDoc(chapter.url)
        val firstText = parseBiquge520Content(first)
        // 正文分页：站点把长章节拆成「第(1/3)页」这类文件，后面的页码在 _2.html / _3.html
        val totalPages = parseBiquge520PageCount(first)
        if (totalPages <= 1) return@withContext firstText
        val parts = mutableListOf(firstText)
        for (page in 2..totalPages) {
            val partUrl = chapter.url.replace(".html", "_$page.html")
            val text = parseBiquge520Content(fetchDoc(partUrl))
            if (text.isBlank()) continue
            parts += text
        }
        parts.joinToString("\n")
    }

    private suspend fun fetchDoc(path: String) = withContext(Dispatchers.IO) {
        val url = if (path.startsWith("http")) path else baseUrl + path
        val body = client.newCall(
            Request.Builder().url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", baseUrl + "/")
                .build(),
        ).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP " + resp.code }
            resp.body?.string() ?: error("空响应")
        }
        Jsoup.parse(body, baseUrl)
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36"

        /** 目录翻页上限：正常书几十页，1000 页足够又不至于死循环。 */
        const val MAX_CATALOG_PAGES = 1000
    }
}

/**
 * 解析笔趣阁小说网的搜索 / 分类结果块。
 *
 * 抽成顶层函数是为了能离线测：拿一段仿站点的 HTML 就能验证解析结果。
 */
internal fun parseBiquge520BookBlocks(
    doc: Document,
    sourceKey: String,
    baseUrl: String,
): List<OnlineBook> =
    doc.select("dl").mapNotNull { block ->
        val link = block.selectFirst("dd h3 a") ?: return@mapNotNull null
        val href = link.attr("href").trim()
        // 书名前面带 [历史] 之类的分类前缀，去掉更好认
        val name = link.text().trim().replace(Regex("^\\[[^]]*]\\s*"), "")
        if (name.isEmpty() || href.isEmpty()) return@mapNotNull null
        val author = block.select("dd.book_other")
            .firstOrNull { it.text().contains("作者") }
            ?.selectFirst("span")
            ?.text()
            ?.trim()
            ?.ifBlank { null }
        OnlineBook(
            sourceKey = sourceKey,
            bookUrl = href,
            name = name,
            author = author,
            cover = block.selectFirst("dt img")?.attr("src")?.trim()?.ifBlank { null }
                ?.let { if (it.startsWith("http")) it else baseUrl + it },
        )
    }

/**
 * 解析笔趣阁小说网的一个目录页（100 章一块）。
 *
 * 选择器要认准 book_list2：页面上还有一个 book_list 块放的是「最新章节」推荐（12 条），
 * 那个块里的链接是别的书的章节，混进来目录就乱了。
 */
internal fun parseBiquge520Chapters(doc: Document): List<OnlineChapter> =
    doc.select("div.book_list2 li.col-md-3 a").mapNotNull { a ->
        val href = a.attr("href").trim()
        val title = a.text().trim()
        if (title.isEmpty() || href.isEmpty()) null else OnlineChapter(title, href)
    }

/**
 * 目录页是否还有下一批章节。
 *
 * 目录页顶部写着「章节列表，第X章~ Y章/共Z章」：Y 小于 Z 就说明后面还有，
 * 页面上也会有 index_{n+1}.html 的链接，两边互相印证。
 */
internal fun hasMoreCatalogPages(doc: Document): Boolean {
    val header = doc.select("h2.title").firstOrNull { it.text().contains("章节列表") }?.text()
        ?: doc.select("h2").firstOrNull { it.text().contains("章节列表") }?.text()
        ?: ""
    val range = Regex("第\\d+章~\\s*(\\d+)章/共(\\d+)章").find(header)
    if (range != null) {
        val end = range.groupValues[1].toIntOrNull() ?: 0
        val total = range.groupValues[2].toIntOrNull() ?: 0
        if (total > 0 && end < total) return true
        if (total > 0 && end >= total) return false
    }
    // 头部没解析出来时，退回看有没有指向下一页目录的链接
    return doc.select("a[href*=index_]").isNotEmpty()
}

/** 章节正文：容器是 article.font_max，一行一段。 */
internal fun parseBiquge520Content(doc: Document): String {
    val element = doc.selectFirst("article.font_max")
        ?: doc.selectFirst("article")
        ?: error("章节内容缺失（页面可能改版）")
    return element.textWithBreaks()
        .split("\n")
        .map { it.trim() }
        // 正文首行是「第(1/3)页」这样的分页标记，不是正文
        .filter { it.isNotEmpty() && !PAGE_MARKER.containsMatchIn(it) }
        .joinToString("\n")
}

/** 正文分页标记：「第(1/3)页」。 */
private val PAGE_MARKER = Regex("^第\\(\\d+/\\d+\\)页$")

/** 正文分页数：页首写着「第(1/3)页」。 */
internal fun parseBiquge520PageCount(doc: Document): Int {
    val text = doc.selectFirst("article.font_max")?.text() ?: doc.selectFirst("article")?.text() ?: ""
    val match = Regex("第\\((\\d+)/(\\d+)\\)页").find(text)
    return match?.groupValues?.get(2)?.toIntOrNull() ?: 1
}