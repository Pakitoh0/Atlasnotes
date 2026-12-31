package com.atlasnotes.core.calc

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.pow

/**
 * Works out an expression as it is written by hand or typed: LaTeX or plain, a comma or a point for decimals, products
 * left unsaid. Angles are in radians unless marked °. It has no variables: anything it does not know makes it give up.
 */
object Calculator {

    /** [reading] is the expression as understood, for the reader to check; [value] what it comes to, written out. */
    class Result(val reading: String, val value: String)

    /** Null when [source] is not an expression with an answer. [comma] writes the answer with a decimal comma. */
    fun evaluate(source: String, comma: Boolean = true): Result? = runCatching {
        var text = plain(source).trimEnd('=', '?')
        val money = CURRENCY.firstOrNull { it in text }
        if (money != null) text = text.replace(money.toString(), "")
        val parser = Parser(text)
        val x = parser.whole()
        // A lone number has nothing to work out.
        if (!x.isFinite() || !parser.worked) return null
        Result(text, write(x, comma, money != null) + (money?.let { " $it" } ?: ""))
    }.getOrNull()

    /** What [source] comes to as a number, a lone one included; null when it has no answer. */
    fun value(source: String): Double? = runCatching { Parser(plain(source)).whole() }.getOrNull()

    /** [source] without its LaTeX, as [Parser] reads it. */
    internal fun plain(source: String): String {
        var s = source.trim().trim('$').replace("{,}", ",").replace("\\$", "$").replace("\\%", "%")
        s = s.replace(SPACING, "").replace(Regex("""\\(text|mathrm|operatorname|mathbf)(?![a-zA-Z])\*?"""), "")
        s = Regex("""\^\{?\\circ\}?""").replace(s, "°")
        for ((from, to) in SYMBOLS) s = Regex("$from(?![a-zA-Z])").replace(s, to)
        s = Regex("""\\([a-zA-Z]+)""").replace(s) { m -> if (m.groupValues[1] in STRUCTURE) m.value else m.groupValues[1] }
        return Unwrap(s.filterNot { it.isWhitespace() || it == '\u00A0' }).all()
    }

