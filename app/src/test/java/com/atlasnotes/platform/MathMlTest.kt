package com.atlasnotes.platform

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

class MathMlTest {
    private val REACTION = "\\ce{E + S <=>[k_1][k_{-1}] ES ->[k_2] E + P}"

    /** The library marks what it does not know, in red. */
    @Test fun aReactionIsAllKnownToTheLibrary() {
        assertFalse(LatexInternals.ownColors(LatexInternals.parse(com.atlasnotes.core.paper.Reactions.setOut(REACTION))))
    }

    @Test fun wordGetsOneWellFormedEquation() {
        for (latex in listOf("v = \\frac{V_m [S]}{K_m + [S]}", "\\int_0^1 x^2\\,dx = \\frac{1}{3}", "a < b", "\\ce{2H2 + O2 -> 2H2O}", REACTION)) {
            val ml = mathMlOf(latex)!!
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ml.byteInputStream()).documentElement
            assertTrue("$latex: $ml", root.tagName == "math" && "http://www.w3.org/1998/Math/MathML" in ml)
        }
        assertTrue(mathMlOf(REACTION)!!, "<munder" in mathMlOf(REACTION)!! && "⇌" in mathMlOf(REACTION)!!)
        assertTrue("<mfrac>" in mathMlOf("\\frac{a}{b}")!!)
    }

    @Test fun aNameLatexHasIsKnown() {
        for (name in listOf("\\frac", "\\alpha", "\\mathbb", "\\sin", "\\sqrt", "\\ce", "\\text", "\\hat", "\\begin")) assertTrue(name, knowsCommand(name))
        for (name in listOf("\\norma", "\\media", "\\dparcial")) assertFalse(name, knowsCommand(name))
    }

    @Test fun wordGetsAShortcutOpenedUp() {
        com.atlasnotes.core.paper.Shortcuts.all = listOf(com.atlasnotes.core.paper.Shortcut("\\media", "\\frac{1}{2}"))
        try { assertTrue("<mfrac>" in mathMlOf("\\media")!!) } finally { com.atlasnotes.core.paper.Shortcuts.all = emptyList() }
    }
}
