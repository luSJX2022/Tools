package com.qzkt.timetable.data.anime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** 一次全源搜索的结果，以及各源下一次应该请求的页码。 */
internal data class AnimeSearchBatch(
    val page: Int,
    val totalPages: Int,
    val items: List<AnimeItem>,
    val nextPages: Map<String, Int>,
    val failures: Map<String, Throwable>,
) {
    val hasMore: Boolean get() = nextPages.values.any { it > 0 }
}

/** 转成列表状态使用的分页模型；有待重试或未翻完的源时保证还能继续加载。 */
internal fun AnimeSearchBatch.asPage(): AnimePage = AnimePage(
    page = page.coerceAtLeast(1),
    totalPages = if (hasMore) maxOf(totalPages, page + 1) else totalPages,
    items = items,
)

/**
 * 并发搜索所有传入源，并按源列表顺序合并结果。
 *
 * 每个源独立分页：某个源失败或没有下一页，不影响其他源；失败的源保留原页码，
 * 已翻完的源在 [nextPages] 里记为 0。调用方负责把 [AnimeSearchBatch.nextPages] 传回下一次调用。
 */
internal suspend fun searchAllAnimeSources(
    sources: List<AnimeSource>,
    query: String,
    nextPages: Map<String, Int> = emptyMap(),
): AnimeSearchBatch = coroutineScope {
    require(query.isNotBlank()) { "搜索内容不能为空" }
    if (sources.isEmpty()) error("没有可用的影视源")

    // 0 表示该源已经翻完；缺失表示第一次搜索，从第 1 页开始。
    val activeSources = sources.filter { (nextPages[it.key] ?: 1) > 0 }
    if (activeSources.isEmpty()) {
        return@coroutineScope AnimeSearchBatch(0, 1, emptyList(), nextPages, emptyMap())
    }

    val results = activeSources.map { source ->
        async {
            val targetPage = nextPages[source.key] ?: 1
            try {
                val result = source.search(query, targetPage)
                val actualPage = result.page.coerceAtLeast(targetPage)
                val page = result.copy(page = actualPage)
                SearchSourceResult.Success(source.key, page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchSourceResult.Failure(source.key, targetPage, e)
            }
        }
    }.awaitAll()

    val successes = results.filterIsInstance<SearchSourceResult.Success>()
    val failures = results.filterIsInstance<SearchSourceResult.Failure>()
    val retryPages = failures.associate { it.sourceKey to it.page }
    val upcomingPages = successes.associate { result ->
        val page = result.page
        result.sourceKey to if (page.page < page.totalPages) page.page + 1 else 0
    } + retryPages

    AnimeSearchBatch(
        page = successes.maxOfOrNull { it.page.page } ?: 0,
        totalPages = successes.maxOfOrNull { it.page.totalPages } ?: 1,
        items = AnimeItemList.distinct(successes.flatMap { it.page.items }),
        nextPages = upcomingPages,
        failures = failures.associate { it.sourceKey to it.error },
    )
}

private sealed interface SearchSourceResult {
    data class Success(val sourceKey: String, val page: AnimePage) : SearchSourceResult
    data class Failure(val sourceKey: String, val page: Int, val error: Throwable) : SearchSourceResult
}
