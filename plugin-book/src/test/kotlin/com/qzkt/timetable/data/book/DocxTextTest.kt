package com.qzkt.timetable.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * .docx 正文抽取。
 *
 * 这里不依赖任何真实 Word 文件：按 docx 的最小结构（zip 里一份 word/document.xml）
 * 现造夹具，重点验证 WordprocessingML 的几种节点和「不该出现的东西」。
 */
class DocxTextTest {

    /** 造一个只有 document.xml 的最小 docx。 */
    private fun docx(documentXml: String): ByteArray {
        val zipBytes = ByteArrayOutputStream()
        ZipOutputStream(zipBytes).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return zipBytes.toByteArray()
    }

    private fun document(body: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>$body</w:body></w:document>"""

    private fun para(text: String): String = "<w:p><w:r><w:t>$text</w:t></w:r></w:p>"

    @Test
    fun `单段落抽得到文字`() {
        val text = DocxText.extract(docx(document(para("第一段"))))
        assertEquals("第一段", text)
    }

    @Test
    fun `多段落按行分开`() {
        val text = DocxText.extract(docx(document(para("第一段") + para("第二段") + para("第三段"))))
        assertEquals(listOf("第一段", "第二段", "第三段").joinToString("\n"), text)
    }

    @Test
    fun `同一段落里的多个 run 会拼起来`() {
        val body = "<w:p><w:r><w:t>前半</w:t></w:r><w:r><w:t>后半</w:t></w:r></w:p>"
        assertEquals("前半后半", DocxText.extract(docx(document(body))))
    }

    @Test
    fun `空段落被压掉`() {
        val body = para("甲") + "<w:p/>" + para("乙")
        assertEquals(listOf("甲", "乙").joinToString("\n"), DocxText.extract(docx(document(body))))
    }

    @Test
    fun `制表符与手动换行被保留`() {
        val body = "<w:p><w:r><w:t>A</w:t></w:r><w:r><w:tab/><w:t>B</w:t></w:r><w:r><w:br/><w:t>C</w:t></w:r></w:p>"
        assertEquals("A\tB\nC", DocxText.extract(docx(document(body))))
    }

    @Test
    fun `修订里被删掉的文字不出现`() {
        val body = "<w:p><w:r><w:t>保留</w:t></w:r>" +
            "<w:del><w:r><w:delText>删掉的</w:delText></w:r></w:del></w:p>"
        val text = DocxText.extract(docx(document(body)))
        assertEquals("保留", text)
        assertFalse(text.contains("删掉的"))
    }

    @Test
    fun `域代码不混进正文`() {
        val body = "<w:p><w:r><w:instrText>PAGE</w:instrText></w:r><w:r><w:t>正文</w:t></w:r></w:p>"
        assertEquals("正文", DocxText.extract(docx(document(body))))
    }

    @Test
    fun `XML 实体被正确反转义`() {
        val body = para("a &amp; b &lt; c &gt; d")
        assertEquals("a & b < c > d", DocxText.extract(docx(document(body))))
    }

    @Test
    fun `不是 zip 时抛人话异常`() {
        val error = runCatching { DocxText.extract("这就是个普通文本".toByteArray()) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("document.xml"))
    }

    @Test
    fun `zip 里没有正文条目也抛异常`() {
        val zipBytes = ByteArrayOutputStream()
        ZipOutputStream(zipBytes).use { zip ->
            zip.putNextEntry(ZipEntry("word/other.xml"))
            zip.write("<x/>".toByteArray())
            zip.closeEntry()
        }
        val error = runCatching { DocxText.extract(zipBytes.toByteArray()) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    /* ---------------- 类型判定 ---------------- */

    @Test
    fun `按扩展名认 docx`() {
        assertTrue(DocxText.looksLikeDocx("小说.docx", "随便".toByteArray()))
        assertTrue(DocxText.looksLikeDocx("小说.DOCX", "随便".toByteArray()))
    }

    @Test
    fun `没有文件名时按内容认 docx`() {
        val bytes = docx(document(para("正文")))
        assertTrue(DocxText.looksLikeDocx(null, bytes))
    }

    @Test
    fun `普通 txt 不被误判成 docx`() {
        assertFalse(DocxText.looksLikeDocx(null, "第一章 你好".toByteArray(Charsets.UTF_8)))
        assertFalse(DocxText.looksLikeDocx("小说.txt", "第一章".toByteArray()))
    }

    @Test
    fun `别的 zip 格式不被误判`() {
        // epub 之类同样是 PK 开头，但没有 word/document.xml
        val zipBytes = ByteArrayOutputStream()
        ZipOutputStream(zipBytes).use { zip ->
            zip.putNextEntry(ZipEntry("mimetype"))
            zip.write("application/epub+zip".toByteArray())
            zip.closeEntry()
        }
        assertFalse(DocxText.looksLikeDocx(null, zipBytes.toByteArray()))
    }
}
