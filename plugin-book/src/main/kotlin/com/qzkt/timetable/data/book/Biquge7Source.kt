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
 * 新笔趣阁（www.biquge7.xyz）：搜索 / 分类 / 目录 / 正文四段都实测跑通的书站。
 *
 * 站点结构（2026-12 实测）：
 * - 搜索：GET /search?keyword={kw}（表单 action=/search、参数名 keyword），
 *   结果块是 div.tui_1_item，块内 div.title a 是书名 + 链接，span.author 是作者，
 *   p 是简介，img 是封面（图床在 cdn.biquge7.top）。
 * - 分类：/xh /xz /ds /cy /wy /kh /wj /ph，翻页是 ?page=N（每页 30 条）。
 * - 书籍页：/{id}，章节列表在 div.list ul li a，一次给全部章节（7647 章的大书也是）。
 * - 章节页：/{id}/{n}，正文容器是 div.text，一个 p 一段。
 *
 * 章节顺序按站点给的来：番外被排在正文前面（章号 1~22 是番外，正文从 23 开始），
 * 那是站点的编号方式，不擅自重排。
 */
class Biquge7Source(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(bookDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = "https://www.biquge7.xyz",
) : BookSource, CategorizedBookSource {

    override val key = "biquge7"
    override val name = "新笔趣阁"

    /** 分类 id 按站点顶部导航实测。 */
    override val categories: List<Pair<String, String>> = listOf(
        "玄幻奇幻" to "xh",
        "修真武侠" to "xz",
        "都市言情" to "ds",
        "穿越历史" to "cy",
        "网游竞技" to "wy",
        "科幻灵异" to "kh",
        "完结小说" to "wj",
        "排行榜" to "ph",
    )

    /** 分类页 ?page=N 翻页，每页 30 条。 */
    override suspend fun categoryBooks(categoryId: String, page: Int): OnlineBookPage =
        withContext(Dispatchers.IO) {
            val path = if (page <= 1) "/$categoryId" else "/$categoryId?page=$page"
            val doc = fetchDoc(path)
            val books = parseBiquge7BookBlocks(doc, key)
            // 页面上出现指向下一页的链接才说明还有下一页
            val hasNext = doc.selectFirst("a[href*=page=" + (page + 1) + "]") != null
            OnlineBookPage(books = books, hasNext = hasNext)
        }

    override suspend fun search(keyword: String): List<OnlineBook> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return@withContext emptyList()
        val doc = fetchDoc("/search?keyword=" + Uri.encode(kw))
        parseBiquge7BookBlocks(doc, key)
    }

    override suspend fun catalog(bookUrl: String): List<OnlineChapter> = withContext(Dispatchers.IO) {
        val doc = fetchDoc(bookUrl)
        val chapters = doc.select("div.list ul li a").mapNotNull { a ->
            val href = a.attr("href").trim()
            // 章节链接形如 /49943/23：结尾那段数字是章序号
            val number = href.substringAfterLast('/').toIntOrNull() ?: return@mapNotNull null
            val title = a.attr("title").ifBlank { a.text() }.trim()
            if (title.isEmpty()) null else OnlineChapter(title, href)
        }
        chapters.ifEmpty { error("没有返回章节列表（页面可能改版）") }
    }

    override suspend fun content(chapter: OnlineChapter): String = withContext(Dispatchers.IO) {
        parseBiquge7Content(fetchDoc(chapter.url))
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
    }
}

/**
 * 新笔趣阁的章节正文。
 *
 * 站点同一套模板下有**两种正文版式**（2026-12 实测）：
 *
 * - `<div class="text"><p>一段</p><p>一段</p></div>` —— 多数书（如「开局签到荒古圣体」）
 * - `<div class="text">　　一段<br><br>　　一段<br><br></div>`
 *   —— 老书（如「龙族IV：奥丁之渊」）；页面里只有一个**空的** `<p class="readinline"></p>`
 *
 * 只按 `<p>` 取段的话，第二种版式只能拿到那个空 p，正文全丢，
 * 报「章节正文为空（页面可能改版）」（真机踩过）。所以先试 `<p>`，取不到再按 `<br>` 断行。
 *
 * 站点正文自带全角缩进「　　」，这里一并去掉（阅读页自己会缩进）。
 */
internal fun parseBiquge7Content(doc: Document): String {
    val element = doc.selectFirst("div.text") ?: error("章节内容缺失（页面可能改版）")
    val paragraphs = element.select("p").map { it.text().trim() }.filter { it.isNotEmpty() }
    val lines = if (paragraphs.isNotEmpty()) {
        paragraphs
    } else {
        // 老版式：纯文本 + <br><br> 分段。<br> 换成换行后按行切，滤掉空行
        element.textWithBreaks()
            .split("\n")
            // trim() 也会去掉全角空格 U+3000（Kotlin 把它算作空白），站点的缩进顺手清掉
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    return lines.joinToString("\n").ifBlank { error("章节正文为空（页面可能改版）") }
}

/**
 * 解析新笔趣阁的结果块（搜索结果页与分类页结构一致）。
 *
 * 抽成顶层函数是为了能离线测：拿一段仿站点的 HTML 就能验证解析结果。
 */
internal fun parseBiquge7BookBlocks(doc: Document, sourceKey: String): List<OnlineBook> =
    doc.select("div.tui_1_item").mapNotNull { block ->
        val link = block.selectFirst("div.title a") ?: return@mapNotNull null
        val href = link.attr("href").trim()
        // 书名取 title 属性：正文里关键词会被 span.red 拆开，取属性才是完整书名
        val name = link.attr("title").ifBlank { link.text() }.trim()
        if (name.isEmpty() || href.isEmpty()) return@mapNotNull null
        OnlineBook(
            sourceKey = sourceKey,
            bookUrl = href,
            name = name,
            author = block.selectFirst("span.author")?.text()?.trim()?.ifBlank { null },
            cover = block.selectFirst("img")?.attr("src")?.trim()?.ifBlank { null },
            description = block.selectFirst("p")?.text()?.trim()?.ifBlank { null },
        )
    }