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

    /**
     * 目录行的特征：**标题文字之后**还挂着一个页码（「第一章 远古9」「第二章 惊艳25」）。
     *
     * 判定要小心：章节名本身也可能以数字结尾（「第1章 标题1」里的「1」是章名的一部分），
     * 不能简单要求「整行以数字结尾」—— 那样所有章名带数字的书，正文标题都会被当成目录行，
     * 结果整本书的正文第一章被吞掉，打开书直接停在目录页（踩过）。
     *
     * 所以先把「第N章」这个前缀剥掉，再看**剩下的标题文字**里是否还有数字结尾：
     * 有条目页码的才会命中，纯章节名不会。
     */
    private val HEADING_PREFIX = safeRegex("^\\s*第\\s*[$CN_NUMBER]+\\s*[章回节卷篇集部]")

    /**
     * 末尾挂页码：数字前面要有分隔符（空白 / 点 / 制表）。
     *
     * 这里刻意用**并列的分支**而不是一个大字符类：字符类里塞 Unicode 符号再叠加转义，
     * 在部分正则实现上会编译失败，而 safeRegex 失败是静默的（返回 null），
     * 表现成「目录永远识别不出来」—— 排查了很久才发现。
     */
    private val TRAILING_PAGE = safeRegex(
        "(\\s|\\.|·|…|_|-)+[$CN_NUMBER]+\\s*$",
    )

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
            HEADING_PREFIX?.pattern,
            TRAILING_PAGE?.pattern,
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
     * 这是全书目录识别里最容易出错的一步，把踩过的坑和最终判据都记在这里：
     *
     * **不能用页码判断**：章节名本身常以数字收尾（「第1章 标题1」），
     * 和目录行「第1章 标题1 15」用正则分不开 —— 试过两种写法都把正文标题当目录丢掉，
     * 结果整本书停在目录页。
     *
     * **也不能只靠「同名标题在正文里重复出现」**：目录常列全书章节，
     * 而正文里可能只有前几章带标题，对不上的比例很高。
     *
     * **最终判据（结构特征）**：真正的目录有一个非常稳定的形状 ——
     * 「一串标题**紧挨着**排，中间几乎没有正文段落」。
     * 而正文里相邻两章之间一定隔着整章正文（几十上百段）。
     *
     * 所以：从第一条标题开始，只要**相邻标题之间没有正文**（间隔 ≤ [MAX_GAP_IN_TOC]），
     * 就一路收集；连续收集到 ≥ [MIN_TOC_RUN] 条，这一整片就是目录，丢掉。
     * 目录最后一条和正文第一章之间一般会隔开（正文开始），自然断开。
     *
     * 这一步只处理「开头就是目录」这种最常见的情况；正文中间的标题不动。
     */
    private fun dropTableOfContents(paragraphs: List<String>, candidates: List<Int>): List<Int> {
        if (candidates.first() > TOC_SEARCH_DEPTH) return candidates

        // 从第一条起，能连着收集多少条「中间没有正文」的标题
        var tocCount = 1
        while (tocCount < candidates.size &&
            candidates[tocCount] - candidates[tocCount - 1] - 1 <= MAX_GAP_IN_TOC
        ) {
            tocCount++
        }

        // 太短可能是「序章 / 引子 / 第1章」这种正常开头，不当目录
        if (tocCount < MIN_TOC_RUN) return candidates

        // 目录最后一条与正文第一章之间通常还是紧挨着的（都算标题），
        // 所以真正要丢的是「这一片里靠前的那些」；留最后一条当正文起点。
        //
        // 判断依据：目录条目一般**带页码**（「第一章 远古 15」），
        // 而正文标题不带。用归一化后是否含页码来切分。
        val withPage = candidates.take(tocCount).count { looksLikeTocEntry(paragraphs[it]) }
        if (withPage < MIN_TOC_RUN) return candidates

        // 只丢掉带页码的那些前缀条目
        var drop = 0
        while (drop < tocCount && looksLikeTocEntry(paragraphs[candidates[drop]])) drop++
        return candidates.drop(drop)
    }

    /**
     * 章节名归一化：去掉结尾的页码，用于比对「同名章节」。
     *
     * 「第一章 远古 9」→「第一章 远古」
     * 「第一章 远古」  →「第一章 远古」
     *
     * 只有「空白 + 纯数字」这种**明确的分隔**才当页码剥掉，
     * 「标题1」这种连着写的不动 —— 分不清是章名还是页码就不能瞎猜。
     */
    private fun normalizeHeading(line: String): String {
        val text = line.trim().replace(Regex("\\s+"), " ")
        return text.replace(Regex("\\s+[0-9零〇一二三四五六七八九十百千两]+\\s*$"), "").trim()
    }

    /** 目录行里夹的页码，用于给界面提示（目前只在测试里用）。 */
    internal fun looksLikeTocEntry(line: String): Boolean {
        if (!isHeading(line)) return false
        val text = line.trim()
        // 剥掉「第N章」前缀，只在剩下的标题文字里找页码。
        // 没有前缀的（序章 / Chapter 1 之类）就整行找，但它们本身很少带页码。
        val prefix = HEADING_PREFIX?.find(text)
        val rest = if (prefix != null) text.substring(prefix.range.last + 1) else text
        // 剩余文字太短就说明它只是「第N章」本身，没有标题更没有页码
        if (rest.trim().length < 2) return false
        return TRAILING_PAGE?.containsMatchIn(rest) == true
    }

    /** 标题最长字数；超过就是正文句子。 */
    private const val MAX_HEADING_LENGTH = 40

    /** 目录区最多往后找这么多段（防止在正文深处误判）。 */
    private const val TOC_SEARCH_DEPTH = 400

    /** 相邻标题之间最多容许几段正文，仍算「目录里的连续行」。 */
    private const val MAX_GAP_IN_TOC = 2

    /** 连续多少条标题才算一个目录块。 */
    private const val MIN_TOC_RUN = 4
}
