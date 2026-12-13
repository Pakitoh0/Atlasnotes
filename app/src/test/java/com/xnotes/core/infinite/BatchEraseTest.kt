package com.xnotes.core.infinite

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class BatchEraseTest {
    private fun stroke(y: Double) = Stroke(Tool.PEN, ToolConfig(),
        listOf(Sample(0.0, y, 1.0), Sample(100.0, y, 1.0)))

    @Test fun releasingRibbonKeepsBoundsAndRebuildsIdenticalTriangles() {
        val item = stroke(25.0)
        val bounds = item.paintBounds()
        val before = checkNotNull(ItemMesher.mesh(item)).parts.first().mesh
        item.releaseGeometry()
        assertEquals(bounds, item.paintBounds())
        assertFalse(item.hasGeometry)
        val after = checkNotNull(ItemMesher.mesh(item)).parts.first().mesh
        assertArrayEquals(before.positions, after.positions, 0.0)
        assertArrayEquals(before.offsets, after.offsets, 0.0)
        assertArrayEquals(before.indices, after.indices)
    }

    @Test fun mixedCutsKeepExactPainterOrderAndIndex() {
        val random = Random(919)
        repeat(30) {
            val doc = InfiniteDocument()
            val original = List(220) { stroke(it.toDouble()) }
            doc.addAll(original)
            val cuts = original.mapIndexedNotNull { i, item ->
                if (random.nextBoolean()) null else SplitCanvasItems.Split(i, item, List(random.nextInt(4)) { stroke(i + 0.1) })
            }
            val byItem = cuts.associateBy { it.original }
            val after = original.flatMap { byItem[it]?.fragments ?: listOf(it) }
            val command = SplitCanvasItems(doc, cuts.reversed())
            val box = Rect(-10.0, -10.0, 150.0, 300.0)
            repeat(3) {
                command.redo()
                assertEquals(after, doc.items)
                assertEquals(after, doc.itemsIn(box))
                command.undo()
                assertEquals(original, doc.items)
                assertEquals(original, doc.itemsIn(box))
            }
        }
    }

    @Test fun staleBatchDoesNotPartiallyMutate() {
        val doc = InfiniteDocument()
        val items = List(40) { stroke(it.toDouble()) }
        doc.addAll(items)
        val invalid = items.mapIndexed { i, item ->
            SplitCanvasItems.Split(i, if (i == 39) items[0] else item, emptyList())
        }
        assertFalse(doc.applySplits(invalid, false))
        assertEquals(items, doc.items)
        assertEquals(items.size, doc.index.size)
    }

    @Test fun recuttingFragmentsRestoresOriginalsAndGroups() {
        val doc = InfiniteDocument()
        val originals = List(110) { stroke(it.toDouble()).also { s -> s.group = 11 } }
        doc.addAll(originals)
        val drag = EraseSession(doc)
        for (x in listOf(70.0, 25.0, 40.0)) {
            drag.sweep(listOf(Pt(x,-10.0), Pt(x,120.0)), 4.0, true) { false }
        }
        val end = doc.items.toList()
        assertEquals(440, end.size)
        assertTrue(end.all { it.group == 11 })
        val command = checkNotNull(drag.buildCommand())
        command.undo()
        assertEquals(originals, doc.items)
        command.redo()
        assertEquals(end, doc.items)
    }

    @Test fun appendPreservesSnapshotsAndNotifiesOlderListeners() {
        val doc = InfiniteDocument()
        var changes = 0
        doc.listener = object : InfiniteDocument.Listener {
            override fun onOrderChanged() { changes++ }
        }
        val first = stroke(0.0)
        doc.add(first)
        val order = doc.positions()
        doc.contentBounds()
        val second = stroke(1000.0)
        doc.add(second)
        assertEquals(2, changes)
        assertFalse(order.containsKey(second))
        assertTrue(doc.holds(first))
        assertTrue(doc.contentBounds()!!.bottom >= 1000)
        val third = stroke(2000.0)
        doc.add(third)
        assertEquals(2, doc.positions()[third])
    }
}
