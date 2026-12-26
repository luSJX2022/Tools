package com.qzkt.kotion.v2

/**
 * SemVer 2.0.0 版本实现。
 *
 * 与 Python 侧 kotion.semver 语义完全一致，golden 向量共用一份 JSON。
 * 解析手写实现，不依赖正则，避免宿主侧不同正则引擎的差异。
 */
data class KVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String> = emptyList(),
    val build: String = ""
) : Comparable<KVersion> {

    val isPrerelease: Boolean get() = prerelease.isNotEmpty()

    override fun compareTo(other: KVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1
        val size = minOf(prerelease.size, other.prerelease.size)
        for (i in 0 until size) {
            val left = prerelease[i]
            val right = other.prerelease[i]
            if (left == right) continue
            val ln = left.toIntOrNull()
            val rn = right.toIntOrNull()
            return when {
                ln != null && rn != null -> ln.compareTo(rn)
                ln != null -> -1
                rn != null -> 1
                else -> left.compareTo(right)
            }
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    override fun toString(): String {
        val sb = StringBuilder()
        sb.append(major).append('.').append(minor).append('.').append(patch)
        if (prerelease.isNotEmpty()) sb.append('-').append(prerelease.joinToString("."))
        if (build.isNotEmpty()) sb.append('+').append(build)
        return sb.toString()
    }

    companion object {
        fun parse(text: String): KVersion {
            var rest = text.trim()
            if (rest.isEmpty()) throw IllegalArgumentException("版本为空")
            if (rest.startsWith("v") || rest.startsWith("V")) rest = rest.substring(1)
            var build = ""
            val plus = rest.indexOf('+')
            if (plus >= 0) {
                build = rest.substring(plus + 1)
                rest = rest.substring(0, plus)
            }
            var prerelease: List<String> = emptyList()
            val dash = rest.indexOf('-')
            if (dash >= 0) {
                prerelease = rest.substring(dash + 1).split('.').filter { it.isNotEmpty() }
                rest = rest.substring(0, dash)
            }
            val parts = rest.split('.')
            if (parts.isEmpty() || parts.size > 3) {
                throw IllegalArgumentException("非法版本: " + text)
            }
            val major = parts[0].toIntOrNull()
                ?: throw IllegalArgumentException("非法版本: " + text)
            val minor = if (parts.size > 1) {
                parts[1].toIntOrNull() ?: throw IllegalArgumentException("非法版本: " + text)
            } else 0
            val patch = if (parts.size > 2) {
                parts[2].toIntOrNull() ?: throw IllegalArgumentException("非法版本: " + text)
            } else 0
            if (major < 0 || minor < 0 || patch < 0) {
                throw IllegalArgumentException("非法版本: " + text)
            }
            for (part in prerelease) {
                if (part.isEmpty()) throw IllegalArgumentException("非法预发布标识: " + text)
            }
            return KVersion(major, minor, patch, prerelease, build)
        }

        fun parseOrNull(text: String): KVersion? = try {
            parse(text)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/**
 * 版本范围：OR 组的列表，组内是 AND 子句。
 *
 * 支持 =、>、>=、<、<=、^、~、*、1.2.x、连字符区间、空格/逗号 AND、|| OR。
 */
class KVersionRange private constructor(
    val groups: List<List<Clause>>,
    val text: String
) {

    /** 单个比较子句。 */
    class Clause(val op: String, val version: KVersion) {
        fun matches(candidate: KVersion): Boolean = when (op) {
            ">=" -> candidate >= version
            ">" -> candidate > version
            "<=" -> candidate <= version
            "<" -> candidate < version
            else -> candidate == version
        }
    }

    fun matches(version: KVersion): Boolean {
        for (group in groups) {
            if (group.isEmpty()) return true
            var ok = true
            for (clause in group) {
                if (!clause.matches(version)) {
                    ok = false
                    break
                }
            }
            if (!ok) continue
            if (version.isPrerelease) {
                val allowed = group.any {
                    it.version.isPrerelease && it.version.major == version.major &&
                        it.version.minor == version.minor && it.version.patch == version.patch
                }
                if (!allowed) continue
            }
            return true
        }
        return false
    }

    override fun toString(): String = text

    companion object {
        fun parse(text: String?): KVersionRange {
            val raw = (text ?: "*").trim()
            if (raw.isEmpty() || raw == "*" || raw.equals("x", true)) {
                return KVersionRange(listOf(emptyList()), "*")
            }
            val groups = ArrayList<List<Clause>>()
            for (part in raw.split("||")) {
                groups.add(parseGroup(part.trim()))
            }
            return KVersionRange(groups, raw)
        }

        private fun tokenize(text: String): List<String> {
            val out = ArrayList<String>()
            val current = StringBuilder()
            for (ch in text) {
                if (ch == ' ' || ch == '\t' || ch == ',' || ch == '\n' || ch == '\r') {
                    if (current.isNotEmpty()) {
                        out.add(current.toString())
                        current.setLength(0)
                    }
                } else {
                    current.append(ch)
                }
            }
            if (current.isNotEmpty()) out.add(current.toString())
            return out
        }

        private fun parseGroup(text: String): List<Clause> {
            if (text.isEmpty()) return emptyList()
            val tokens = tokenize(text)
            val clauses = ArrayList<Clause>()
            var index = 0
            while (index < tokens.size) {
                val token = tokens[index]
                if (token == "-" && clauses.isNotEmpty() && index + 1 < tokens.size) {
                    val upper = KVersion.parse(tokens[index + 1])
                    val last = clauses[clauses.size - 1]
                    clauses[clauses.size - 1] = Clause(">=", last.version)
                    clauses.add(Clause("<=", upper))
                    index += 2
                    continue
                }
                clauses.addAll(parseToken(token))
                index++
            }
            return clauses
        }

        private fun parseToken(token: String): List<Clause> {
            var op = "="
            var rest = token
            for (candidate in listOf(">=", "<=", ">", "<", "=", "^", "~")) {
                if (token.startsWith(candidate)) {
                    op = candidate
                    rest = token.substring(candidate.length)
                    break
                }
            }
            if (rest.isEmpty() || rest == "*" || rest.equals("x", true)) return emptyList()
            if (op == "=") {
                val wildcard = wildcardClauses(rest)
                if (wildcard != null) return wildcard
            }
            val base = KVersion.parse(rest)
            return when (op) {
                "^" -> caret(base)
                "~" -> tilde(base)
                else -> listOf(Clause(op, base))
            }
        }

        private fun wildcardClauses(rest: String): List<Clause>? {
            val parts = rest.split('.')
            for (index in parts.indices) {
                val part = parts[index]
                if (part != "x" && part != "X" && part != "*") continue
                val prefix = parts.subList(0, index)
                if (prefix.isEmpty()) return emptyList()
                var major = 0
                var minor = 0
                for (i in prefix.indices) {
                    val n = prefix[i].toIntOrNull()
                        ?: throw IllegalArgumentException("非法版本范围: " + rest)
                    if (i == 0) major = n else if (i == 1) minor = n
                }
                val lower = KVersion(major, minor, 0)
                val upper = if (prefix.size == 1) {
                    KVersion(major + 1, 0, 0)
                } else {
                    KVersion(major, minor + 1, 0)
                }
                return listOf(Clause(">=", lower), Clause("<", upper))
            }
            return null
        }

        private fun caret(base: KVersion): List<Clause> {
            val upper = when {
                base.major > 0 -> KVersion(base.major + 1, 0, 0)
                base.minor > 0 -> KVersion(0, base.minor + 1, 0)
                else -> KVersion(0, 0, base.patch + 1)
            }
            return listOf(Clause(">=", base), Clause("<", upper))
        }

        private fun tilde(base: KVersion): List<Clause> =
            listOf(Clause(">=", base), Clause("<", KVersion(base.major, base.minor + 1, 0)))
    }
}
