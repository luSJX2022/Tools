package com.qzkt.timetable.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书签的纯逻辑。
 *
 * 书签存在 DataStore 里（要 Context，跑不了单测），所以把「同位置合并」这段
 * 纯逻辑抽成 [mergeBookmark] 单独测。
 */
class BookmarkTest {

    private fun bookmark(
        id: String = "b1",
        bookId: String = "book1",
        index: Int = 10,
        title: String = "第10章 风起",
        excerpt: String = "正文第一句",
        createdAt: Long = 1000L,
    ) = Bookmark(
        id = id,
        bookId = bookId,
        bookName = "测试书",
        index = index,
        title = title,
        excerpt = excerpt,
        createdAt = createdAt,
    )

    @Test
    fun `新书签直接追加到列表末尾`() {
        val result = mergeBookmark(emptyList(), bookmark())

        assertEquals(1, result.size)
        assertEquals(10, result.single().index)
    }

    @Test
    fun `同一本书同一位置重复收藏只更新不新增`() {
        val first = mergeBookmark(emptyList(), bookmark(createdAt = 1000L))
        val second = mergeBookmark(
            first,
            bookmark(id = "b2", title = "第10章 风起（改）", excerpt = "新的摘要", createdAt = 2000L),
        )

        assertEquals(1, second.size)
        // 沿用原来的 id，标题和摘要用新的
        assertEquals("b1", second.single().id)
        assertEquals("第10章 风起（改）", second.single().title)
        assertEquals("新的摘要", second.single().excerpt)
        assertEquals(2000L, second.single().createdAt)
    }

    @Test
    fun `不同位置的书签互不影响`() {
        val first = mergeBookmark(emptyList(), bookmark(index = 10))
        val second = mergeBookmark(first, bookmark(id = "b2", index = 20))

        assertEquals(2, second.size)
        assertEquals(listOf(10, 20), second.map { it.index })
    }

    @Test
    fun `不同书的同一位置各算一条`() {
        val first = mergeBookmark(emptyList(), bookmark(bookId = "book1", index = 10))
        val second = mergeBookmark(first, bookmark(id = "b2", bookId = "book2", index = 10))

        assertEquals(2, second.size)
    }

    @Test
    fun `空标题和空摘要不会把已有内容擦掉`() {
        val first = mergeBookmark(emptyList(), bookmark())
        val second = mergeBookmark(first, bookmark(id = "b2", title = "", excerpt = "", createdAt = 3000L))

        assertEquals("第10章 风起", second.single().title)
        assertEquals("正文第一句", second.single().excerpt)
        assertTrue(second.single().createdAt > first.single().createdAt)
    }
}
