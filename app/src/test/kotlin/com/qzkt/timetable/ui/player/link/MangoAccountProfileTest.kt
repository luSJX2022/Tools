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

class MangoAccountProfileTest {

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val queries = CopyOnWriteArrayList<String>()
    private val cookies = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:" + server.address.port
        server.createContext("/GetUserInfo") { exchange ->
            queries += exchange.requestURI.toString()
            cookies += exchange.requestHeaders.getFirst("Cookie").orEmpty()
            val body = """{"code":200,"data":{"nickname":"芒果用户","avatar":"https://img.example/avatar.jpg"}}"""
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
    fun `登录后请求芒果TV资料接口并返回昵称头像`() = runBlocking {
        val profile = ResolveAccountProfile(mangoApiBase = base).fetch(
            MediaPlatform.MANGOTV,
            "HDCN=abc_123; uuid=u1; mba_sessionid=session",
        )

        assertEquals("芒果用户", profile?.username)
        assertEquals("https://img.example/avatar.jpg", profile?.avatar)
        assertEquals(1, queries.size)
        assertTrue(queries.single().contains("ticket=abc_123"))
        assertTrue(cookies.single().contains("mba_sessionid=session"))
    }
}

