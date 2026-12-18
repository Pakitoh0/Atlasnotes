package com.atlasnotes.core.infinite

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.EraserSweep
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import org.junit.Assert.*
import org.junit.Test

class EraserSweepTest {
    private fun line(y: Double) = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN),
        listOf(Sample(0.0, y, 0.0), Sample(100.0, y, 1.0, 100.0)))

    private fun InfiniteDocument.sweep(points: List<Pt>, area: Boolean = true) =
        EraseSession(this).also { it.sweep(points, 5.0, area) { false } }

    @Test fun singleLongMoveCutsEveryLineOnce() {
        val originals = List(1000) { line((it % 41).toDouble()) }
        val doc = InfiniteDocument().apply { addAll(originals) }
        val cmd = doc.sweep(listOf(Pt(50.0, -100.0), Pt(50.0, 100.0))).buildCommand()!!
        val result = doc.items.toList()
        assertEquals(2000, result.size)
        for ((left, right) in result.filterIsInstance<Stroke>().chunked(2)) {
            assertEquals(45.0, left.xAt(1), 0.001)
            assertEquals(55.0, right.xAt(0), 0.001)
            assertEquals(0.45, left.samples.last().pressure, 0.001)
            assertEquals(55.0, right.samples.first().t, 0.001)
        }
        cmd.undo()
        assertEquals(originals, doc.items)
        cmd.redo()
        assertEquals(result, doc.items)
    }

    @Test fun disjointCrossingsPreserveTheMiddleAndIgnoreRetracing() {
        val doc = InfiniteDocument().apply { add(line(0.0)) }
        val path = listOf(Pt(75.0, -10.0), Pt(75.0, 10.0), Pt(25.0, 10.0), Pt(25.0, -10.0))
        doc.sweep(path + path.reversed())
        assertEquals(listOf(0.0, 20.0, 30.0, 70.0, 80.0, 100.0),
            doc.items.filterIsInstance<Stroke>().flatMap { it.samples.map { p -> p.x } })
    }

    @Test fun recuttingEarlierFragmentsKeepsOriginalOrderWithUntouchedNeighbours() {
        val originals = listOf(line(0.0), line(20.0), line(40.0), line(60.0))
        val doc = InfiniteDocument().apply { addAll(originals) }
        val session = doc.sweep(listOf(Pt(25.0, -10.0), Pt(25.0, 25.0)))
        session.sweep(listOf(Pt(75.0, 0.0)), 5.0, true) { false }
        val result = doc.items.toList()
        val cmd = session.buildCommand()!!
        cmd.undo()
        assertEquals(originals, doc.items)
        cmd.redo()
        assertEquals(result, doc.items)
    }

    @Test fun wholeModeRespectsLocksAndMisses() {
        val locked = line(1.0).apply { locked = true }
        val far = line(50.0)
        val doc = InfiniteDocument().apply { addAll(listOf(locked, line(0.0), far)) }
        doc.sweep(listOf(Pt(50.0, -10.0), Pt(50.0, 10.0)), false)
        assertEquals(listOf(locked, far), doc.items)
    }

    @Test fun denseCutsMatchSerialSamplesAndPrepareMeshesOnTheEditingThread() {
        val originals = List(257) { line(it / 10.0) }
        val doc = InfiniteDocument().apply { addAll(originals) }
        val control = InfiniteDocument().apply { addAll(originals.map { Stroke(it) }) }
        val thread = Thread.currentThread()
        val meshes = mutableMapOf<Stroke, MeshedItem>()
        val session = EraseSession(doc).apply {
            onMeshPrepared = { stroke, mesh ->
                assertSame(thread, Thread.currentThread())
                assertNull(meshes.put(stroke, mesh))
            }
        }
        for (x in listOf(25.0, 72.0)) {
            val path = listOf(Pt(x, -10.0), Pt(x, 15.0), Pt(x + 2.0, 35.0))
            session.sweep(path, 5.0, true) { false }
            control.sweep(path)
            assertTrue(session.denseGesture)
            assertEquals(control.items.map { (it as Stroke).samples }, doc.items.map { (it as Stroke).samples })
            for ((stroke, mesh) in meshes) {
                val expected = ItemMesher.mesh(stroke)!!
                assertEquals(expected.bounds, mesh.bounds)
                assertArrayEquals(expected.parts.single().mesh.positions, mesh.parts.single().mesh.positions, 0.0)
            }
            assertEquals(514, meshes.size)
            meshes.clear()
        }
        val result = doc.items.toList()
        val command = session.buildCommand()!!
        command.undo()
        assertEquals(originals, doc.items)
        command.redo()
        assertEquals(result, doc.items)
    }

    @Test fun straightRunsKeepTurnsAndReversals() {
        val path = listOf(Pt(1.0, 0.0), Pt(1.0, 1.0), Pt(1.0, 2.0), Pt(1.0, 1.0),
            Pt(2.0, 1.0), Pt(3.0, 1.0))
        assertEquals(listOf(path[0], path[2], path[3], path[5]), EraserSweep(path, 1.0).points)
    }

    @Test fun intervalsAgreeWithIndependentDistanceOracle() {
        val random = kotlin.random.Random(409)
        fun point() = Pt(random.nextDouble(-50.0, 50.0), random.nextDouble(-50.0, 50.0))
        repeat(100) {
            val path = List(6) { point() }
            val sweep = EraserSweep(path, 4.0)
            val a = point()
            val b = point()
            sweep.intersect(a.x, a.y, b.x, b.y)
            for (step in 0..100) {
                val t = step / 100.0
                val p = a + (b - a) * t
                val hit = path.zipWithNext().any { (x, y) ->
                    com.atlasnotes.core.geometry.Geometry.distancePointToSegment(p, x, y) < 4.0
                }
                assertEquals(hit, (0 until sweep.count).any { t in sweep.start(it)..sweep.end(it) })
            }
        }
    }
}
