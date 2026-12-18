package com.atlasnotes.core.infinite

import com.atlasnotes.canvas.HandleId
import com.atlasnotes.canvas.SelectionMath
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.history.History
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random

/**
 * AN5-02 gate: partial erase, lasso and history on the infinite canvas. Complements
 * EraseSessionTest / CanvasSelectionTest with exact-sample, single-transaction, edge and
 * oracle checks.
 */
class EraseLassoGateTest {

    /** Horizontal stroke, one sample every 5 px; every coordinate is exact in float. */
    private fun line(length: Int, y: Double = 0.0, width: Double = 3.0): Stroke = Stroke(
        Tool.PEN,
        ToolDefaults.configFor(Tool.PEN).copy(baseWidth = width),
        (0..length / 5).map { Sample(it * 5.0, y, 1.0) }.toMutableList(),
    )

    private fun image(x: Double, y: Double, w: Double = 10.0, h: Double = 10.0) =
        ImageItem(ImageData(File("none"), 10, 10), Rect(x, y, w, h))

    private fun docOf(vararg items: CanvasItem) = InfiniteDocument().apply { addAll(items.toList()) }

    private fun xs(s: Stroke) = (0 until s.sampleCount).map { s.xAt(it) }
    private fun ys(s: Stroke) = (0 until s.sampleCount).map { s.yAt(it) }

    private fun square(l: Double, t: Double, size: Double) =
        listOf(Pt(l, t), Pt(l + size, t), Pt(l + size, t + size), Pt(l, t + size))

    // --- (1) partial erase keeps the samples outside and cuts at the circle ---

    @Test fun erasingTheMiddleKeepsTheSamplesOutsideAndCutsAtTheCircle() {
        val stroke = line(100, y = 7.0)
        val doc = docOf(line(10, y = 50.0), stroke, line(10, y = 90.0))
        val before = doc.items.toList()
        val original = xs(stroke)
        val s = EraseSession(doc)
        s.erase(50.0, 7.0, 12.0, area = true)

        val frags = doc.items.filterIsInstance<Stroke>().filter { it !== stroke && ys(it).all { y -> y == 7.0 } }
        assertEquals(2, frags.size)
        val kept = frags.flatMap { xs(it) }
        val expected = (original.filter { Math.abs(it - 50.0) > 12.0 } + listOf(38.0, 62.0)).sorted()
        assertEquals("none lost outside the circle, the cut ends the only new ones, order kept", expected, kept)
        assertEquals(kept.sorted(), kept)
        assertTrue("fragments sit where the original was, between its neighbours",
            doc.items.indexOf(frags[0]) == 1 && doc.items.indexOf(frags[1]) == 2 && doc.itemCount == 4)

        s.buildCommand()!!.undo()
        assertEquals(before.size, doc.itemCount)
        for (i in before.indices) assertSame("slot $i back in its layer", before[i], doc.items[i])
        assertEquals("the original stroke is untouched", original, xs(stroke))
        assertEquals(ys(stroke), List(stroke.sampleCount) { 7.0 })
    }

    // --- (2) one undo transaction per gesture ---

    @Test fun aGestureTouchingManyStrokesIsOneUndoStep() {
        val strokes = (0 until 5).map { line(100, y = it * 10.0) }
        val doc = docOf(*strokes.toTypedArray())
        val before = doc.items.toList()
        val history = History()
        val s = EraseSession(doc)
        // The pen drags across all five rows in several steps.
        for (step in 0 until 12) s.erase(50.0, step * 4.0, 6.0, area = true)
        history.push(s.buildCommand()!!)
        assertTrue(doc.items.none { it in strokes })
        assertTrue(history.canUndo)

        history.undo()
        assertFalse("a single undo empties the history", history.canUndo)
        assertEquals(before.size, doc.itemCount)
        for (i in before.indices) assertSame(before[i], doc.items[i])

        history.redo()
        assertTrue(doc.items.none { it in strokes })
        history.undo()
        for (i in before.indices) assertSame(before[i], doc.items[i])
    }

    @Test fun twoGesturesAreTwoUndoSteps() {
        val a = line(100, 0.0)
        val b = line(100, 100.0)
        val doc = docOf(a, b)
        val history = History()
        for (y in listOf(0.0, 100.0)) {
            val s = EraseSession(doc)
            s.erase(50.0, y, 8.0, area = true)
            history.push(s.buildCommand()!!)
        }
        history.undo()
        assertTrue(doc.items.contains(b) && !doc.items.contains(a))
        history.undo()
        assertEquals(listOf<CanvasItem>(a, b), doc.items)
        assertFalse(history.canUndo)
    }

