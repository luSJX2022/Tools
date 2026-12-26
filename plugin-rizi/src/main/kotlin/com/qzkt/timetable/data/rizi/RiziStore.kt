package com.qzkt.timetable.data.rizi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * 「日子 · 倒数日」的本地数据与日期算法。
 *
 * 数据模型和字段名与网页版（localStorage 的 rizi-countdown-events-v1）保持一致，
 * 以后想互通数据直接拷 JSON 就行。持久化沿用工程惯例：filesDir 下一份 rizi.json，
 * 内容变了整体写回（不用 Room，见 README 设计取舍）。
 */
class RiziStore(context: Context) {

    /** 一条倒数日。date 是本地日历日 `yyyy-MM-dd`（不含时区语义，与网页版相同）。 */
    data class Event(
        val id: String,
        val title: String,
        val date: String,
        val category: String = CATEGORY_LIFE,
        val color: String = DEFAULT_COLOR,
        val note: String = "",
        val repeat: Boolean = false,
        val createdAt: Long = 0,
    )

    fun load(): List<Event> {
        if (!file.exists()) return defaultEvents()
        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val events = json.optJSONArray("events")
                .mapItems { decodeEvent(it) }
                .filterNotNull()
            if (json.optBoolean("seeded")) events else defaultEvents()
        } catch (e: Exception) {
            defaultEvents()
        }
    }

    fun save(events: List<Event>) {
        try {
            val json = JSONObject().apply {
                put("seeded", true)
                put("events", JSONArray().apply {
                    events.forEach { put(encodeEvent(it)) }
                })
            }
            file.writeText(json.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            // 本地缓存写不进去不该影响使用
        }
    }

    fun clearPluginData() {
        if (file.exists() && !file.delete()) {
            throw IllegalStateException("无法删除倒数日本地数据")
        }
    }

    private val file = File(context.filesDir, "rizi.json")

    companion object {
        const val CATEGORY_LIFE = "生活"
        const val DEFAULT_COLOR = "#e86f51"

        /** 五个预设主题色 + 一个默认，与网页版一致。 */
        val PRESET_COLORS: List<String> = listOf(
            "#e86f51", "#d69a3c", "#6d9482", "#7186b8", "#a27aa7",
        )

        val CATEGORIES: List<String> = listOf(
            CATEGORY_LIFE, "旅行", "纪念日", "生日", "工作", "学习",
        )

        /** 网页版首次打开的三条示例；用户改过之后 seeded=true 就不再出现。 */
        fun defaultEvents(today: LocalDate = LocalDate.now()): List<Event> {
            fun iso(date: LocalDate) = date.toString()
            return listOf(
                Event(
                    id = "seed-newyear",
                    title = "新年倒计时",
                    date = iso(LocalDate.of(today.year, 1, 1)),
                    category = CATEGORY_LIFE,
                    color = "#e86f51",
                    note = "新的一年，继续认真生活。",
                    repeat = true,
                    createdAt = 1,
                ),
                Event(
                    id = "seed-travel",
                    title = "出发去旅行",
                    date = iso(today.plusDays(45)),
                    category = "旅行",
                    color = "#6d9482",
                    note = "去看没见过的风景。",
                    repeat = false,
                    createdAt = 2,
                ),
                Event(
                    id = "seed-fitness",
                    title = "开始健身",
                    date = iso(today.minusDays(100)),
                    category = CATEGORY_LIFE,
                    color = "#7186b8",
                    note = "已经坚持了一百天，继续保持。",
                    repeat = false,
                    createdAt = 3,
                ),
            )
        }

        fun encodeEvent(event: Event): JSONObject = JSONObject().apply {
            put("id", event.id)
            put("title", event.title)
            put("date", event.date)
            put("category", event.category)
            put("color", event.color)
            put("note", event.note)
            put("repeat", event.repeat)
            put("createdAt", event.createdAt)
        }

        fun decodeEvent(o: JSONObject): Event? {
            val id = o.optString("id")
            val title = o.optString("title")
            val date = o.optString("date")
            // 网页版 load 的过滤条件：id/title/date 都要有，且 date 必须是 yyyy-MM-dd
            if (id.isEmpty() || title.isEmpty() || !RiziLogic.isValidDate(date)) return null
            return Event(
                id = id,
                title = title,
                date = date,
                category = o.optString("category", CATEGORY_LIFE).ifBlank { CATEGORY_LIFE },
                color = o.optString("color", DEFAULT_COLOR).ifBlank { DEFAULT_COLOR },
                note = o.optString("note"),
                repeat = o.optBoolean("repeat"),
                createdAt = o.optLong("createdAt"),
            )
        }
    }
}

