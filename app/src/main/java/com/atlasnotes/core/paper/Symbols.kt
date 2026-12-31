package com.atlasnotes.core.paper

import com.atlasnotes.core.calc.Calculator
import java.math.BigDecimal

/** One place the symbol [name] stands in a formula: [start] to [end] of its LaTeX. */
class SymbolUse(val name: String, val start: Int, val end: Int)

/** The letters a formula stands on: `x`, `K_m`, `\vec{F}` or `[\mathrm{S}]`, each with its subscript. */
object Symbols {

    fun of(latex: String): List<SymbolUse> = Scan(latex).all()

    /** The names in [latex], each once, in the order they first come. */
    fun names(latex: String): Set<String> = of(Shortcuts.expand(latex)).mapTo(LinkedHashSet()) { it.name }

    /** [name] as this file writes it, so `K_{m}` and `K_m` are one symbol. */
    fun normal(name: String): String = name.filterNot { it.isWhitespace() }.replace(Regex("""_\{(\w)\}"""), "_$1")

    /** What [source] comes to with each symbol at its value; null when it cannot be worked out. */
    fun value(source: String, values: Map<String, Double>): Double? {
        val latex = Shortcuts.expand(source)
        val out = StringBuilder()
        var at = 0
        for (use in of(latex)) {
            val v = values[use.name] ?: return null
            // In brackets of its own, so 2x never reads as one number nor a power as part of another.
            out.append(latex, at, use.start).append("{(").append(BigDecimal(v).toPlainString()).append(")}")
            at = use.end
        }
        return Calculator.value(out.append(latex, at, latex.length).toString())
    }

    private class Scan(private val s: String) {
        private val out = ArrayList<SymbolUse>()
        private val derives = "\\int" in s || Regex("""\\[dt]?frac\{\s*(\\mathrm\{)?d""").containsMatchIn(s)
        private var i = 0

        fun all(): List<SymbolUse> {
            while (i < s.length) step()
            return out
        }

        private fun step() {
            val start = i
            val c = s[i]
            when {
                c == '\\' -> {
                    val name = command()
                    when {
                        name in SKIPPED -> skipGroup()
                        name in GREEK -> finish(start)
                        name in DRESSED && s.getOrNull(skipSpace(i)) == '{' -> {
                            i = skipSpace(i)
                            val inside = group()
                            val word = inside.trim('{', '}').trim()
                            // An upright d is the d of a derivative; an upright word is a function's name.
                            if (word.isNotEmpty() && word != "d" && word.lowercase() !in FUNCTIONS) finish(start)
                        }
                        name in DRESSED && i < s.length -> { i = skipSpace(i) + 1; finish(start) }
                    }
                }
                c.isLetter() -> {
                    i++
                    val next = skipSpace(i)
                    val base = c == 'e' && s.getOrNull(next) == '^'
                    val differential = derives && c == 'd' && s.getOrNull(next)?.let { it.isLetter() || it == '\\' || it == '^' } == true &&
                        s.getOrNull(start - 1)?.isLetterOrDigit() != true
                    if (!base && !differential) finish(start)
                }
                else -> i++
            }
        }

        /** Takes the primes and the subscript behind the base that began at [start], and keeps the symbol. */
        private fun finish(start: Int) {
            subscript()
            // A concentration, [S], is one symbol; the degree of a root is not one.
            val bracketed = s.getOrNull(start - 1) == '[' && s.getOrNull(i) == ']' && !s.substring(0, start - 1).endsWith("\\sqrt")
            if (bracketed) { i++; subscript() }
            val from = if (bracketed) start - 1 else start
            out += SymbolUse(normal(s.substring(from, i)), from, i)
        }

        private fun subscript() {
            while (s.getOrNull(i) == '\'') i++
            val sub = skipSpace(i)
            if (s.getOrNull(sub) == '_') {
                i = skipSpace(sub + 1)
                when (s.getOrNull(i)) {
                    null -> Unit
                    '{' -> group()
                    '\\' -> { command(); if (s.getOrNull(i) == '{') group() }
                    else -> i++
                }
            }
        }

        private fun command(): String {
            val from = ++i
            while (i < s.length && (s[i] in 'a'..'z' || s[i] in 'A'..'Z')) i++
            if (i == from && i < s.length) i++
            return s.substring(from, i)
        }

        private fun skipSpace(from: Int): Int { var k = from; while (k < s.length && s[k].isWhitespace()) k++; return k }

        /** The braces that open at [i], taken whole. */
        private fun group(): String {
            val from = i
            var depth = 0
            while (i < s.length) {
                when (s[i++]) {
                    '\\' -> if (i < s.length) i++
                    '{' -> depth++
                    '}' -> if (--depth == 0) break
                }
            }
            return s.substring(from, i)
        }

        private fun skipGroup() {
            if (s.getOrNull(i) == '*') i++
            val at = skipSpace(i)
            if (s.getOrNull(at) == '{') { i = at; group() }
        }
    }

    private val SKIPPED = setOf("label", "tag", "ref", "eqref", "ce", "text", "textbf", "textit", "mbox", "begin", "end", "operatorname", "color", "hspace")
    private val DRESSED = setOf("vec", "hat", "bar", "dot", "ddot", "tilde", "overline", "mathrm", "mathbf", "mathit", "mathcal", "mathbb", "boldsymbol")
    private val GREEK = ("alpha beta gamma delta epsilon varepsilon zeta eta theta vartheta iota kappa lambda mu nu xi rho sigma tau upsilon phi varphi " +
        "chi psi omega Gamma Delta Theta Lambda Xi Sigma Upsilon Phi Psi Omega ell hbar").split(' ').toSet()
    private val FUNCTIONS = setOf("sin", "sen", "cos", "tan", "tg", "ln", "log", "exp", "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "max", "min", "lim")
}