    // --- (3) a path that misses changes nothing ---

    @Test fun anEraseThatMissesLeavesDocAndHistoryUntouched() {
        val a = line(100, 0.0)
        val img = image(20.0, 40.0)
        val doc = docOf(a, img)
        val snapshot = doc.items.toList()
        val x0 = xs(a)
        val history = History()
        val s = EraseSession(doc)
        for (area in listOf(true, false)) {
            assertNull(s.erase(50.0, 30.0, 8.0, area))
            assertNull("near the stroke but not touching it", s.erase(50.0, 12.0, 8.0, area))
            assertNull("far away", s.erase(10_000.0, -10_000.0, 8.0, area))
        }
        assertTrue(s.isEmpty)
        val cmd = s.buildCommand()
        assertNull(cmd)
        cmd?.let { history.push(it) }
        assertFalse(history.canUndo)
        assertEquals(snapshot.size, doc.itemCount)
        for (i in snapshot.indices) assertSame(snapshot[i], doc.items[i])
        assertEquals(x0, xs(a))
    }

    @Test fun anEraseThatOnlyTouchesAnImageChangesNothing() {
        val img = image(0.0, 0.0)
        val doc = docOf(img)
        val s = EraseSession(doc)
        assertNull(s.erase(5.0, 5.0, 20.0, area = true))
        assertNull(s.buildCommand())
        assertEquals(listOf<CanvasItem>(img), doc.items)
    }

    // --- (4) lasso semantics ---

    private val lasso = square(0.0, 0.0, 100.0)

    @Test fun anItemWhollyInsideIsSelectedAndOneWhollyOutsideIsNot() {
        val inside = image(40.0, 40.0)
        val outside = image(300.0, 300.0)
        assertEquals(listOf<CanvasItem>(inside), SelectionMath.lassoMembers(listOf(inside, outside), lasso))
    }

    @Test fun anItemTouchingTheLassoEdgeIsIn() {
        val onEdge = image(100.0, 40.0)            // its left side lies exactly on the lasso's right edge
        val cornerOnly = image(100.0, 100.0)       // touches only at the corner point
        val justOut = image(100.5, 40.0)
        val hits = SelectionMath.lassoMembers(listOf(onEdge, cornerOnly, justOut), lasso)
        assertTrue(onEdge in hits)
        assertTrue(cornerOnly in hits)
        assertFalse(justOut in hits)
    }

    @Test fun anItemCrossingTheLassoIsIntersectedNotOnlyContained() {
        val crossing = image(90.0, 40.0, 100.0, 10.0)
        val swallowing = image(-50.0, -50.0, 300.0, 300.0) // the lasso lies wholly inside it
        val hits = SelectionMath.lassoMembers(listOf(crossing, swallowing), lasso)
        assertTrue(crossing in hits)
        // KNOWN GAP candidate: pinned as the current behaviour, whichever way it goes.
        assertEquals("an item that wraps the whole lasso without a vertex or edge in it",
            false, swallowing in hits)
    }

    @Test fun aThickStrokeIsReachedByItsInkNotJustItsCentreline() {
        val thick = line(40, y = 108.0, width = 20.0)  // centreline 8 px below the lasso, ink reaches 10
        val thin = line(40, y = 108.0, width = 2.0)    // ink reaches 1: stays out
        val farThick = line(40, y = 125.0, width = 20.0)
        val hits = SelectionMath.lassoMembers(listOf(thick, thin, farThick), lasso)
        assertTrue("ink radius 10 > gap 8", thick in hits)
        assertFalse(thin in hits)
        assertFalse(farThick in hits)
    }

    @Test fun overlappingItemsAreAllSelectedInPaintOrder() {
        val a = line(80, 20.0)
        val b = line(80, 20.0)       // exactly on top of a
        val c = image(30.0, 10.0, 40.0, 40.0)
        val doc = docOf(a, b, c)
        val hits = SelectionMath.lassoMembers(doc.items, lasso)
        assertEquals(listOf<CanvasItem>(a, b, c), hits)
    }

    @Test fun aLassoOfTwoPointsOrFewerSelectsNothing() {
        assertTrue(SelectionMath.lassoMembers(listOf(image(1.0, 1.0)), listOf(Pt(0.0, 0.0), Pt(100.0, 100.0))).isEmpty())
        assertTrue(SelectionMath.lassoMembers(listOf(image(1.0, 1.0)), emptyList()).isEmpty())
    }

