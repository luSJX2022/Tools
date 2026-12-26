package com.qzkt.timetable.data.book

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 在线书源的纯解析逻辑。
 *
 * 抓网页需要网络，这里用**实测站点结构的 HTML 片段**离线验证：
 * 解析器改坏了（选择器过时、正文被广告吃掉）能立刻在单测里发现，不用真机试。
 */
class BiqugeSourceTest {

    // ---------- 新笔趣阁（www.biquge7.xyz）----------

    /** 仿站点的搜索结果页：结果块是 div.tui_1_item，书名在 div.title a 的 title 属性上。 */
    private val biquge7SearchHtml = """
        <div class="tui">
          <div class="tui_1 fenlei">
            <div class="tui_1_item">
              <a href="/49943" title="神话版三国"><img src="https://cdn.biquge7.top/imgs/49943.jpg"></a>
              <div class="item_title">
                <div class="title">
                  <a href="/49943" title="神话版三国">神话版<span class="red">三国</span></a>
                  <span class="author">坟土荒草</span>
                </div>
                <p>陈曦看着将一块数百斤巨石撇出去的士卒，无语望苍天。</p>
              </div>
            </div>
          </div>
        </div>
    """.trimIndent()

    @Test
    fun `新笔趣阁搜索结果解析出书名作者封面简介`() {
        val books = parseBiquge7BookBlocks(Jsoup.parse(biquge7SearchHtml), "biquge7")

        assertEquals(1, books.size)
        val book = books.single()
        // 书名取 title 属性：正文里的关键词被 span.red 拆开了，取文字会得到「神话版三国」以外的东西
        assertEquals("神话版三国", book.name)
        assertEquals("/49943", book.bookUrl)
        assertEquals("坟土荒草", book.author)
        assertEquals("https://cdn.biquge7.top/imgs/49943.jpg", book.cover)
        assertTrue(book.description!!.contains("无语望苍天"))
    }

    @Test
    fun `新笔趣阁书名取不到 title 属性时退回文字`() {
        val html = """
            <div class="tui_1_item">
              <div class="item_title">
                <div class="title"><a href="/1">某本书</a></div>
              </div>
            </div>
        """.trimIndent()

        val books = parseBiquge7BookBlocks(Jsoup.parse(html), "biquge7")

        assertEquals("某本书", books.single().name)
        // 没有作者 / 封面 / 简介时是 null，不是空串
        assertNull(books.single().author)
        assertNull(books.single().cover)
    }

    // ---------- 笔趣阁小说网（www.biquge520.com）----------

    /** 仿站点的搜索结果页：结果块是 dl，书名在 dd h3 a，作者在 dd.book_other 的 span 里。 */
    private val biquge520SearchHtml = """
        <div class="col-12 col-md-6">
          <dl>
            <dt><a href="/88/88771/"><img src="/images/88/88771/88771s.jpg"></a></dt>
            <dd><h3><a href="/88/88771/">[历史]三国：从杀人亡命开始</a></h3></dd>
            <dd class="book_other">作者：<span>长歌入汉关</span></dd>
            <dd class="book_other">状态：连载</dd>
          </dl>
        </div>
    """.trimIndent()

    @Test
    fun `笔趣阁小说网搜索结果去掉分类前缀并解析出作者`() {
        val books = parseBiquge520BookBlocks(Jsoup.parse(biquge520SearchHtml), "biquge520", "https://www.biquge520.com")

        assertEquals(1, books.size)
        val book = books.single()
        assertEquals("三国：从杀人亡命开始", book.name)
        assertEquals("/88/88771/", book.bookUrl)
        assertEquals("长歌入汉关", book.author)
        // 封面是站点内相对路径，要补成绝对地址
        assertEquals("https://www.biquge520.com/images/88/88771/88771s.jpg", book.cover)
    }

    @Test
    fun `笔趣阁小说网目录页只取章节列表 不掺旁边的推荐位`() {
        // 真实页面上有一个 book_list 块放「最新章节」推荐（12 条），别混进目录
        val html = """
            <div class="book_list">
              <ul class="row">
                <li class="col-md-3"><a href="/other/1.html">别的书的最新章节</a></li>
              </ul>
            </div>
            <div class="book_list book_list2">
              <ul class="row">
                <li class="col-md-3"><a href="/23/23718/638638.html">1 第 1 章</a></li>
                <li class="col-md-3"><a href="/23/23718/638639.html">2 第 2 章</a></li>
              </ul>
            </div>
        """.trimIndent()

        val chapters = parseBiquge520Chapters(Jsoup.parse(html))

        assertEquals(2, chapters.size)
        assertEquals("1 第 1 章", chapters[0].title)
        assertEquals("/23/23718/638638.html", chapters[0].url)
    }

