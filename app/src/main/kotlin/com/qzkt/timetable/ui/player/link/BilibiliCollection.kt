package com.qzkt.timetable.ui.player.link

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject

internal const val BILIBILI_COLLECTION_PAGE_SIZE = 20

/**
 * 登录后读自己的 B站 收藏夹与追番 / 追剧列表。
 *
 * 三个接口都**不需要 WBI 签名**（实测带错误签名照样 code=0），鉴权只要 SESSDATA；
 * 但风控还是要 buvid3，所以沿用解析器那一套：把用户 Cookie 拆进 jar，再补指纹 Cookie
 * （OkHttp 见到显式 Cookie 头就不再用 CookieJar，buvid 会一起丢，风控立刻回来）。
 *
 * 接口地址可注入，单测指到假服务器，不打真实网络。
 */
class BilibiliCollection(
    private val client: OkHttpClient = defaultLinkClient(),
    private val apiBase: String = "https://api.bilibili.com",
    private val webBase: String = "https://www.bilibili.com",
) {

    /** 登录账号：mid 是后面两个列表接口的入参。 */
    data class Account(val mid: Long, val name: String, val face: String)

    /** 收藏夹（fav_state / attr 里的私有标记会显示成「仅自己可见」）。 */
    data class Folder(val id: Long, val title: String, val mediaCount: Int, val hidden: Boolean)

    /** 收藏夹里的一条视频。bvid 交给 [BilibiliResolver] 就能播出。 */
    data class FavVideo(
        val bvid: String,
        val title: String,
        val cover: String,
        val upper: String,
        /** 时长（秒）；接口没给为 0。 */
        val duration: Long,
        /** 收藏时间（秒级时间戳）；没有为 0。 */
        val favTime: Long,
        /** 视频被 UP 删除 / 审核中，点开也播不了。 */
        val invalid: Boolean,
    )

    /** 追的一部番 / 剧。url 直接是 bangumi/play/ss{id}，能喂给解析器。 */
    data class Bangumi(
        val seasonId: Long,
        val title: String,
        val cover: String,
        /** 「更新至第 3 集」这类进度文案。 */
        val indexShow: String,
        val url: String,
        /** 已看完 / 未开播等角标文案。 */
        val badge: String,
    )

    /** 一页结果 + 有没有下一页。 */
    data class Page<T>(val items: List<T>, val hasMore: Boolean)

    /**
     * 登录账号信息。
     *
     * @return null = 没登录 / Cookie 失效 / 接口异常，调用方提示去登录。
     */
    suspend fun account(cookie: String): Account? = withContext(Dispatchers.IO) {
        val headers = requestHeaders(cookie) ?: return@withContext null
        runCatching {
            val data = jsonOf(client.fetch("$apiBase/x/web-interface/nav", headers).body, "B站账号信息")
                .optJSONObject("data") ?: return@runCatching null
            if (!data.optBoolean("isLogin")) return@runCatching null
            Account(data.optLong("mid"), data.optString("uname"), data.optString("face"))
        }.getOrNull()
    }

    /** 我建的收藏夹列表（含「默认收藏夹」）。 */
    suspend fun folders(cookie: String, mid: Long): List<Folder> = withContext(Dispatchers.IO) {
        val headers = requestHeaders(cookie) ?: return@withContext emptyList()
        runCatching {
            val root = jsonOf(
                client.fetch("$apiBase/x/v3/fav/folder/created/list-all?up_mid=$mid&type=0", headers).body,
                "B站收藏夹列表",
            )
            checkBiliCode(root, "收藏夹")
            parseFolders(root)
        }.getOrThrow()
    }

    /**
     * 收藏夹里的视频，第一页 pn=1。
     *
     * 接口 ps 上限 20（实测超了会报参数错），翻页由界面按 [Page.hasMore] 再调一次。
     */
    suspend fun folderVideos(cookie: String, mediaId: Long, page: Int = 1): Page<FavVideo> =
        withContext(Dispatchers.IO) {
            val headers = requestHeaders(cookie) ?: return@withContext Page(emptyList(), false)
            val url = "$apiBase/x/v3/fav/resource/list?media_id=$mediaId&pn=$page&ps=20" +
                "&order=mtime&type=0&tid=0&platform=web"
            runCatching {
                val root = jsonOf(client.fetch(url, headers).body, "B站收藏夹内容")
                checkBiliCode(root, "收藏夹内容")
                parseFolderVideos(root)
            }.getOrThrow()
        }

    /**
     * 追的番 / 剧。
     *
     * @param type 1=追番（番剧），2=追剧（影视）。接口没有「全部」，合并由界面自己拼。
     */
    suspend fun follows(cookie: String, mid: Long, type: Int, page: Int = 1): Page<Bangumi> =
        withContext(Dispatchers.IO) {
            val headers = requestHeaders(cookie) ?: return@withContext Page(emptyList(), false)
            val url = "$apiBase/x/space/bangumi/follow/list?vmid=$mid&type=$type&pn=$page&ps=$BILIBILI_COLLECTION_PAGE_SIZE"
            runCatching {
                val root = jsonOf(client.fetch(url, headers).body, "B站追番列表")
                checkBiliCode(root, if (type == 1) "追番" else "追剧")
                parseFollows(root)
            }.getOrThrow()
        }

    /**
     * 拼好带登录态和风控 Cookie 的请求头。
     *
     * @return null = 没给 Cookie（没登录），上层直接提示去登录，不发请求。
     */
    private fun requestHeaders(cookie: String): Map<String, String>? {
        if (cookie.isBlank()) return null
        val base = mapOf(
            // 手机浏览器 UA：和解析器同一套，最不容易被风控挑成脚本
            "User-Agent" to
                "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            "Referer" to "$webBase/",
            "Accept" to "application/json, text/plain, */*",
            "Accept-Language" to "zh-CN,zh;q=0.9",
        )
        cookieIntoJar(cookie)
        ensureBuvid(base)
        // 注意不能在这里放显式 Cookie 头，否则 jar 里的 buvid 就不发了
        return base
    }

    private fun ensureBuvid(headers: Map<String, String>) {
        val jar = client.cookieJar as? LinkCookieJar ?: return
        if (jar.has("buvid3")) return
        runCatching {
            val data = jsonOf(client.fetch("$apiBase/x/frontend/finger/spi", headers).body, "B站指纹接口")
                .optJSONObject("data")
            val host = hostOf(apiBase) ?: "bilibili.com"
            jar.put(host, "buvid3", data?.optString("b_3").orEmpty())
            jar.put(host, "buvid4", data?.optString("b_4").orEmpty())
        }
    }

    private fun cookieIntoJar(cookie: String) {
        val jar = client.cookieJar as? LinkCookieJar ?: return
        val host = hostOf(apiBase) ?: "bilibili.com"
        cookie.split(';').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) jar.put(host, name, value)
            }
        }
    }

    private fun checkBiliCode(root: JSONObject, what: String) {
        when (val code = root.optInt("code", 0)) {
            0 -> return
            -101 -> throw LinkResolveException("B站没认出登录状态（$code），到「设置 → 账号」重新登录")
            53013 -> throw LinkResolveException("这个账号把${what}设成了仅自己可见，接口读不到")
            else -> throw LinkResolveException("B站${what}接口返回错误码 $code：" + root.optString("message").ifBlank { "未知原因" })
        }
    }

}

