package com.qzkt.timetable.ui.player.link

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收藏夹 / 追番接口返回的解析测试。
 *
 * 只测纯解析函数（不打网络）：字段名、私有标记、失效标记、分页判断，
 * 这些是接口改版最容易悄悄坏掉的地方。
 */
class BilibiliCollectionTest {

    @Test
    fun `收藏夹列表取出原始id与数量并识别私有夹`() {
        val root = JSONObject(
            """{"code":0,"data":{"count":2,"list":[
                {"id":1052622027,"fid":1052622027,"mid":686127,"attr":1,"title":"默认收藏夹","media_count":128},
                {"id":999,"fid":999,"mid":686127,"attr":0,"title":"私藏","media_count":7},
                {"id":0,"title":"没id的丢掉"}
            ]}}""",
        )
        val folders = parseFolders(root)
        assertEquals(2, folders.size)
        assertEquals(1052622027L, folders[0].id)
        assertEquals("默认收藏夹", folders[0].title)
        assertEquals(128, folders[0].mediaCount)
        // attr 位 0 = 私有
        assertTrue(folders[0].hidden)
        assertFalse(folders[1].hidden)
    }

    @Test
    fun `收藏夹视频兼容两套字段名并标记失效`() {
        val root = JSONObject(
            """{"code":0,"data":{"has_more":true,"medias":[
                {"id":23423317,"bvid":"BV1xx411c7mD","title":"正常的","cover":"https://i0.hdslb.com/1.jpg",
                 "upper":{"mid":1,"name":"UP主"},"duration":125,"fav_time":1700000000,"attr":0},
                {"id":1,"bv_id":"BV2yy","title":"被删的","attr":9,"upper":{"name":"某人"}},
                {"id":2,"title":"没有bvid的不算视频"}
            ]}}""",
        )
        val page = parseFolderVideos(root)
        assertTrue(page.hasMore)
        assertEquals(2, page.items.size)
        val first = page.items[0]
        assertEquals("BV1xx411c7mD", first.bvid)
        assertEquals("正常的", first.title)
        assertEquals("UP主", first.upper)
        assertEquals(125L, first.duration)
        assertFalse(first.invalid)
        // attr 非 0 表示原片失效，点开也播不了
        assertTrue(page.items[1].invalid)
        assertEquals("BV2yy", page.items[1].bvid)
    }

    /** 空收藏夹 / data 为 null（私有夹未登录时接口就回 null）都不能崩。 */
    @Test
    fun `收藏夹没有内容时返回空页`() {
        assertEquals(0, parseFolderVideos(JSONObject("""{"code":0,"data":null}""")).items.size)
        assertEquals(0, parseFolders(JSONObject("""{"code":0,"data":null}""")).size)
    }

    @Test
    fun `追番列表取季号并兜住缺失的播放链接`() {
        val root = JSONObject(
            """{"code":0,"data":{"pn":1,"total":100,"list":[
                {"season_id":33326,"title":"<em>凡人</em>修仙传","cover":"https://i0.hdslb.com/b.jpg",
                 "index_show":"更新至第180集","url":"https://www.bilibili.com/bangumi/play/ss33326","badge":"续费"},
                {"season_id":40007,"title":"没有url的番","square_cover":"https://i0.hdslb.com/s.jpg",
                 "new_ep":{"index_show":"已完结"}}
            ]}}""",
        )
        val page = parseFollows(root)
        assertEquals(2, page.items.size)
        val first = page.items[0]
        assertEquals(33326L, first.seasonId)
        // 高亮标签要清掉
        assertEquals("凡人修仙传", first.title)
        assertEquals("更新至第180集", first.indexShow)
        assertTrue(page.hasMore)
        // 没给 url 时用 ss 链接兜底，没给 cover 时用方图
        val second = page.items[1]
        assertEquals("https://www.bilibili.com/bangumi/play/ss40007", second.url)
        assertEquals("https://i0.hdslb.com/s.jpg", second.cover)
        assertEquals("已完结", second.indexShow)
    }

    /** 接口不返回 pages 字段时，靠 total 和当前页判断还有没有下一页。 */
    @Test
    fun `追番分页在没有pages字段时按总数判断`() {
        val hasMore = JSONObject(
            """{"code":0,"data":{"pn":1,"total":100,"list":[
                {"season_id":1,"title":"a"},{"season_id":2,"title":"b"}]}}""",
        )
        assertTrue(parseFollows(hasMore).hasMore)

        val lastPage = JSONObject(
            """{"code":0,"data":{"pn":5,"total":10,"list":[{"season_id":1,"title":"a"}]}}""",
        )
        assertFalse(parseFollows(lastPage).hasMore)

        // 明确给了 pages 时以它为准
        val withPages = JSONObject(
            """{"code":0,"data":{"pn":1,"pages":1,"total":2,"list":[{"season_id":1,"title":"a"}]}}""",
        )
        assertFalse(parseFollows(withPages).hasMore)
    }
}
