package com.qzkt.timetable.data.anime

import kotlinx.coroutines.CancellationException

/**
 * 一次「全源 feed」的结果。
 *
 * 推荐 / 排行是**所有启用源**混在一起的（和搜索一样），所以要记住每个源下一次该请求
 * 第几页 —— 各源页码独立，有的源 3 页就没了、有的源有几十页，合并后没法用一个 page 判断。
 */
internal data class AnimeFeedBatch(
    val items: List<AnimeItem>,
    /** 每个源下一次要请求的页码；0 = 该源已经翻完。 */
    val nextPages: Map<String, Int>,
    /** 请求失败的源和原因（不影响其他源的结果）。 */
    val failures: Map<String, Throwable>,
) {
    val hasMore: Boolean get() = nextPages.values.any { it > 0 }
}

/** 某个源取一页的结果。 */
internal sealed interface AnimeFeedSourceResult {
    data class Success(val sourceKey: String, val page: AnimePage) : AnimeFeedSourceResult
    data class Failure(val sourceKey: String, val page: Int, val error: Throwable) : AnimeFeedSourceResult
}

/**
 * 取某个源的指定页。
 *
 * @param categoryId 分类 id；空串 = 不限分类（= 全站最新）。
 *
 * 失败不往上抛 —— 全源 feed 里一个源挂掉不该拖垮整页，交给调用方决定是重试还是忽略。
 */
internal suspend fun fetchAnimeSourcePage(
    source: AnimeSource,
    categoryId: String,
    page: Int,
): AnimeFeedSourceResult = try {
    val result = fetchAnimeCategory(source, categoryId, page)
    AnimeFeedSourceResult.Success(source.key, result.copy(page = result.page.coerceAtLeast(page)))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AnimeFeedSourceResult.Failure(source.key, page, e)
}

/**
 * 取一个源的分类页。
 *
 * 空分类 = 不限分类：苹果 CMS 不带 `t` 就是全站最新；Internet Archive 这类不认空分类的
 * 源退回它的第一个分类。
 */
private suspend fun fetchAnimeCategory(
    source: AnimeSource,
    categoryId: String,
    page: Int,
): AnimePage {
    if (categoryId.isNotBlank()) return source.list(categoryId, page)
    return runCatching { source.list("", page) }.getOrElse { e ->
        if (e is CancellationException) throw e
        source.list(source.categories.firstOrNull()?.second ?: "", page)
    }
}

/**
 * 取某个源「全部」流里命中 App 本地分类的条目。
 *
 * 筛选页改成全源之后，每个源都要自己往后翻页找命中项：
 * 源的「全部」流里电影、综艺、纪录片是混在一起的，一页里可能一条都不命中，
 * 所以最多往后翻 [maxScanPages] 页，翻到命中项就停。
 *
 * 翻满 [maxScanPages] 页还没命中，就把页码停在最后扫描的那一页 ——
 * 下次接着往后翻，不会从头再来。
 *
 * @param categoryKey App 自己的分类 key（见 [AnimeCategories]）；空串 = 不限分类。
 */
internal suspend fun fetchAnimeCategoryPage(
    source: AnimeSource,
    categoryKey: String,
    startPage: Int,
    maxScanPages: Int = 3,
): AnimeFeedSourceResult {
    var page = startPage.coerceAtLeast(1)
    var scanned = 0
    var last: AnimePage? = null
    while (scanned < maxScanPages) {
        val result = try {
            fetchAnimeCategory(source, "", page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return AnimeFeedSourceResult.Failure(source.key, page, e)
        }
        last = result
        val hits = AnimeCategories.filter(result.items, categoryKey)
        if (hits.isNotEmpty()) {
            return AnimeFeedSourceResult.Success(
                source.key,
                result.copy(page = result.page.coerceAtLeast(page), items = hits),
            )
        }
        scanned++
        // 这个源已经翻完，后面没有了
        if (page >= result.totalPages) {
            return AnimeFeedSourceResult.Success(
                source.key,
                result.copy(
                    page = result.page.coerceAtLeast(page),
                    items = AnimeCategories.filter(result.items, categoryKey),
                ),
            )
        }
        page++
    }
    val tail = last ?: return AnimeFeedSourceResult.Failure(
        source.key,
        startPage,
        IllegalStateException("没有取到数据"),
    )
    // 扫描上限用完还没命中：停在最后扫描的那页，下次接着往后翻
    return AnimeFeedSourceResult.Success(
        source.key,
        tail.copy(
            page = tail.page.coerceAtLeast(page - 1),
            items = AnimeCategories.filter(tail.items, categoryKey),
        ),
    )
}

/**
 * 合并各源的结果：条目去重 + 算出每个源下一页的页码。
 *
 * 失败的源保留原页码（下次还能重试），翻完的源记 0；这一轮没动的源沿用原来的页码。
 */
internal fun mergeAnimeFeedPages(
    results: List<AnimeFeedSourceResult>,
    nextPages: Map<String, Int> = emptyMap(),
): AnimeFeedBatch {
    val successes = results.filterIsInstance<AnimeFeedSourceResult.Success>()
    val failures = results.filterIsInstance<AnimeFeedSourceResult.Failure>()
    val updated = successes.associate { result ->
        result.sourceKey to if (result.page.page < result.page.totalPages) result.page.page + 1 else 0
    } + failures.associate { it.sourceKey to it.page }
    return AnimeFeedBatch(
        items = AnimeItemList.distinct(successes.flatMap { it.page.items }),
        // 这一轮没请求的源（比如已经翻完的）沿用旧页码
        nextPages = updated + nextPages.filterKeys { key -> key !in updated },
        failures = failures.associate { it.sourceKey to it.error },
    )
}