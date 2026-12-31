package com.atlasnotes.core.paper

import com.atlasnotes.core.history.Command
import com.atlasnotes.core.text.CellIndex
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.FlowEditor
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TableBlock
import com.atlasnotes.core.text.TableStyle
import com.atlasnotes.core.text.TextFlow

/** What the letters of a note mean: written in one of its own tables, so it can be read and edited like any other. */
object SymbolTable {
    class Entry(val meaning: String, val unit: String)

    /** A symbol, what was written of it, and the numbered things it comes in. */
    class Row(val name: String, val entry: Entry?, val places: List<Part>)

    private val HEADS = setOf("símbolo", "simbolo", "symbol", "符号")

    fun blockOf(flow: TextFlow): TableBlock? = CellIndex(flow.paragraphs).tables.firstOrNull { b ->
        b.cols >= 3 && flow.paragraphs[b.cellFirstPara(0, 0)].plainText().trim().lowercase() in HEADS
    }

    fun entries(flow: TextFlow): Map<String, Entry> {
        val grid = blockOf(flow)?.grid(flow.paragraphs) ?: return emptyMap()
        fun words(r: Int, c: Int) = grid[r].getOrNull(c).orEmpty().joinToString(" ") { it.plainText() }.trim()
        return (1 until grid.size).associate { r -> Symbols.normal(words(r, 0)) to Entry(words(r, 1), words(r, 2)) } - ""
    }

    /** Writes what [name] means, in a table made at the end of the note the first time. Applied already. */
    fun define(flow: TextFlow, name: String, meaning: String, unit: String, heads: List<String>): Command? {
        fun cell(t: FlowTable, text: String, math: Boolean = false) =
            Paragraph(if (text.isEmpty()) mutableListOf() else mutableListOf(Run(text, if (math) Paper.MATH else CharStyle.DEFAULT)), table = t, cellStart = true)
        val block = blockOf(flow)
        if (block == null) {
            val t = FlowTable(listOf(0.24, 0.52, 0.24), style = TableStyle(headerRow = true))
            val table = heads.map { cell(t, it) } + cell(t, name, math = true) + cell(t, meaning) + cell(t, unit)
            return FlowEditor(flow).insertParagraphs(flow.paragraphs.size, listOf(Paragraph()) + table + Paragraph())
        }
        val rows = block.grid(flow.paragraphs).map { row -> row.map { it.toList() }.toMutableList() }.toMutableList()
        val row = rows.drop(1).firstOrNull { r -> Symbols.normal(r[0].joinToString(" ") { it.plainText() }.trim()) == name }
            ?: MutableList(block.cols) { c -> listOf(cell(block.table, if (c == 0) name else "", math = c == 0)) }.also(rows::add)
        // A cell that says the same is left as it was written, its formulas too.
        for ((c, text) in listOf(1 to meaning, 2 to unit)) if (row[c].joinToString(" ") { it.plainText() }.trim() != text) row[c] = listOf(cell(block.table, text))
        return FlowEditor(flow).replaceParagraphs(block.first, block.last - block.first + 1, rows.flatten().flatten())
    }

    fun rows(flow: TextFlow): List<Row> {
        val own = blockOf(flow)
        val entries = entries(flow)
        val numbering = Numbering.of(flow)
        val cells = CellIndex(flow.paragraphs)
        val places = LinkedHashMap<String, LinkedHashSet<Part>>()
        for ((i, p) in flow.paragraphs.withIndex()) {
            if (own != null && i in own) continue
            for ((r, run) in p.runs.withIndex()) {
                if (!run.style.math) continue
                val equation = numbering.parts.firstOrNull { it.para == i && it.run == r }
                // A symbol in a table is found by the table's caption, over or under it.
                val table = cells.blockAt(i)?.let { b -> numbering.parts.firstOrNull { it.kind == PartKind.TABLE && (it.para == b.first - 1 || it.para == b.last + 1) } }
                for (name in Symbols.names(run.text)) places.getOrPut(name) { LinkedHashSet() }.also { set -> (equation ?: table)?.let(set::add) }
            }
        }
        return (places.keys + entries.keys).map { Row(it, entries[it], places[it].orEmpty().toList()) }
    }
}