    internal fun write(x: Double, comma: Boolean, money: Boolean): String {
        if (x == 0.0) return "0"
        var d = BigDecimal(x).round(MathContext(10, RoundingMode.HALF_UP))
        if (money) d = BigDecimal(x).round(MathContext(14, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP)
        val size = abs(x)
        val text = if (!money && (size >= 1e12 || size < 1e-6)) {
            val exp = d.precision() - d.scale() - 1
            "${d.movePointLeft(exp).stripTrailingZeros().toPlainString()}·10^$exp"
        } else {
            if (!money || d.stripTrailingZeros().scale() <= 0) d = d.stripTrailingZeros()
            d.toPlainString()
        }
        return (if (comma) text.replace('.', ',') else text).replace('-', '−')
    }

    private const val CURRENCY = "€$£"
    private val STRUCTURE = setOf("frac", "dfrac", "tfrac", "sqrt")
    private val SPACING = Regex("""\\(left|right|displaystyle|quad|qquad|big|Big|bigl|bigr|limits)(?![a-zA-Z])|\\[,;:! ]""")
    private val SYMBOLS = listOf(
        """\\cdot""" to "·", """\\times""" to "×", """\\ast""" to "·", """\\div""" to "÷", """\\pi""" to "π",
        """\\degree""" to "°", """\\euro""" to "€", """\\pounds""" to "£", """\\lvert""" to "|", """\\rvert""" to "|", """\\vert""" to "|",
        """\\lbrack""" to "[", """\\rbrack""" to "]",
    )

    /** Turns what LaTeX groups with braces into brackets, leaving out those round a bare number. */
    private class Unwrap(private val s: String) {
        private var i = 0

        fun all(): String = until(null)

        private fun until(end: Char?): String {
            val out = StringBuilder()
            while (i < s.length && s[i] != end) out.append(piece())
            if (end != null) { require(i < s.length); i++ }
            return out.toString()
        }

        private fun piece(): String {
            for (name in listOf("\\frac", "\\dfrac", "\\tfrac")) if (s.startsWith(name, i)) {
                i += name.length
                val top = argument()
                return "(${bracketed(top)}/${bracketed(argument())})"
            }
            if (s.startsWith("\\sqrt", i)) {
                i += 5
                val degree = if (s.getOrNull(i) == '[') { i++; until(']') } else null
                val inside = argument()
                return if (degree == null) "√($inside)" else "root($degree;$inside)"
            }
            return when (val c = s[i++]) {
                '{' -> until('}').let { if (it.isEmpty()) "" else bracketed(it) }
                '^', '_' -> {
                    val power = argument()
                    // Kept apart from a digit that follows: 2^{2}3 is not 2^23, nor is log_{2} 8 log_28.
                    if (s.getOrNull(i)?.isDigit() == true) "$c($power)" else c + bracketed(power)
                }
                else -> c.toString()
            }
        }

        private fun argument(): String = when {
            s.getOrNull(i) == '{' -> { i++; until('}') }
            s.getOrNull(i)?.isDigit() == true && !latex -> NUMBER.matchAt(s, i)!!.value.also { i += it.length }
            i < s.length && s[i] in "+-−" -> s[i++] + argument()
            else -> { require(i < s.length); piece() }
        }

        private val latex = '\\' in s || '{' in s

        private fun bracketed(x: String): String = if (NUMBER.matches(x) || x.length == 1) x else "($x)"
    }

    private val NUMBER = Regex("""\d+(?:[.,]\d+)*|[.,]\d+""")

    /** Reads a whole expression, top down. */
    private class Parser(private val s: String) {
        private var i = 0
        private var depth = 0

        /** Whether anything was worked out, rather than a number only read. */
        var worked = false
            private set

        fun whole(): Double = sum().also { require(i == s.length) }

        private fun next(chars: String): Char? = s.getOrNull(i)?.takeIf { it in chars }?.also { i++ }

        private fun sum(): Double {
            require(++depth < MAX_DEPTH)
            var x = product()
            while (true) {
                x = when (next("+-−–") ?: break) {
                    '+' -> x + product()
                    else -> x - product()
                }
                worked = true
            }
            depth--
            return x
        }

        private fun product(): Double {
            var x = signed()
            while (true) {
                val op = next("*·×⋅∙/÷:")
                // Nothing between two things multiplies them, though never one number and the next.
                if (op == null && !(i < s.length && (s[i].isLetter() || s[i] in "([√"))) return x
                val y = signed()
                x = if (op != null && op in "/÷:") { require(y != 0.0); x / y } else x * y
                worked = true
            }
        }

        private fun signed(): Double = when (next("+-−–")) {
            null -> power()
            '+' -> signed()
            else -> -signed()
        }

        private fun power(): Double {
            val x = after(atom())
            if (next("^") == null) return x
            worked = true
            return x.pow(signed())
        }

        /** What stands behind a value and changes it. */
        private fun after(first: Double): Double {
            var x = first
            while (true) {
                x = when (next("%!°²³") ?: return x) {
                    '%' -> x / 100
                    '!' -> factorial(x)
                    '°' -> Math.toRadians(x)
                    '²' -> x * x
                    else -> x * x * x
                }
                worked = true
            }
        }

        private fun factorial(x: Double): Double {
            require(x >= 0 && x <= 170 && x == kotlin.math.floor(x))
            return (2..x.toInt()).fold(1.0) { a, n -> a * n }
        }

        private fun atom(): Double {
            NUMBER.matchAt(s, i)?.let { i += it.value.length; return number(it.value) }
            when (next("([|√π")) {
                '(' -> return sum().also { require(next(")") != null) }
                '[' -> return sum().also { require(next("]") != null) }
                '|' -> { worked = true; return abs(sum()).also { require(next("|") != null) } }
                '√' -> { worked = true; return root(atom(), 2.0) }
                'π' -> return Math.PI
            }
            val name = s.drop(i).takeWhile { it.isLetter() && it != 'π' }.lowercase()
            val f = FUNCTIONS.keys.filter { name.startsWith(it) }.maxByOrNull { it.length }
            if (f != null) return function(f)
            if (name.startsWith("pi")) { i += 2; return Math.PI }
            require(name.startsWith("e") && s[i] == 'e')
            i++
            return Math.E
        }

        private fun function(name: String): Double {
            i += name.length
            worked = true
            if (name == "root") {
                require(next("(") != null)
                val degree = sum()
                require(next(";") != null)
                return root(sum(), degree).also { require(next(")") != null) }
            }
            val base = if (name == "log" && next("_") != null) atom() else null
            val inverse = s.startsWith("^(-1)", i) || s.startsWith("^(−1)", i)
            if (inverse) i += 5
            val power = if (!inverse && next("^") != null) atom() else 1.0
            // Without brackets it takes what is written up to the next sign: sin 2π is sin(2π).
            val x = if (i < s.length && s[i] in "([") after(atom()) else argument()
            if (base != null) return (kotlin.math.ln(x) / kotlin.math.ln(base)).pow(power)
            return (if (inverse) FUNCTIONS.getValue(checkNotNull(INVERSE[name])) else FUNCTIONS.getValue(name))(x).pow(power)
        }

        private fun argument(): Double {
            var x = signed()
            while (i < s.length && (s[i] == 'π' || s[i] == '√')) x *= power()
            return x
        }

        private fun root(x: Double, degree: Double): Double {
            require(degree != 0.0)
            if (degree == 2.0) return kotlin.math.sqrt(x)
            if (degree == 3.0) return Math.cbrt(x)
            return if (x < 0 && degree % 2.0 != 0.0 && degree == kotlin.math.floor(degree)) -(-x).pow(1 / degree) else x.pow(1 / degree)
        }

        /** A comma or a point parts the decimals; repeated, or before the other one, it groups thousands. */
        private fun number(t: String): Double {
            val last = t.lastIndexOfAny(charArrayOf('.', ','))
            if (last < 0) return t.toDouble()
            val sep = t[last]
            val groups = t.count { it == sep } > 1
            val whole = if (groups) t else t.substring(0, last)
            val parts = whole.split('.', ',')
            require(parts.size == 1 || parts.drop(1).all { it.length == 3 })
            return (parts.joinToString("") + if (groups) "" else "." + t.substring(last + 1)).toDouble()
        }
    }

    private const val MAX_DEPTH = 60
    private val INVERSE = mapOf("sin" to "arcsin", "sen" to "arcsin", "cos" to "arccos", "tan" to "arctan", "tg" to "arctan")
    private val FUNCTIONS: Map<String, (Double) -> Double> = mapOf(
        "sin" to ::sine, "sen" to ::sine, "cos" to { x -> sine(x + Math.PI / 2) },
        "tan" to ::tangent, "tg" to ::tangent,
        "arcsin" to { x -> kotlin.math.asin(x) }, "arcsen" to { x -> kotlin.math.asin(x) }, "arccos" to { x -> kotlin.math.acos(x) }, "arctan" to { x -> kotlin.math.atan(x) }, "arctg" to { x -> kotlin.math.atan(x) },
        "sinh" to { x -> kotlin.math.sinh(x) }, "cosh" to { x -> kotlin.math.cosh(x) }, "tanh" to { x -> kotlin.math.tanh(x) },
        "ln" to { x -> require(x > 0); kotlin.math.ln(x) }, "log" to { x -> require(x > 0); kotlin.math.log10(x) },
        "exp" to { x -> kotlin.math.exp(x) }, "root" to { x -> x },
    )

    /** What rounding leaves of a zero is a zero: sin π is 0, not 1,2·10^−16. */
    private fun sine(x: Double): Double = kotlin.math.sin(x).let { if (abs(it) < 1e-14 * maxOf(1.0, abs(x))) 0.0 else it }

    private fun tangent(x: Double): Double {
        val c = sine(x + Math.PI / 2)
        require(c != 0.0)
        return sine(x) / c
    }
}
