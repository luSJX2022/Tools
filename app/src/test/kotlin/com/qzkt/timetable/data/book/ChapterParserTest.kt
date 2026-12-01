package com.qzkt.timetable.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 章节标题识别 + 目录块剔除。
 *
 * 重点其实是**目录块**：很多 docx 正文开头就排着「第一章 远古9」这样一串目录行，
 * 它们同样命中标题规则。如果不去掉，点「第一章」会跳到目录页而不是正文。
 */
class ChapterParserTest {

    @Test
    fun `认中文第N章`() {
        assertTrue(ChapterParser.isHeading("第一章 远古"))
        assertTrue(ChapterParser.isHeading("第十二章 惊艳"))
        assertTrue(ChapterParser.isHeading("第3章 回归"))
        assertTrue(ChapterParser.isHeading("第二十三回 大闹"))
        assertTrue(ChapterParser.isHeading("第二节 概述"))
        assertTrue(ChapterParser.isHeading("第四卷 风起"))
        assertTrue(ChapterParser.isHeading("第五篇 终局"))
    }

    @Test
    fun `认固定章节名`() {
        assertTrue(ChapterParser.isHeading("序章"))
        assertTrue(ChapterParser.isHeading("楔子"))
        assertTrue(ChapterParser.isHeading("引子"))
        assertTrue(ChapterParser.isHeading("前言"))
        assertTrue(ChapterParser.isHeading("后记"))
        assertTrue(ChapterParser.isHeading("番外 那年夏天"))
    }

    @Test
    fun `认英文 Chapter`() {
        assertTrue(ChapterParser.isHeading("Chapter 3"))
        assertTrue(ChapterParser.isHeading("CHAPTER IV"))
        assertTrue(ChapterParser.isHeading("chapter 12 The End"))
    }

    @Test
    fun `普通正文不算标题`() {
        assertFalse(ChapterParser.isHeading("他推开门，看见远处站着一个人。"))
        assertFalse(ChapterParser.isHeading(""))
        assertFalse(ChapterParser.isHeading("      "))
    }

    @Test
    fun `长段落即使以第一章开头也不算标题`() {
        val longLine = "第一章讲的是主角小时候的故事，那天下着大雨，他一个人走在回家的路上，" +
            "路边的梧桐叶子全被打落了，他忽然想起母亲说过的话，脚步不由得慢了下来。"
        assertTrue(longLine.length > 40)
        assertFalse(ChapterParser.isHeading(longLine))
    }

    @Test
    fun `没有标题时返回空列表`() {
        val paragraphs = listOf("正文一", "正文二", "正文三")
        assertTrue(ChapterParser.parse(paragraphs).isEmpty())
    }

    @Test
    fun `没有目录块时每个标题都保留`() {
        val paragraphs = listOf(
            "第一章 远古",
            "正文段落 1",
            "正文段落 2",
            "正文段落 3",
            "第二章 惊艳",
            "正文段落 4",
            "正文段落 5",
            "正文段落 6",
        )
        val chapters = ChapterParser.parse(paragraphs)
        assertEquals(listOf("第一章 远古", "第二章 惊艳"), chapters.map { it.title })
        assertEquals(listOf(0, 4), chapters.map { it.index })
    }

    @Test
    fun `开头的目录块被整段剔除`() {
        // 模拟截图那种：一串「第N章 xxx 页码」连着排，之后才是正文
        // 注意页码前带空格：真实 docx 里目录是「标题<制表符>页码」，
        // 归一化才能把页码剥掉、和正文同名标题对上。
        val toc = listOf(
            "目录",
            "第一章 远古 9",
            "第二章 惊艳 25",
            "第三章 小恶魔公主 41",
            "第四章 后羿屠龙 57",
            "第五章 暗战 74",
            "第六章 血战惊魂 92",
        )
        val body = listOf(
            "第一章 远古",
            "正文段落 1",
            "正文段落 2",
            "正文段落 3",
            "正文段落 4",
            "第二章 惊艳",
            "正文段落 5",
            "正文段落 6",
            "正文段落 7",
            "正文段落 8",
        )
        val chapters = ChapterParser.parse(toc + body)

        // 目录那 6 条被丢掉，只剩下正文里的两章
        assertEquals(listOf("第一章 远古", "第二章 惊艳"), chapters.map { it.title })
        // 而且下标指向正文，不是目录
        assertEquals(toc.size, chapters[0].index)
    }

