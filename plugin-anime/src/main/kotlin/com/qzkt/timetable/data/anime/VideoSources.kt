package com.qzkt.timetable.data.anime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 分页结果。[totalPages] 用来判断有没有下一页。 */
data class AnimePage(
    val page: Int,
    val totalPages: Int,
    val items: List<AnimeItem>,
)

/** 影视源：把「分类列表 / 搜索 / 详情」翻译成统一的模型，UI 只认这个接口。 */
interface AnimeSource {
    val key: String
    val name: String
    val categories: List<Pair<String, String>>
    val endpointLabel: String
    /**
     * 这个源是否支持关键词搜索。
     *
     * 不是每个苹果 CMS 站都实现了 `wd=` —— 实测「最大资源」传任何关键词都回整个库的
     * 第一页（total 恒等于全库条数）。这种源混进「全源搜索」会往结果里灌一堆无关内容，
     * 所以标成 false，全源搜索直接跳过它（分类浏览照常可用）。
     */
    val searchable: Boolean get() = true
    /** 分类下的分页列表。 */
    suspend fun list(categoryId: String, page: Int): AnimePage
    suspend fun search(keyword: String, page: Int): AnimePage
    suspend fun detail(id: String): AnimeDetail
}

/**
 * 苹果CMS10 资源站。
 *
 * 只有三种 GET：`?ac=videolist&t=<分类>&pg=<页>`、`?ac=videolist&wd=<关键词>&pg=<页>`、
 * `?ac=videolist&ids=<id>`。响应的 Content-Type 会被标成 text/html，必须按 body 解析。
 * 分集在 `vod_play_url` 里：多个播放源用 `$$$` 分隔（挑名字带 m3u8 的那个）、
 * 集与集用 `#` 分隔、集名和地址用 `$` 分隔。
 * m3u8 直连可播，实测不需要 Referer / UA 防盗链头。
 *
 * 分类 `t` 支持逗号分隔的多个 type_id（实测），所以「电影」这类聚合页签
 * 直接把子分类 id 拼在一起查；注意查父分类 id 是不会带上子分类内容的。
 */
