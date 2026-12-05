package com.qzkt.timetable.data.anime

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AnimeSearchTest {

    @Test
    fun `并发搜索所有源并按源和 id 去重`() = runTest {
        val first = FakeSource("first") { _, _ ->
            AnimePage(1, 1, listOf(item("first", "1"), item("first", "1")))
        }
        val second = FakeSource("second") { _, _ ->
            AnimePage(1, 1, listOf(item("second", "1")))
        }

        val batch = searchAllAnimeSources(listOf(first, second), "测试")

        assertEquals(listOf("first:1", "second:1"), batch.items.map(AnimeItemList::keyOf))
        assertTrue(batch.failures.isEmpty())
        assertFalse(batch.hasMore)
    }

    @Test
    fun `各源独立分页且已翻完的源不再请求`() = runTest {
        val requested = mutableListOf<Pair<String, Int>>()
        val first = FakeSource("first") { _, page ->
            requested += "first" to page
            AnimePage(page, 2, listOf(item("first", page.toString())))
        }
        val second = FakeSource("second") { _, page ->
            requested += "second" to page
            AnimePage(page, 1, listOf(item("second", page.toString())))
        }

        val firstBatch = searchAllAnimeSources(listOf(first, second), "测试")
        assertEquals(mapOf("first" to 2, "second" to 0), firstBatch.nextPages)

        val secondBatch = searchAllAnimeSources(listOf(first, second), "测试", firstBatch.nextPages)

        assertEquals(listOf("first" to 1, "second" to 1, "first" to 2), requested)
        val merged = AnimeItemList.merge(firstBatch.items, secondBatch.items)
        assertEquals(listOf("first:1", "second:1", "first:2"), merged.map(AnimeItemList::keyOf))
        assertFalse(secondBatch.hasMore)
    }

    @Test
    fun `单个源失败不影响其他源结果并保留页码重试`() = runTest {
        val failed = FakeSource("failed") { _, _ -> throw IOException("boom") }
        val healthy = FakeSource("healthy") { _, _ ->
            AnimePage(1, 1, listOf(item("healthy", "1")))
        }

        val batch = searchAllAnimeSources(listOf(failed, healthy), "测试")

        assertEquals(listOf("healthy:1"), batch.items.map(AnimeItemList::keyOf))
        assertEquals(setOf("failed"), batch.failures.keys)
        assertEquals(mapOf("failed" to 1, "healthy" to 0), batch.nextPages)
        assertTrue(batch.hasMore)
    }

    @Test
    fun `全部源失败时仍允许重试`() = runTest {
        val sources = listOf(
            FakeSource("first") { _, _ -> throw IOException("first") },
            FakeSource("second") { _, _ -> throw IOException("second") },
        )

        val batch = searchAllAnimeSources(sources, "测试")

        assertTrue(batch.items.isEmpty())
        assertEquals(setOf("first", "second"), batch.failures.keys)
        assertEquals(mapOf("first" to 1, "second" to 1), batch.nextPages)
        assertTrue(batch.hasMore)
        assertEquals(1, batch.asPage().page)
    }

    private fun item(source: String, id: String) = AnimeItem(source, id, "片$id")

    private class FakeSource(
        override val key: String,
        private val onSearch: suspend (keyword: String, page: Int) -> AnimePage,
    ) : AnimeSource {
        override val name: String = key
        override val categories: List<Pair<String, String>> = emptyList()
        override val endpointLabel: String = key
        override suspend fun list(categoryId: String, page: Int): AnimePage = error("未使用")
        override suspend fun search(keyword: String, page: Int): AnimePage = onSearch(keyword, page)
        override suspend fun detail(id: String): AnimeDetail = error("未使用")
    }

    /* ---------------- 按源分组：搜索页左侧源列要用 ---------------- */

    @Test
    fun `搜索按源分组且每组保留自己的条数`() = runTest {
        val a = FakeSource("first") { _, _ -> AnimePage(1, 1, listOf(item("first", "1"), item("first", "2"))) }
        val b = FakeSource("second") { _, _ -> AnimePage(1, 1, listOf(item("second", "1"))) }

        val batch = searchAllAnimeSources(listOf(a, b), "测试")

        // 两组，顺序跟传入的源一致
        assertEquals(listOf("first", "second"), batch.grouped.map { it.key })
        // 各组条数
        assertEquals(2, batch.grouped[0].total)
        assertEquals(1, batch.grouped[1].total)
        // 分组内的条目确实属于该源
        assertTrue(batch.grouped[0].items.all { it.source == "first" })
        assertTrue(batch.grouped[1].items.all { it.source == "second" })
        // 分组带源名（界面上要显示的是源名而不是 key）
        assertEquals("first", batch.grouped[0].name)
    }

    @Test
    fun `没有结果的源不出现在分组里`() = runTest {
        val withData = FakeSource("first") { _, _ -> AnimePage(1, 1, listOf(item("first", "1"))) }
        val empty = FakeSource("second") { _, _ -> AnimePage(1, 1, emptyList()) }

        val batch = searchAllAnimeSources(listOf(withData, empty), "测试")

        assertEquals(listOf("first"), batch.grouped.map { it.key })
    }

    @Test
    fun `搜索失败不影响其它源的分组`() = runTest {
        val failed = FakeSource("broken") { _, _ -> throw IOException("连不上") }
        val healthy = FakeSource("ok") { _, _ -> AnimePage(1, 1, listOf(item("ok", "1"))) }

        val batch = searchAllAnimeSources(listOf(failed, healthy), "测试")

        assertEquals(listOf("ok"), batch.grouped.map { it.key })
        assertEquals(1, batch.grouped[0].total)
        assertTrue(batch.failures.containsKey("broken"))
    }

    @Test
    fun `分组内也按源和id去重`() = runTest {
        val dup = FakeSource("dup") { _, _ ->
            AnimePage(1, 1, listOf(item("dup", "1"), item("dup", "1"), item("dup", "2")))
        }
        val batch = searchAllAnimeSources(listOf(dup), "测试")
        assertEquals(2, batch.grouped[0].total)
    }
}
