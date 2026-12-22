package com.atlasnotes.canvas

import com.atlasnotes.core.FakeSurfaceFactory
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.history.History
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import com.atlasnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** AN3-04: deleting a selection through the real controller, then undo and redo, keeps every item in its layer. */
class DeleteSelectionUndoTest {
    private fun dot(x: Double, y: Double): Stroke =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(x, y, 1.0)))

    private class Rig(pages: List<Page>) {
        val history = History()
        val state = CanvasState(Document(pages.toMutableList()), FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800; viewportH = 1000; relayout()
        }
        val ctrl = InteractionController(state, history, FakeTextMeasurer(), requestRender = {})
        fun orders() = state.document.pages.map { it.items.toList() }
    }

    @Test fun deletingEverythingThenUndoKeepsTheOrder() {
        val page = Page(200.0, 200.0, MutableList<CanvasItem>(5) { dot(10.0 + it * 30, 20.0) })
        val rig = Rig(listOf(page)); val before = rig.orders()
        rig.ctrl.selectAll(); rig.ctrl.deleteSelection()
        assertTrue(page.items.isEmpty())
        rig.history.undo()
        assertEquals(before, rig.orders())
    }

    @Test fun deleteUndoRedoRunsCleanlyThreeTimes() {
        val page = Page(200.0, 200.0, MutableList<CanvasItem>(4) { dot(10.0 + it * 30, 60.0) })
        val rig = Rig(listOf(page)); val before = rig.orders()
        rig.ctrl.selectAll(); rig.ctrl.deleteSelection()
        repeat(3) {
            rig.history.undo(); assertEquals(before, rig.orders())
            rig.history.redo(); assertTrue(page.items.isEmpty())
        }
    }

    @Test fun deletingOnTwoPagesAtOnceBringsBackEachPageInItsOwnOrder() {
        val a = Page(200.0, 200.0, MutableList<CanvasItem>(3) { dot(10.0 + it * 30, 20.0) })
        val b = Page(200.0, 200.0, MutableList<CanvasItem>(3) { dot(10.0 + it * 30, 120.0) })
        val rig = Rig(listOf(a, b)); val before = rig.orders()
        rig.ctrl.selectAll(); rig.ctrl.deleteSelection()
        rig.history.undo()
        assertEquals(before, rig.orders())
    }

    @Test fun anItemDrawnAfterTheDeleteAndUndoGoesOnTop() {
        val page = Page(200.0, 200.0, MutableList<CanvasItem>(3) { dot(10.0 + it * 30, 20.0) })
        val rig = Rig(listOf(page)); val before = rig.orders()[0]
        rig.ctrl.selectAll(); rig.ctrl.deleteSelection(); rig.history.undo()
        val fresh = dot(150.0, 150.0); page.items.add(fresh)
        assertEquals(before + fresh, page.items.toList())
    }

    @Test fun anEmptySelectionDeletesAndRecordsNothing() {
        val page = Page(200.0, 200.0, MutableList<CanvasItem>(2) { dot(10.0, 10.0 + it * 30) })
        val rig = Rig(listOf(page))
        rig.ctrl.deleteSelection()
        assertTrue(!rig.history.canUndo)
        assertEquals(2, page.items.size)
    }

    @Test fun lockingAndUnlockingAreEditsToSave() {
        val item = dot(10.0, 20.0)
        val rig = Rig(listOf(Page(200.0, 200.0, mutableListOf<CanvasItem>(item))))
        rig.state.document.dirty = false
        rig.ctrl.selectAll(); rig.ctrl.lockSelection()
        assertTrue(item.locked && rig.state.document.dirty)
        rig.state.document.dirty = false
        rig.ctrl.unlockItem(item)
        assertTrue(!item.locked && rig.state.document.dirty)
    }
}
