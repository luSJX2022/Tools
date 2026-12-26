package com.qzkt.timetable.data.book

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.concurrent.TimeUnit

/** 在线书源：搜书 / 目录 / 正文。 */
interface BookSource {
    val key: String
    val name: String
    suspend fun search(keyword: String): List<OnlineBook>
    suspend fun catalog(bookUrl: String): List<OnlineChapter>
    suspend fun content(chapter: OnlineChapter): String
}

/** 搜到的一本书。 */
data class OnlineBook(
    val sourceKey: String,
    /** 书籍落地页路径（如 /n/{id}/）。 */
    val bookUrl: String,
    val name: String,
    val author: String? = null,
    val cover: String? = null,
    val description: String? = null,
)

/** 一个章节。 */
data class OnlineChapter(val title: String, val url: String)

/** 分类浏览的一页结果。 */
data class OnlineBookPage(
    val books: List<OnlineBook>,
    /** 分类页翻页没有总页数信息，靠「下一页」链接是否存在判断。 */
    val hasNext: Boolean,
)

/** 支持分类浏览的书源（书城页签的分类栏）。 */
interface CategorizedBookSource : BookSource {
    /** 分类显示名 to 分类 id。 */
    val categories: List<Pair<String, String>>
    suspend fun categoryBooks(categoryId: String, page: Int): OnlineBookPage
}

/**
 * 全本小说网（quanben5.com）：经典 HTML 书站，明文正文。
 *
 * 搜索是 JSONP + 自定义字符加密：`/?c=book&a=search.json&callback=search&…&b={encodeURI(encodeQuanben5Keyword(encodeURI(kw)))}`，
 * b 的算法是「字母表内每字符右移 3 位，前后各夹一个随机字符」（见 [encodeQuanben5Keyword]）；
 * 返回 `search({"content":"<html>"})`，结果块是 `div.pic_txt_list`。
 * 章节列表在 `/n/{id}/xiaoshuo.html`，正文在章节页的 `#content` 里
 * （正文里『』包着的字直接去掉括号即可还原）。
 *
 * 已知限制：站内搜索对**完整书名**反而常常搜不到（按作者 / 题材 / 部分关键词更容易命中）。
 */
class Quanben5Source(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(bookDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = "https://www.quanben5.com",
) : BookSource, CategorizedBookSource {

    override val key = "quanben5"
    override val name = "全本小说网"

    /** 分类 id 按站点导航实测（2026-10），16 / 17 不存在。 */
    override val categories: List<Pair<String, String>> = listOf(
        "玄幻" to "1", "都市" to "2", "仙侠" to "3", "武侠" to "4",
        "言情" to "5", "穿越" to "6", "网游" to "7", "奇幻" to "8",
        "科幻" to "9", "悬疑" to "10", "青春" to "11", "校园" to "12",
        "军事" to "13", "历史" to "14", "同人" to "15", "其它" to "18",
    )

    /**
     * 分类浏览：第 1 页 `/category/{id}.html`，第 N 页 `/category/{id}_{N}.html`。
     * 书块与搜索结果同构（div.pic_txt_list），翻页靠「下一页」链接是否存在。
     */
    override suspend fun categoryBooks(categoryId: String, page: Int): OnlineBookPage =
        withContext(Dispatchers.IO) {
            val path = if (page <= 1) "/category/$categoryId.html" else "/category/${categoryId}_${page}.html"
            val doc = fetchDoc(path)
            val books = parseQuanben5BookBlocks(doc, key)
            val hasNext = doc.selectFirst("a[href*=\"_${page + 1}.html\"]") != null
            OnlineBookPage(books = books, hasNext = hasNext)
        }

    override suspend fun search(keyword: String): List<OnlineBook> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        val encoded = Uri.encode(kw)
        val body = jsonpGet(
            "$baseUrl/?c=book&a=search.json&callback=search&t=${System.currentTimeMillis()}" +
                "&keywords=" + encoded + "&b=" + percentEncode(encodeQuanben5Keyword(encoded)),
        )
        val doc = Jsoup.parse(body)
        parseQuanben5BookBlocks(doc, key)
    }

    override suspend fun catalog(bookUrl: String): List<OnlineChapter> = withContext(Dispatchers.IO) {
        val landing = fetchDoc(bookUrl)
        // 书籍落地页里带章节列表页的链接（…/xiaoshuo.html）
        val catalogUrl = landing.selectFirst("a[href*=xiaoshuo.html]")?.attr("href") ?: bookUrl
        val doc = fetchDoc(catalogUrl)
        val chapters = doc.select("a").mapNotNull { a ->
            val href = a.attr("href").trim()
            val title = a.text().trim()
            if (href.matches(Regex("/n/[^/]+/\\d+\\.html")) && title.isNotBlank()) {
                OnlineChapter(title, href)
            } else {
                null
            }
        }
        chapters.ifEmpty { error("没有返回章节列表（页面可能改版）") }
    }

    override suspend fun content(chapter: OnlineChapter): String = withContext(Dispatchers.IO) {
        val doc = fetchDoc(chapter.url)
        val element = doc.selectFirst("#content") ?: error("章节内容缺失（页面可能改版）")
        // 站点把部分常用字用『』包起来防爬，里层才是真字，去掉括号即可还原
        element.textWithBreaks()
            .replace("『", "").replace("』", "")
            .stripSiteJunk()
    }

    private suspend fun fetchDoc(path: String) = withContext(Dispatchers.IO) {
        val url = if (path.startsWith("http")) path else baseUrl + path
        val body = client.newCall(
            Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .header("Referer", "$baseUrl/")
                .build(),
        ).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            resp.body?.string() ?: error("空响应")
        }
        Jsoup.parse(body, baseUrl)
    }

    private fun jsonpGet(url: String): String {
        val body = client.newCall(
            Request.Builder().url(url)
                .header("Referer", "$baseUrl/search.html")
                .build(),
        ).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            resp.body?.string() ?: error("空响应")
        }
        val start = body.indexOf('(')
        val end = body.lastIndexOf(')')
        check(start > 0 && end > start) { "搜索接口返回异常" }
        return JSONObject(body.substring(start + 1, end)).optString("content")
    }

    /**
     * 站点搜索用的自定义编码：输入是 encodeURI 后的字符串，每个字符在字母表里
     * 右移 3 位（不在表里的字符原样保留），前后各夹一个随机字符。
     */
}

