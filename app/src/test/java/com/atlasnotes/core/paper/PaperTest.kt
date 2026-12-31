package com.atlasnotes.core.paper

import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.atlasnotes.core.text.FlowRange
import com.atlasnotes.core.text.FlowPos
import org.junit.Test

class PaperTest {
    private fun text(s: String, level: Int = 0) = Paragraph(mutableListOf(Run(s)), headingLevel = level)
    private fun math(s: String) = Run(s, Paper.MATH)
    private fun flow(vararg p: Paragraph) = TextFlow().also { it.paragraphs += p }
    private fun table(vararg rows: List<String>): List<Paragraph> {
        val t = FlowTable(List(rows[0].size) { 1.0 / rows[0].size })
        return rows.flatMap { row -> row.map { s -> Paragraph(if (s.isEmpty()) mutableListOf() else mutableListOf(if ('\\' in s || ":=" in s || '_' in s) math(s) else Run(s)), table = t, cellStart = true) } }
    }

    // --- symbols ---

    @Test fun lettersAreFoundAsWritten() {
        assertEquals(setOf("v", "V_m", "[S]", "K_m"), Symbols.names("v = \\frac{V_{m} [S]}{K_m + [S]}"))
        assertEquals(setOf("E", "m", "c"), Symbols.names("E = mc^2"))
        assertEquals(setOf("\\vec{F}", "\\alpha", "x"), Symbols.names("\\vec{F} = \\sin(\\alpha) + e^{x} \\text{si}"))
        assertEquals(setOf("x", "t"), Symbols.names("\\frac{dx}{dt}"))
        assertEquals(emptySet<String>(), Symbols.names("\\label{eq:a}\\ce{H2O}"))
    }

    @Test fun aFormulaIsWorkedOutWithValues() {
        assertEquals(18.0, Symbols.value("2x^2", mapOf("x" to 3.0))!!, 1e-12)
        assertEquals(-4.0, Symbols.value("-x^2", mapOf("x" to 2.0))!!, 1e-12)
        assertEquals(4.0, Symbols.value("x^2", mapOf("x" to -2.0))!!, 1e-12)
        assertEquals(6.0, Symbols.value("xy", mapOf("x" to 2.0, "y" to 3.0))!!, 1e-12)
        assertNull(Symbols.value("x + y", mapOf("x" to 2.0)))
    }

    // --- steps ---

    private fun states(vararg f: String) = Steps.check(f.toList()).flatten().map { it.state }

    @Test fun theLineThatDoesNotMatchIsFound() {
        assertEquals(listOf(Steps.State.HOLDS, Steps.State.HOLDS), states("(x+1)^2 = x^2 + 2x + 1", "= x(x+2) + 1"))
        val wrong = Steps.check(listOf("(x+1)^2 = x^2 + x + 1")).flatten().single()
        assertEquals(Steps.State.WRONG, wrong.state)
        val clash = wrong.clash!!
        val x = clash.values.getValue("x")
        assertEquals((x + 1) * (x + 1), clash.left, 1e-9)
        assertEquals(x * x + x + 1, clash.right, 1e-9)
    }

    @Test fun aChainKeepsItsLeftSide() {
        assertEquals(
            listOf(Steps.State.UNTRIED, Steps.State.HOLDS, Steps.State.WRONG, Steps.State.HOLDS),
            states("\\begin{aligned} y &= (a+b)(a-b) \\\\ &= a^2 - b^2 \\\\ &= a^2 + b^2 \\\\ y &= a^2 - b^2 \\end{aligned}"),
        )
    }

    @Test fun definitionsAndEquationsToSolveAreNotMistakes() {
        assertEquals(listOf(Steps.State.UNTRIED), states("E = mc^2"))
        assertEquals(listOf(Steps.State.UNTRIED), states("\\int_0^1 x dx = \\frac{1}{2}"))
        assertEquals(listOf(Steps.State.UNTRIED), states("x > 3"))
        assertEquals(listOf(Steps.State.HOLDS), states("\\frac{10}{3} = 3{,}333"))
        assertEquals(listOf(Steps.State.WRONG), states("2 + 2 = 5"))
    }

