package com.atlasnotes.core.infinite

import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** AN4-04 gate: LOD never mutates ink, round-trips to full quality, is monotone, deterministic, bounded and seamless. */
class LodGateTest {

    private fun curvy(n: Int = 300) = Stroke(
        Tool.PEN, ToolDefaults.configFor(Tool.PEN),
        MutableList(n) { Sample(it * 3.0, 40.0 * sin(it * 0.15), 0.6 + 0.3 * sin(it * 0.07)) },
    )

    private fun line(n: Int = 200) = Stroke(
        Tool.PEN, ToolDefaults.configFor(Tool.PEN),
        MutableList(n) { Sample(it * 5.0, 10.0, 1.0) }, straight = false,
    )

    private fun mesh(s: Stroke, level: Int) =
        ItemMesher.mesh(s, Lod.toleranceFor(level))!!.parts.single().mesh

    private fun assertSameMesh(a: MeshData, b: MeshData) {
        assertArrayEquals(a.positions, b.positions, 0.0)
        assertArrayEquals(a.offsets, b.offsets, 0.0)
        assertArrayEquals(a.indices, b.indices)
    }

    private fun dump(s: Stroke) = s.samples.map { Triple(it.x, it.y, it.pressure) }

    @Test fun lodNeverTouchesTheOriginalItem() {
        val s = curvy()
        val before = dump(s)
        val boundsBefore = s.paintBounds()
        for (level in 0 until Lod.LEVELS) mesh(s, level)
        assertEquals(before, dump(s))
        assertEquals(boundsBefore, s.paintBounds())
    }

    @Test fun lodDoesNotChangeTheLosslessMeshOfTheSameItem() {
        val s = curvy()
        val first = mesh(s, 0)
        for (level in Lod.LEVELS - 1 downTo 1) mesh(s, level)
        assertSameMesh(first, mesh(s, 0))
    }

    @Test fun backToHighZoomRecoversMaximumQuality() {
        val s = curvy()
        val fresh = mesh(curvy(), Lod.levelFor(64.0))
        mesh(s, Lod.levelFor(0.01)) // zoom far out first
        val back = mesh(s, Lod.levelFor(64.0))
        assertSameMesh(fresh, back)
    }

    @Test fun vertexCountNeverGrowsAsDetailDrops() {
        for (s in listOf(curvy(), line())) {
            var last = Int.MAX_VALUE
            for (level in 0 until Lod.LEVELS) {
                val m = mesh(s, level)
                assertTrue("a visible stroke must keep vertices at level $level", m.vertexCount > 0 && !m.isEmpty)
                assertTrue("level $level has ${m.vertexCount} > $last", m.vertexCount <= last)
                last = m.vertexCount
            }
        }
    }

    @Test fun singleDotStaysVisibleAtEveryLevel() {
        val dot = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(5.0, 5.0, 1.0)))
        for (level in 0 until Lod.LEVELS) assertTrue(ItemMesher.mesh(dot, Lod.toleranceFor(level))?.parts?.single()?.mesh?.isEmpty == false)
    }

    @Test fun meshingIsDeterministic() {
        for (level in 0 until Lod.LEVELS) assertSameMesh(mesh(curvy(), level), mesh(curvy(), level))
        val s = curvy()
        assertSameMesh(mesh(s, 2), mesh(s, 2))
    }

    @Test fun indicesAlwaysPointInsideTheMesh() {
        for (level in 0 until Lod.LEVELS) {
            val m = mesh(curvy(), level)
            assertEquals(0, m.indices.size % 3)
            assertTrue(m.indices.all { it in 0 until m.vertexCount })
        }
    }

    @Test fun churnDoesNotGrowTheAllocatorWithoutBound() {
        val a = SlotAllocator(4096)
        val live = ArrayDeque<Pair<Int, Int>>()
        var grown = 0
        repeat(5000) { i ->
            val count = 50 + (i * 37) % 200 // item sizes vary like real meshes
            var off = a.allocate(count)
            if (off == null) { // what the uploader does: grow, once, then retry
                a.grow(a.grownCapacity(count)!!); grown++
                off = a.allocate(count)
            }
            live.addLast(off!! to count)
            if (live.size > 20) live.removeFirst().let { (o, c) -> a.free(o, c) }
        }
        val liveTotal = live.sumOf { it.second }
        assertEquals(liveTotal, a.used)
        // 20 live items of <=249 slots: the buffer must stay near that, not near 5000 * 150.
        assertTrue("capacity ${a.capacity} grew past the live set", a.capacity <= 4096 + 20 * 250 * 2)
        assertTrue("end ${a.end} should stay within capacity", a.end <= a.capacity)
        live.forEach { (o, c) -> a.free(o, c) }
        assertEquals(0, a.used)
        assertEquals("fully freed space is reclaimed", 0, a.end)
    }

    @Test fun consecutiveSegmentsLeaveNoSeam() {
        val m = mesh(line(), 0)
        // Every triangle's x-span, sorted: the union must cover [minX, maxX] with no gap.
        val spans = (0 until m.triangleCount).map { t ->
            val xs = (0..2).map { m.positions[2 * m.indices[3 * t + it]] }
            xs.min() to xs.max()
        }.sortedBy { it.first }
        var reach = spans.first().second
        for ((lo, hi) in spans) {
            assertTrue("gap between x=$reach and x=$lo", lo <= reach + 1e-9)
            if (hi > reach) reach = hi
        }
        assertEquals(m.positions.indices.filter { it % 2 == 0 }.maxOf { m.positions[it] }, reach, 1e-9)
    }

    @Test fun straightRunSharesItsJoinVerticesExactly() {
        val m = mesh(line(), 0)
        // Collinear joins reuse the same rim positions, so distinct x values stay near one per sample.
        val distinctX = (0 until m.vertexCount).map { m.positions[2 * it] }.distinct().size
        assertTrue("got $distinctX distinct x positions for 200 samples", distinctX <= 200 + 2 * StrokeTessellator.MAX_CIRCLE_SEGMENTS)
    }
}
