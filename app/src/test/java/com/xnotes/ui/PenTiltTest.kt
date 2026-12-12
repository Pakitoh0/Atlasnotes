package com.xnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class PenTiltTest {
    private fun deg(d: Double) = d * PI / 180.0

    @Test fun uprightAndWritingTiltLeavePressureAlone() {
        assertEquals(0.4, PenTilt.pressure(0.4, 0.0), 1e-12)
        assertEquals(0.4, PenTilt.pressure(0.4, deg(45.0)), 1e-12)
        assertEquals(0.4, PenTilt.pressure(0.4, PenTilt.START), 1e-12)
    }

    @Test fun flatPenGoesMostOfTheWayToFull() {
        assertEquals(0.4 + 0.6 * PenTilt.STRENGTH, PenTilt.pressure(0.4, deg(85.0)), 1e-12)
        assertEquals(0.4 + 0.6 * PenTilt.STRENGTH, PenTilt.pressure(0.4, PI / 2), 1e-12)
    }

    @Test fun risesSteadilyAndStaysInRange() {
        var last = -1.0
        for (d in 0..90) {
            val p = PenTilt.pressure(0.3, deg(d.toDouble()))
            assertTrue(p >= last - 1e-12)
            assertTrue(p in 0.0..1.0)
            last = p
        }
        assertEquals(1.0, PenTilt.pressure(1.0, PI / 2), 1e-12)
        assertEquals(1.0, PenTilt.pressure(1.7, 0.0), 1e-12)
    }

    @Test fun noTiltReportedOrNaNChangesNothing() {
        assertEquals(0.5, PenTilt.pressure(0.5, Double.NaN), 1e-12)
    }
}
