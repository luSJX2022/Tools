package com.qzkt.kotion.v2

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.math.BigInteger

/**
 * 规范化 JSON：键排序、无多余空白、UTF-8。
 *
 * 这是签名载荷的格式。Python 侧 kotion.repo.canonical_json 用的是同一套算法：
 *
 *     json.dumps(obj, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
 *
 * 两端必须逐字节一致，否则验签一定失败。所以这里的转义规则与数字格式化都刻意照抄
 * Python 的行为（键排序按 Unicode 码点、浮点用最短往返 repr），不做「看起来更合理」的改写。
 */
object CanonicalJson {

    /** 规范化为字符串。 */
    fun canonical(element: JsonElement): String {
        val sb = StringBuilder()
        write(element, sb)
        return sb.toString()
    }

    /** 规范化为 UTF-8 字节（签名的实际载荷）。 */
    fun encode(element: JsonElement): ByteArray = canonical(element).toByteArray(Charsets.UTF_8)

    /**
     * 签名载荷：剔除 [exclude] 字段后规范化。
     *
     * 索引级与条目级签名都是「去掉 signature 字段本身再规范化」，
     * signature 不能参与签名，否则就成了自引用。
     */
    fun payload(doc: JsonObject, exclude: String = "signature"): ByteArray {
        val filtered = if (doc.containsKey(exclude)) {
            JsonObject(doc.filterKeys { it != exclude })
        } else {
            doc
        }
        return encode(filtered)
    }

    // ── 序列化 ──────────────────────────────────────────────

    private fun write(element: JsonElement, sb: StringBuilder) {
        when (element) {
            // JsonNull 是 JsonPrimitive 的子类，必须先判它
            is JsonNull -> sb.append("null")
            is JsonPrimitive -> {
                if (element.isString) {
                    writeString(element.content, sb)
                } else {
                    val content = element.content
                    if (content == "true" || content == "false") {
                        sb.append(content)
                    } else {
                        sb.append(normalizeNumber(content))
                    }
                }
            }
            is JsonArray -> {
                sb.append('[')
                var first = true
                for (item in element) {
                    if (!first) sb.append(',')
                    first = false
                    write(item, sb)
                }
                sb.append(']')
            }
            is JsonObject -> {
                sb.append('{')
                var first = true
                for (key in sortedKeys(element)) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(key, sb)
                    sb.append(':')
                    write(element.getValue(key), sb)
                }
                sb.append('}')
            }
        }
    }

    /**
     * 字符串转义：只转义引号、反斜杠与控制字符，其余（含非 ASCII）原样输出。
     *
     * 与 Python json.dumps 的 ensure_ascii=False 一致：非 ASCII 字符不转成 \uXXXX。
     */
    private fun writeString(value: String, sb: StringBuilder) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch < ' ') {
                        sb.append(controlEscape(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    /** 其余控制字符用 \u00XX 表示（Python 的 json 编码器也是这个形式）。 */
    private fun controlEscape(code: Int): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(6)
        sb.append('\\').append('u')
        sb.append(hex[(code shr 12) and 0xF])
        sb.append(hex[(code shr 8) and 0xF])
        sb.append(hex[(code shr 4) and 0xF])
        sb.append(hex[code and 0xF])
        return sb.toString()
    }

    /**
     * 数字规范化。
     *
     * Python 侧 json.loads 把整数读成 int、浮点读成 float，json.dumps 再分别输出：
     * 整数是十进制本身，浮点是 repr（最短往返表示）。
     * 这里照此处理，避免 "1.50" 与 "1.5"、"1e3" 与 "1000.0" 这类差异把验签搞挂。
     */
    private fun normalizeNumber(raw: String): String {
        if (raw.isEmpty()) return "0"
        val integral = raw.indexOf('.') < 0 && raw.indexOf('e') < 0 && raw.indexOf('E') < 0
        if (integral) {
            return runCatching { BigInteger(raw).toString() }.getOrElse { raw }
        }
        return pythonFloatRepr(raw.toDouble())
    }

    /**
     * Python 的 float repr：最短往返表示，指数区间与 Python 一致。
     *
     * Python 在十进制点在 -4 之前或 16 之后改用指数写法，指数至少两位且带符号；
     * 定点写法下整数也要带 ".0"（repr(1000.0) == "1000.0"）。
     */
    private fun pythonFloatRepr(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "null"
        val text = value.toString()
        val negative = text.startsWith("-")
        val decimal = BigDecimal(text.removePrefix("-")).stripTrailingZeros()
        val digits = decimal.unscaledValue().toString()
        if (digits == "0") return if (negative) "-0.0" else "0.0"
        // decpt 是小数点相对数字串的位置
        val decpt = digits.length - decimal.scale()
        val body = if (decpt <= -4 || decpt > 16) {
            val sb = StringBuilder()
            sb.append(digits[0])
            if (digits.length > 1) {
                sb.append('.').append(digits, 1, digits.length)
            }
            val exponent = decpt - 1
            sb.append('e')
            sb.append(if (exponent < 0) '-' else '+')
            val magnitude = Math.abs(exponent)
            if (magnitude < 10) sb.append('0')
            sb.append(magnitude)
            sb.toString()
        } else {
            val sb = StringBuilder()
            if (decpt <= 0) {
                sb.append("0.")
                repeat(-decpt) { sb.append('0') }
                sb.append(digits)
            } else if (decpt >= digits.length) {
                sb.append(digits)
                repeat(decpt - digits.length) { sb.append('0') }
                sb.append(".0")
            } else {
                sb.append(digits, 0, decpt)
                sb.append('.')
                sb.append(digits, decpt, digits.length)
            }
            sb.toString()
        }
        return if (negative) "-" + body else body
    }

    // ── 键排序 ──────────────────────────────────────────────

    /**
     * 排序键。
     *
     * Python 的 sort_keys 按 Unicode 码点排；Kotlin 的 String.compareTo 按 UTF-16 码元排。
     * 两者在「补充平面字符 vs. U+E000..U+FFFF」这一段结论不同，所以这里按码点比较。
     */
    private val KEY_ORDER = Comparator<String> { a, b -> compareCodePoints(a, b) }

    private fun sortedKeys(obj: JsonObject): List<String> = obj.keys.sortedWith(KEY_ORDER)

    private fun compareCodePoints(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a.codePointAt(i)
            val cb = b.codePointAt(j)
            if (ca != cb) return ca.compareTo(cb)
            i += Character.charCount(ca)
            j += Character.charCount(cb)
        }
        return (a.length - i).compareTo(b.length - j)
    }
}