    @Test
    fun `只有两三条带页码标题时不误判成目录`() {
        // 少于 MIN_TOC_RUN(4) 条，不该被当成目录丢掉
        val paragraphs = listOf("序章", "引子", "第一章 开始9", "正文段落", "第二章 继续")
        val chapters = ChapterParser.parse(paragraphs)
        assertTrue(chapters.isNotEmpty())
        assertEquals("序章", chapters.first().title)
    }

    @Test
    fun `目录块靠「同名标题重复出现」识别，而不是靠页码`() {
        // 目录行带页码，正文里同名标题（不带页码）在后面出现 → 前面那段是目录
        val toc = listOf("第一章 远古 9", "第二章 惊艳 25", "第三章 暗战 41", "第四章 屠龙 57")
        val body = listOf(
            "第一章 远古", "正文 1", "正文 2", "正文 3", "正文 4", "正文 5",
            "第二章 惊艳", "正文 6", "正文 7", "正文 8", "正文 9", "正文 10",
        )
        val chapters = ChapterParser.parse(toc + body)
        assertEquals(listOf("第一章 远古", "第二章 惊艳"), chapters.map { it.title })
        assertEquals(toc.size, chapters[0].index)
    }

    @Test
    fun `章节名以数字结尾不会被误判成目录`() {
        // 回归：曾用「整行以数字结尾」判目录，结果「第1章 标题1」这种正文标题
        // 也被当成目录行，整本书停在目录页。
        val paragraphs = mutableListOf<String>()
        for (i in 1..5) {
            paragraphs += "第${i}章 标题${i}"
            repeat(8) { paragraphs += "正文段落。" }
        }
        val chapters = ChapterParser.parse(paragraphs)
        // 5 章全保留，一条都不该被当目录丢掉
        assertEquals(5, chapters.size)
        assertEquals("第1章 标题1", chapters.first().title)
        assertEquals(0, chapters.first().index)
    }

    /* ---------------- ICU 兼容性防线 ---------------- */

    /**
     * 守住「桌面 JVM 能编、Android ICU 不能编」这一类写法。
     *
     * 背景：`\b?`（给零宽断言加量词）在桌面 JVM 合法，Android 的 ICU 引擎直接抛
     * PatternSyntaxException。它又发生在 object 静态初始化里，于是变成
     * ExceptionInInitializerError —— App 一打开就闪退，而所有单测全绿。
     *
     * 桌面 JVM 无法真实模拟 ICU，所以这里改成**黑名单检查**：只要 pattern 里出现
     * 已知会让 ICU 报错的构造就失败。宁可误报也不放过。
     */
    @Test
    fun `正则不使用 ICU 不兼容的写法`() {
        val banned = listOf(
            "\\b?" to "对零宽断言 \\b 加量词",
            "\\B?" to "对零宽断言 \\B 加量词",
            "\\A?" to "对零宽断言 \\A 加量词",
            "\\z?" to "对零宽断言 \\z 加量词",
            "\\Z?" to "对零宽断言 \\Z 加量词",
        )
        val patterns = ChapterParser.allPatterns
        assertTrue("至少要暴露一条正则", patterns.isNotEmpty())
        for (pattern in patterns) {
            for ((token, why) in banned) {
                assertFalse(
                    "正则 \"$pattern\" 含 ICU 不兼容写法 $token（$why），真机会崩在静态初始化",
                    pattern.contains(token),
                )
            }
        }
    }

    @Test
    fun `所有正则在桌面 JVM 上可编译`() {
        // 桌面侧的基本保障：pattern 至少是合法的 Java 正则
        for (pattern in ChapterParser.allPatterns) {
            Regex(pattern)
        }
    }


}