class MacCmsSource(
    override val key: String,
    /** 展示名（设置页选源用）。 */
    override val name: String,
    val baseUrl: String,
    /** 页签显示名 to 接口的 type_id（可逗号分隔多个）。 */
    override val categories: List<Pair<String, String>>,
    /** false = 该站不支持 `wd=` 搜索（传了也回全库），全源搜索里跳过它。 */
    override val searchable: Boolean = true,
) : AnimeSource {
    override val endpointLabel: String get() = baseUrl

    private val client = OkHttpClient.Builder()
        .dns(animeDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val doubanSynopsisClient = DoubanSynopsisClient()

    override suspend fun list(categoryId: String, page: Int): AnimePage =
        fetchPage("$baseUrl/api.php/provide/vod/?ac=videolist&t=$categoryId&pg=${page.coerceAtLeast(1)}")

    override suspend fun search(keyword: String, page: Int): AnimePage {
        // 不支持搜索的源不会走到这里（全源搜索按 searchable 过滤了）；
        // 万一直调也返回空页而不是全库内容，免得把垃圾结果当命中。
        if (!searchable) return AnimePage(page = page, totalPages = 1, items = emptyList())
        return fetchPage("$baseUrl/api.php/provide/vod/?ac=videolist&wd=${urlEncode(keyword)}&pg=${page.coerceAtLeast(1)}")
    }

    override suspend fun detail(id: String): AnimeDetail = withContext(Dispatchers.IO) {
        val json = requestJson("$baseUrl/api.php/provide/vod/?ac=videolist&ids=$id")
        val item = json.optJSONArray("list")?.optJSONObject(0)
            ?: error("没有这部影片（id=$id）")
        val sourceSynopsis = stripHtml(item.optString("vod_content"))
        val doubanSynopsis = try {
            doubanSynopsisClient.synopsis(
                title = item.optString("vod_name").trim(),
                year = item.optString("vod_year").trim(),
                doubanId = item.optString("vod_douban_id").ifBlank {
                    item.optString("vod_douban")
                },
            )
        } catch (_: java.io.IOException) {
            null
        } catch (_: org.json.JSONException) {
            null
        }
        val parsed = parsePlaySource(
            item.optString("vod_play_from"),
            item.optString("vod_play_url"),
        )
        AnimeDetail(
            source = key,
            id = item.optLong("vod_id", -1).let { if (it > 0) it.toString() else id },
            name = item.optString("vod_name").trim(),
            pic = item.optString("vod_pic").trim(),
            remark = item.optString("vod_remark").trim(),
            year = item.optString("vod_year").trim(),
            area = item.optString("vod_area").trim(),
            genre = item.optString("vod_class").trim(),
            content = doubanSynopsis ?: sourceSynopsis,
            synopsisSource = if (doubanSynopsis != null) {
                AnimeSynopsisSource.DOUBAN
            } else {
                AnimeSynopsisSource.SOURCE_FALLBACK
            },
            episodes = parsed.first,
            playFrom = parsed.second,
        )
    }

    private suspend fun fetchPage(url: String): AnimePage = withContext(Dispatchers.IO) {
        val json = requestJson(url)
        val items = json.optJSONArray("list")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val it = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = it.optString("vod_name").trim()
                val id = it.optLong("vod_id", -1)
                if (name.isEmpty() || id <= 0) return@mapNotNull null
                AnimeItem(
                    source = key,
                    id = id.toString(),
                    name = name,
                    pic = it.optString("vod_pic").trim(),
                    remark = it.optString("vod_remark").trim(),
                    filterMetadata = listOf(
                        "type_name",
                        "vod_type_name",
                        "vod_class",
                        "vod_tag",
                        "vod_actor",
                        "vod_director",
                        "vod_sub",
                        "vod_blurb",
                    ).joinToString(" ") { field -> it.optString(field).trim() }
                        .trim(),
                    // 分类 / 标签单独存一份：AI 过滤只能看这一段，
                    // 混着简介的 filterMetadata 里「AI诊断」这种剧情用词会误伤真人剧。
                    categoryMeta = listOf(
                        "type_name",
                        "vod_type_name",
                        "vod_class",
                        "vod_tag",
                    ).joinToString(" ") { field -> it.optString(field).trim() }
                        .trim(),
                    // 简介单独存：资源站给 AIGC 片子打的尾注在正文末尾，
                    // vod_blurb 只截前 100 字，捞不到。
                    contentMeta = it.optString("vod_content").trim().take(2000),
                )
            }
        } ?: emptyList()
        AnimePage(
            page = json.optInt("page", 1),
            totalPages = json.optInt("pagecount", 1),
            items = items,
        )
    }

    private suspend fun requestJson(url: String): JSONObject = withContext(Dispatchers.IO) {
        val body = client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            resp.body?.string() ?: error("空响应")
        }
        // 有些站会在 JSON 前后夹广告字符，取第一个 { 到最后一个 } 之间
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        check(start >= 0 && end > start) { "响应不是 JSON：${body.take(80)}" }
        JSONObject(body.substring(start, end + 1))
    }

    /**
     * 分集地址 + 选中的播放源名。
     *
     * 播放源名要带给历史页显示（「稀饭 · 稀饭新番主线-1」那行），所以不能只返回集列表。
     * 选源规则不变：优先名字带 m3u8 的那一栏，没有就用最后一栏。
     */
    private fun parsePlaySource(playFrom: String, playUrl: String): Pair<List<Episode>, String> {
        if (playUrl.isBlank()) return emptyList<Episode>() to ""
        val froms = playFrom.split("$$$")
        val urls = playUrl.split("$$$")
        val index = froms.indexOfFirst { it.contains("m3u8", ignoreCase = true) }
            .let { if (it >= 0) it else urls.lastIndex }
        if (index < 0 || index >= urls.size) return emptyList<Episode>() to ""

        val sourceName = froms.getOrNull(index).orEmpty()
        val episodes = urls[index].split("#").mapNotNull { segment ->
            val cut = segment.indexOf('$')
            if (cut <= 0) return@mapNotNull null
            val label = segment.substring(0, cut).trim()
            val url = segment.substring(cut + 1).trim()
            if (label.isEmpty() || !url.startsWith("http")) null else Episode(label, url)
        }
        return episodes to sourceName
    }

    private fun stripHtml(text: String): String =
        text.replace(Regex("<[^>]*>"), "").replace("&nbsp;", " ").trim()

    private fun urlEncode(text: String): String =
        java.net.URLEncoder.encode(text, "UTF-8")
}

/**
 * 内置苹果 CMS 影视源。type_id 按 2026-11 实测的各源 class 数组写死；
 * 「电影」「剧集」等聚合页签用逗号拼接叶子分类（已剔除伦理/理论这类）。
 * 某个源失效时可在设置页换源，也可以把它的条目从 [all] 里删掉。
 */
object VideoSources {