    @Test
    fun `目录页头部写着共多少章 能判断还有没有下一批`() {
        val more = """
            <section><div class="box"><h2 class="title"><b>章节列表，第1章~ 100章/共561章</b></h2>
            <div class="book_list book_list2"><ul class="row"><li class="col-md-3">
            <a href="/135/135208/1.html">第1章</a></li></ul></div></div></section>
        """.trimIndent()
        val last = """
            <section><div class="box"><h2 class="title"><b>章节列表，第501章~ 561章/共561章</b></h2>
            <div class="book_list book_list2"><ul class="row"><li class="col-md-3">
            <a href="/135/135208/501.html">第501章</a></li></ul></div></div></section>
        """.trimIndent()

        assertTrue(hasMoreCatalogPages(Jsoup.parse(more)))
        assertFalse(hasMoreCatalogPages(Jsoup.parse(last)))
    }

    @Test
    fun `笔趣阁小说网正文去掉分页标记 保留每一段`() {
        val html = """
            <article class="font_max">
              <br>&nbsp;&nbsp;&nbsp;&nbsp;第(1/3)页<br><br>&nbsp;&nbsp;&nbsp;&nbsp;晚间用了饭，钱厨子坐在屋檐下剔牙。
              <br><br>&nbsp;&nbsp;&nbsp;&nbsp;前两日隔壁村王家办喜事，请了钱厨子上门做席。
            </article>
        """.trimIndent()

        val text = parseBiquge520Content(Jsoup.parse(html))

        // 分页标记不是正文，要去掉
        assertFalse(text.contains("第(1/3)页"))
        assertTrue(text.contains("钱厨子坐在屋檐下剔牙"))
        assertTrue(text.contains("隔壁村王家办喜事"))
    }

    @Test
    fun `正文分页数从页首标记里读出来`() {
        val html = """
            <article class="font_max"><br>&nbsp;第(1/3)页<br><br>&nbsp;正文。</article>
        """.trimIndent()

        assertEquals(3, parseBiquge520PageCount(Jsoup.parse(html)))
        // 没有标记就当只有一页
        assertEquals(1, parseBiquge520PageCount(Jsoup.parse("<article class=\"font_max\">正文</article>")))
    }

    // ---------- 内置源清单 ----------

    @Test
    fun `内置书源只剩实测连得通的四个`() {
        assertEquals(
            listOf("quanben5", "kunnu8", "biquge7", "biquge520"),
            BookSources.all.map { it.key },
        )
    }

    @Test
    fun `连不通的书源已从内置清单里下线`() {
        // 这三个站在实测网络里都连不通（gutendex / zh.wikisource / archive.org）
        assertTrue(BookSources.RETIRED_BOOK_SOURCE_KEYS.contains("gutenberg-zh"))
        assertTrue(BookSources.RETIRED_BOOK_SOURCE_KEYS.contains("wikisource-zh"))
        assertTrue(BookSources.RETIRED_BOOK_SOURCE_KEYS.contains("internet-archive-zh"))
        BookSources.all.forEach { source ->
            assertFalse(BookSources.RETIRED_BOOK_SOURCE_KEYS.contains(source.key))
        }
    }

    @Test
    fun `老用户存过的废弃书源自动迁到默认源`() {
        assertEquals(BookSources.DEFAULT_KEY, normalizeBookSourceKey("gutenberg-zh"))
        assertEquals(BookSources.DEFAULT_KEY, normalizeBookSourceKey("wikisource-zh"))
        assertEquals(BookSources.DEFAULT_KEY, normalizeBookSourceKey("internet-archive-zh"))
        assertEquals(BookSources.DEFAULT_KEY, normalizeBookSourceKey("kunnu8"))
        // 还在用的源不动
        assertEquals("biquge7", normalizeBookSourceKey("biquge7"))
        assertEquals("quanben5", normalizeBookSourceKey("quanben5"))
    }

    @Test
    fun `两个新书源都支持分类浏览`() {
        listOf("biquge7", "biquge520").forEach { key ->
            val source = BookSources.byKey(key)
            assertTrue(source is CategorizedBookSource)
            assertTrue((source as CategorizedBookSource).categories.isNotEmpty())
        }
    }

    // ---------- 全本小说网（www.quanben5.com）----------

    /**
     * 仿站点的**分类页**书块：书名在 `h3 a span` 里（**没有** `.name` 这个 class），
     * 作者在 `span.author` 里（**没有** `<b>`）。
     *
     * 老解析器只认 `h3 .name` / `.author b`，两个都取空 → 整块被丢掉，
     * 书城「分类浏览」下面一片空白（真机踩过）。
     */
    private val quanben5CategoryHtml = """
        <div class="c3"><div class="box"><div class="pic_txt_list">
          <div class="pic"><img src="https://img.c0m.io/quanben5.com/upload/book_images/1/5.jpg" alt="异世邪君" /></div>
          <h3><a href="/n/yishixiejun/"><span>异世邪君</span></a></h3>
          <p class="info">作者: <span class="author">风凌天下</span></p>
          <p class="description"><span class="read_ico">简</span>世间毁誉，世人冷眼，与我何干？</p>
        </div></div></div>
    """.trimIndent()

