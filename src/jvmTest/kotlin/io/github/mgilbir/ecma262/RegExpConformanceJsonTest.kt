package io.github.mgilbir.ecma262

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Holds `conformance/regexp-exec.json` to the recorded corpus it is exported from.
 *
 * The JSON is for other implementations, so nothing in this repository would
 * otherwise read it — a fixture regenerated without re-running
 * `tools/difftest/export-json.mjs` would leave it quietly stale. This fails
 * instead, case by case.
 *
 * It reads the file with its own small JSON reader rather than trusting the
 * exporter's decoding: the two are written independently, so a bug in either
 * shows up as a disagreement here. JVM-only because it reads a file from the
 * project directory, which is Gradle's working directory for JVM tests.
 */
class RegExpConformanceJsonTest {

    private val file = File("conformance/regexp-exec.json")

    @Test
    fun matchesTheRecordedCorpusCaseForCase() {
        assertTrue(file.isFile, "no ${file.absolutePath}; run node tools/difftest/export-json.mjs")

        @Suppress("UNCHECKED_CAST")
        val root = Json(file.readText()).parse() as Map<String, Any?>
        assertEquals(1L, root["format"])
        assertEquals(DiffFixture.ORACLE, root["oracle"])

        @Suppress("UNCHECKED_CAST")
        val cases = root["cases"] as List<Map<String, Any?>>
        val expected = DiffFixture.all()
        assertEquals(expected.size, cases.size, "case count; re-run tools/difftest/export-json.mjs")
        assertTrue(expected.size > 40_000, "only ${expected.size} cases: the check would be close to vacuous")

        val wrong = mutableListOf<String>()
        var notWellFormed = 0
        for ((i, pair) in expected.zip(cases).withIndex()) {
            val (want, got) = pair
            val actual = toCase(got)
            if (!sameCase(want, actual)) wrong += "case $i: fixture $want, JSON $actual"

            val wellFormed = listOf(want.pattern, want.flags, want.input).plus(want.groups).all { isWellFormed(it) }
            if (!wellFormed) notWellFormed++
            val flagged = got["wellFormed"] != false
            if (flagged != wellFormed) wrong += "case $i: wellFormed should be $wellFormed"
        }
        assertTrue(wrong.isEmpty(), "${wrong.size} disagreements, first:\n" + wrong.take(10).joinToString("\n"))

        // Non-vacuity for the flag: the corpus deliberately has lone surrogates.
        assertTrue(notWellFormed > 1_000, "only $notWellFormed cases with a lone surrogate")
        @Suppress("UNCHECKED_CAST")
        assertEquals(notWellFormed.toLong(), (root["counts"] as Map<String, Any?>)["notWellFormed"])
    }

    private fun toCase(o: Map<String, Any?>): DiffFixture.Case {
        val pattern = o["pattern"] as String
        val flags = o["flags"] as String
        if (o["syntaxError"] == true) return DiffFixture.Case(pattern, flags, null, DiffFixture.SYNTAX_ERROR, emptyList())

        @Suppress("UNCHECKED_CAST")
        val match = o["match"] as Map<String, Any?>?
            ?: return DiffFixture.Case(pattern, flags, o["input"] as String, DiffFixture.NO_MATCH, emptyList())

        @Suppress("UNCHECKED_CAST")
        val captures = match["captures"] as List<String?>
        return DiffFixture.Case(pattern, flags, o["input"] as String, (match["index"] as Long).toInt(), captures)
    }

    private fun sameCase(a: DiffFixture.Case, b: DiffFixture.Case): Boolean =
        a.pattern == b.pattern && a.flags == b.flags && a.input == b.input &&
            a.index == b.index && a.groups == b.groups

    private fun isWellFormed(s: String?): Boolean {
        if (s == null) return true
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate() -> i += 2
                c.isSurrogate() -> return false
                else -> i++
            }
        }
        return true
    }

    /**
     * Just enough JSON for this file: objects, arrays, strings, integers,
     * booleans and null. `\uXXXX` is decoded one code unit at a time, so a lone
     * surrogate survives exactly as JSON.stringify wrote it.
     */
    private class Json(private val s: String) {
        private var i = 0

        fun parse(): Any? {
            val v = value()
            ws()
            check(i == s.length) { "trailing data at $i" }
            return v
        }

        private fun ws() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        private fun value(): Any? {
            ws()
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> {
                    check(c == '-' || c.isDigit()) { "unexpected '$c' at $i" }
                    val start = i
                    if (s[i] == '-') i++
                    while (i < s.length && s[i].isDigit()) i++
                    s.substring(start, i).toLong()
                }
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            check(s.startsWith(word, i)) { "bad literal at $i" }
            i += word.length
            return v
        }

        private fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++
            ws()
            if (s[i] == '}') return out.also { i++ }
            while (true) {
                ws()
                val k = str()
                ws()
                check(s[i++] == ':') { "expected ':' at ${i - 1}" }
                out[k] = value()
                ws()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> error("expected ',' or '}' at ${i - 1}")
                }
            }
        }

        private fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++
            ws()
            if (s[i] == ']') return out.also { i++ }
            while (true) {
                out += value()
                ws()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> error("expected ',' or ']' at ${i - 1}")
                }
            }
        }

        private fun str(): String {
            check(s[i++] == '"') { "expected a string at ${i - 1}" }
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            sb.append(s.substring(i, i + 4).toInt(16).toChar())
                            i += 4
                        }
                        else -> error("bad escape \\$e at ${i - 1}")
                    }
                    else -> sb.append(c)
                }
            }
        }
    }
}