    val all: List<AnimeSource> = listOf(
        MacCmsSource(
            key = "bfzy",
            name = "暴风资源",
            baseUrl = "https://bfzyapi.com",
            categories = listOf(
                "电影" to "21,22,23,24,25,26,27,28,50",
                "剧集" to "31,32,33,34,35,36,37,38",
                "动漫" to "40,41,42,43,44",
                "综艺" to "46,47,48,49",
                "短剧" to "58,65,66,67,68,69,70,71,72,74",
            ),
        ),
        MacCmsSource(
            key = "lziapi",
            name = "量子资源",
            baseUrl = "https://cj.lziapi.com",
            categories = listOf(
                "电影" to "6,7,8,9,10,11,12,20",
                "剧集" to "13,14,15,16,21,22,23,24",
                "动漫" to "29,30,31,32,33",
                "综艺" to "25,26,27,28",
                "短剧" to "46",
            ),
        ),
        MacCmsSource(
            key = "s360",
            name = "360资源",
            baseUrl = "https://360zy.com",
            categories = listOf(
                "电影" to "6,7,8,9,10,11,12,20,21,22,23,24,25,26,27,28,29",
                "剧集" to "13,14,15,16,30,31,32,33",
                "动漫" to "38,39,40",
                "综艺" to "34,35,36,37",
                "短剧" to "46,47,48,49,50,51,52,53",
            ),
        ),
        MacCmsSource(
            key = "ffzy",
            name = "非凡资源",
            baseUrl = "http://ffzy5.tv",
            categories = listOf(
                "电影" to "6,7,8,9,10,11,12,20",
                "剧集" to "13,14,15,16,21,22,23,24",
                "动漫" to "29,30,31,32,33",
                "综艺" to "25,26,27,28",
                "短剧" to "36",
            ),
        ),
        MacCmsSource(
            key = "suoni",
            name = "索尼资源",
            baseUrl = "https://suoniapi.com",
            categories = listOf(
                "电影" to "6,7,8,9,10,11,12,62",
                "剧集" to "13,14,15,16,17,18,19,23",
                "动漫" to "29,30,31,44,45",
                "综艺" to "25,26,27,28",
                "短剧" to "54,64,65,66,67,68,69",
                "纪录片" to "20",
            ),
        ),
        MacCmsSource(
            key = "wujin",
            name = "无尽资源",
            baseUrl = "https://api.wujinapi.me",
            categories = listOf(
                "电影" to "6,7,8,9,10,11,12,32,34,35",
                "剧集" to "13,14,15,16,22,23,24,37",
                "动漫" to "29,30,31,33,42,43",
                "综艺" to "25,26,27,28",
                "短剧" to "41,54,55,56,57,58,59",
                "纪录片" to "21",
            ),
        ),
        MacCmsSource(
            key = "hongniu",
            name = "红牛资源",
            baseUrl = "https://www.hongniuzy3.com",
            categories = listOf(
                "电影" to "5,6,7,8,9,10,11",
                "剧集" to "12,13,14,15,16,17",
                "动漫" to "20,36,37,38",
                "综艺" to "39,40,41,42",
                "短剧" to "43,44,45,46,47,48,49,50,51",
                "纪录片" to "19",
            ),
        ),
        MacCmsSource(
            key = "jinying",
            name = "金鹰资源",
            baseUrl = "https://jinyingzy.com",
            categories = listOf(
                "电影" to "9,10,11,12,13,14,15",
                "剧集" to "3,4,5,6,7,28,20",
                "动漫" to "23,24,25,26",
                "综艺" to "36,37,38,39",
                "短剧" to "40,41,42,43,44,45,46,47,48",
                "纪录片" to "16",
            ),
        ),
        // —— 2026-12 实测新增两个可用采集站（均为苹果 CMS10，m3u8 可直连播放）——
        //
        // 注意：这两家的分类接口**不支持逗号聚合**（实测传 t=29,30 只回 29 的结果），
        // 所以 categories 只用于「首屏 / 硬回退」，每个页签给最能代表的那一个叶子分类；
        // 真正的分类浏览走 AnimeCategories 本地规则（fetchAllStream 拿全站流再本地筛）。
        MacCmsSource(
            key = "zuidazy",
            name = "最大资源",
            baseUrl = "https://api.zuidapi.com",
            categories = listOf(
                "电影" to "6",          // 动作片（电影类叶子）
                "剧集" to "13",         // 国产剧
                "动漫" to "29",         // 国产动漫
                "综艺" to "25",         // 大陆综艺
                "短剧" to "54",         // 爽文短剧
                "纪录片" to "20",       // 纪录片
                "4K电影" to "62",       // 4K电影
            ),
            // 实测这个源的 wd= 搜索不生效：传任何关键词都回全库第一页（total 恒为全库条数）。
            // 不标 false 的话「全源搜索」会被它塞进一堆无关影片。
            searchable = false,
        ),
        MacCmsSource(
            key = "guangsu",
            name = "光速资源",
            baseUrl = "https://api.guangsuapi.com",
            categories = listOf(
                "电影" to "6",          // 动作片
                "剧集" to "13",         // 大陆剧
                "动漫" to "41",         // 中国动漫
                "综艺" to "37",         // 大陆综艺
                "短剧" to "44",         // 古装仙侠（短剧类叶子）
                "纪录片" to "24",       // 记录片
            ),
        ),
        InternetArchiveSource(),
    )

    fun byKey(key: String): AnimeSource = all.firstOrNull { it.key == key } ?: all.first()
}
