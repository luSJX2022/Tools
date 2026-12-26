package com.qzkt.timetable.data.anime

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 推荐 / 排行改成**全源**之后的取数逻辑。
 *
 * 和全源搜索同一套思路：各源独立分页、某个源失败不影响其它源、翻完的源不再请求。
 */
class AnimeFeedTest {

    @Test
    fun `全源结果合并并按源和id去重`() = runTest {
        val first = FakeListSource("first") { _, _ ->
            AnimePage(1, 1, listOf(item("first", "1"), item("first", "1")))
        }
        val second = FakeListSource("second") { _, _ ->
            AnimePage(1, 1, listOf(item("second", "1")))
        }

        val batch = mergeAnimeFeedPages(
            listOf(
                fetchAnimeSourcePage(first, "", 1),
                fetchAnimeSourcePage(second, "", 1),
            ),
        )

        assertEquals(listOf("first:1", "second:1"), batch.items.map(AnimeItemList::keyOf))
        assertTrue(batch.failures.isEmpty())
        assertFalse(batch.hasMore)
    }

    @Test
    fun `各源独立分页翻完的源记0还有页的源记下一页`() = runTest {
        val first = FakeListSource("first") { _, page -> AnimePage(page, 3, listOf(item("first", page.toString()))) }
        val second = FakeListSource("second") { _, page -> AnimePage(page, 1, listOf(item("second", page.toString()))) }

        val batch = mergeAnimeFeedPages(
            listOf(
                fetchAnimeSourcePage(first, "", 1),
                fetchAnimeSourcePage(second, "", 1),
            ),
        )

        assertEquals(mapOf("first" to 2, "second" to 0), batch.nextPages)
        assertTrue(batch.hasMore)
    }

    @Test
    fun `单个源失败不影响其他源并保留页码重试`() = runTest {
        val broken = FakeListSource("broken") { _, _ -> throw IOException("连不上") }
        val healthy = FakeListSource("healthy") { _, _ -> AnimePage(1, 1, listOf(item("healthy", "1"))) }

        val batch = mergeAnimeFeedPages(
            listOf(
                fetchAnimeSourcePage(broken, "", 1),
                fetchAnimeSourcePage(healthy, "", 1),
            ),
        )

        assertEquals(listOf("healthy:1"), batch.items.map(AnimeItemList::keyOf))
        assertEquals(setOf("broken"), batch.failures.keys)
        // 失败的源保留页码（下次还能重试），成功的源翻完了记 0
        assertEquals(mapOf("broken" to 1, "healthy" to 0), batch.nextPages)
        assertTrue(batch.hasMore)
    }

    @Test
    fun `不认空分类的源退回它的第一个分类`() = runTest {
        val picky = FakeListSource("picky") { category, _ ->
            if (category.isEmpty()) throw IOException("不认空分类") else AnimePage(1, 1, listOf(item("picky", "1")))
        }

        val result = fetchAnimeSourcePage(picky, "", 1)

        assertTrue(result is AnimeFeedSourceResult.Success)
        val page = (result as AnimeFeedSourceResult.Success).page
        assertEquals(listOf("picky:1"), page.items.map(AnimeItemList::keyOf))
    }

    @Test
    fun `这一轮没动的源沿用原来的页码`() = runTest {
        val only = FakeListSource("only") { _, page -> AnimePage(page, 2, listOf(item("only", page.toString()))) }

        val batch = mergeAnimeFeedPages(
            listOf(fetchAnimeSourcePage(only, "", 2)),
            nextPages = mapOf("only" to 2, "finished" to 0),
        )

        // only 这次翻到第 2 页（共 2 页）→ 记 0；finished 保持 0
        assertEquals(mapOf("only" to 0, "finished" to 0), batch.nextPages)
        assertFalse(batch.hasMore)
    }

    private fun item(source: String, id: String) = AnimeItem(source, id, "片$id")

    private class FakeListSource(
        override val key: String,
        private val onList: suspend (categoryId: String, page: Int) -> AnimePage,
    ) : AnimeSource {
        override val name: String = key
        override val categories: List<Pair<String, String>> = listOf("推荐" to "rec", "全部" to "")
        override val endpointLabel: String = key
        override suspend fun list(categoryId: String, page: Int): AnimePage = onList(categoryId, page)
        override suspend fun search(keyword: String, page: Int): AnimePage = error("未使用")
        override suspend fun detail(id: String): AnimeDetail = error("未使用")
    }
}