/**
 * 全本小说网搜索用的自定义编码。
 *
 * 站点脚本是 `encodeURI(base64(encodeURI(keywords)))`，其中 base64 是这套
 * 「字母表内右移 3 位 + 前后各夹一个随机字符」的私货（并不是真的 base64）。
 * 抽成顶层函数是为了能离线测。
 */
internal fun encodeQuanben5Keyword(encoded: String): String {
    val alphabet = "PXhw7UT1B0a9kQDKZsjIASmOezxYG4CHo5Jyfg2b8FLpEvRr3WtVnlqMidu6cN"
    val out = StringBuilder()
    for (ch in encoded) {
        val index = alphabet.indexOf(ch)
        val code = if (index == -1) ch else alphabet[(index + 3) % 62]
        out.append(alphabet.random()).append(code).append(alphabet.random())
    }
    return out.toString()
}

/**
 * 百分号转义（等价浏览器 encodeURI）。
 *
 * **这一步不能省**：自定义编码的输入是 encodeURI 过的中文串（`%E5%BC%82…`），
 * 编码结果里就带着 '%'。直接把它塞进查询串，URL 里的 '%' 会被当成非法转义，
 * 服务端解出来是乱码 —— 搜索永远返回「没有搜索到」（实测：同一个请求，
 * b 再转义一次就正常返回 4 本书）。
 *
 * 不用 android.net.Uri：单元测试里 Uri 是空壳（没 mock），这里要能离线测。
 */
internal fun percentEncode(value: String): String {
    val out = StringBuilder()
    for (byte in value.toByteArray(Charsets.UTF_8)) {
        val c = byte.toInt().toChar()
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-_.!~*'()") {
            out.append(c)
        } else {
            out.append('%').append("%02X".format(byte.toInt() and 0xFF))
        }
    }
    return out.toString()
}

/**
 * 解析全本小说网的书块（分类页与搜索结果同构）。
 *
 * 抽成顶层函数是为了能离线测：拿一段仿站点的 HTML 就能验证解析结果。
 *
 * 站点有**两种书块版式**（2026-12 实测）：
 *
 * 分类页 `/category/{id}.html`：
 * ```html
 * <h3><a href="/n/yishixiejun/"><span>异世邪君</span></a></h3>
 * <p class="info">作者: <span class="author">风凌天下</span></p>
 * ```
 *
 * 搜索结果（JSONP 里的片段）：
 * ```html
 * <h3><a href="/n/yishixiejun/"><span class="name"><b>异世邪君</b></span></a></h3>
 * <p class="info">作者: <span class="author">风凌天下</span> (完结)</p>
 * ```
 *
 * 老解析器只认 `h3 .name`、作者只认 `.author b` —— 分类页既没有 `.name` 也没有 `<b>`，
 * 取到空串就把整块丢掉，结果书城「分类浏览」下面一片空白（真机踩过）。
 * 这里两种版式都认：书名优先 `span.name`，没有就退到 `span` / 链接文字；作者取 `.author`。
 */
