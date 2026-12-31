package com.atlasnotes.core.paper

import com.atlasnotes.core.history.Command
import com.atlasnotes.core.history.CompositeCommand
import com.atlasnotes.core.text.CellIndex
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.FlowEditor
import com.atlasnotes.core.text.FlowPos
import com.atlasnotes.core.text.FlowRange
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow

/** What moves as one in a note: paragraphs [first] to [last], a table with its caption or a whole piece of code. */
class PaperBlock(val first: Int, val last: Int)

object Paper {

    fun blocks(flow: TextFlow): List<PaperBlock> {
        val paras = flow.paragraphs
        val cells = CellIndex(paras)
        val out = ArrayList<PaperBlock>()
        var i = 0
        while (i < paras.size) {
            val p = paras[i]
            val start = i
            if (p.table != null) {
                i = (cells.blockAt(i)?.last ?: i) + 1
            } else if (p.codeLang != null) {
                while (i < paras.size && paras[i].codeLang != null) i++
            } else if (p.quote != null) {
                while (i < paras.size && paras[i].quote === p.quote) i++
            } else {
                i++
                if (p.length == 0 && !p.rule) continue
                // A caption goes with the table under it.
                if (Numbering.named(p)?.first == PartKind.TABLE && paras.getOrNull(i)?.table != null) i = (cells.blockAt(i)?.last ?: i) + 1
            }
            // Or with the one over it.
            val under = paras.getOrNull(i)
            if (p.table != null && under != null && Numbering.named(under)?.first == PartKind.TABLE && paras.getOrNull(i + 1)?.table == null) i++
            out += PaperBlock(start, i - 1)
        }
        return out
    }

    /** Swaps the block that starts at [first] with the one before it, or after it when [down]; null when there is none. Applied already. */
    fun move(flow: TextFlow, first: Int, down: Boolean): Command? {
        val blocks = blocks(flow)
        val at = blocks.indexOfFirst { it.first == first }
        val a = blocks.getOrNull(if (down) at else at - 1).takeIf { at >= 0 } ?: return null
        val b = blocks.getOrNull(if (down) at + 1 else at) ?: return null
        val paras = flow.paragraphs
        val next = ArrayList<Paragraph>()
        next += paras.subList(b.first, b.last + 1)
        next += paras.subList(a.last + 1, b.first)
        next += paras.subList(a.first, a.last + 1)
        // The text always goes on after a table, or the caret could not leave it.
        val after = paras.getOrNull(b.last + 1)
        if (next.last().table != null && (after == null || after.table != null)) next += Paragraph()
        val before = paras.getOrNull(a.first - 1)
        if (next.first().table != null && before?.table != null) next.add(0, Paragraph())
        return FlowEditor(flow).replaceParagraphs(a.first, b.last - a.first + 1, next)
    }

    /** Takes the block that starts at [first] out of the note. Applied already. */
    fun remove(flow: TextFlow, first: Int): Command? {
        val b = blocks(flow).firstOrNull { it.first == first } ?: return null
        return FlowEditor(flow).replaceParagraphs(b.first, b.last - b.first + 1, emptyList())
    }

    /** "[word] 2.1. [text]": the number is a formula that only holds [label], counted each time the note is drawn. */
    fun named(word: String, label: String, text: String): Paragraph = Paragraph(
        mutableListOf(Run("$word ", CharStyle(bold = true)), Run("\\label{$label}", MATH), Run(". ", CharStyle(bold = true)), Run(text)),
    )

    /** A formula on a line of its own. */
    fun display(latex: String): Paragraph = Paragraph(mutableListOf(Run(latex, MATH.copy(mathDisplay = true))))

    /** [text] in [language] as LaTeX writes code: what a picture of it on a board carries, to be found, set out and exported. */
    fun codeSource(text: String, language: String): String = "$CODE_OPEN[language=$language]\n$text\n$CODE_CLOSE"

    /** The code [latex] carries, line by line; null when it is a formula. */
    fun codeOf(latex: String): List<Paragraph>? {
        if (!latex.startsWith(CODE_OPEN) || !latex.endsWith("\n$CODE_CLOSE") || '\n' !in latex.dropLast(CODE_CLOSE.length + 1)) return null
        val language = latex.substringBefore('\n').substringAfter("[language=", "").removeSuffix("]")
        return codeLines(latex.substringAfter('\n').removeSuffix("\n$CODE_CLOSE"), language)
    }

