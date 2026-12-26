package com.qzkt.timetable.data.anime

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 筛选页改成**全源**之后的取数逻辑。
 *
 * 每个源从自己的「全部」流里往后翻，翻到命中 App 本地分类的条目才停 ——
 * 一个源的「全部」流里电影 / 综艺 / 纪录片是混着的，一页可能一条都不命中。
 */
class AnimeCategoryFeedTest {

    @Test
    fun `第一页就命中时只返回命中的条目`() = runTest {
        val source = FakeSource("s") { _, page ->
            AnimePage(
                page,
                3,
                listOf(
                    item("s", "1", "港台综艺"),
                    item("s", "2", "动作片"),
                    item("s", "3", "纪录片"),
                ),
            )
        }

        val result = fetchAnimeCategoryPage(source, "movie", 1)

        assertTrue(result is AnimeFeedSourceResult.Success)
        val page = (result as AnimeFeedSourceResult.Success).page
        assertEquals(listOf("s:2"), page.items.map(AnimeItemList::keyOf))
        assertEquals(1, page.page)
    }

    @Test
    fun `前面几页没命中就往后翻`() = runTest {
        val source = FakeSource("s") { _, page ->
            if (page == 1) {
                AnimePage(page, 5, listOf(item("s", "v1", "港台综艺")))
            } else {
                AnimePage(page, 5, listOf(item("s", "m" + page, "动作片")))
            }
        }

        val result = fetchAnimeCategoryPage(source, "movie", 1)

        assertTrue(result is AnimeFeedSourceResult.Success)
        val page = (result as AnimeFeedSourceResult.Success).page
        assertEquals(listOf("s:m2"), page.items.map(AnimeItemList::keyOf))
        // 命中在第 2 页 → 下一轮从第 3 页接着翻
        assertEquals(2, page.page)
    }

    @Test
    fun `扫描上限用完还没命中时页码停在最后扫描页`() = runTest {
        val source = FakeSource("s") { _, page ->
            AnimePage(page, 9, listOf(item("s", "v" + page, "港台综艺")))
        }

        val result = fetchAnimeCategoryPage(source, "movie", 1, maxScanPages = 3)

        assertTrue(result is AnimeFeedSourceResult.Success)
        val page = (result as AnimeFeedSourceResult.Success).page
        assertEquals("items=" + page.items.map { it.name }, 0, page.items.size)
        assertEquals("page=" + page.page + " total=" + page.totalPages, 3, page.page)

        // 合并后这个源下一次从第 4 页接着翻
        val batch = mergeAnimeFeedPages(listOf(result))
        assertEquals("next=" + batch.nextPages, mapOf("s" to 4), batch.nextPages)
        assertTrue(batch.hasMore)
    }

    @Test
    fun `源已经翻完时记0不再请求`() = runTest {
        val source = FakeSource("s") { _, page ->
            AnimePage(page, 1, listOf(item("s", "v" + page, "港台综艺")))
        }

        val result = fetchAnimeCategoryPage(source, "movie", 1)

        assertTrue(result is AnimeFeedSourceResult.Success)
        val batch = mergeAnimeFeedPages(listOf(result))
        assertEquals(mapOf("s" to 0), batch.nextPages)
        assertTrue(!batch.hasMore)
    }

    @Test
    fun `取数失败按失败处理不影响别的源`() = runTest {
        val broken = FakeSource("broken") { _, _ -> throw IOException("连不上") }
        val healthy = FakeSource("healthy") { _, page ->
            AnimePage(page, 1, listOf(item("healthy", "1", "动作片")))
        }

        val batch = mergeAnimeFeedPages(
            listOf(
                fetchAnimeCategoryPage(broken, "movie", 1),
                fetchAnimeCategoryPage(healthy, "movie", 1),
            ),
        )

        assertEquals(listOf("healthy:1"), batch.items.map(AnimeItemList::keyOf))
        assertEquals(setOf("broken"), batch.failures.keys)
        // 失败的源保留页码，下次还能重试
        assertEquals(mapOf("broken" to 1, "healthy" to 0), batch.nextPages)
    }

    @Test
    fun `不限分类时直接返回该页全部条目`() = runTest {
        val source = FakeSource("s") { _, page ->
            AnimePage(page, 2, listOf(item("s", "1", "港台综艺"), item("s", "2", "动作片")))
        }

        val result = fetchAnimeCategoryPage(source, AnimeCategories.ALL_KEY, 1)

        assertTrue(result is AnimeFeedSourceResult.Success)
        val page = (result as AnimeFeedSourceResult.Success).page
        assertEquals(listOf("s:1", "s:2"), page.items.map(AnimeItemList::keyOf))
    }

    private fun item(source: String, id: String, meta: String) =
        AnimeItem(source, id, "片" + id, filterMetadata = meta)

    private class FakeSource(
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
