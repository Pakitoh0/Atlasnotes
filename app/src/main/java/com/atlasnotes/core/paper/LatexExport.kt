package com.atlasnotes.core.paper

import com.atlasnotes.core.text.CellIndex
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.ListKind
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow

/** How a note is set on paper. */
enum class PaperKind { NOTES, ARTICLE, POSTER }

/** A picture that stands behind paragraph [after] (-1: before all) and is saved as [name]. */
class PaperFigure(val name: String, val after: Int)

/** A note as a LaTeX document that compiles by itself: numbers and references are LaTeX's own. */
class LatexExport(private val flow: TextFlow, private val kind: PaperKind, private val figures: List<PaperFigure>, private val babel: String) {
    private val paras = flow.paragraphs
    private val numbering = Numbering.of(flow)
    private val han = paras.any { p -> p.runs.any { r -> r.text.any { it in '\u4e00'..'\u9fff' } } }

    fun write(): String = buildString {
        append(
            when (kind) {
                PaperKind.NOTES -> "\\documentclass[11pt]{article}\n\\usepackage[a4paper,left=2cm,right=6cm,top=2cm,bottom=2cm,marginparwidth=4.5cm]{geometry}\n"
                PaperKind.ARTICLE -> "\\documentclass[10pt]{article}\n\\usepackage[a4paper,margin=2cm]{geometry}\n"
                PaperKind.POSTER -> "\\documentclass[12pt]{article}\n\\usepackage[a4paper,landscape,margin=1.5cm]{geometry}\n"
            },
        )
        // Chinese needs its own fonts, and with them XeLaTeX.
        if (han) append("\\usepackage[UTF8]{ctex}\n") else append("\\usepackage[utf8]{inputenc}\n\\usepackage[T1]{fontenc}\n\\usepackage[$babel]{babel}\n")
        append("\\usepackage{amsmath,amssymb,amsthm}\n\\usepackage{graphicx}\n\\usepackage{booktabs}\n\\usepackage{caption}\n\\usepackage{multicol}\n")
        append("\\usepackage[version=4]{mhchem}\n\\usepackage[normalem]{ulem}\n\\usepackage{hyperref}\n")
        append(Shortcuts.definitions(paras.flatMap { it.runs }.filter { it.style.math }.map { it.text }))
        val used = PartKind.entries.filter { k -> k.statement && numbering.parts.any { it.kind == k } }
        used.forEachIndexed { i, k ->
            val word = tex(paras[numbering.parts.first { it.kind == k }.para].runs.first().text.trim())
            val within = if (numbering.parts.any { it.kind == PartKind.SECTION }) "[section]" else ""
            append(if (i == 0) "\\newtheorem{${env(k)}}{$word}$within\n" else "\\newtheorem{${env(k)}}[${env(used[0])}]{$word}\n")
        }
        val title = paras.getOrNull(numbering.title)
        if (title != null) append("\\title{${inline(title.runs)}}\n\\author{}\n\\date{}\n")
        append("\n\\begin{document}\n")
        if (title != null) append("\\maketitle\n")
        val columns = when (kind) { PaperKind.NOTES -> 1; PaperKind.ARTICLE -> 2; PaperKind.POSTER -> 3 }
        if (columns > 1) append("\\begin{multicols}{$columns}\n")
        append('\n')
        body(this)
        if (columns > 1) append("\\end{multicols}\n")
        append("\\end{document}\n")
    }

    private fun body(out: StringBuilder) {
        val cells = CellIndex(paras)
        figure(out, -1)
        for (block in Paper.blocks(flow)) {
            if (block.first == numbering.title) {
                figure(out, block.first)
                continue
            }
            var i = block.first
            while (i <= block.last) {
                val p = paras[i]
                val from = i
                when {
                    p.table != null -> { val b = cells.blockAt(i)!!; table(out, b.grid(paras), null); i = b.last }
                    p.codeLang != null -> {
                        while (i < block.last) i++
                        out.append("\\begin{verbatim}\n").append((from..i).joinToString("\n") { paras[it].plainText() }).append("\n\\end{verbatim}\n\n")
                    }
                    p.quote != null -> {
                        while (i < block.last) i++
                        val text = (from..i).joinToString("\n\n") { inline(paras[it].runs) }
                        out.append(if (kind == PaperKind.NOTES) "\\marginpar{\\footnotesize $text}\n\n" else "\\begin{quote}\n$text\n\\end{quote}\n\n")
                    }
                    Numbering.named(p)?.first == PartKind.TABLE && paras.getOrNull(i + 1)?.table != null && i < block.last -> {
                        val b = cells.blockAt(i + 1)!!
                        table(out, b.grid(paras), p)
                        i = b.last
                    }
                    else -> paragraph(out, p)
                }
                for (k in from..i) figure(out, k)
                i++
            }
        }
        closeLists(out, 0)
    }

    private val open = ArrayList<String>()

    private fun closeLists(out: StringBuilder, to: Int) {
        while (open.size > to) out.append("\\end{${open.removeAt(open.lastIndex)}}\n").also { if (open.isEmpty()) out.append('\n') }
    }

