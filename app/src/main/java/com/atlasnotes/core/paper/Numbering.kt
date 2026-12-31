package com.atlasnotes.core.paper

import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow

/** What a note numbers. [prefix] begins the label of one, as LaTeX users write them. */
enum class PartKind(val prefix: String) {
    SECTION("sec"), EQUATION("eq"), TABLE("tab"), FIGURE("fig"), DEFINITION("def"), THEOREM("thm"), EXAMPLE("ex");

    /** A block of its own: a definition, a theorem or an example. */
    val statement: Boolean get() = this == DEFINITION || this == THEOREM || this == EXAMPLE

    /** Named by a word and its number at the start of its paragraph. */
    val named: Boolean get() = statement || this == TABLE || this == FIGURE
}

/** One numbered thing: paragraph [para] of the flow, its [run] when it is an equation. */
class Part(val kind: PartKind, val number: String, val para: Int, val run: Int, val label: String?)

/**
 * The numbers of a note, counted from its text each time. Nothing about them is stored: an equation carries a LaTeX
 * `\label` and a reference is a formula that says `\eqref` or `\ref`, so moving a block renumbers everything.
 */
class Numbering private constructor(val parts: List<Part>, /** The heading that names the whole note, or -1. */ val title: Int, private val tags: Boolean = true) {

    /** The same numbers for a page that prints an equation's own at its margin, not beside it. */
    fun withoutTags(): Numbering = Numbering(parts, title, tags = false)

    private val byLabel = parts.filter { it.label != null }.associateBy { it.label }

    fun numberOf(label: String): String? = byLabel[label]?.number

    /** [latex] with its label turned into its number and each reference into the number it leads to. */
    fun resolve(latex: String): String {
        if (!mentions(latex)) return latex
        val alone = LABEL.matchEntire(latex.trim())
        if (alone != null) {
            val part = byLabel[alone.groupValues[1]] ?: return "\\,"
            return if (part.kind.named) "\\mathbf{${part.number}}" else "\\,"
        }
        val label = LABEL.find(latex)?.groupValues?.get(1)
        val plain = refs(latex.replace(LABEL, "")).trim()
        val n = label?.takeIf { tags }?.let(::numberOf) ?: return plain
        return "$plain\\qquad($n)"
    }

    /** [text] with every reference in it replaced by its number; "?" stands for one that leads nowhere. */
    fun refs(text: String): String = REF.replace(text) { m ->
        val n = numberOf(m.groupValues[2]) ?: "?"
        if (m.groupValues[1].isEmpty()) n else "($n)"
    }

    /** A label nothing in the note has yet. */
    fun freeLabel(kind: PartKind): String {
        var i = 0
        while (true) {
            var n = i++
            var name = ""
            do { name = ('a' + n % 26) + name; n = n / 26 - 1 } while (n >= 0)
            "${kind.prefix}:$name".let { if (it !in byLabel) return it }
        }
    }

    companion object {
        val LABEL = Regex("""\\label\{([^{}]*)\}""")
        val REF = Regex("""\\(eq)?ref\{([^{}]*)\}""")
        private val TYPED = Regex("""^\s*\d+(\.\d+)*[.)]?\s""")
        private val NO_NUMBER = Regex("""\\(notag|nonumber|tag)(?![a-zA-Z])""")

        fun mentions(latex: String): Boolean = "\\label{" in latex || "ref{" in latex

        /** The label of a named paragraph: it stands alone in a formula near the start, behind the word. */
        fun named(p: Paragraph): Pair<PartKind, Run>? {
            if (p.runs.size < 2 || p.table != null) return null
            for (run in p.runs.take(3)) {
                if (!run.style.math) continue
                val key = LABEL.matchEntire(run.text.trim())?.groupValues?.get(1) ?: return null
                return PartKind.entries.firstOrNull { it.named && key.startsWith(it.prefix + ":") }?.let { it to run }
            }
            return null
        }

        fun of(flow: TextFlow): Numbering {
            val paras = flow.paragraphs
            val heads = paras.indices.filter { paras[it].headingLevel > 0 && paras[it].table == null && paras[it].length > 0 }
            val top = heads.minOfOrNull { paras[it].headingLevel } ?: 0
            // One heading above all the others, before any, is the note's title and not a section.
            val title = heads.firstOrNull()?.takeIf { h -> paras[h].headingLevel == top && heads.count { paras[it].headingLevel == top } == 1 && (heads.size > 1 || h == paras.indexOfFirst { it.length > 0 }) } ?: -1
            val base = heads.filter { it != title }.minOfOrNull { paras[it].headingLevel } ?: 0
            val section = IntArray(Paragraph.MAX_HEADING + 1)
            var equations = 0
            var tables = 0
            var figures = 0
            var statements = 0
            val parts = ArrayList<Part>()
            for ((i, p) in paras.withIndex()) {
                if (p.headingLevel > 0 && p.table == null && i != title && p.length > 0) {
                    val depth = p.headingLevel - base
                    section[depth]++
                    section.fill(0, depth + 1)
                    if (depth == 0) statements = 0
                    // A number the user wrote is theirs.
                    val typed = TYPED.find(p.plainText())?.value?.trim()?.trimEnd('.', ')')
                    val number = typed ?: section.take(depth + 1).joinToString(".") { it.coerceAtLeast(1).toString() }
                    parts += Part(PartKind.SECTION, number, i, -1, p.runs.firstNotNullOfOrNull { r -> LABEL.find(r.text)?.groupValues?.get(1) })
                    continue
                }
                val named = named(p)
                if (named != null) {
                    val (kind, run) = named
                    val number = when (kind) {
                        PartKind.TABLE -> "${++tables}"
                        PartKind.FIGURE -> "${++figures}"
                        else -> { statements++; if (section[0] > 0) "${section[0]}.$statements" else "$statements" }
                    }
                    parts += Part(kind, number, i, -1, LABEL.find(run.text)!!.groupValues[1])
                }
                for ((r, run) in p.runs.withIndex()) {
                    if (!run.style.mathDisplay || !run.style.math || run.text.isBlank() || NO_NUMBER.containsMatchIn(run.text)) continue
                    parts += Part(PartKind.EQUATION, "${++equations}", i, r, LABEL.find(run.text)?.groupValues?.get(1))
                }
            }
            return Numbering(parts, title)
        }
    }
}
