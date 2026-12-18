package com.atlasnotes.ui

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.shapes.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasCardsTest {

    private fun table(rows: Int = 3, cols: Int = 2) = CanvasCards.table(Pt(0.0, 0.0), rows, cols, 100.0, 40.0, Rgba(255, 255, 255), 7)
    private val drawn = ShapeItem(ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(9.0, 9.0), Rgba(40, 44, 52), fillRgba = Rgba(255, 241, 150))

    @Test fun onlyCardsAreCards() {
        assertTrue(CanvasCards.isSticky(CanvasCards.sticky(Pt(0.0, 0.0), 180.0)))
        assertTrue(table().all { CanvasCards.isCell(it) && it.group == 7 })
        assertFalse(CanvasCards.isCard(drawn))
    }

    @Test fun gridReadsInOrderWhateverTheZOrder() {
        val cells = table()
        val grid = CanvasCards.gridOf(cells.shuffled(java.util.Random(1)) + drawn)!!
        assertEquals(cells.chunked(2), grid)
    }

    @Test fun brokenTurnedOrMixedGridsAreNone() {
        assertNull(CanvasCards.gridOf(listOf(drawn)))
        assertNull(CanvasCards.gridOf(table().drop(1)))
        assertNull(CanvasCards.gridOf(table().also { it[0].rotation = 0.3 }))
        assertNull(CanvasCards.gridOf(table() + table().onEach { it.group = 8 }))
    }

    @Test fun addedRowAndColumnKeepItAGrid() {
        val grid = CanvasCards.gridOf(table())!!
        val taller = CanvasCards.gridOf(grid.flatten() + CanvasCards.rowAfter(grid))!!
        assertEquals(4, taller.size)
        val wider = CanvasCards.gridOf(taller.flatten() + CanvasCards.columnAfter(taller))!!
        assertEquals(List(4) { 3 }, wider.map { it.size })
    }

    @Test fun inkBelongsToTheCardItLiesWhollyOn() {
        val note = CanvasCards.sticky(Pt(0.0, 0.0), 200.0)
        assertSame(note, CanvasCards.cardFor(Rect(-20.0, -20.0, 40.0, 40.0), listOf<CanvasItem>(note)))
        assertNull(CanvasCards.cardFor(Rect(-20.0, -20.0, 400.0, 10.0), listOf<CanvasItem>(note)))
        assertNull(CanvasCards.cardFor(Rect(1.0, 1.0, 2.0, 2.0), listOf<CanvasItem>(drawn)))
        // Ink may run across a table's cells.
        assertEquals(7, CanvasCards.cardFor(Rect(-90.0, -10.0, 180.0, 10.0), table())?.group)
        note.locked = true
        assertNull(CanvasCards.cardFor(Rect(-20.0, -20.0, 40.0, 40.0), listOf<CanvasItem>(note)))
    }
}