private inline fun <T> JSONArray?.mapItems(crossinline f: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    val out = ArrayList<T>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out.add(f(it)) }
    return out
}

/**
 * 网页版脚本里那段日期算法的 Kotlin 移植（index.html 的
 * localDate / parseDate / addDays / nextAnniversary / dateInfo / formatYears）。
 *
 * 全部是纯函数、以 [LocalDate] 为界，单测不碰 Android。
 */
object RiziLogic {

    /** 单条日期信息：[target] 是参与计算的日子（repeat 时是下一个周年日）。 */
    data class Info(
        val original: LocalDate,
        val target: LocalDate,
        /** 距今天的天数，负数表示已经过去。 */
        val diff: Long,
        val upcoming: Boolean,
        /** 绝对天数（卡片上显示的大数字）。 */
        val days: Long,
    ) {
        val isToday: Boolean get() = diff == 0L
    }

    fun isValidDate(value: String): Boolean = try {
        LocalDate.parse(value)
        true
    } catch (e: DateTimeParseException) {
        false
    }

    /** 每年重复的下一个周年日：取不早于今天的最近一个「月-日」。 */
    fun nextAnniversary(source: LocalDate, today: LocalDate): LocalDate {
        var target = anniversaryInYear(source, today.year)
        if (target.isBefore(today)) target = anniversaryInYear(source, today.year + 1)
        return target
    }

    /**
     * [source] 的「月-日」在 [year] 年对应的日期。
     * 2/29 在平年不存在：与网页版 `new Date(year, 1, 29)` 的顺延行为一致，落到 3/1。
     */
    private fun anniversaryInYear(source: LocalDate, year: Int): LocalDate = try {
        LocalDate.of(year, source.month, source.dayOfMonth)
    } catch (e: java.time.DateTimeException) {
        LocalDate.of(year, 2, 28).plusDays(1)
    }

    fun dateInfo(event: RiziStore.Event, today: LocalDate = LocalDate.now()): Info? {
        val original = try {
            LocalDate.parse(event.date)
        } catch (e: DateTimeParseException) {
            return null
        }
        val target = if (event.repeat) nextAnniversary(original, today) else original
        val diff = java.time.temporal.ChronoUnit.DAYS.between(today, target)
        return Info(
            original = original,
            target = target,
            diff = diff,
            upcoming = diff >= 0,
            days = Math.abs(diff),
        )
    }

    /** 过去的日子可以按「年」显示（1 年 = 365 天），网页版 formatYears 的对齐实现。 */
    fun formatYears(days: Long): String {
        val years = days / 365.0
        val pattern = if (years < 1) "%.3f" else "%.2f"
        return pattern.format(years).trimEnd('0').trimEnd('.')
    }

    /** 过滤：filter 取 `all` / `upcoming` / `past`，query 命中标题、分类、备注。 */
    fun filterVisible(
        events: List<RiziStore.Event>,
        filter: String,
        query: String,
        today: LocalDate = LocalDate.now(),
    ): List<Pair<RiziStore.Event, Info>> {
        val q = query.trim().lowercase()
        return events.mapNotNull { event ->
            val info = dateInfo(event, today) ?: return@mapNotNull null
            event to info
        }.filter { (_, info) ->
            when (filter) {
                "upcoming" -> info.upcoming
                "past" -> !info.upcoming
                else -> true
            }
        }.filter { (event, _) ->
            q.isEmpty() || "${event.title} ${event.category} ${event.note}".lowercase().contains(q)
        }.sortedWith(
            // 网页版排序的对应实现：过去类按发生时间倒序；
            // 其余先未来后过去，未来按目标日升序、过去按发生时间倒序。
            when (filter) {
                "past" -> compareByDescending<Pair<RiziStore.Event, Info>> { (_, info) -> info.original.toEpochDay() }
                else -> compareBy<Pair<RiziStore.Event, Info>> { (_, info) -> if (info.upcoming) 0L else 1L }
                    .thenBy { (_, info) ->
                        if (info.upcoming) info.target.toEpochDay() else -info.original.toEpochDay()
                    }
            },
        )
    }

    /** Hero 大卡：最近的期待（diff ≥ 0 里 diff 最小的那条）。 */
    fun heroEvent(events: List<RiziStore.Event>, today: LocalDate = LocalDate.now()): Pair<RiziStore.Event, Info>? =
        events.mapNotNull { event -> dateInfo(event, today)?.let { event to it } }
            .filter { (_, info) -> info.diff >= 0 }
            .minByOrNull { (_, info) -> info.diff * 1_000_000L + info.target.toEpochDay() }
}
