package com.atlasnotes.core.paper

import kotlin.math.abs

/**
 * Tries the two sides of each line of a derivation with several values. It finds slips and proves nothing: a line that
 * holds for every value tried is only very likely right.
 */
object Steps {
    /** The displayed formulas of [flow], those with no words between them together: words begin another working-out. */
    fun groups(flow: com.atlasnotes.core.text.TextFlow): List<List<String>> {
        val groups = ArrayList<ArrayList<String>>()
        var open = false
        for (p in flow.paragraphs) {
            if (p.plainText().isBlank()) continue
            val formulas = p.runs.filter { it.style.math && it.style.mathDisplay }
            val alone = formulas.isNotEmpty() && p.runs.all { it.style.math || it.text.isBlank() }
            if (formulas.isNotEmpty() && p.table == null) {
                if (!open || !alone) groups += ArrayList<String>()
                groups.last() += formulas.map { it.text }
            }
            open = alone
        }
        return groups
    }

    enum class State {
        /** Both sides came to the same with every value tried. */
        HOLDS,
        WRONG,

        /** A definition, an equation to solve, or something that cannot be worked out with numbers. */
        UNTRIED,
    }

    /** Values that tell two sides apart, and what each side came to with them. */
    class Clash(val values: Map<String, Double>, val left: Double, val right: Double)

    class Step(val latex: String, val state: State, val clash: Clash? = null)

    /** The lines of [formulas], which follow one another with no words between. One [Step] list per formula. */
    fun check(formulas: List<String>): List<List<Step>> {
        var head = ""
        var sofar: String? = null
        return formulas.map { formula ->
            lines(formula).map { line ->
                val sides = sides(line)
                val first = sides?.firstOrNull()?.trim().orEmpty()
                if (sides == null || sides.size < 2) {
                    sofar = null
                    head = ""
                    return@map Step(line, State.UNTRIED)
                }
                if (first.isNotEmpty() && Symbols.normal(first) != head) {
                    head = Symbols.normal(first)
                    sofar = null
                }
                val rest = sides.drop(1).filter { it.isNotBlank() }
                val from = sofar
                val tries = ArrayList<Pair<State, Clash?>>()
                if (from != null) rest.firstOrNull()?.let { tries += compare(from, it, same = true) }
                else if (first.isNotEmpty()) rest.firstOrNull()?.let { tries += compare(first, it, same = false) }
                rest.zipWithNext { a, b -> tries += compare(a, b, same = true) }
                val wrong = tries.firstOrNull { it.first == State.WRONG }
                // The next line is held against the last one that was right.
                if (wrong == null) sofar = rest.lastOrNull() ?: sofar
                when {
                    wrong != null -> Step(line, State.WRONG, wrong.second)
                    tries.any { it.first == State.HOLDS } -> Step(line, State.HOLDS)
                    else -> Step(line, State.UNTRIED)
                }
            }
        }
    }

    /** With [same], both are said to equal one thing, so they must agree; else [a] may be what [b] defines. */
    private fun compare(a: String, b: String, same: Boolean): Pair<State, Clash?> {
        val left = Symbols.names(a)
        val right = Symbols.names(b)
        val names = (left + right).toList()
        val slack = if (names.isEmpty()) ROUNDED else EXACT
        var tried = 0
        var clash: Clash? = null
        for (set in 0 until if (names.isEmpty()) 1 else SETS) {
            val values = names.withIndex().associate { (i, n) -> n to VALUES[(i * 3 + set * 5) % VALUES.size] * if (set < SETS - 2) 1.0 else 0.1 }
            val x = Symbols.value(a, values) ?: return State.UNTRIED to null
            val y = Symbols.value(b, values) ?: return State.UNTRIED to null
            if (!x.isFinite() || !y.isFinite()) continue
            tried++
            if (clash == null && abs(x - y) > slack * maxOf(1.0, abs(x), abs(y))) clash = Clash(values, x, y)
        }
        if (tried < if (names.isEmpty()) 1 else 2) return State.UNTRIED to null
        if (clash == null) return State.HOLDS to null
        val comparable = if (same) left.isEmpty() == right.isEmpty() else left == right
        return if (comparable) State.WRONG to clash else State.UNTRIED to null
    }

    /** [formula] line by line, without its environment, its alignment marks or its label. */
    internal fun lines(formula: String): List<String> = formula
        .replace(Regex("""\\(begin|end)\{(aligned|align\*?|gathered|gather\*?|split|equation\*?)\}|\\(label|tag)\{[^{}]*\}|\\(notag|nonumber)"""), "")
        .split(Regex("""\\\\(\[[^\]]*])?|\\(?:Rightarrow|implies|Leftrightarrow|iff)(?![a-zA-Z])"""))
        .map { it.replace("&", "").trim() }.filter { it.isNotEmpty() }

    /** What stands between the equals signs of [line]; null when it says something other than an equality. */
    private fun sides(line: String): List<String>? {
        val s = line.replace(Regex("""\\(approx|simeq|equiv)(?![a-zA-Z])"""), "=")
        if (OTHER.containsMatchIn(s)) return null
        val out = ArrayList<String>()
        var depth = 0
        var from = 0
        for ((i, c) in s.withIndex()) when (c) {
            '{' -> depth++
            '}' -> depth--
            '=' -> if (depth == 0) { out += s.substring(from, i); from = i + 1 }
        }
        return out + s.substring(from)
    }

    private val OTHER = Regex("""[<>]|:=|\\(leq?|geq?|neq?|sim|propto|to|rightarrow|in|ce|pm|mp)(?![a-zA-Z])""")
    private val VALUES = doubleArrayOf(2.0, 3.0, 5.0, 7.0, 0.5, 4.0, 1.5, 6.0, 9.0, 8.0, 2.5, 11.0, 1.2)
    private const val SETS = 5
    private const val EXACT = 1e-9

    /** Between plain numbers the answer is usually rounded: 10/3 = 3,33. */
    private const val ROUNDED = 5e-3
}
