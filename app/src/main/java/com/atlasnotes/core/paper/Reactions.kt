package com.atlasnotes.core.paper

/**
 * Reactions as they are printed: what a `\ce` arrow says in brackets goes over and under it. The formula library reads
 * `\ce` but sets those brackets beside the arrow, so a reaction is handed to it in pieces; the note keeps its `\ce`.
 */
object Reactions {

    fun setOut(latex: String): String {
        if (OPEN !in latex) return latex
        val out = StringBuilder()
        var at = 0
        while (true) {
            val open = latex.indexOf(OPEN, at)
            val from = open + OPEN.length
            val end = if (open < 0) -1 else closing(latex, from)
            if (end < 0) return out.append(latex, at, latex.length).toString()
            out.append(latex, at, open).append(reaction(latex.substring(from, end)))
            at = end + 1
        }
    }

    private fun closing(s: String, from: Int): Int {
        var depth = 1
        for (i in from until s.length) when (s[i]) {
            '{' -> depth++
            '}' -> if (--depth == 0) return i
        }
        return -1
    }

    private fun reaction(body: String): String {
        val arrows = ARROW.findAll(body).filter { it.groups[2] != null || it.groupValues[1] == "<=>" }.toList()
        if (arrows.isEmpty()) return "$OPEN$body}"
        val out = StringBuilder()
        var at = 0
        for (m in arrows) {
            out.append(piece(body.substring(at, m.range.first))).append(arrow(m.groupValues[1], piece(m.groupValues[2]), piece(m.groupValues[3])))
            at = m.range.last + 1
        }
        return out.append(piece(body.substring(at))).toString()
    }

    private fun piece(s: String) = if (s.isBlank()) "" else "$OPEN${s.trim()}}"

    private fun arrow(kind: String, over: String, under: String): String {
        val long = when (kind) { "->" -> "\\xrightarrow"; "<-" -> "\\xleftarrow"; "<->" -> "\\xleftrightarrow"; else -> null }
        if (long != null) return " " + long + (if (under.isEmpty()) "" else "[$under]") + "{$over} "
        val both = if (over.isEmpty()) "\\rightleftharpoons" else "\\overset{$over}{\\rightleftharpoons}"
        return "\\;" + (if (under.isEmpty()) both else "\\underset{$under}{$both}") + "\\;"
    }

    private const val OPEN = "\\ce{"
    private const val SAID = """(?:\[((?:[^\[\]{}]|\{[^{}]*\})*)\])?"""
    private val ARROW = Regex("(<=>|<->|->|<-)$SAID$SAID")
}