    // --- numbering ---

    private fun note() = flow(
        text("Cinética", 1),
        text("Modelo", 2),
        Paragraph(mutableListOf(Run("Por "), math("\\eqref{eq:b}"), Run(" y "), math("\\ref{def:a}"))),
        Paper.named("Definición", "def:a", "La velocidad."),
        Paper.display("a = b \\label{eq:a}"),
        text("Datos", 2),
        Paper.display("c = d \\label{eq:b}"),
        Paper.named("Teorema", "thm:a", "Se cumple."),
        Paper.named("Tabla", "tab:a", "Medidas."),
        *table(listOf("x", "y"), listOf("1", "2")).toTypedArray(),
        Paragraph(),
    )

    @Test fun everythingIsNumberedInOrder() {
        val n = Numbering.of(note())
        assertEquals(0, n.title)
        assertEquals(listOf("1", "1.1", "1", "2", "2", "2.1", "1"), n.parts.map { it.number })
        assertEquals("(2)", n.resolve("\\eqref{eq:b}"))
        assertEquals("?", n.resolve("\\ref{eq:z}"))
        assertEquals("\\mathbf{2.1}", n.resolve("\\label{thm:a}"))
        assertEquals("c = d\\qquad(2)", n.resolve("c = d \\label{eq:b}"))
        assertEquals("x^2", n.resolve("x^2"))
        assertEquals("eq:c", n.freeLabel(PartKind.EQUATION))
    }

    @Test fun movingABlockRenumbersItAndUndoPutsItBack() {
        val f = note()
        val before = f.paragraphs.toList()
        val at = f.paragraphs.indexOfFirst { it.plainText().startsWith("c = d") }
        val cmds = listOf(Paper.move(f, at, down = false)!!, Paper.move(f, at - 1, down = false)!!)
        assertEquals("(1)", Numbering.of(f).resolve("\\eqref{eq:b}"))
        cmds.reversed().forEach { it.undo() }
        assertEquals(before, f.paragraphs)
        assertNull(Paper.move(f, 0, down = false))
    }

    @Test fun aTableMovesWithItsCaptionAndNeverEndsTheNote() {
        val f = flow(text("uno"), Paper.named("Tabla", "tab:a", ""), *table(listOf("x"), listOf("1")).toTypedArray(), text("dos"))
        assertEquals(listOf(0 to 0, 1 to 3, 4 to 4), Paper.blocks(f).map { it.first to it.last })
        Paper.move(f, 1, down = true)
        assertEquals(listOf("uno", "dos"), f.paragraphs.take(2).map { it.plainText() })
        assertNull(f.paragraphs.last().table)
    }

    // --- tables that work themselves out ---

    private fun worked(f: TextFlow) = TableCalc.changes(f, com.atlasnotes.core.text.CellIndex(f.paragraphs).tables.single(), comma = true).map { it.text }

    @Test fun aColumnComesFromItsFormula() {
        val rows = table(listOf("[S]_0", "v_c := \\frac{V_m [S]_0}{K_m + [S]_0}"), listOf("2", ""), listOf("6", "1"), listOf("", "8"))
        val f = flow(*rows.toTypedArray(), Paragraph(mutableListOf(Run("Con "), math("V_m = 10"), Run(" y "), math("K_m = 2{,}0"))))
        assertEquals(listOf("5", "7,5", ""), worked(f))
    }

    @Test fun plainWordsWorkTooAndOneColumnMayUseAnother() {
        val rows = table(listOf("coste (€)", "total := base * 1,21", "base := coste * 2"), listOf("10", "", ""))
        rows[1].runs[0].style = CharStyle.DEFAULT
        rows[2].runs[0].style = CharStyle.DEFAULT
        assertEquals(listOf("24,2", "20"), worked(flow(*rows.toTypedArray())))
    }

