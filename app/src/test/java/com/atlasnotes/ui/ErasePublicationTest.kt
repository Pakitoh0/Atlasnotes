package com.atlasnotes.ui

import com.atlasnotes.core.infinite.EraseSession
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import org.junit.Assert.*
import org.junit.Test

class ErasePublicationTest {
    private fun line() = Stroke(
        Tool.PEN, ToolDefaults.configFor(Tool.PEN),
        mutableListOf(Sample(0.0, 0.0, 1.0), Sample(100.0, 0.0, 1.0)),
    )

    private class Mirror(val doc: InfiniteDocument) : InfiniteDocument.Listener {
        val visible = doc.items.toMutableSet()
        var meshes = 0
        var orders = 0
        override fun onItemRemoved(item: CanvasItem) { assertTrue(visible.remove(item)) }
        override fun onItemAdded(item: CanvasItem) {
            assertTrue(visible.add(item))
            meshes++
        }
        override fun onOrderChanged() {
            assertEquals(doc.items.toSet(), visible)
            orders++
        }
    }

    @Test fun denseSweepOnlyPublishesSurvivingPiecesAndOneOrder() {
        val originals = List(1000) { line() }
        val doc = InfiniteDocument().apply { addAll(originals) }
        val mirror = Mirror(doc)
        doc.listener = mirror
        val session = EraseSession(doc)
        doc.publishEraseEvent {
            for (x in 40..60 step 5) session.erase(x.toDouble(), 0.0, 6.0, area = true)
        }
        assertSame(mirror, doc.listener)
        assertEquals(1, mirror.orders)
        assertEquals(2000, mirror.meshes)
        val pieces = doc.items.toList()
        for ((left, right) in pieces.filterIsInstance<Stroke>().chunked(2)) {
            assertEquals(34.0, left.xAt(left.sampleCount - 1), 0.001)
            assertEquals(66.0, right.xAt(0), 0.001)
        }
        val command = ErasePublication(session.buildCommand()!!, doc::publishEraseEvent)
        command.undo()
        assertEquals(2, mirror.orders)
        assertEquals(originals, doc.items)
        command.redo()
        assertEquals(3, mirror.orders)
        assertEquals(pieces, doc.items)
    }

    @Test fun unbatchedSweepPublishesIntermediateFragmentsAndFullOrders() {
        val doc = InfiniteDocument().apply { addAll(List(1000) { line() }) }
        val session = EraseSession(doc)
        var orders = 0
        var meshes = 0
        doc.listener = object : InfiniteDocument.Listener {
            override fun onItemAdded(item: CanvasItem) { meshes++ }
            override fun onOrderChanged() { orders++ }
        }
        for (x in 40..60 step 5) session.erase(x.toDouble(), 0.0, 6.0, area = true)
        assertEquals(5000, orders)
        assertEquals(6000, meshes)
    }

    @Test fun wholeEraseAndMissDoNotGenerateMeshes() {
        val doc = InfiniteDocument().apply { add(line()) }
        val mirror = Mirror(doc)
        doc.listener = mirror
        val session = EraseSession(doc)
        doc.publishEraseEvent { session.erase(500.0, 0.0, 6.0, area = false) }
        assertEquals(0, mirror.orders)
        doc.publishEraseEvent { session.erase(50.0, 0.0, 6.0, area = false) }
        assertEquals(1, mirror.orders)
        assertTrue(mirror.visible.isEmpty())
        assertEquals(0, mirror.meshes)
    }
}
