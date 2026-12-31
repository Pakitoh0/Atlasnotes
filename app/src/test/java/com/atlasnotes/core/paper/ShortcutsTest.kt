package com.atlasnotes.core.paper

import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutsTest {
    private val list = listOf(
        Shortcut("\\R", "\\mathbb{R}"), Shortcut("\\norm", "\\left\\| #1 \\right\\|"), Shortcut("\\half", "\\frac{1}{2}"),
        Shortcut("\\pd", "\\frac{\\partial #1}{\\partial #2}"), Shortcut("\\bold", "\\mathbf#1"), Shortcut("\\dist", "\\norm{#1 - #2}"),
        Shortcut("\\vmax", "V_{max}"), Shortcut("\\al", "\\alpha"),
    )

    @After fun none() { Shortcuts.all = emptyList() }

    private fun says(latex: String, open: String) = assertEquals(open, Shortcuts.expand(latex, list))

    @Test fun eachIsOpenedUpWithWhatItIsGiven() {
        says("x \\in \\R", "x \\in \\mathbb{R}")
        says("\\norm{\\vec{v}}", "\\left\\| \\vec{v} \\right\\|")
        says("\\pd{f}{x_{1}}", "\\frac{\\partial f}{\\partial x_{1}}")
        says("\\pd f x", "\\frac{\\partial f}{\\partial x}")
        says("\\dist{a}{b}", "\\left\\| a - b \\right\\|")
        says("x^\\half", "x^{\\frac{1}{2}}")
        // A name ends where its letters do.
        says("\\al x + \\al{}x", "\\alpha x + \\alpha{}x")
        says("\\bold{x}", "\\mathbf x")
    }

    @Test fun whatIsNotOneStaysAsItIs() {
        for (s in listOf("\\Rightarrow x", "a \\\\R b", "\\{\\Re\\}", "\\norm", "\\pd{f}", "plain R")) says(s, s)
        assertEquals("\\norm{x}", Shortcuts.expand("\\norm{x}", emptyList()))
    }

    @Test fun oneThatNeverEndsIsRefused() {
        val a = Shortcut("\\a", "x + \\b")
        val b = Shortcut("\\b", "\\a")
        assertFalse(Shortcuts.ends(b, listOf(a)))
        assertFalse(Shortcuts.ends(Shortcut("\\big", "\\big\\big"), emptyList()))
        assertEquals("\\a", Shortcuts.expand("\\a", listOf(a, b)))
        assertTrue(Shortcuts.ends(list[5], list))
    }

    @Test fun theDocumentDefinesTheOnesItUses() {
        val said = Shortcuts.definitions(listOf("\\dist{a}{b}^\\half"), list)
        assertTrue(said, "\\renewcommand{\\dist}[2]{\\norm{#1 - #2}}" in said && "\\renewcommand{\\norm}[1]" in said && "\\renewcommand{\\half}{\\frac{1}{2}}" in said)
        assertFalse("\\R}" in said)
        assertEquals("\\dist{a}{b}^{\\half}", Shortcuts.grouped("\\dist{a}{b}^\\half", list))
        Shortcuts.all = list
        val flow = TextFlow().also { it.paragraphs += Paragraph(mutableListOf(Run("x \\in \\R", Paper.MATH))) }
        val tex = LatexExport(flow, PaperKind.NOTES, emptyList(), "english").write()
        assertTrue(tex, tex.indexOf("\\renewcommand{\\R}{\\mathbb{R}}") in 1 until tex.indexOf("\\begin{document}") && "\$x \\in \\R\$" in tex)
    }

    @Test fun sumsAndSymbolsSeeWhatTheyStandFor() {
        Shortcuts.all = list
        assertEquals(setOf("V_{max}", "S"), Symbols.names("\\vmax S"))
        assertEquals(3.0, Symbols.value("\\half x", mapOf("x" to 6.0))!!, 1e-9)
    }

    @Test fun aChangeIsToldOnce() {
        var told = 0
        Shortcuts.changed = { told++ }
        Shortcuts.all = list
        Shortcuts.all = list.toList()
        Shortcuts.changed = null
        assertEquals(1, told)
    }
}
