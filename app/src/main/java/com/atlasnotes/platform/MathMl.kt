package com.atlasnotes.platform

import com.atlasnotes.core.paper.Reactions
import com.atlasnotes.core.paper.Shortcuts
import com.hrm.latex.parser.LatexParser
import com.hrm.latex.parser.visitor.MathMLVisitor

/** [latex] as MathML, which Word turns into an equation of its own when it is pasted as text; null when it does not parse. */
fun mathMlOf(latex: String): String? = runCatching { MathMLVisitor().visitDocument(LatexParser().parse(Reactions.setOut(Shortcuts.expand(latex)))) }.getOrNull()
    ?.let { if ("<math" in it) it else "<math xmlns=\"http://www.w3.org/1998/Math/MathML\" display=\"block\">$it</math>" }

/** Whether [name], such as `\\frac`, is a command the library has: one it does not know it marks as its own kind of node. */
fun knowsCommand(name: String): Boolean = name in setOf("\\ce", "\\begin", "\\end") || LatexInternals.parse(name).none { root -> root is com.hrm.latex.parser.model.LatexNode.Command }
