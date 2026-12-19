package com.atlasnotes.core.model

import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Area-erase split ([Stroke.erasedBy]): cutting a stroke's path at the edge of an eraser circle. */
class StrokeEraseTest {

    private fun stroke(vararg pts: Pair<Double, Double>): Stroke =
        Stroke(Tool.PEN, ToolConfig(), pts.map { Sample(it.first, it.second, 1.0) }.toMutableList())

    @Test fun untouchedReturnsNull() {
        val s = stroke(0.0 to 0.0, 10.0 to 0.0, 20.0 to 0.0)
        assertNull(s.erasedBy(100.0, 100.0, 5.0)) // far away -> bbox reject -> null
    }

    @Test fun emptyStrokeReturnsNull() {
        assertNull(Stroke(Tool.PEN, ToolConfig()).erasedBy(0.0, 0.0, 5.0))
    }

    @Test fun fullCoverReturnsEmpty() {
        val s = stroke(0.0 to 0.0, 1.0 to 0.0, 2.0 to 0.0)
        val frags = s.erasedBy(1.0, 0.0, 10.0) // every sample inside -> whole-removal signal
        assertNotNull(frags)
        assertTrue(frags!!.isEmpty())
    }

    @Test fun endTouchTrimsToOneFragment() {
        // circle at (5,0) r=8 reaches x=13; everything past it survives.
        val s = stroke(0.0 to 0.0, 10.0 to 0.0, 20.0 to 0.0, 30.0 to 0.0, 40.0 to 0.0, 50.0 to 0.0)
        val frags = s.erasedBy(5.0, 0.0, 8.0)!!
        assertEquals(1, frags.size)
        assertEquals(listOf(13.0, 20.0, 30.0, 40.0, 50.0), frags[0].samples.map { it.x })
    }

    @Test fun midHoleSplitsInTwo() {
        // circle at (25,0) r=8 spans x=17..33 -> two fragments, cut right there.
        val s = stroke(0.0 to 0.0, 10.0 to 0.0, 20.0 to 0.0, 30.0 to 0.0, 40.0 to 0.0, 50.0 to 0.0)
        val frags = s.erasedBy(25.0, 0.0, 8.0)!!
        assertEquals(2, frags.size)
        assertEquals(listOf(0.0, 10.0, 17.0), frags[0].samples.map { it.x }) // order preserved
        assertEquals(listOf(33.0, 40.0, 50.0), frags[1].samples.map { it.x })
    }

    @Test fun multipleHolesProduceThreeFragments() {
        // A path that crosses the eraser circle (origin, r=5) twice.
        val s = stroke(
            10.0 to 0.0,   // out
            0.0 to 0.0,    // in  (erased)
            -10.0 to 0.0,  // out
            -10.0 to 1.0,  // out
            0.0 to 1.0,    // in  (erased)
            10.0 to 1.0,   // out
        )
        val frags = s.erasedBy(0.0, 0.0, 5.0)!!
        assertEquals(3, frags.size)
        assertEquals(listOf(2, 4, 2), frags.map { it.samples.size })
    }

    @Test fun aSmallEraserBetweenSparseSamplesStillCuts() {
        val frags = stroke(0.0 to 0.0, 100.0 to 0.0, 200.0 to 0.0).erasedBy(50.0, 0.0, 5.0)!!
        assertEquals(listOf(listOf(0, 45), listOf(55, 100, 200)), frags.map { f -> f.samples.map { Math.round(it.x).toInt() } })
    }

    @Test fun erasingAgainInTheSamePlaceTakesNothing() {
        val s = stroke(1000.3 to 700.7, 1100.9 to 733.1, 1204.2 to 741.6)
        for (piece in s.erasedBy(1050.0, 716.0, 7.3)!!) assertNull(piece.erasedBy(1050.0, 716.0, 7.3))
    }

    @Test fun theCutEndsCarryThePressureAndTimeOfThePath() {
        val s = Stroke(Tool.PEN, ToolConfig(), listOf(Sample(0.0, 0.0, 0.0, 0.0), Sample(100.0, 0.0, 1.0, 50.0)))
        val end = s.erasedBy(60.0, 0.0, 10.0)!![0].samples.last()
        assertEquals(0.5, end.pressure, 1e-6)
        assertEquals(25.0, end.t, 1e-6)
    }

