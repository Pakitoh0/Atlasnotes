package com.xnotes.ui

import com.xnotes.core.geometry.Pt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InfiniteRulerTest {

    /** 1000x1000 view at density 1: the band is centred at (500, 450), 112 thick, its edges at y 394 and 506. */
    private fun shown() = InfiniteRuler(1.0).apply { toggle(1000, 1000) }

    @Test fun awayItTouchesNothing() {
        val r = InfiniteRuler(1.0)
        assertFalse(r.grabs(Pt(500.0, 450.0)))
        assertEquals(Pt(3.0, 4.0), r.magnetize(Pt(3.0, 4.0)))
    }

    @Test fun inkBesideAnEdgeLandsOnItAndCannotCross() {
        val r = shown()
        r.beginStroke()
        assertEquals(506.0, r.magnetize(Pt(100.0, 512.0)).y, 1e-9)
        val through = r.magnetize(Pt(200.0, 380.0))
        assertEquals(506.0, through.y, 1e-9)
        assertEquals(200.0, through.x, 1e-9)
        assertTrue(r.ruledStroke)
    }

    @Test fun backingAwayLetsGoAndTheNextStrokeStartsFree() {
        val r = shown()
        r.beginStroke()
        r.magnetize(Pt(100.0, 512.0))
        assertEquals(600.0, r.magnetize(Pt(100.0, 600.0)).y, 1e-9)
        assertTrue(r.ruledStroke)
        r.beginStroke()
        assertEquals(700.0, r.magnetize(Pt(100.0, 700.0)).y, 1e-9)
        assertFalse(r.ruledStroke)
    }

    @Test fun oneFingerMovesItWithinTheView() {
        val r = shown()
        r.anchor(listOf(Pt(500.0, 450.0)))
        r.drag(listOf(Pt(600.0, 500.0)), 0)
        assertEquals(Pt(600.0, 500.0), r.center)
        r.drag(listOf(Pt(9000.0, 9000.0)), 16)
        assertTrue(r.center.x <= 1000.0 && r.center.y <= 1000.0)
    }

    @Test fun twoFingersTurnIt() {
        val r = shown()
        r.anchor(listOf(Pt(400.0, 450.0), Pt(600.0, 450.0)))
        // A first sample, then a slow turn: a quick one would be pulled to the axis.
        r.drag(listOf(Pt(400.0, 450.0), Pt(600.0, 450.0)), 0)
        r.drag(listOf(Pt(400.0, 350.0), Pt(600.0, 550.0)), 60_000)
        assertEquals(Math.PI / 4, r.angleRad, 1e-9)
    }

    @Test fun theTicksKeepApartAtEveryZoom() {
        for (mmPx in listOf(0.05, 0.4, 1.0, 5.9, 60.0)) assertTrue(mmPx * rulerStepMm(mmPx, 10.0) >= 10.0)
        assertEquals(1, rulerStepMm(12.0, 10.0))
        assertEquals(2, rulerStepMm(5.9, 10.0))
    }
}
