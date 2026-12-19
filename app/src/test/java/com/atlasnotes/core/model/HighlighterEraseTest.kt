package com.atlasnotes.core.model

import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La goma con el subrayador cuenta con su anchura: lo que toca de la tinta se va, sin que los extremos redondos lo tapen. */
class HighlighterEraseTest {

    private fun line(tool: Tool, width: Double) = Stroke(
        tool, ToolConfig(baseWidth = width),
        (0..10).map { Sample(it * 10.0, 0.0, 1.0) }.toMutableList(),
    )

    @Test fun touchingTheEdgeOfAHighlightCutsIt() {
        // Subrayador de 30 de ancho: su borde está a 15 de la línea. La goma (r = 5) a 18 lo toca.
        val h = line(Tool.HIGHLIGHTER, 30.0)
        assertNotNull(h.erasedBy(50.0, 18.0, 5.0))
        assertTrue(EraseRule.touchesLine(h, 50.0, 18.0, 5.0))
    }

    @Test fun aPenKeepsCuttingAlongItsLine() {
        val p = line(Tool.PEN, 30.0)
        assertNull(p.erasedBy(50.0, 18.0, 5.0))
    }

    @Test fun theGapIsWideEnoughThatTheRoundEndsDoNotCoverIt() {
        // Goma r = 5 en x = 50: los extremos redondos (radio 15) de los trozos deben quedar fuera del círculo.
        val h = line(Tool.HIGHLIGHTER, 30.0)
        val pieces = h.erasedBy(50.0, 0.0, 5.0)!!
        assertEquals(2, pieces.size)
        assertEquals(30.0, pieces[0].samples.last().x, 1e-6)
        assertEquals(70.0, pieces[1].samples.first().x, 1e-6)
        assertTrue(pieces[0].samples.last().x + 15.0 <= 45.0 + 1e-6)
        assertTrue(pieces[1].samples.first().x - 15.0 >= 55.0 - 1e-6)
    }

    @Test fun aSweepAlongAHighlightCutsWithItsWidth() {
        val h = line(Tool.HIGHLIGHTER, 30.0)
        val pieces = h.erasedBy(EraserSweep(listOf(com.atlasnotes.core.geometry.Pt(40.0, 18.0), com.atlasnotes.core.geometry.Pt(60.0, 18.0)), 5.0), true)!!
        assertEquals(2, pieces.size)
    }
}
