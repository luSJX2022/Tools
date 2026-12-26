package com.qzkt.timetable.data.book

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * 从 .docx 里抽纯文本。
 *
 * docx 本质是个 zip，正文在 `word/document.xml`（WordprocessingML）。这里用 SAX 流式扫一遍，
 * 只关心几类节点：
 *
 * - `w:p`    段落 → 输出换行（阅读器按行切段落，正好对上）
 * - `w:t`    文本 → 直接拼
 * - `w:tab`  制表 → 制表符
 * - `w:br` / `w:cr` 手动换行 → 换行
 *
 * 刻意**不**处理：页眉页脚、脚注、批注、图片。表格里的文字会照样被 `w:t` 抽出来，
 * 只是丢失行列结构；修订痕迹里被删掉的文字（`w:delText`）跳过，避免把删掉的句子读出来。
 *
 * 纯 JVM 实现（SAX + java.util.zip），没有 Android 依赖，单测可以直接跑。
 */
object DocxText {

    /** zip 魔数 PK\x03\x04：docx / xlsx / epub 都是它。 */
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /** 正文在 zip 里的固定路径。 */
    private const val DOCUMENT_XML = "word/document.xml"

    /**
     * 判断是不是 docx：扩展名对得上，或者字节流是 zip 且里面真有 document.xml。
     *
     * 没有文件名（有些 ContentProvider 不给）时只能靠内容判断 —— 必须找得到 document.xml 才算，
     * 否则可能是 epub 之类同样以 PK 开头的格式，不能误判。
     */
    fun looksLikeDocx(fileName: String?, bytes: ByteArray): Boolean {
        if (fileName?.lowercase()?.endsWith(".docx") == true) return true
        if (!startsWithZipMagic(bytes)) return false
        return runCatching { readDocumentXml(bytes) != null }.getOrDefault(false)
    }

    private fun startsWithZipMagic(bytes: ByteArray): Boolean =
        bytes.size >= ZIP_MAGIC.size && ZIP_MAGIC.indices.all { bytes[it] == ZIP_MAGIC[it] }

    /**
     * 抽正文。返回的文本用换行分段，空段落会被压掉。
     *
     * 不是合法 docx 时抛 IllegalArgumentException，调用方据此回退到纯文本解码。
     */
    fun extract(bytes: ByteArray): String {
        val xml = readDocumentXml(bytes)
            ?: throw IllegalArgumentException("这个文件里没有 word/document.xml，可能不是 .docx")
        return parseDocumentXml(xml)
    }

    /** 从 zip 里取出 document.xml；不是 zip、或没有这个条目时返回 null。 */
    private fun readDocumentXml(bytes: ByteArray): ByteArray? {
        if (!startsWithZipMagic(bytes)) return null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry: ZipEntry = zip.nextEntry ?: return null
                if (entry.name.equals(DOCUMENT_XML, ignoreCase = true)) {
                    return zip.readBytes()
                }
                zip.closeEntry()
            }
        }
    }

    /** 扫 WordprocessingML，把段落与文本拼成纯文本。 */
    internal fun parseDocumentXml(xml: ByteArray): String {
        val handler = TextHandler()
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            // docx 不该有 DOCTYPE；关掉防 XXE
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        factory.newSAXParser().parse(ByteArrayInputStream(xml), handler)
        return handler.finish()
    }

    /** 收集正文：段落之间只留一个换行，连续空行压掉。 */
    private class TextHandler : DefaultHandler() {

        private val out = StringBuilder()
        private val paragraph = StringBuilder()

        /** 当前是否位于 w:t / w:delText 里。 */
        private var inText = false

        /** 位于 w:delText（修订里被删掉的文字）时跳过。 */
        private var inDeletedText = false

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            when (localName) {
                "t" -> inText = true
                "delText", "instrText" -> {
                    inText = true
                    inDeletedText = true
                }
                "tab" -> paragraph.append('\t')
                "br", "cr" -> paragraph.append('\n')
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (!inText || inDeletedText) return
            paragraph.appendRange(ch, start, start + length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (localName) {
                "t", "delText", "instrText" -> {
                    inText = false
                    inDeletedText = false
                }
                "p" -> {
                    val line = paragraph.toString().trimEnd()
                    paragraph.setLength(0)
                    if (line.isNotBlank()) {
                        if (out.isNotEmpty()) out.append('\n')
                        out.append(line)
                    }
                }
            }
        }

        fun finish(): String = out.toString()
    }
}