    fun codeLines(text: String, language: String): List<Paragraph> =
        text.split('\n').map { Paragraph(if (it.isEmpty()) mutableListOf() else mutableListOf(Run(it)), codeLang = language) }

    /** Where a block asked for at [at] goes: never into a cell but behind its table. The blocks, with a blank line off the table above. */
    fun placeBlocks(flow: TextFlow, at: FlowRange, blocks: List<Paragraph>): Pair<FlowRange, List<Paragraph>> {
        val paras = flow.paragraphs
        val end = at.normalized().end.para
        val table = if (paras.getOrNull(end)?.table != null) CellIndex(paras).blockAt(end) else null
        val to = if (table != null && table.last + 1 < paras.size) FlowRange.caret(FlowPos(table.last + 1, 0)) else at
        val first = to.normalized().start.para
        val under = paras.getOrNull(first)?.length == 0 && paras.getOrNull(first - 1)?.table != null
        return to to if (under) listOf(Paragraph()) + blocks else blocks
    }

    private const val CODE_OPEN = "\\begin{lstlisting}"
    private const val CODE_CLOSE = "\\end{lstlisting}"

    /** What a named paragraph says behind its word and number. */
    fun words(p: Paragraph): String {
        val label = Numbering.named(p)?.second ?: return p.plainText()
        return p.runs.drop(p.runs.indexOf(label) + 1).joinToString("") { it.text }.trimStart('.', ':', ' ')
    }

    /** Gives [part] a label when it has none; the edit, already applied, goes to [into]. */
    fun labelled(flow: TextFlow, part: Part, into: MutableList<Command>): String {
        part.label?.let { return it }
        val label = Numbering.of(flow).freeLabel(part.kind)
        val style = if (part.run < 0) MATH else flow.paragraphs[part.para].runs[part.run].style
        FlowEditor(flow).insertText(FlowPos(part.para, labelAt(flow, part)), (if (part.run < 0) "" else " ") + "\\label{$label}", style).first?.let(into::add)
        return label
    }

    /** Where a label of [part] goes: behind its formula, or at the end of its heading. */
    private fun labelAt(flow: TextFlow, part: Part): Int = flow.paragraphs[part.para].let { p -> if (part.run < 0) p.length else p.runs.take(part.run + 1).sumOf { it.text.length } }

    fun reference(kind: PartKind, label: String) = if (kind == PartKind.EQUATION) "\\eqref{$label}" else "\\ref{$label}"

    /** Puts a reference to [part] at [at]; what was done, and where the caret goes. Applied already. */
    fun citeAt(flow: TextFlow, part: Part, at: FlowPos): Pair<Command, FlowPos> {
        val done = ArrayList<Command>()
        val from = labelAt(flow, part)
        val before = flow.paragraphs[part.para].length
        val label = labelled(flow, part, done)
        // The label went in ahead of the caret, or at it.
        val pushed = if (at.para == part.para && at.offset >= from) flow.paragraphs[part.para].length - before else 0
        val (cmd, caret) = FlowEditor(flow).insertText(FlowPos(at.para, at.offset + pushed), reference(part.kind, label), MATH)
        cmd?.let(done::add)
        return CompositeCommand(done) to caret
    }

    /** Cites the block that starts at [source] in paragraph [target], before its full stop as one does; null when it has no number. */
    fun cite(flow: TextFlow, source: Int, target: Int): Command? {
        val block = blocks(flow).firstOrNull { it.first == source } ?: return null
        val part = Numbering.of(flow).parts.firstOrNull { it.para in block.first..block.last } ?: return null
        val said = flow.paragraphs[target].plainText().trimEnd()
        val end = if (said.endsWith('.')) said.length - 1 else said.length
        val space = FlowEditor(flow).insertText(FlowPos(target, end), " ", CharStyle.DEFAULT).first
        return CompositeCommand(listOfNotNull(space, citeAt(flow, part, FlowPos(target, end + 1)).first))
    }

    val MATH = CharStyle(math = true)
}
