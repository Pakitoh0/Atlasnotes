package com.atlasnotes.core.infinite

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.shapes.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.IdentityHashMap
import kotlin.random.Random

/**
 * AN4-03: the index is checked against a linear scan, the oracle, over seeded random worlds and
 * edits. Whatever the layout (sparse, one dense clump, far from the origin, negative, with items
 * far wider than a cell) and after any mix of insert, move and remove, a query must return exactly
 * the items whose paint bounds meet the rectangle, each one once.
 */
class SpatialIndexOracleTest {
    private fun line(x: Double, y: Double, w: Double, h: Double): ShapeItem =
        ShapeItem(ShapeKind.LINE, Pt(x, y), Pt(x + w, y + h), Rgba(1, 2, 3, 255), 2.0, null)

    private fun oracle(items: List<CanvasItem>, rect: Rect): Set<CanvasItem> =
        items.filter { it.paintBounds().intersects(rect) }.toCollection(java.util.Collections.newSetFromMap(IdentityHashMap()))

    private fun check(label: String, index: SpatialIndex, items: List<CanvasItem>, rng: Random, queries: Int, spread: Double, around: Pt = Pt(0.0, 0.0)) {
        repeat(queries) {
            val w = rng.nextDouble(1.0, spread / 4); val h = rng.nextDouble(1.0, spread / 4)
            val rect = Rect(around.x + rng.nextDouble(-spread, spread), around.y + rng.nextDouble(-spread, spread), w, h)
            val got = index.query(rect)
            assertEquals("$label: an item came back twice for $rect", got.size, got.toCollection(java.util.Collections.newSetFromMap(IdentityHashMap<CanvasItem, Boolean>())).size)
            assertEquals("$label: query $rect disagrees with the linear scan", oracle(items, rect).size, got.size)
            assertTrue("$label: query $rect returned an item the scan did not", got.all { g -> items.any { it === g && it.paintBounds().intersects(rect) } })
        }
    }

    private fun world(rng: Random, n: Int, spread: Double, around: Pt, maxSize: Double): List<CanvasItem> =
        List(n) { line(around.x + rng.nextDouble(-spread, spread), around.y + rng.nextDouble(-spread, spread), rng.nextDouble(-maxSize, maxSize), rng.nextDouble(-maxSize, maxSize)) }

    @Test fun aSparseWorldMatchesTheScan() {
        val rng = Random(1); val items = world(rng, 800, 200_000.0, Pt(0.0, 0.0), 300.0)
        val index = SpatialIndex().also { i -> items.forEach(i::insert) }
        check("sparse", index, items, rng, 400, 200_000.0)
    }

    @Test fun oneDenseClumpMatchesTheScan() {
        val rng = Random(2); val items = world(rng, 3000, 600.0, Pt(0.0, 0.0), 40.0)
        val index = SpatialIndex().also { i -> items.forEach(i::insert) }
        check("dense", index, items, rng, 300, 700.0)
    }

    @Test fun aWorldFarFromTheOriginMatchesTheScan() {
        val rng = Random(3); val far = Pt(9_000_000.0, -7_500_000.0)
        val items = world(rng, 1500, 5_000.0, far, 120.0)
        val index = SpatialIndex().also { i -> items.forEach(i::insert) }
        check("far", index, items, rng, 300, 5_000.0, far)
    }

    @Test fun negativeQuadrantsMatchTheScan() {
        val rng = Random(4); val items = world(rng, 1500, 8_000.0, Pt(-20_000.0, -20_000.0), 200.0)
        val index = SpatialIndex().also { i -> items.forEach(i::insert) }
        check("negative", index, items, rng, 300, 8_000.0, Pt(-20_000.0, -20_000.0))
    }

    @Test fun itemsFarWiderThanACellStillMatchTheScan() {
        val rng = Random(5)
        val items = world(rng, 600, 20_000.0, Pt(0.0, 0.0), 150.0) +
            List(25) { line(rng.nextDouble(-20_000.0, 20_000.0), rng.nextDouble(-20_000.0, 20_000.0), rng.nextDouble(40_000.0, 90_000.0), rng.nextDouble(-60_000.0, 60_000.0)) }
        val index = SpatialIndex().also { i -> items.forEach(i::insert) }
        check("oversized", index, items, rng, 400, 25_000.0)
    }

    @Test fun anyMixOfInsertMoveAndRemoveKeepsMatchingTheScan() {
        val rng = Random(6); val live = world(rng, 700, 10_000.0, Pt(0.0, 0.0), 200.0).toMutableList()
        val index = SpatialIndex().also { i -> live.forEach(i::insert) }
        repeat(60) { round ->
            repeat(40) {
                when (rng.nextInt(3)) {
                    0 -> line(rng.nextDouble(-10_000.0, 10_000.0), rng.nextDouble(-10_000.0, 10_000.0), rng.nextDouble(-250.0, 250.0), rng.nextDouble(-250.0, 250.0)).also { live.add(it); index.insert(it) }
                    1 -> if (live.isNotEmpty()) live.removeAt(rng.nextInt(live.size)).also(index::remove)
                    else -> if (live.isNotEmpty()) live[rng.nextInt(live.size)].also { it.translate(rng.nextDouble(-3000.0, 3000.0), rng.nextDouble(-3000.0, 3000.0)); index.update(it) }
                }
            }
            assertEquals("after round $round the index holds the live items", live.size, index.size)
            check("mutations round $round", index, live, rng, 20, 12_000.0)
        }
    }

    @Test fun removingEveryItemLeavesNothingToFind() {
        val rng = Random(7); val items = world(rng, 500, 5_000.0, Pt(0.0, 0.0), 100.0)
        val index = SpatialIndex().also { i -> items.forEach(i::insert) }
        items.shuffled(rng).forEach(index::remove)
        assertEquals(0, index.size)
        assertTrue(index.query(Rect(-6_000.0, -6_000.0, 12_000.0, 12_000.0)).isEmpty())
    }

    /** Informational baseline, read from the test report: it asserts nothing about time. */
    @Test fun baselineOfInsertAndQueryTimeByDensity() {
        for (n in listOf(1_000, 10_000, 100_000)) {
            val rng = Random(n); val items = world(rng, n, 50_000.0, Pt(0.0, 0.0), 60.0)
            val index = SpatialIndex()
            val t0 = System.nanoTime(); items.forEach(index::insert); val ins = (System.nanoTime() - t0) / 1e6
            val view = Rect(-1_000.0, -700.0, 2_000.0, 1_400.0)
            repeat(50) { index.query(view) } // warm up
            val t1 = System.nanoTime(); var hits = 0; repeat(500) { hits += index.query(view).size }; val q = (System.nanoTime() - t1) / 5e8
            val t2 = System.nanoTime(); repeat(50) { oracle(items, view) }; val lin = (System.nanoTime() - t2) / 5e7
            println("BASELINE n=$n insert=${"%.0f".format(ins)}ms query=${"%.3f".format(q)}ms linear=${"%.3f".format(lin)}ms hitsPerQuery=${hits / 500}")
        }
    }
}