internal fun parseQuanben5BookBlocks(doc: Document, sourceKey: String): List<OnlineBook> =
    doc.select("div.pic_txt_list").mapNotNull { block ->
        val link = block.selectFirst("h3 a") ?: return@mapNotNull null
        val href = link.attr("href").trim()
        // 书名：搜索结果在 span.name 里（还套了 <b>），分类页只有裸 span
        val nameSpan = link.selectFirst(".name") ?: link.selectFirst("span")
        val name = nameSpan?.text()?.trim().orEmpty().ifEmpty { link.text().trim() }
        if (name.isEmpty() || href.isEmpty()) return@mapNotNull null
        OnlineBook(
            sourceKey = sourceKey,
            bookUrl = href,
            name = name,
            author = block.selectFirst(".author")?.text()?.trim()?.ifBlank { null },
            cover = normalizeQuanbenCover(block.selectFirst(".pic img")?.attr("src")),
            // 简介前面挂着一个「简」字标签（span.read_ico），别带进正文摘要
            description = block.selectFirst(".description")?.text()?.trim()
                ?.removePrefix("简")?.trim()?.ifBlank { null },
        )
    }

/**
 * 全本小说网封面 URL 归一化。
 *
 * 封面图床 img.c0m.io 的服务端只发叶子证书（中间 CA 是 Let's Encrypt 的过渡证书 YE1），
 * Android 的图片下载器不会像浏览器那样去 AIA 抓中间证书，导致 HTTPS 握手失败、封面加载不出。
 * 实测该图床支持 HTTP 明文返回同一张图（App 已允许 cleartext），封面又非敏感数据，
 * 所以把封面降级成 http:// 即可绕过证书链问题；其它书源的封面 URL 原样返回。
 */
internal fun normalizeQuanbenCover(url: String?): String? {
    // 空白一律当「没有封面」（原来的 takeIf { it.isNotBlank() } 语义）
    if (url.isNullOrBlank()) return null
    if (!url.startsWith("https://", ignoreCase = true)) return url
    val rest = url.substring("https://".length)
    val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').lowercase()
    val isQuanbenCdn = host == "c0m.io" || host.endsWith(".c0m.io")
    return if (isQuanbenCdn) "http://" + rest else url
}

/** 内置在线书源。 */
object BookSources {

    /** 默认书源：全本小说网，实测搜索 / 分类 / 目录 / 正文都通。 */
    const val DEFAULT_KEY = "quanben5"

    /**
     * 已废弃的书源 key。
     *
     * 这几个站在 2026-12 的实测网络里都连不通（gutendex.com / zh.wikisource.org /
     * archive.org 全部超时或直接失败），继续挂在书城里只会让用户点了就报错。
     */
    val RETIRED_BOOK_SOURCE_KEYS = setOf("gutenberg-zh", "wikisource-zh", "internet-archive-zh")

    val all: List<BookSource> = listOf(
        Quanben5Source(),
        Kunnu8Source(),
        Biquge7Source(),
        Biquge520Source(),
    )

    /**
     * 按 key 取源。
     *
     * key 为空或对不上时回落到默认源（自定义源不在这里，由调用方自己拼）；
     * 但 key 命中已废弃的源时**不静默兜底** —— 直接说这个源已下线，
     * 否则用户会看到一堆看不懂的抓取错误。
     */
    fun byKey(key: String): BookSource {
        if (key in RETIRED_BOOK_SOURCE_KEYS) {
            error("书源「$key」已下线（站点连不通），请在「图书 → 设置 → 源管理」里换一个")
        }
        return all.firstOrNull { it.key == key } ?: all.first()
    }

    /** Uri.encode 的包装：data 层直接用安卓的编码器（与浏览器 encodeURI 行为一致）。 */
    fun encodeComponent(value: String): String = Uri.encode(value)
}

/**
 * 正文容器 → 纯文本。
 *
 * 书站页面把广告脚本直接塞进正文容器：整段 `<script>` 留在里面的话，
 * 只删标签会把脚本代码当正文显示出来。这里先把 script/style 连同内容一起删掉，
 * `<br>` 换成换行，再用 Jsoup 取文本 —— 实体（`&gt;` 之类）随之正确反转义，
 * 不会像正则剥标签那样留下半转义的残字。
 */
