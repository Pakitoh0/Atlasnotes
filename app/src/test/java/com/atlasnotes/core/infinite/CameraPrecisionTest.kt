package com.atlasnotes.core.infinite

import com.atlasnotes.core.geometry.Pt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * AN4-02: the camera keeps its promises far from the origin, at every zoom, and under long runs of
 * navigation. Tolerances are in device pixels, which is what the eye sees: a content error of e
 * shows as e * zoom pixels. The pinned NaN/Inf cases record what the code does today.
 */
class CameraPrecisionTest {
    private fun view(scrollX: Double, scrollY: Double, zoom: Double) = CanvasViewport().apply {
        widthPx = 1600; heightPx = 2400; minZoom = CanvasViewport.MIN_ZOOM; maxZoom = CanvasViewport.MAX_ZOOM
        this.zoom = zoom; this.scrollX = scrollX; this.scrollY = scrollY
    }

    private val zooms = listOf(CanvasViewport.MIN_ZOOM, 0.01, 0.1, 1.0, 4.0, 32.0, CanvasViewport.MAX_ZOOM)
    private val distances = listOf(0.0, 1e3, 1e5, 1e7, -1e7, 5e8)

    @Test fun contentAndScreenRoundTripWithinAFractionOfAPixelEverywhere() {
        val rng = Random(11)
        for (z in zooms) for (d in distances) {
            val v = view(d, -d / 3, z)
            repeat(50) {
                val p = Pt(d + rng.nextDouble(-2000.0, 2000.0) / v.zoom, -d / 3 + rng.nextDouble(-2000.0, 2000.0) / v.zoom)
                val back = v.contentToViewport(p).let { v.viewportToContent(it) }
                assertTrue("zoom ${v.zoom} at $d: content moved ${abs(back.x - p.x) * v.zoom} px", abs(back.x - p.x) * v.zoom < 1e-3 && abs(back.y - p.y) * v.zoom < 1e-3)
            }
        }
    }

    @Test fun zoomAroundHoldsTheFocalPointToAFractionOfAPixelEverywhere() {
        val rng = Random(12)
        for (d in distances) repeat(40) {
            val v = view(d, d / 2, rng.nextDouble(0.02, 8.0))
            val fx = rng.nextDouble(0.0, 1600.0); val fy = rng.nextDouble(0.0, 2400.0)
            val before = v.viewportToContent(Pt(fx, fy))
            v.zoomAround(fx, fy, rng.nextDouble(0.02, 30.0))
            val after = v.viewportToContent(Pt(fx, fy))
            assertTrue("at $d the focus slid ${abs(after.x - before.x) * v.zoom} px", abs(after.x - before.x) * v.zoom < 1e-3 && abs(after.y - before.y) * v.zoom < 1e-3)
        }
    }

    @Test fun zoomingInThenOutOnTheSameFocusGivesTheSameCameraBack() {
        for (d in distances) {
            val v = view(d, -d, 1.0)
            val fx = 733.0; val fy = 1210.0; val x0 = v.scrollX; val y0 = v.scrollY
            v.zoomAround(fx, fy, 24.0); v.zoomAround(fx, fy, 1.0)
            assertEquals("at $d scrollX drifted", x0, v.scrollX, 1e-6 + abs(d) * 1e-12)
            assertEquals("at $d scrollY drifted", y0, v.scrollY, 1e-6 + abs(d) * 1e-12)
            assertEquals(1.0, v.zoom, 0.0)
        }
    }

    @Test fun athousandPinchStepsInAndOutDriftLessThanAPixel() {
        val rng = Random(13); val v = view(2e6, -3e6, 1.0)
        val x0 = v.scrollX; val y0 = v.scrollY
        repeat(1000) {
            val fx = rng.nextDouble(0.0, 1600.0); val fy = rng.nextDouble(0.0, 2400.0); val k = rng.nextDouble(1.05, 2.0)
            v.zoomAround(fx, fy, v.zoom * k); v.zoomAround(fx, fy, v.zoom / k)
        }
        assertEquals(1.0, v.zoom, 1e-9)
        assertTrue("camera drifted ${abs(v.scrollX - x0)} / ${abs(v.scrollY - y0)} content px over 1000 round trips", abs(v.scrollX - x0) < 1e-3 && abs(v.scrollY - y0) < 1e-3)
    }

    @Test fun waypointsReturnTheCameraExactly() {
        for (d in distances) {
            val v = view(d + 0.37, -d + 0.11, 3.5)
            val w = v.toWaypoint("here")
            v.panByContent(9e4, -4e4); v.zoomAround(100.0, 100.0, 0.2)
            v.apply(w)
            assertEquals(d + 0.37, v.scrollX, 1e-6 + abs(d) * 1e-12)
            assertEquals(-d + 0.11, v.scrollY, 1e-6 + abs(d) * 1e-12)
            assertEquals(3.5, v.zoom, 1e-12)
        }
    }

    @Test fun theVisibleRectIsTheScreenMappedBackToContent() {
        for (d in distances) for (z in zooms) {
            val v = view(d, d, z); val r = v.visibleContentRect()
            assertEquals(1600.0, r.w * v.zoom, 1e-6)
            assertEquals(2400.0, r.h * v.zoom, 1e-6)
            assertEquals(d, r.x, 0.0)
        }
    }

    @Test fun zoomIsAlwaysHeldInsideItsRangeForFiniteAndInfiniteTargets() {
        val v = view(0.0, 0.0, 1.0)
        for (t in listOf(0.0, -5.0, 1e-30, 1e30, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            v.zoomAround(100.0, 100.0, t)
            assertTrue("target $t left zoom at ${v.zoom}", v.zoom in CanvasViewport.MIN_ZOOM..CanvasViewport.MAX_ZOOM)
            assertTrue("target $t made the scroll ${v.scrollX}", v.scrollX.isFinite() && v.scrollY.isFinite())
        }
    }

    /** A NaN target is ignored: the zoom stays where it was and the scroll stays finite. */
    @Test fun aNaNZoomTargetLeavesTheCameraWhereItWas() {
        val v = view(10.0, 20.0, 2.0)
        v.zoomAround(100.0, 100.0, Double.NaN)
        assertEquals(2.0, v.zoom, 0.0)
        assertTrue(v.scrollX.isFinite() && v.scrollY.isFinite())
        assertEquals(10.0, v.scrollX, 1e-9); assertEquals(20.0, v.scrollY, 1e-9)
        v.zoom = Double.NaN
        assertEquals(2.0, v.zoom, 0.0)
    }
}
