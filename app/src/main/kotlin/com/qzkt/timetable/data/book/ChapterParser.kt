package com.qzkt.timetable.data.book

import com.qzkt.timetable.data.PluginLog

/**
 * 从正文里认出章节标题，给阅读页的「目录」用。
 *
 * 只做纯文本判断（不解析 docx 结构）—— 因为章节名在 Word 里可能是标题样式，
 * 也可能就是一行加粗的普通段落，两种都得认。规则：
 *
 * - `第一章` / `第1章` / `第十二回` / `第三节` / `第二卷` / `第五篇` / `第一集`
 * - `序章` `楔子` `引子` `前言` `后记` `尾声` `终章` `番外`
 * - `Chapter 3` / `CHAPTER IV`
 *
 * **会剔掉书前面那个「目录」块**：很多 docx（尤其从网页导出的）正文开头就排着一串
 * 「第一章 xxx 9」这样的目录行，它们同样命中上面的规则，如果不去掉，点「第一章」会跳到
 * 目录那一页而不是正文。判断依据是「连续多个标题之间几乎没有正文」。
 */
object ChapterParser {

    /** 一个章节：标题 + 它在段落数组里的下标。 */
    data class Chapter(val title: String, val index: Int)

    /** 中文数字 + 章回节卷篇集。 */
    private val CN_NUMBER = "0-9零〇一二三四五六七八九十百千两"

    // 正则全部走 safeRegex()：写错也只是不识别章节，绝不抛到 static init 里
    private val NUMBERED = safeRegex("^\\s*第\\s*[$CN_NUMBER]+\\s*[章回节卷篇集部]")

    /**
     * 不带「第」的固定章节名。
     *
     * 注意这里**不能**写 `\\b?` —— 对零宽断言加量词在桌面 JVM 上是合法的，
     * 但 Android 的 ICU 正则引擎直接抛 PatternSyntaxException，表现是 App 一打开就崩。
     * 静态初始化里的正则一旦抛异常就是 ExceptionInInitializerError，整个类都用不了。
     */
    private val SPECIAL = safeRegex("^\\s*(序章|序言|自序|楔子|引子|前言|后记|尾声|终章|番外|附录)")

    /**
     * 英文 Chapter。
     *
     * 同样避开 `(?i:...)` 这种内联标志组：ICU 支持，但为了和上面一样只用最保守的写法，
     * 这里直接把大小写变体列出来（chapter / Chapter / CHAPTER 已覆盖实际用法）。
     */
    private val ENGLISH = safeRegex("^\\s*([Cc]hapter|CHAPTER|[Cc]HAPTER)\\s+[0-9IVXLCDMivxlcdm]+")

    /** 纯目录块的行：标题后面跟一个页码（「第一章 远古9」「第二章 惊艳25」）。 */
    private val WITH_PAGE_NUMBER = safeRegex("[$CN_NUMBER]+\\s*$")

    /**
     * 编译正则，失败时返回 null 并在日志里留一条 —— 绝不抛异常。
     *
     * 教训：这些正则在 object 的静态初始化里执行，一旦抛 PatternSyntaxException
     * 就会变成 ExceptionInInitializerError，整个 [ChapterParser] 不可用，
     * 界面在组合期碰一下就直接闪退（`\\b?` 那次就是这样炸的 —— 桌面 JVM 接受、
     * Android 的 ICU 引擎拒绝，单测全绿但真机一开就崩）。
     * 现在的行为是「识别不出章节、目录按钮不出现」，比闪退好得多。
     */
    private fun safeRegex(pattern: String): Regex? = try {
        Regex(pattern)
    } catch (e: Exception) {
        PluginLog.e("图书", "章节正则编译失败，将忽略它：" + pattern, e)
        null
    }

    /**
     * 所有正则的原始字符串，供 [ChapterParserTest] 做「ICU 兼容性」检查。
     *
     * 单测跑在桌面 JVM 上，而线上跑在 Android 的 ICU 引擎上 —— 有些写法前者接受、
     * 后者直接抛 PatternSyntaxException。把 pattern 暴露出来，才能用单测守住这条线。
     */
    internal val allPatterns: List<String>
        get() = listOfNotNull(
            NUMBERED?.pattern,
            SPECIAL?.pattern,
            ENGLISH?.pattern,
            WITH_PAGE_NUMBER?.pattern,
        )

    /** 这一行像不像章节标题。 */
    fun isHeading(line: String): Boolean {
        val text = line.trim()
        if (text.isEmpty()) return false
        // 太长的肯定不是标题：正文里恰好以「第一章」开头的句子要排除。
        // 40 字足够容纳「第十二章 血战惊魂（上）」这类带副标题的章节名。
        if (text.length > MAX_HEADING_LENGTH) return false
        return NUMBERED?.containsMatchIn(text) == true ||
            SPECIAL?.containsMatchIn(text) == true ||
            ENGLISH?.containsMatchIn(text) == true
    }

    /**
     * 扫描正文，返回章节列表（按出现顺序）。
     *
     * 没认到任何标题时返回空列表，调用方据此隐藏「目录」按钮。
     */
    fun parse(paragraphs: List<String>): List<Chapter> {
        val candidates = paragraphs.indices.filter { isHeading(paragraphs[it]) }
        if (candidates.isEmpty()) return emptyList()

        val kept = dropTableOfContents(paragraphs, candidates)
        return kept.map { Chapter(paragraphs[it].trim(), it) }
    }

    /**
     * 去掉开头的目录块。
     *
     * 关键判据是**页码**：目录行长这样「第一章 远古9」「第二章 惊艳25」，标题尾巴上挂着页码；
     * 正文里的章节标题没有页码。只靠「标题连着排」会误伤 —— 目录最后一条和正文第一章
     * 紧挨着，用间隔判断会把正文第一章也吞掉（踩过）。
     *
     * 所以规则是：从第一个标题开始，连续的「带页码标题」≥ [MIN_TOC_RUN] 条，就整段当目录丢掉。
     * 遇到第一个不带页码的标题，就是目录结束、正文开始的位置。
     */
    private fun dropTableOfContents(paragraphs: List<String>, candidates: List<Int>): List<Int> {
        // 目录只可能在最前面
        if (candidates.first() > TOC_SEARCH_DEPTH) return candidates

        var runEnd = -1
        for (i in candidates.indices) {
            // 中间夹着的正文段落不能太多，否则说明已经进入正文了
            if (i > 0 && candidates[i] - candidates[i - 1] - 1 > MAX_GAP_IN_TOC) break
            if (!looksLikeTocEntry(paragraphs[candidates[i]])) break
            runEnd = i
        }
        val runLength = runEnd + 1
        return if (runLength >= MIN_TOC_RUN) candidates.drop(runLength) else candidates
    }

    /** 目录行里夹的页码，用于给界面提示（目前只在测试里用）。 */
    internal fun looksLikeTocEntry(line: String): Boolean =
        isHeading(line) && WITH_PAGE_NUMBER?.containsMatchIn(line.trim()) == true

    /** 标题最长字数；超过就是正文句子。 */
    private const val MAX_HEADING_LENGTH = 40

    /** 目录区最多往后找这么多段（防止在正文深处误判）。 */
    private const val TOC_SEARCH_DEPTH = 400

    /** 相邻标题之间最多容许几段正文，仍算「目录里的连续行」。 */
    private const val MAX_GAP_IN_TOC = 2

    /** 连续多少条标题才算一个目录块。 */
    private const val MIN_TOC_RUN = 4
}
