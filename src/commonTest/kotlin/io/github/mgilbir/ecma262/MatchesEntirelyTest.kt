package io.github.mgilbir.ecma262

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [RegExp.matchesEntirely], the whole-value check.
 *
 * Its contract is that it behaves exactly as `(?:source)(?![\s\S])` with `y`,
 * from index 0 — the form any engine with lookahead can run, so a value is
 * accepted or rejected the same way everywhere. The table below was produced
 * by node evaluating precisely that expression; the corpus test then holds the
 * engine's own two routes to the answer to each other across every recorded
 * case.
 */
class MatchesEntirelyTest {

    private class Row(val pattern: String, val flags: String, val input: String, val expected: Boolean)

    /**
     * node v26: `new RegExp("(?:" + p + ")(?![\\s\\S])", f.replace(/[gy]/g, "") + "y").test(s)`.
     *
     * The first rows are the reason this exists rather than a `^…$` wrapper or
     * a check on exec's match: `/a|ab/` matches all of `"ab"` although exec
     * finds `"a"`, and under `m` a line break is not the end of the input.
     */
    private val rows = listOf(
        Row("a|ab", "", "ab", true),
        Row("a|ab", "", "a", true),
        Row("a|ab", "", "abc", false),
        Row("ab|a", "", "a", true),
        Row("a", "m", "a\nb", false),
        Row("^a\$", "m", "a\nb", false),
        Row("^a\$", "m", "a", true),
        Row("a\$", "m", "b\na", false),
        Row("", "", "", true),
        Row("", "", "x", false),
        Row("a*", "", "", true),
        Row("a*", "", "aaa", true),
        Row("a*", "", "aab", false),
        Row("\\d+", "", "123", true),
        Row("\\d+", "", "12a", false),
        Row("\\d+", "", " 12", false),
        Row("(?=abc)a", "", "a", false),
        Row("a(?=b)", "", "a", false),
        Row("a(?!b)", "", "a", true),
        Row("(?<=a)b|ab", "", "ab", true),
        Row(".", "", "\uD83D\uDE00", false),
        Row(".", "u", "\uD83D\uDE00", true),
        Row("..", "", "\uD83D\uDE00", true),
        Row("a", "g", "a", true),
        Row("a", "y", "a", true),
        Row("a", "gy", "ba", false),
        Row("b", "y", "ab", false),
        Row("A", "i", "a", true),
        Row("(a)\\1", "", "aa", true),
        Row("(?<x>a)\\k<x>", "", "aa", true),
        Row("[\\s\\S]*", "s", "a\nb", true),
        Row(".*", "", "a\nb", false),
        Row(".*", "s", "a\nb", true),
        Row("\\p{L}+", "v", "h\u00E9llo", true),
        Row("[\\p{L}--[a-z]]+", "v", "\u00C0\u00C9", true),
        Row("[\\p{L}--[a-z]]+", "v", "\u00C0a", false),
        Row("a+?", "", "aaa", true),
        Row("(a|ab)(c|bcd)", "", "abcd", true),
        Row("x*\$", "m", "x\n", false),
    )

    @Test
    fun agreesWithNodeOnTheDocumentedExpression() {
        val wrong = rows.filter { RegExp.compile(it.pattern, it.flags).matchesEntirely(it.input) != it.expected }
        assertTrue(
            wrong.isEmpty(),
            wrong.joinToString("\n") { "/${it.pattern}/${it.flags} on ${it.input}: expected ${it.expected}" },
        )
    }

    @Test
    fun agreesWithTheWrappedPatternAcrossTheCorpus() {
        var compared = 0
        val wrong = mutableListOf<String>()
        for (c in DiffFixture.all()) {
            val input = c.input ?: continue
            if (c.index == DiffFixture.SYNTAX_ERROR) continue
            val re = RegExp.compile(c.pattern, c.flags)
            val flags = Flags.parse(c.flags) - Flags.GLOBAL + Flags.STICKY
            val wrapped = RegExp.compile("(?:" + c.pattern + ")(?![\\s\\S])", flags)
            val viaWrapper = try {
                wrapped.exec(input) != null
            } catch (_: RegExpStepLimitError) {
                continue
            }
            val direct = try {
                re.matchesEntirely(input)
            } catch (_: RegExpStepLimitError) {
                continue
            }
            compared++
            if (direct != viaWrapper) wrong += "$c: matchesEntirely=$direct, wrapped=$viaWrapper"
        }
        // Non-vacuity: the corpus holds tens of thousands of matchable cases.
        assertTrue(compared > 20_000, "only $compared cases compared")
        assertTrue(wrong.isEmpty(), "${wrong.size} disagreements:\n" + wrong.take(20).joinToString("\n"))
    }

    @Test
    fun leavesLastIndexAlone() {
        val re = RegExp.compile("a+", "g")
        re.lastIndex = 2
        assertTrue(re.matchesEntirely("aaa"))
        assertEquals(2, re.lastIndex)
    }

    @Test
    fun honoursTheStepBudget() {
        val re = RegExp.compile("(a+)+b")
        re.maxSteps = 10_000
        assertFailsWith<RegExpStepLimitError> { re.matchesEntirely("a".repeat(40)) }
    }
}