    @Test fun aDotIsErasedWhole() {
        assertTrue(stroke(5.0 to 5.0).erasedBy(6.0, 5.0, 2.0)!!.isEmpty())
        assertNull(stroke(5.0 to 5.0).erasedBy(9.0, 5.0, 2.0))
    }

    @Test fun fragmentsShareToolConfigAndSpeedScale() {
        val cfg = ToolConfig(baseWidth = 7.0)
        val orig = Stroke(
            Tool.HIGHLIGHTER, cfg,
            mutableListOf(Sample(0.0, 0.0, 1.0), Sample(10.0, 0.0, 1.0), Sample(20.0, 0.0, 1.0)),
            speedScale = 2.5,
        )
        for (frag in orig.erasedBy(0.0, 0.0, 5.0)!!) {
            assertEquals(Tool.HIGHLIGHTER, frag.tool)
            assertSame(cfg, frag.config) // same config reference, not a copy
            assertEquals(2.5, frag.speedScale, 1e-12)
        }
    }

    @Test fun fragmentsAreIndependentCopies() {
        val orig = stroke(0.0 to 0.0, 10.0 to 0.0, 20.0 to 0.0)
        val frag = orig.erasedBy(0.0, 0.0, 5.0)!!.first() // survivors: x=5..20
        val sizeBefore = frag.samples.size
        orig.setSamples(emptyList()) // mutating the original must not disturb the fragment's copy
        assertEquals(sizeBefore, frag.samples.size)
        assertEquals(5.0, frag.samples.first().x, 1e-12)
    }

    @Test fun agreesWithIntersectsCircle() {
        // The load-bearing invariant: erasedBy(..) != null  <=>  intersectsCircle(..) == true.
        val s = stroke(0.0 to 0.0, 10.0 to 0.0, 20.0 to 10.0, 30.0 to 10.0)
        val cases = listOf(
            Triple(5.0, 0.0, 6.0),     // hits sample 0
            Triple(100.0, 100.0, 5.0), // far miss (bbox reject)
            Triple(20.0, 10.0, 4.0),   // hits sample 2
            Triple(15.0, 5.0, 2.0),    // between two samples
            Triple(5.0, 8.0, 2.0),     // inside the bounds but off the path
            Triple(25.0, 10.0, 50.0),  // covers everything
        )
        for ((cx, cy, r) in cases) {
            assertEquals(
                "center=($cx,$cy) r=$r",
                s.intersectsCircle(cx, cy, r),
                s.erasedBy(cx, cy, r) != null,
            )
        }
    }

    private fun straight(x0: Double, x1: Double): Stroke =
        Stroke(Tool.HIGHLIGHTER, ToolConfig(), listOf(Sample(x0, 0.0, 1.0), Sample(x1, 0.0, 1.0)), straight = true)

    @Test fun aStraightLineLosesOnlyTheMiddle() {
        val frags = straight(0.0, 100.0).erasedBy(50.0, 0.0, 10.0)!!
        assertEquals(2, frags.size)
        // El subrayador se corta también con su media anchura (1,5), para que sus extremos redondos no tapen el corte.
        assertEquals(listOf(0.0, 38.5), frags[0].samples.map { it.x })
        assertEquals(listOf(61.5, 100.0), frags[1].samples.map { it.x })
        assertTrue(frags.all { it.straight && it.tool == Tool.HIGHLIGHTER })
    }

    @Test fun aStraightLineTrimsAtAnEnd() {
        val frags = straight(0.0, 100.0).erasedBy(100.0, 0.0, 30.0)!!
        assertEquals(1, frags.size)
        // El subrayador se corta también con su media anchura (1,5), para que sus extremos redondos no tapen el corte.
        assertEquals(listOf(0.0, 68.5), frags[0].samples.map { it.x })
    }

    @Test fun aStraightLineMissedOrSwallowed() {
        assertNull(straight(0.0, 100.0).erasedBy(50.0, 20.0, 10.0))
        assertTrue(straight(0.0, 10.0).erasedBy(5.0, 0.0, 20.0)!!.isEmpty())
    }
}