    @Test fun aTableWithoutAFormulaIsLeftAlone() {
        assertTrue(worked(flow(*table(listOf("a", "b"), listOf("1", "2")).toTypedArray())).isEmpty())
        // Half written: what is there stays.
        assertTrue(worked(flow(*table(listOf("a", "b := a +"), listOf("1", "2")).toTypedArray())).isEmpty())
    }

    // --- symbols table and LaTeX ---

    @Test fun meaningsComeFromTheNotesOwnTable() {
        val f = flow(Paper.display("E = mc^2"), *table(listOf("Símbolo", "Significado", "Unidad"), listOf("E", "energía", "J")).toTypedArray(), Paragraph())
        val rows = SymbolTable.rows(f)
        assertEquals(listOf("E", "m", "c"), rows.map { it.name })
        assertEquals("J", rows[0].entry!!.unit)
        assertNull(rows[1].entry)
        assertEquals(listOf("1"), rows[1].places.map { it.number })
    }

    @Test fun theDocumentHasItsLabelsAndEscapesText() {
        val f = note().also { it.paragraphs[5].runs[0].text = "El 50 % & más_cosas" }
        val tex = LatexExport(f, PaperKind.ARTICLE, listOf(PaperFigure("figura1.png", 2)), "spanish").write()
        for (part in listOf(
            "\\title{Cinética}", "\\section{Modelo}", "\\section{El 50 \\% \\& más\\_cosas}", "\\begin{equation}\\label{eq:b}\nc = d\n\\end{equation}",
            "Por $\\eqref{eq:b}$", "\\begin{definition}\\label{def:a}\nLa velocidad.", "\\captionof{table}{Medidas.}\\label{tab:a}", "x & y \\\\\n\\midrule\n1 & 2",
            "\\includegraphics[width=0.9\\linewidth]{figura1.png}", "\\begin{multicols}{2}",
        )) assertTrue("$part\n---\n$tex", part in tex)
        assertEquals(1, Regex("Medidas").findAll(tex).count())
        assertFalse("\\label{thm:a}. " in tex)
    }

    // --- what the panels do to a note ---

    @Test fun aCitationLabelsWhatHasNoneAndFollowsItsNumber() {
        val f = flow(text("Datos", 1), text("Otra cosa", 1), Paper.display("a = b"), Paper.display("c = d"), text("Sale de aquí."))
        val before = f.deepCopy().paragraphs.map { it.plainText() }
        val cmd = Paper.cite(f, 3, 4)!!
        assertEquals("c = d \\label{eq:a}", f.paragraphs[3].plainText())
        assertEquals("Sale de aquí \\eqref{eq:a}.", f.paragraphs[4].plainText())
        assertEquals("(2)", Numbering.of(f).resolve(f.paragraphs[4].runs.single { it.style.math }.text))
        cmd.undo()
        assertEquals(before, f.paragraphs.map { it.plainText() })
        val head = Paper.cite(f, 1, 4)!!
        assertEquals("2", Numbering.of(f).resolve(f.paragraphs[4].runs.single { it.style.math }.text))
        head.undo()
        assertEquals(before, f.paragraphs.map { it.plainText() })
    }

    @Test fun aCitationBehindItsOwnFormulaLandsWhereTheCaretIs() {
        val f = flow(Paragraph(mutableListOf(Run("a = b", Paper.MATH.copy(mathDisplay = true)), Run(" por "))))
        val (_, caret) = Paper.citeAt(f, Numbering.of(f).parts.single(), com.atlasnotes.core.text.FlowPos(0, 10))
        assertEquals("a = b \\label{eq:a} por \\eqref{eq:a}", f.paragraphs[0].plainText())
        assertEquals(f.paragraphs[0].length, caret.offset)
    }