/** `data.list[]` → 收藏夹。attr 位 0 是私有（仅自己可见）。 */
internal fun parseFolders(root: JSONObject): List<BilibiliCollection.Folder> {
    val list = root.optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
    return (0 until list.length()).mapNotNull { index ->
        val item = list.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optLong("id", 0L)
        if (id <= 0L) return@mapNotNull null
        BilibiliCollection.Folder(
            id = id,
            title = item.optString("title").ifBlank { "未命名收藏夹" },
            mediaCount = item.optInt("media_count", 0),
            hidden = item.optInt("attr", 0) and 1 == 1,
        )
    }
}

/** `data.medias[]` → 收藏夹里的视频。attr 非 0 表示原片已失效。 */
internal fun parseFolderVideos(root: JSONObject): BilibiliCollection.Page<BilibiliCollection.FavVideo> {
    val data = root.optJSONObject("data") ?: return BilibiliCollection.Page(emptyList(), false)
    val medias = data.optJSONArray("medias") ?: return BilibiliCollection.Page(emptyList(), false)
    val items = (0 until medias.length()).mapNotNull { index ->
        val item = medias.optJSONObject(index) ?: return@mapNotNull null
        // 字段名两套版本都出现过（bvid / bv_id），逐个兜
        val bvid = item.optString("bvid").ifBlank { item.optString("bv_id") }
        if (bvid.isBlank()) return@mapNotNull null
        BilibiliCollection.FavVideo(
            bvid = bvid,
            title = item.optString("title").ifBlank { bvid },
            cover = item.optString("cover"),
            upper = item.optJSONObject("upper")?.optString("name").orEmpty(),
            duration = item.optLong("duration", 0L),
            favTime = item.optLong("fav_time", 0L),
            invalid = item.optInt("attr", 0) != 0,
        )
    }
    return BilibiliCollection.Page(items, data.optBoolean("has_more", false))
}

/** `data.list[]` → 追的番 / 剧。 */
internal fun parseFollows(root: JSONObject): BilibiliCollection.Page<BilibiliCollection.Bangumi> {
    val data = root.optJSONObject("data") ?: return BilibiliCollection.Page(emptyList(), false)
    val list = data.optJSONArray("list") ?: return BilibiliCollection.Page(emptyList(), false)
    val items = (0 until list.length()).mapNotNull { index ->
        val item = list.optJSONObject(index) ?: return@mapNotNull null
        val seasonId = item.optLong("season_id", 0L)
        if (seasonId <= 0L) return@mapNotNull null
        BilibiliCollection.Bangumi(
            seasonId = seasonId,
            // 标题可能带 <em> 高亮标签（搜索接口才有），这里顺手清掉
            title = item.optString("title").replace(Regex("<[^>]+>"), "").ifBlank { "番剧 $seasonId" },
            cover = item.optString("cover").ifBlank { item.optString("square_cover") },
            indexShow = item.optString("index_show").ifBlank {
                item.optJSONObject("new_ep")?.optString("index_show").orEmpty()
            },
            url = item.optString("url").ifBlank { "https://www.bilibili.com/bangumi/play/ss$seasonId" },
            badge = item.optString("badge"),
        )
    }
    // 还有没有下一页：接口给了 pages 就比页号；否则比「页号 × 每页条数」和总数。
    // 两个都没有时，只有「这一页取满 20 条」才说明后面还有 —— 末页必然不满一页，
    // 拿当前页条数去反推每页大小会在末页误判成还有下一页。
    val total = data.optInt("total", 0)
    val pages = data.optInt("pages", 0)
    val pn = data.optInt("pn", 1)
    val ps = data.optInt("ps", 0)
    val hasMore = when {
        pages > 0 -> pn < pages
        ps > 0 && total > 0 -> pn.toLong() * ps < total
        total > 0 -> pn.toLong() * BILIBILI_COLLECTION_PAGE_SIZE < total
        items.isEmpty() -> false
        else -> items.size >= BILIBILI_COLLECTION_PAGE_SIZE
    }
    return BilibiliCollection.Page(items, hasMore)
}
