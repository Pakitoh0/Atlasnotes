package com.atlasnotes.core.infinite

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.history.Command
import com.atlasnotes.core.history.MoveItems
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.shapes.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.random.Random

/**
 * AN4-03: [InfiniteDocument] keeps its spatial index coherent through add, erase, move, split and
 * undo/redo. After every step: each item is held once (identity), the index holds exactly the live
 * items, and the viewport query equals a linear scan over [InfiniteDocument.items], in z order.
 */
class InfiniteIndexConsistencyTest {
    private fun line(x: Double, y: Double, w: Double, h: Double): ShapeItem =
        ShapeItem(ShapeKind.LINE, Pt(x, y), Pt(x + w, y + h), Rgba(1, 2, 3, 255), 2.0, null)

    private fun idSet(items: Collection<CanvasItem>) =
        Collections.newSetFromMap(IdentityHashMap<CanvasItem, Boolean>()).also { it.addAll(items) }

    private fun assertCoherent(label: String, doc: InfiniteDocument, rng: Random, spread: Double, queries: Int = 12) {
        assertEquals("$label: an item is listed twice", doc.items.size, idSet(doc.items).size)
        assertEquals("$label: index size differs from item count", doc.itemCount, doc.index.size)
        assertEquals("$label: index holds a different set", idSet(doc.items), idSet(doc.contentBounds()?.let { doc.index.query(Rect(it.x - 10, it.y - 10, it.w + 20, it.h + 20)) } ?: emptyList()))
        repeat(queries) {
            val rect = Rect(rng.nextDouble(-spread, spread), rng.nextDouble(-spread, spread), rng.nextDouble(1.0, spread / 2), rng.nextDouble(1.0, spread / 2))
            val got = doc.itemsIn(rect)
            val want = doc.items.filter { it.paintBounds().intersects(rect) }
            assertEquals("$label: $rect result size", want.size, got.size)
            for (i in want.indices) assertSame("$label: $rect order/identity at $i", want[i], got[i])
        }
    }

    @Test fun anItemCrossingManyCellsIsReturnedOnce() {
        val doc = InfiniteDocument()
        val wide = line(-5_000.0, -5_000.0, 10_000.0, 9_000.0) // ~20x18 cells, still binned
        doc.add(wide)
        val hits = doc.itemsIn(Rect(-6_000.0, -6_000.0, 12_000.0, 12_000.0))
        assertEquals(1, hits.size)
        assertSame(wide, hits[0])
        assertEquals(1, doc.index.size)
    }

    @Test fun anOversizedItemIsFoundAndForgottenLikeAnyOther() {
        val doc = InfiniteDocument()
        val huge = line(-100_000.0, 0.0, 200_000.0, 10.0) // well past 64 cells
        val small = line(10.0, 10.0, 5.0, 5.0)
        doc.addAll(listOf(huge, small))
        val view = Rect(50_000.0, -50.0, 100.0, 100.0)
        assertEquals(listOf(huge), doc.itemsIn(view))
        assertEquals(2, doc.itemsIn(Rect(0.0, 0.0, 50.0, 50.0)).size)
        val erase = EraseCanvasItems.capture(doc, listOf(huge))
        erase.redo()
        assertTrue(doc.itemsIn(view).isEmpty())
        erase.undo()
        assertEquals(listOf(huge), doc.itemsIn(view))
        assertEquals(listOf(huge, small), doc.items)
        OnCanvas(doc, MoveItems(listOf(huge), 0.0, 90_000.0), listOf(huge)).redo()
        assertTrue(doc.itemsIn(view).isEmpty())
        assertEquals(listOf(huge), doc.itemsIn(Rect(0.0, 89_990.0, 10.0, 40.0)))
        assertEquals(2, doc.index.size)
    }

    @Test fun anItemMovedBetweenOversizedAndBinnedKeepsOneEntry() {
        val doc = InfiniteDocument()
        val a = line(0.0, 0.0, 100.0, 100.0)
        doc.add(a)
        // Stretch it past 64 cells in place, then shrink it back.
        (a as ShapeItem).end = Pt(200_000.0, 100.0)
        doc.itemChanged(a)
        assertEquals(1, doc.index.size)
        assertEquals(listOf<CanvasItem>(a), doc.itemsIn(Rect(150_000.0, 90.0, 10.0, 20.0)))
        a.end = Pt(100.0, 100.0)
        doc.itemChanged(a)
        assertEquals(1, doc.index.size)
        assertTrue(doc.itemsIn(Rect(150_000.0, 90.0, 10.0, 20.0)).isEmpty())
        assertEquals(listOf<CanvasItem>(a), doc.itemsIn(Rect(10.0, 10.0, 5.0, 5.0)))
    }