    @Test fun lockedItemsAreNeverSelected() {
        val locked = image(40.0, 40.0).also { it.locked = true }
        assertTrue(SelectionMath.lassoMembers(listOf(locked), lasso).isEmpty())
    }

    @Test fun movingAndScalingALassoSelectionUndoesToExactPositions() {
        val s1 = line(60, 20.0, width = 6.0)
        val s2 = line(60, 50.0)
        val img = image(10.0, 70.0, 30.0, 20.0)
        val far = image(500.0, 500.0)
        val doc = docOf(s1, s2, img, far)
        val before = listOf(xs(s1) to ys(s1), xs(s2) to ys(s2))
        val imgBefore = img.rect.copy()
        val farBefore = far.rect.copy()
        val widthBefore = s1.config.baseWidth

        val sel = CanvasSelection(doc)
        sel.select(SelectionMath.lassoMembers(doc.itemsIn(Rect.bounding(lasso)), lasso))
        assertEquals(setOf<CanvasItem>(s1, s2, img), sel.items.toSet())
        val history = History()

        // move
        sel.beginTransform()
        sel.moveLive(37.0, -13.0)
        history.push(sel.buildCommand(movedOnly = true, dx = 37.0, dy = -13.0)!!)
        assertEquals(47.0, img.rect.x, 1e-9)
        assertEquals(37.0, s1.xAt(0), 1e-6)

        // scale
        sel.refreshBox()
        sel.beginTransform()
        sel.resizeLive(HandleId.BR, Pt(400.0, 400.0))
        history.push(sel.buildCommand(movedOnly = false)!!)
        assertTrue("scaled", img.rect.w > 30.0)
        assertTrue(s1.config.baseWidth > widthBefore)

        history.undo()
        history.undo()
        assertEquals(before[0].first, xs(s1))
        assertEquals(before[0].second, ys(s1))
        assertEquals(before[1].first, xs(s2))
        assertEquals(before[1].second, ys(s2))
        assertEquals(imgBefore, img.rect)
        assertEquals(farBefore, far.rect)
        assertEquals(widthBefore, s1.config.baseWidth, 0.0)
        // the index follows the undo: the moved item is found at home again
        assertTrue(img in doc.itemsIn(Rect(10.0, 70.0, 30.0, 20.0)))
        assertFalse(img in doc.itemsIn(Rect(47.0, 57.0, 30.0, 20.0)))
    }

    // --- (5) index lasso == linear lasso ---

    @Test fun lassoOverTheIndexMatchesALinearScanOf2000Items() {
        val rnd = Random(20_26_12_10L)
        val items = ArrayList<CanvasItem>()
        repeat(2000) {
            val x = rnd.nextDouble() * 20_000 - 10_000
            val y = rnd.nextDouble() * 20_000 - 10_000
            items += when (rnd.nextInt(3)) {
                0 -> image(x, y, 5 + rnd.nextDouble() * 80, 5 + rnd.nextDouble() * 80)
                1 -> line(5 * (2 + rnd.nextInt(30)), y, width = 1.0 + rnd.nextInt(30)).also { s -> s.translate(x, 0.0) }
                else -> line(10, y, width = 3.0).also { s -> s.translate(x, 0.0) }
            }
        }
        val doc = docOf(*items.toTypedArray())
        var nonTrivial = 0
        repeat(40) {
            val cx = rnd.nextDouble() * 20_000 - 10_000
            val cy = rnd.nextDouble() * 20_000 - 10_000
            val r = 100 + rnd.nextDouble() * 2000
            val n = 5 + rnd.nextInt(12)
            // irregular star-ish polygon, so even-odd and concavity are exercised
            val poly = (0 until n).map {
                val a = it * 2 * Math.PI / n
                val rr = r * (0.4 + rnd.nextDouble() * 0.6)
                Pt(cx + rr * Math.cos(a), cy + rr * Math.sin(a))
            }
            val viaIndex = SelectionMath.lassoMembers(doc.itemsIn(Rect.bounding(poly)), poly)
            val linear = SelectionMath.lassoMembers(doc.items, poly)
            assertEquals("same count", linear.size, viaIndex.size)
            for (i in linear.indices) assertSame("same item, same z-order at $i", linear[i], viaIndex[i])
            assertTrue("the index narrows the query", doc.itemsIn(Rect.bounding(poly)).size < 2000)
            if (linear.isNotEmpty()) nonTrivial++
        }
        assertTrue("the oracle is not vacuous", nonTrivial > 10)
    }
}
