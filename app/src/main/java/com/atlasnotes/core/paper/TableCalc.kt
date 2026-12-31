package com.atlasnotes.core.paper

import com.atlasnotes.core.calc.Calculator
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.TableBlock
import com.atlasnotes.core.text.TextFlow
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Tables whose columns work themselves out. A column does when its heading defines it with `:=`, as in `E := m v^2/2`;
 * the letters are the headings of the other columns, or values given beside the table (`g = 9,81`). The definition is
 * the heading itself, so nothing hidden is stored and a table without `:=` is never touched.
 */
object TableCalc {

    /** What a cell or heading says: LaTeX when a formula is in it, else plain words. */
    class Text(val source: String, val latex: Boolean)

    /** A cell whose text should now be [text]. */
    class Change(val row: Int, val col: Int, val text: String)

    private class Head(val name: String, val formula: Text?)

    fun changes(grid: List<List<Text>>, beside: List<Text>, comma: Boolean): List<Change> {
        val heads = grid.firstOrNull()?.map(::head) ?: return emptyList()
        if (heads.none { it.formula != null }) return emptyList()
        val given = beside.flatMap(::givenIn).toMap()
        val out = ArrayList<Change>()
        val solved = BooleanArray(heads.size)
        for (r in 1 until grid.size) {
            val values = HashMap(given)
            for ((c, h) in heads.withIndex()) {
                if (h.formula == null) number(grid[r].getOrNull(c))?.let { values[h.name] = it }
            }
            val results = arrayOfNulls<Double>(heads.size)
            // A column may stand on another worked-out one, whichever comes first.
            repeat(heads.count { it.formula != null }) {
                for ((c, h) in heads.withIndex()) {
                    if (h.formula == null || results[c] != null) continue
                    val x = evaluate(h.formula, values)?.takeIf { it.isFinite() } ?: continue
                    results[c] = x
                    solved[c] = true
                    values[h.name] = x
                }
            }
            for ((c, h) in heads.withIndex()) {
                if (h.formula == null) continue
                val text = results[c]?.let { write(it, comma) }.orEmpty()
                if (grid[r].getOrNull(c)?.source.orEmpty().trim() != text) out += Change(r, c, text)
            }
        }
        // A definition that never came out may only be half written: what its column holds stays.
        return out.filter { solved[it.col] }
    }

    /** The changes [block] of [flow] needs, its cells read as text. */
    fun changes(flow: TextFlow, block: TableBlock, comma: Boolean): List<Change> {
        val paras = flow.paragraphs
        val grid = block.grid(paras).map { row -> row.map { cell -> textOf(cell) } }
        if (grid.firstOrNull()?.none { DEFINES in it.source } != false) return emptyList()
        val beside = (block.first - NEAR until block.first).plus(block.last + 1..block.last + NEAR)
            .mapNotNull { paras.getOrNull(it) }.filter { it.table == null }
            .flatMap { p -> p.runs.map { Text(it.text, it.style.math) } }
        return changes(grid, beside, comma)
    }

    fun textOf(cell: List<Paragraph>): Text {
        val runs = cell.flatMap { it.runs }
        val math = runs.firstOrNull { it.style.math && (DEFINES in it.text || runs.none { r -> DEFINES in r.text }) }
        return if (math != null) Text(math.text, true) else Text(runs.joinToString("") { it.text }, false)
    }

    private fun head(t: Text): Head {
        val source = t.source.replace(UNIT, "").trim()
        val at = source.indexOf(DEFINES)
        val name = Symbols.normal(if (at < 0) source else source.substring(0, at))
        return Head(name, if (at < 0) null else Text(source.substring(at + DEFINES.length), t.latex))
    }

    private fun givenIn(t: Text): List<Pair<String, Double>> = (if (t.latex) GIVEN_LATEX else GIVEN).findAll(t.source).mapNotNull { m ->
        Calculator.value(m.groupValues[2])?.let { Symbols.normal(m.groupValues[1]) to it }
    }.toList()

    private fun number(t: Text?): Double? = t?.source?.takeIf { it.isNotBlank() }?.let(Calculator::value)

    private fun evaluate(f: Text, values: Map<String, Double>): Double? {
        if (f.latex) return Symbols.value(f.source, values)
        // Plain headings may be whole words: price := cost * 1,21.
        val names = values.keys.filter { it.isNotEmpty() }.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        if (names.isEmpty()) return Calculator.value(f.source)
        return Calculator.value(Regex("""(?<![\p{L}\d_])($names)(?![\p{L}\d_])""").replace(f.source) { "(${BigDecimal(values.getValue(it.value)).toPlainString()})" })
    }

    /** Four figures, or two decimals from a thousand up, where four would drop units. */
    internal fun write(x: Double, comma: Boolean): String {
        if (x == 0.0) return "0"
        val d = BigDecimal(x)
        val r = if (abs(x) >= 1000) d.setScale(2, RoundingMode.HALF_UP) else d.round(MathContext(4, RoundingMode.HALF_UP))
        return Calculator.write(r.toDouble(), comma, money = false)
    }

    const val DEFINES = ":="
    private const val NEAR = 2
    private val UNIT = Regex("""\s+\([^()=+*]*\)\s*$""")
    private val GIVEN = Regex("""([\p{L}][\p{L}\d_]*)\s*=\s*([-−]?\d+(?:[.,]\d+)?)(?![\d.,]*\s*[*/+^])""")
    private val GIVEN_LATEX = Regex("""^\s*([^=:]+?)\s*=\s*([-−]?\d+(?:(?:[.,]|\{,\})\d+)?)""")
}