    private fun paragraph(out: StringBuilder, p: Paragraph) {
        if (p.list != ListKind.NONE) {
            val env = if (p.list == ListKind.ORDERED) "enumerate" else "itemize"
            closeLists(out, p.indent + 1)
            if (open.size == p.indent + 1 && open.last() != env) closeLists(out, p.indent)
            // LaTeX nests four deep at most.
            while (open.size <= p.indent && open.size < 4) { open += env; out.append("\\begin{$env}\n") }
            val box = if (p.list != ListKind.CHECK) "" else if (p.checked) "[$\\boxtimes$]" else "[$\\square$]"
            out.append("\\item$box ").append(inline(p.runs)).append('\n')
            return
        }
        closeLists(out, 0)
        if (p.breakBefore) out.append("\\newpage\n")
        if (p.rule) { out.append("\\medskip\\hrule\\medskip\n\n"); return }
        if (p.headingLevel > 0) {
            val index = paras.indexOf(p)
            val part = numbering.parts.firstOrNull { it.para == index && it.kind == PartKind.SECTION }
            val depth = part?.number?.count { it == '.' } ?: 0
            val command = listOf("section", "subsection", "subsubsection", "paragraph").let { it[depth.coerceAtMost(it.lastIndex)] }
            // A number typed by hand stays as typed.
            val star = if (part != null && p.plainText().trimStart().startsWith(part.number)) "*" else ""
            out.append("\\$command$star{").append(inline(p.runs.filterNot { it.style.math && Numbering.LABEL.matches(it.text.trim()) })).append('}')
            part?.label?.let { out.append("\\label{$it}") }
            out.append("\n\n")
            return
        }
        val named = Numbering.named(p)
        if (named != null) {
            val (what, run) = named
            val rest = p.runs.drop(p.runs.indexOf(run) + 1).map { it.deepCopy() }
            rest.firstOrNull()?.let { it.text = it.text.trimStart('.', ':', ' ') }
            val label = Numbering.LABEL.find(run.text)!!.groupValues[1]
            when (what) {
                PartKind.TABLE, PartKind.FIGURE ->
                    out.append("\\begin{center}\\captionof{${if (what == PartKind.TABLE) "table" else "figure"}}{").append(inline(rest)).append("}\\label{$label}\\end{center}\n\n")
                else -> out.append("\\begin{${env(what)}}\\label{$label}\n").append(inline(rest)).append("\n\\end{${env(what)}}\n\n")
            }
            return
        }
        out.append(inline(p.runs)).append("\n\n")
    }

    private fun table(out: StringBuilder, grid: List<List<List<Paragraph>>>, caption: Paragraph?) {
        closeLists(out, 0)
        out.append("\\begin{center}\n")
        if (caption != null) {
            val run = Numbering.named(caption)!!.second
            val rest = caption.runs.drop(caption.runs.indexOf(run) + 1).map { it.deepCopy() }
            rest.firstOrNull()?.let { it.text = it.text.trimStart('.', ':', ' ') }
            out.append("\\captionof{table}{").append(inline(rest)).append('}').append(run.text.trim()).append('\n')
        }
        out.append("\\begin{tabular}{").append("l".repeat(grid.maxOf { it.size })).append("}\n\\toprule\n")
        grid.forEachIndexed { r, row ->
            out.append(row.joinToString(" & ") { cell -> cell.joinToString(" ") { inline(it.runs, cell = true) } }).append(" \\\\\n")
            if (r == 0) out.append("\\midrule\n")
        }
        out.append("\\bottomrule\n\\end{tabular}\n\\end{center}\n\n")
    }

    private fun figure(out: StringBuilder, after: Int) {
        for (f in figures) if (f.after == after) out.append("\\begin{center}\n\\includegraphics[width=0.9\\linewidth]{${f.name}}\n\\end{center}\n\n")
    }

    private fun inline(runs: List<Run>, cell: Boolean = false): String = buildString {
        for (run in runs) {
            val s = run.style
            if (!s.math) append(styled(tex(run.text), s))
            else if (!s.mathDisplay || cell) append('$').append(Shortcuts.grouped(run.text.trim())).append('$')
            else append(equation(Shortcuts.grouped(run.text.trim())))
        }
    }.trimEnd()

    private fun equation(latex: String): String {
        if (OWN_NUMBERS.containsMatchIn(latex)) return "\n$latex\n"
        val label = Numbering.LABEL.find(latex)?.value.orEmpty()
        val body = latex.replace(Numbering.LABEL, "").trim()
        val inside = if ("\\\\" in body && "\\begin{" !in body) "\\begin{aligned}\n$body\n\\end{aligned}" else body
        return "\n\\begin{equation}$label\n$inside\n\\end{equation}\n"
    }

    private fun styled(text: String, s: CharStyle): String {
        if (text.isBlank()) return text
        var t = text
        if (s.code) t = "\\texttt{$t}"
        if (s.italic) t = "\\textit{$t}"
        if (s.bold) t = "\\textbf{$t}"
        if (s.underline) t = "\\underline{$t}"
        if (s.strike) t = "\\sout{$t}"
        if (s.link != null && s.link.startsWith("http")) t = "\\href{${s.link.replace("%", "\\%").replace("#", "\\#")}}{$t}"
        return t
    }

    companion object {
        private val OWN_NUMBERS = Regex("""^\\begin\{(align|gather|equation|multline)\*?\}""")

        /** Never the label's prefix: \\def is TeX's own. */
        private fun env(k: PartKind) = k.name.lowercase()

        fun tex(text: String): String = buildString {
            for (c in text) when (c) {
                '\\' -> append("\\textbackslash{}")
                '{', '}', '$', '&', '%', '#', '_' -> append('\\').append(c)
                '~' -> append("\\textasciitilde{}")
                '^' -> append("\\textasciicircum{}")
                '\u00a0' -> append('~')
                '−' -> append("$-$")
                else -> append(c)
            }
        }
    }
}