    @Test fun addingTheSameItemTwiceDoesNotDuplicateTheIndexEntry() {
        // Command redo guards with containsRef; the index itself must also tolerate a re-insert.
        val doc = InfiniteDocument()
        val a = line(0.0, 0.0, 3_000.0, 3_000.0)
        doc.add(a)
        doc.index.insert(a)
        assertEquals(1, doc.index.size)
        assertEquals(1, doc.itemsIn(Rect(-10.0, -10.0, 4_000.0, 4_000.0)).size)
        val cmd = AddCanvasItem(doc, a)
        cmd.redo(); cmd.redo()
        assertEquals(1, doc.itemCount)
    }

    /** Random edits with a seeded RNG, then undo everything and redo everything, checking each step. */
    private fun fuzz(seed: Int, steps: Int, spread: Double, maxSize: Double, hugeEvery: Int) {
        val rng = Random(seed)
        val doc = InfiniteDocument()
        fun fresh(): ShapeItem =
            if (hugeEvery > 0 && rng.nextInt(hugeEvery) == 0) line(rng.nextDouble(-spread, spread), rng.nextDouble(-spread, spread), rng.nextDouble(40_000.0, 120_000.0) * (if (rng.nextBoolean()) 1 else -1), rng.nextDouble(-50_000.0, 50_000.0))
            else line(rng.nextDouble(-spread, spread), rng.nextDouble(-spread, spread), rng.nextDouble(-maxSize, maxSize), rng.nextDouble(-maxSize, maxSize))

        val done = ArrayList<Command>()
        val snapshots = ArrayList<List<CanvasItem>>() // doc.items after done[i]
        val initial = emptyList<CanvasItem>()
        for (step in 0 until steps) {
            val live = doc.items
            val cmd: Command = when (rng.nextInt(6)) {
                0 -> fresh().let { doc.add(it); AddCanvasItem(doc, it) }
                1 -> List(rng.nextInt(1, 6)) { fresh() }.let { doc.addAll(it); AddCanvasItems(doc, it) }
                2 -> if (live.isEmpty()) continue else {
                    val gone = live.shuffled(rng).take(rng.nextInt(1, minOf(5, live.size) + 1))
                    EraseCanvasItems.capture(doc, gone).also { it.redo() }
                }
                3 -> if (live.isEmpty()) continue else {
                    val moved = live.shuffled(rng).take(rng.nextInt(1, minOf(5, live.size) + 1))
                    OnCanvas(doc, MoveItems(moved, rng.nextDouble(-5_000.0, 5_000.0), rng.nextDouble(-5_000.0, 5_000.0)), moved).also { it.redo() }
                }
                4 -> if (live.isEmpty()) continue else {
                    val orig = live[rng.nextInt(live.size)]
                    val frags = List(rng.nextInt(0, 4)) { fresh() }
                    val at = doc.replaceItem(orig, frags)
                    SplitCanvasItems(doc, listOf(SplitCanvasItems.Split(at, orig, frags)))
                }
                else -> if (live.isEmpty()) continue else {
                    val before = live.toList(); val after = live.shuffled(rng)
                    ReplaceCanvasItems(doc, before, after).also { it.redo() }
                }
            }
            done.add(cmd); snapshots.add(doc.items.toList())
            assertCoherent("seed $seed step $step", doc, rng, spread)
        }
        assertTrue("fuzz did not exercise enough edits", done.size > steps / 2)
        // Undo everything, each time landing on the state before that command.
        for (i in done.indices.reversed()) {
            done[i].undo()
            val want = if (i == 0) initial else snapshots[i - 1]
            assertTrue("seed $seed undo $i: item list differs from before the edit", sameOrder(want, doc.items))
            assertCoherent("seed $seed undo $i", doc, rng, spread, 4)
        }
        assertTrue(doc.isEmpty); assertEquals(0, doc.index.size)
        for (i in done.indices) {
            done[i].redo()
            assertTrue("seed $seed redo $i: item list differs from after the edit", sameOrder(snapshots[i], doc.items))
            assertCoherent("seed $seed redo $i", doc, rng, spread, 4)
        }
    }

    @Test fun seededEditsMatchTheLinearScanThroughUndoAndRedo() = listOf(11, 12, 13).forEach { fuzz(it, 150, 20_000.0, 400.0, 0) }

    @Test fun aDenseClumpWithCellCrossingItemsStaysCoherent() = fuzz(21, 150, 1_500.0, 1_200.0, 0)

    @Test fun hugeItemsMixedIntoTheEditsStayCoherent() = listOf(31, 32).forEach { fuzz(it, 120, 20_000.0, 800.0, 6) }
}
