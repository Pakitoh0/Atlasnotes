package com.atlasnotes.ui

import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.tools.ShapeConfig
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ShapeFixTest {

    private fun stroke(pts: List<Pair<Double, Double>>) =
        Stroke(Tool.PEN, ToolConfig(), pts.map { Sample(it.first, it.second, 1.0) })

    private fun circle() = stroke((0..64).map { i -> val a = 2 * PI * i / 64; 200 + 80 * cos(a) to 200 + 80 * sin(a) })

    /** A loop too small to read as a shape, as the recognizer's own tests have it. */
    private fun scribble() = stroke((0..40).map { i -> val a = 2 * PI * i / 40; 10 + 6 * cos(a) to 10 + 6 * sin(a) })

    @Test
    fun proposesOnlyStrokesThatReadAsShapes() {
        val c = circle()
        val w = scribble()
        val p = ShapeFixProposal.of(listOf(c, w), ShapeConfig())!!
        assertEquals(setOf(c), p.fixes.keys)
        assertTrue(p.fixes.getValue(c) is ShapeItem)
    }

    @Test
    fun nothingToProposeLeavesNull() {
        assertNull(ShapeFixProposal.of(listOf(scribble()), ShapeConfig()))
        val locked = circle().also { it.locked = true }
        assertNull(ShapeFixProposal.of(listOf(locked), ShapeConfig()))
    }

    @Test
    fun applySwapsInPlaceAndKeepsTheRest() {
        val other = scribble()
        val c = circle().also { it.group = 7 }
        val p = ShapeFixProposal.of(listOf(c), ShapeConfig())!!
        val before: List<CanvasItem> = listOf(other, c)
        val after = p.applyTo(before)
        assertSame(other, after[0])
        assertTrue(after[1] is ShapeItem)
        assertEquals(7, after[1].group)
        // The originals are untouched, so undo can put them back exactly.
        assertSame(c, before[1])
    }

    @Test
    fun staleOnceTheSelectionChangesOrMoves() {
        val c = circle()
        val p = ShapeFixProposal.of(listOf(c), ShapeConfig())!!
        assertTrue(p.stillFits(listOf(c)))
        assertFalse(p.stillFits(emptyList()))
        c.applyTransform(com.atlasnotes.core.geometry.Affine.translateBy(10.0, 0.0))
        assertFalse(p.stillFits(listOf(c)))
    }
}