internal fun org.jsoup.nodes.Element.textWithBreaks(): String {
    select("script, style").remove()
    val html = html().replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
    // wholeText 会把 &nbsp; 转成不换行空格，统一回普通空格
    return Jsoup.parse(html).wholeText().replace(160.toChar(), ' ') // 160 = U+00A0 不换行空格
}

/**
 * 鲲弩/落霞模板的正文容器。
 *
 * 这套模板把 `id="nr_body"` 挂在 `<body>` 标签上（kunnu8.com 和 luoxiadushu.com
 * 都一样），真正的正文在 `#nr1` 里。直接抓 `#nr_body` 等于抓整页 ——
 * 页头、「Ctrl+D 收藏本站」、「共 N 条评论」、页脚全进了阅读页。
 * 有的站若真把 nr_body 用作正文 div，先认 `div#nr_body`，最后才退回 `#nr_body`。
 */
internal fun org.jsoup.nodes.Document.kunnuContentElement(): org.jsoup.nodes.Element =
    selectFirst("#nr1")
        ?: selectFirst("div#nr_body")
        ?: selectFirst("#nr_body")
        ?: error("章节内容缺失（页面可能改版）")

/**
 * 剔除书站模板混进正文的杂行和行内水印。
 *
 * 实测（kunnu8 模板「落霞读书」）正文里会带上：面包屑（首页&gt; 书&gt; 卷&gt; 章）、
 * 重复的章节标题、「关灯 护眼 小 中 大 繁 直达底部」字号按钮、「上一章/下一章」导航、
 * adsbygoogle 广告和脚本残留。还有一种粘在段落末尾的水印
 * 「……缘分。”他说落*霞*读*书* 🐱 =- l u o x i a d u s h u . c o m -=」——
 * 字符间插了星号/表情/空格，整行过滤抓不到，得先按模板把水印连同后面的
 * 装饰和域名尾巴从行内抠掉，再逐行滤掉独立杂行；相邻的完全相同行
 * （站点把章节标题连贴两遍）也只留一份。
 */
internal fun String.stripSiteJunk(): String {
    // 「落霞读书」「鲲弩小说」：字符间可能插着 * 、空格、反引号、· 等装饰符，
    // 水印后面往往还跟着一段非汉字的装饰尾巴（表情 + 隔开的域名）
    val inlineWatermarks = listOf("落霞读书", "鲲弩小说").map { brand ->
        Regex(
            brand.toCharArray().joinToString("[\\s*＊·、`｜|]") { Regex.escape(it.toString()) } +
                "[\\s*＊·、`｜|]*(?:[^\\u4e00-\\u9fa5\\u201c\\u201d\\u300c\\u300d]{0,60})?",
        )
    }

    fun String.isSiteJunk(): Boolean {
        val folded = replace(Regex("\\s"), "").lowercase()
        // 品牌名和站点域名不受行长限制：正文不可能出现这些词
        val squashed = folded.replace(Regex("[*＊·、`｜|=\\-]"), "")
        if (squashed.contains("落霞读书") || squashed.contains("鲲弩小说") ||
            folded.contains("luoxia") || folded.contains("kunnu") ||
            folded.contains("www.")
        ) {
            return true
        }
        if (folded.length >= 60) return false
        return folded.startsWith("首页>") ||
            folded.startsWith("上一章") ||
            folded.startsWith("下一章") ||
            folded.startsWith("上一頁") ||
            folded.startsWith("下一頁") ||
            folded.contains("直达底部") ||
            folded.contains("adsbygoogle") ||
            contains("document.") ||
            contains("window.") ||
            contains("appendChild") ||
            contains("function(") ||
            contains("readyState")
    }

    val kept = mutableListOf<String>()
    for (line in split("\n").map { it.trim() }) {
        var clean = line
        inlineWatermarks.forEach { clean = clean.replace(it, "") }
        clean = clean.trim()
        if (clean.isBlank() || clean.isSiteJunk()) continue
        if (kept.isNotEmpty() && kept.last() == clean) continue // 相邻重复行（站点重复贴的标题）
        kept += clean
    }
    return kept.joinToString("\n").trim()
}

/**
 * 鲲弩小说（kunnu8.com，Cloudflare，国内手机可达）。
 *
 * 搜索：`/search/{关键词}`；命中页里 `.search-list-cat a` 是书籍落地页（`/{slug}/`）；
 * 书页的 `div.book-list a` 是全部章节（绝对地址）；
 * 正文在章节页的 `#nr1`（模板把 id="nr_body" 挂在 <body> 标签上，别抓错），
 * 正文里混着「鲲`弩`小`说 w w w …」广告行，逐行剔除。
 *
 * 分类：世界名著 / 影视原著 / 悬疑推理 / 畅销文学 / 言情穿越 / 编辑精选。
 */