    @Test fun aMeaningIsWrittenOnceAndTheRestStaysAsItWas() {
        val heads = listOf("Símbolo", "Significado", "Unidad")
        val f = flow(Paper.display("v = V_m x"))
        SymbolTable.define(f, "V_m", "velocidad máxima", "", heads)
        assertEquals("velocidad máxima", SymbolTable.entries(f).getValue("V_m").meaning)
        assertNull(f.paragraphs.last().table)
        // A unit set as a formula by hand is not flattened by changing the meaning.
        f.paragraphs.last { it.table != null }.runs += math("s^{-1}")
        SymbolTable.define(f, "V_m", "tope", "s^{-1}", heads)
        SymbolTable.define(f, "x", "sustrato", "M", heads)
        assertTrue(f.paragraphs.any { p -> p.runs.any { it.text == "s^{-1}" && it.style.math } })
        assertEquals(listOf("tope", "sustrato"), listOf("V_m", "x").map { SymbolTable.entries(f).getValue(it).meaning })
        assertEquals(9, f.paragraphs.count { it.table != null })
        val g = flow(text("uno"))
        SymbolTable.define(g, "x", "a", "b", heads)!!.undo()
        assertEquals(listOf("uno"), g.paragraphs.map { it.plainText() })
    }

    @Test fun wordsBetweenFormulasBeginAgain() {
        val f = flow(Paper.display("a = b"), Paragraph(), Paper.display("= c"), text("Y luego"), Paper.display("= d"))
        assertEquals(listOf(listOf("a = b", "= c"), listOf("= d")), Steps.groups(f))
    }

    // --- reactions, code and where blocks go ---

    @Test fun whatAnArrowSaysGoesOverAndUnderIt() {
        assertEquals(
            "\\ce{E + S}\\;\\underset{\\ce{k_{-1}}}{\\overset{\\ce{k_1}}{\\rightleftharpoons}}\\;\\ce{ES} \\xrightarrow{\\ce{k_2}} \\ce{E + P} \\label{eq:a}",
            Reactions.setOut("\\ce{E + S <=>[k_1][k_{-1}] ES ->[k_2] E + P} \\label{eq:a}"),
        )
        assertEquals("\\ce{A} \\xrightarrow[\\ce{H2O}]{} \\ce{B}", Reactions.setOut("\\ce{A ->[][H2O] B}"))
        assertEquals("\\ce{A}\\;\\rightleftharpoons\\;\\ce{B}", Reactions.setOut("\\ce{A <=> B}"))
        for (same in listOf("\\ce{2H2 + O2 -> 2H2O}", "\\ce{[Fe(CN)6]^{3-}}", "x^2", "\\ce{A ->[k")) assertEquals(same, Reactions.setOut(same))
    }

    @Test fun codeOnABoardComesBackAsCode() {
        val text = "def f(x):\n\n    return x"
        val back = Paper.codeOf(Paper.codeSource(text, "python"))!!
        assertEquals(text, back.joinToString("\n") { it.plainText() })
        assertTrue(back.all { it.codeLang == "python" })
        assertEquals("", Paper.codeOf(Paper.codeSource("a", ""))!!.single().codeLang)
        assertNull(Paper.codeOf("\\frac{a}{b}"))
    }

    @Test fun aBlockNeverGoesIntoACell() {
        val t = table(listOf("a", "b"), listOf("1", "2"))
        val f = flow(text("x"), *t.toTypedArray(), Paragraph(), text("y"))
        val block = listOf(Paper.display("z"))
        val (at, blocks) = Paper.placeBlocks(f, FlowRange.caret(FlowPos(2, 1)), block)
        assertEquals(FlowPos(5, 0), at.start)
        assertEquals(listOf(0, 1), blocks.map { it.length })
        assertEquals(block, Paper.placeBlocks(f, FlowRange.caret(FlowPos(6, 1)), block).second)
        assertEquals(FlowPos(0, 1), Paper.placeBlocks(f, FlowRange.caret(FlowPos(0, 1)), block).first.start)
    }
}
