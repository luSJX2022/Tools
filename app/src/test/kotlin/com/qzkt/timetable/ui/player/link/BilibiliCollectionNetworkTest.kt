package com.qzkt.timetable.ui.player.link

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class BilibiliCollectionNetworkTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val cookies = CopyOnWriteArrayList<String>()
    private val paths = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/") { exchange ->
            paths += exchange.requestURI.path
            cookies += exchange.requestHeaders.getFirst("Cookie").orEmpty()
            val body = when (exchange.requestURI.path) {
                "/x/frontend/finger/spi" -> """{"code":0,"data":{"b_3":"BUV3","b_4":"BUV4"}}"""
                "/x/web-interface/nav" -> """{"code":0,"data":{"isLogin":true,"mid":123,"uname":"测试用户","face":"https://img.example/face.jpg"}}"""
                "/x/v3/fav/folder/created/list-all" -> """{"code":0,"data":{"list":[{"id":99,"title":"默认收藏夹","media_count":1,"attr":1}]}}"""
                "/x/v3/fav/resource/list" -> """{"code":0,"data":{"has_more":false,"medias":[{"bvid":"BV1xx411c7mD","title":"测试视频","cover":"https://img.example/cover.jpg","upper":{"name":"UP"},"duration":60,"fav_time":1700000000,"attr":0}]}}"""
                "/x/space/bangumi/follow/list" -> """{"code":0,"data":{"pn":1,"pages":1,"total":1,"list":[{"season_id":33326,"title":"测试番剧","cover":"https://img.example/b.jpg","index_show":"更新至第1集"}]}}"""
                else -> {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return@createContext
                }
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    @Test
    fun `登录后读取账号收藏夹和追番列表并自动带登录与风控Cookie`() = runBlocking {
        val collection = BilibiliCollection(apiBase = base, webBase = base)
        val cookie = "SESSDATA=TEST; bili_jct=abc"

        val account = collection.account(cookie)
        assertEquals(123L, account?.mid)
        assertEquals("测试用户", account?.name)

        val folders = collection.folders(cookie, account!!.mid)
        assertEquals(99L, folders.single().id)

        val videos = collection.folderVideos(cookie, 99L)
        assertEquals("BV1xx411c7mD", videos.items.single().bvid)

        val follows = collection.follows(cookie, account.mid, type = 1)
        assertEquals(33326L, follows.items.single().seasonId)

        assertTrue(paths.containsAll(listOf(
            "/x/frontend/finger/spi",
            "/x/web-interface/nav",
            "/x/v3/fav/folder/created/list-all",
            "/x/v3/fav/resource/list",
            "/x/space/bangumi/follow/list",
        )))
        assertTrue(cookies.any { it.contains("SESSDATA=TEST") && it.contains("buvid3=BUV3") })
    }
}