class Kunnu8Source(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(bookDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = "https://www.kunnu8.com",
) : BookSource, CategorizedBookSource {

    override val key = "kunnu8"
    override val name = "鲲弩小说"

    override val categories: List<Pair<String, String>> = listOf(
        "世界名著" to "mingzhu",
        "影视原著" to "yuanzhu",
        "悬疑推理" to "xuanyi",
        "畅销文学" to "hot",
        "言情穿越" to "yanqing",
        "编辑精选" to "hao",
    )

    /** 分类页 `div.pop-books2` 里是带封面 / 书名 / 简介的书卡，没有翻页。 */
    override suspend fun categoryBooks(categoryId: String, page: Int): OnlineBookPage =
        withContext(Dispatchers.IO) {
            if (page > 1) return@withContext OnlineBookPage(emptyList(), hasNext = false)
            val doc = fetchDoc("/$categoryId/")
            val books = doc.select(".pop-books2 .pop-book2").mapNotNull { block ->
                val href = block.selectFirst("a[href]")?.attr("href")?.trim() ?: return@mapNotNull null
                val name = block.selectFirst(".pop-tit")?.text()?.trim() ?: return@mapNotNull null
                if (name.isBlank() || href.isBlank()) return@mapNotNull null
                OnlineBook(
                    sourceKey = key,
                    bookUrl = href,
                    name = name,
                    cover = block.selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() },
                    description = block.selectFirst(".pop-intro")?.attr("title")?.ifBlank { null },
                )
            }
            OnlineBookPage(books = books, hasNext = false)
        }

    override suspend fun search(keyword: String): List<OnlineBook> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        val doc = fetchDoc("/search/${Uri.encode(kw)}")
        // 落地页链接（/fanren/ 这类无 .htm 的目录链接）是搜索结果的书籍本体
        doc.select(".search-list-cat a").mapNotNull { a ->
            val href = a.attr("href").trim()
            val name = a.text().trim()
            if (name.isEmpty() || href.isEmpty()) return@mapNotNull null
            OnlineBook(sourceKey = key, bookUrl = href, name = name)
        }.ifEmpty {
            // 没有 cat 区时退回 mb 区的链接（同为书籍落地页）
            doc.select(".search-list.mb a").mapNotNull { a ->
                val href = a.attr("href").trim()
                val name = a.text().trim()
                if (name.isEmpty() || href.isEmpty()) return@mapNotNull null
                OnlineBook(sourceKey = key, bookUrl = href, name = name)
            }
        }
    }

    override suspend fun catalog(bookUrl: String): List<OnlineChapter> = withContext(Dispatchers.IO) {
        val doc = fetchDoc(bookUrl)
        val chapters = doc.select("div.book-list a").mapNotNull { a ->
            val href = a.attr("href").trim()
            val title = a.attr("title").ifBlank { a.text().trim() }
            if (href.isBlank() || title.isBlank()) null else OnlineChapter(title, href)
        }
        chapters.ifEmpty { error("没有返回章节列表（页面可能改版）") }
    }

    override suspend fun content(chapter: OnlineChapter): String = withContext(Dispatchers.IO) {
        val body = client.newCall(
            Request.Builder().url(chapter.url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .header("Referer", "$baseUrl/")
                .build(),
        ).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            resp.body?.string() ?: error("空响应")
        }
        val doc = Jsoup.parse(body, baseUrl)
        val element = doc.kunnuContentElement()
        // 先剥掉正文里的 script/style 并反转义实体，再逐行剔除广告
        // （鲲`弩`小`说 w w w … 之类的推广行），最后剔除书站模板杂行
        element.textWithBreaks()
            .split("\n")
            .map { it.replace("『", "").replace("』", "").trim() }
            .filter { line ->
                val folded = line.replace(" ", "").lowercase()
                line.isNotBlank() &&
                    !folded.contains("kunnu") && !folded.contains("鲲弩") &&
                    !folded.contains("www") && !folded.contains("章节内容缺少")
            }
            .joinToString("\n")
            .stripSiteJunk()
    }

    private suspend fun fetchDoc(path: String) = withContext(Dispatchers.IO) {
        val url = if (path.startsWith("http")) path else baseUrl + path
        val body = client.newCall(
            Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .header("Referer", "$baseUrl/")
                .build(),
        ).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            resp.body?.string() ?: error("空响应")
        }
        Jsoup.parse(body, baseUrl)
    }
}
