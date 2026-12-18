package com.atlasnotes.core.stroke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TipPredictorTest {

    @Test
    fun steadyLineIsLedByItsSpeedTimesTheLead() {
        val p = TipPredictor()
        // 1 px/ms a lo largo de x, una muestra cada 4 ms.
        for (k in 0..10) p.add(k * 4.0, 0.0, k * 4.0)
        val d = p.predict()!!
        assertEquals(TipPredictor.LEAD_MS, d.x, 1e-6)
        assertEquals(0.0, d.y, 1e-6)
    }

    @Test
    fun stillPenIsNotPredicted() {
        val p = TipPredictor()
        for (k in 0..10) p.add(100.0 + (k % 2) * 0.2, 50.0, k * 4.0)
        assertNull(p.predict())
    }

    @Test
    fun tooFewSamplesAreNotPredicted() {
        val p = TipPredictor()
        p.add(0.0, 0.0, 0.0)
        p.add(4.0, 0.0, 4.0)
        assertNull(p.predict())
    }

    @Test
    fun aReversalIsNotPredicted() {
        val p = TipPredictor()
        for (k in 0..6) p.add(k * 4.0, 0.0, k * 4.0)
        p.add(20.0, 0.0, 32.0) // vuelve hacia atrás
        assertNull(p.predict())
    }

    @Test
    fun aFastStrokeIsCappedAtMaxPx() {
        val p = TipPredictor()
        for (k in 0..10) p.add(k * 40.0, 0.0, k * 4.0) // 10 px/ms
        val d = p.predict()!!
        assertEquals(TipPredictor.MAX_PX, d.x, 1e-6)
    }

    @Test
    fun brakingLeadsLess() {
        val p = TipPredictor()
        var x = 0.0
        for (k in 0..6) { p.add(x, 0.0, k * 4.0); x += 8.0 }
        p.add(x - 8.0 + 2.0, 0.0, 28.0) // el último tramo va a 0,5 px/ms
        val d = p.predict()!!
        assertTrue(d.x > 0.0)
        assertTrue(d.x < 2.0 * TipPredictor.LEAD_MS)
    }

    @Test
    fun resetForgetsTheLastStroke() {
        val p = TipPredictor()
        for (k in 0..10) p.add(k * 4.0, 0.0, k * 4.0)
        p.reset()
        p.add(0.0, 0.0, 100.0)
        assertNull(p.predict())
    }

    @Test
    fun sameTimeReplacesTheSample() {
        val p = TipPredictor()
        for (k in 0..5) p.add(k * 4.0, 0.0, k * 4.0)
        p.add(30.0, 0.0, 20.0) // misma hora que la última
        assertNotNull(p.predict())
    }
}