    @Test
    fun `全本小说网分类页没有 name 类也能解析出书`() {
        val books = parseQuanben5BookBlocks(Jsoup.parse(quanben5CategoryHtml), "quanben5")

        assertEquals(1, books.size)
        val book = books.single()
        assertEquals("异世邪君", book.name)
        assertEquals("/n/yishixiejun/", book.bookUrl)
        assertEquals("风凌天下", book.author)
        // 封面图床 c0m.io 的证书链在安卓上握手失败，站内允许 http 明文
        assertEquals("http://img.c0m.io/quanben5.com/upload/book_images/1/5.jpg", book.cover)
        // 简介前面的「简」是标签（span.read_ico），不是正文
        assertEquals("世间毁誉，世人冷眼，与我何干？", book.description)
    }

    @Test
    fun `全本小说网搜索结果书名在 name 类里`() {
        val html = """
            <div class="pic_txt_list">
              <div class="pic"><img src="https://img.c0m.io/quanben5.com/upload/book_images/1/5.jpg" alt="" /></div>
              <h3><a href="/n/yishixiejun/"><span class="name"><b>异世邪君</b></span></a></h3>
              <p class="info">作者: <span class="author">风凌天下</span> (完结)</p>
              <p class="description"><span class="read_ico">简</span>一代牛人穿越异界。</p>
            </div>
        """.trimIndent()

        val book = parseQuanben5BookBlocks(Jsoup.parse(html), "quanben5").single()

        assertEquals("异世邪君", book.name)
        assertEquals("风凌天下", book.author)
    }

    @Test
    fun `全本小说网搜索参数里的百分号必须再转义一次`() {
        // 站点的关键词编码结果里带 '%'（中文先被 encodeURI 过），
        // 不再转义一次，服务端解出来就是乱码 → 搜索永远返回「没有搜索到」
        val raw = encodeQuanben5Keyword("%E5%BC%82%E4%B8%96%E9%82%AA%E5%90%9B")
        assertTrue(raw.contains('%'))

        val escaped = percentEncode(raw)
        // 转义之后不能有裸露的 '%'（后面必须跟两位十六进制）
        assertNull(Regex("%(?![0-9A-Fa-f]{2})").find(escaped))
        // 百分号本身要变成 %25
        assertTrue(escaped.contains("%25"))
    }

    @Test
    fun `百分号转义把中文和百分号都编码掉`() {
        assertEquals("%E5%BC%82", percentEncode("异"))
        assertEquals("%25", percentEncode("%"))
        assertEquals("abc-_.!~*'()", percentEncode("abc-_.!~*'()"))
    }

    // ---------- 新笔趣阁正文两种版式 ----------

    @Test
    fun `新笔趣阁正文按 p 分段`() {
        val html = """
            <div class="text"><p>荒天仙域，三千道州之一的皇州。</p><p>有龙凰虚影，环绕着君家所在的虚空神岛。</p></div>
        """.trimIndent()

        val text = parseBiquge7Content(Jsoup.parse(html))

        assertEquals("荒天仙域，三千道州之一的皇州。\n有龙凰虚影，环绕着君家所在的虚空神岛。", text)
    }

    @Test
    fun `新笔趣阁老版式正文按换行断段 不再报正文为空`() {
        // 老书（如「龙族IV：奥丁之渊」）的正文是纯文本 + <br><br>，
        // 页面里只有一个**空的** <p class="readinline"></p>：
        // 只按 p 取段只能拿到那个空 p，正文全丢 → 「章节正文为空（页面可能改版）」
        val html = """
            <div class="text" >　　高架路上，芬格尔停下脚步。<br><br>　　这家伙平时懒懒散散的。<br><br>
            <p class="readinline"></p></div>
        """.trimIndent()

        val text = parseBiquge7Content(Jsoup.parse(html))

        assertTrue(text.contains("高架路上，芬格尔停下脚步。"))
        assertTrue(text.contains("这家伙平时懒懒散散的。"))
        // 站点自带的全角缩进要去掉（阅读页自己会缩进）
        assertFalse(text.contains('　'))
    }

    @Test
    fun `新笔趣阁正文两种版式都取到段落`() {
        val pVersion = """
            <div class="text"><p>第一段。</p><p>第二段。</p></div>
        """.trimIndent()
        val brVersion = """
            <div class="text" >第一段。<br><br>第二段。<br><br><p class="readinline"></p></div>
        """.trimIndent()

        assertEquals(2, parseBiquge7Content(Jsoup.parse(pVersion)).lines().size)
        assertEquals(2, parseBiquge7Content(Jsoup.parse(brVersion)).lines().size)
    }
}