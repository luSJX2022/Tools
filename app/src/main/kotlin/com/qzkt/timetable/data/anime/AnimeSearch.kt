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
    /**
     * 按源分组的结果（保持传入源的顺序）。
     *
     * 搜索页要「左侧列出各源和条数、右侧显示选中源的结果」（参考主流影视 App 的做法），
     * 只把 [items] 混在一起是分不出源的。[grouped] 与 [items] 是同一批数据，
     * 前者保留归属，后者用于「全部源」混排视图。
     */
    val grouped: List<AnimeSearchGroup> = emptyList(),
) {
    val hasMore: Boolean get() = nextPages.values.any { it > 0 }
}

/**
 * 某个源的搜索结果。
 *
 * [key] 是源 key（bfzy / qiyou …），[name] 是给人看的源名（暴风资源 / 奇优）。
 * [total] 是这个源本次返回的条数（不是全站总数，源站接口只给本页条数）。
 */
data class AnimeSearchGroup(
    val key: String,
    val name: String,
    val items: List<AnimeItem>,
) {
    val total: Int get() = items.size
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
    // 只搜支持关键词的源：有的站 `wd=` 不生效（传了也回全库），放进搜索会污染结果
    val activeSources = sources.filter { it.searchable && (nextPages[it.key] ?: 1) > 0 }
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

    // 按源分组时保持传入顺序，且用源自己的名字（不是 key）——界面上要给用户看
    val grouped = sources.mapNotNull { source ->
        val result = successes.firstOrNull { it.sourceKey == source.key } ?: return@mapNotNull null
        AnimeSearchGroup(
            key = source.key,
            name = source.name,
            items = AnimeItemList.distinct(result.page.items),
        )
    }.filter { it.items.isNotEmpty() }

    AnimeSearchBatch(
        page = successes.maxOfOrNull { it.page.page } ?: 0,
        totalPages = successes.maxOfOrNull { it.page.totalPages } ?: 1,
        items = AnimeItemList.distinct(successes.flatMap { it.page.items }),
        nextPages = upcomingPages,
        failures = failures.associate { it.sourceKey to it.error },
        grouped = grouped,
    )
}

private sealed interface SearchSourceResult {
    data class Success(val sourceKey: String, val page: AnimePage) : SearchSourceResult
    data class Failure(val sourceKey: String, val page: Int, val error: Throwable) : SearchSourceResult
}
