package com.atlasnotes.dual

import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.history.ReplaceImage
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.ui.refit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DualFormulasTest {
    private val f = DualFormulas()
    private val p = Any()
    private fun ids(vararg latex: String) = f.track(p, latex.toList()).map { it.id }

    @Test fun aChangeKeepsTheNumberAndRaisesTheVersionEvenWhenUndone() {
        val a = f.track(p, listOf("x")).single()
        assertEquals(1L, a.version)
        f.track(p, listOf("x"))
        assertEquals(1L, a.version)
        f.track(p, listOf("y"))
        assertEquals(2L, a.version)
        assertEquals("y", f.find(a.id)!!.latex)
        f.track(p, listOf("x"))
        assertEquals("volver al texto de antes no es la versión de antes", 3L, a.version)
    }

    @Test fun oneInsertedOrRemovedDoesNotTakeTheNumberOfItsNeighbours() {
        val (a, b) = ids("a", "b")
        val three = ids("a", "nueva", "b")
        assertEquals(a, three[0])
        assertEquals(b, three[2])
        assertTrue(three[1] != a && three[1] != b)
        assertEquals(listOf(b), ids("b"))
        assertNull(f.find(a))
        assertNotNull(f.find(b))
        assertEquals(1L, f.find(b)!!.version)
        ids()
        assertNull(f.find(b))
        assertTrue("una rehecha no hereda el número de la borrada", ids("b").single() != b)
    }

    @Test fun formulasAreTheMathRunsOfAParagraph() {
        val math = CharStyle(math = true)
        val para = Paragraph(mutableListOf(Run("sea ", CharStyle.DEFAULT), Run("x^2", math), Run(" y ", CharStyle.DEFAULT), Run("z", math)))
        assertEquals(listOf(4 to "x^2", 10 to "z"), DualFormulas.runs(para).map { it.first to it.second.text })
    }

    @Test fun theListFitsInOneMessage() {
        val many = f.track(p, List(200) { "á".repeat(1000) + it }).map { DualFormulas.Shown(it, Rect(0.0, 0.0, 9.0, 9.0)) }
        val text = DualFormulas.frame(many)
        assertTrue(text.toByteArray().size <= DualSync.FRAME_LIMIT)
        assertTrue(JSONObject(text).getJSONArray("formulas").length() in 10..199)
        val odd = f.track(Any(), listOf("\\text{\"a\"}", " ", "x".repeat(2001))).map { DualFormulas.Shown(it, Rect(1.0, 2.0, 3.0, 4.0)) }
        val one = JSONObject(DualFormulas.frame(odd)).getJSONArray("formulas")
        assertEquals(1, one.length())
        assertEquals("\\text{\"a\"}", one.getJSONArray(0).getString(6))
        assertEquals(4.0, one.getJSONArray(0).getDouble(4), 0.0)
    }

    @Test fun refusalsAreRememberedWithWhatThereIsNow() {
        assertNull(f.refusedFrame())
        val a = f.track(p, listOf("x")).single()
        f.track(p, listOf("y"))
        for (op in 1L..9L) f.refuse(op, DualFormulas.Refusal(DualFormulas.GONE))
        f.refuse(10, DualFormulas.Refusal(DualFormulas.CHANGED, a))
        val all = JSONObject(f.refusedFrame()!!).getJSONArray("refused")
        assertEquals(8, all.length())
        assertEquals("[10,\"changed\",2,\"y\"]", all.getJSONArray(7).toString())
        assertEquals("[3,\"gone\"]", all.getJSONArray(0).toString())
    }

    @Test fun aPictureTakesItsNewLatexAndGivesTheOldBackInOneStep() {
        val was = ImageData(File("a.png"), 10, 10)
        val now = ImageData(File("b.png"), 20, 10)
        val item = ImageItem(was, Rect(0.0, 0.0, 10.0, 10.0)).also { it.latex = "x" }
        val edit = ReplaceImage(item, was to item.rect, now to Rect(0.0, 0.0, 20.0, 10.0), "y")
        edit.redo()
        assertEquals("y", item.latex)
        assertEquals(20.0, item.rect.w, 0.0)
        edit.undo()
        assertEquals("x", item.latex)
        assertEquals(was, item.image)
    }

    @Test fun aRedrawnPictureKeepsItsTopLeftCornerAndTheSizeOfItsLetters() {
        val flat = refit(Rect(10.0, 20.0, 50.0, 10.0), 0.5, 0.5, 200, 40, 0.0)
        assertEquals(Rect(10.0, 20.0, 100.0, 20.0), flat)
        val turned = refit(Rect(0.0, 0.0, 50.0, 10.0), 0.5, 0.5, 200, 20, Math.PI / 2)
        // Girada un cuarto, su esquina de origen está arriba a la derecha y crece hacia abajo.
        assertEquals(25.0, turned.centerX, 1e-9)
        assertEquals(-20.0 + 50.0, turned.centerY, 1e-9)
    }

    @Test fun automaticNumbersAreNotOfferedButNumberedFormulasAre() {
        for (n in listOf("\\label{thm:a}", "\\ref{thm:a}", " \\eqref{eq:a} ", "\\label{a}\\ref{b}")) assertTrue(n, DualFormulas.isNumber(n))
        for (m in listOf("v = 2 \\label{eq:a}", "x", "", "\\refx{a}", "(\\ref{a})")) assertFalse(m, DualFormulas.isNumber(m))
        val all = f.track(p, listOf("\\label{a}", "v = 2 \\label{eq:a}")).map { DualFormulas.Shown(it, Rect(0.0, 0.0, 9.0, 9.0)) }
        val sent = JSONObject(DualFormulas.frame(all)).getJSONArray("formulas")
        assertEquals(1, sent.length())
        assertEquals("v = 2 \\label{eq:a}", sent.getJSONArray(0).getString(6))
    }
}
