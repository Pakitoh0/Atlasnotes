package com.atlasnotes.canvas

import com.atlasnotes.core.geometry.Pt
import org.junit.Assert.assertEquals
import org.junit.Test

/** Whole taps, from the first finger down to the last one up, on a screen of 1.5 px per dp. */
class MultiFingerTapTest {
    private val taps = MultiFingerTap(1.5f)

    /** [fingers] land 30 ms apart, each goes [dx],[dy] px from where it landed, and all are up [hold] ms after the last landed. */
    private fun tap(fingers: Int, dx: Double = 0.0, dy: Double = 0.0, hold: Long = 90, apart: Long = 30, stylus: Int = -1): Int {
        taps.start()
        for (i in 0 until fingers) taps.down(i, Pt(200.0 * i, 300.0), 1000 + apart * i, finger = i != stylus)
        for (i in 0 until fingers) taps.move(i, Pt(200.0 * i + dx, 300.0 + dy))
        return taps.up(1000 + apart * (fingers - 1) + hold)
    }

    @Test fun twoAndThreeFingersTap() {
        assertEquals(2, tap(2))
        assertEquals(3, tap(3))
    }

    @Test fun aTapThatSlidesALittleIsStillOne() {
        // 20 px together: past the 12 the pinch starts at, which used to end the tap.
        assertEquals(2, tap(2, dx = 20.0))
        assertEquals(3, tap(3, dy = 20.0))
    }

    @Test fun aSlideOrASpreadIsNotATap() {
        assertEquals(0, tap(2, dx = 30.0))
        taps.start()
        taps.down(0, Pt(100.0, 300.0), 0, true)
        taps.down(1, Pt(300.0, 300.0), 10, true)
        taps.move(0, Pt(60.0, 300.0))
        taps.move(0, Pt(100.0, 300.0)) // coming back does not make it one again
        assertEquals(0, taps.up(100))
    }

    @Test fun fingersThatLandOrLiftSlowlyAreAHandResting() {
        assertEquals(3, tap(3, apart = 120, hold = 380))
        assertEquals(0, tap(3, apart = 130))
        assertEquals(0, tap(2, hold = 410))
    }

    @Test fun oneFourOrAPenAreNotTaps() {
        assertEquals(0, tap(1))
        assertEquals(0, tap(4))
        assertEquals(0, tap(2, stylus = 1))
    }

    @Test fun aSpoiledTapDoesNotSpoilTheNext() {
        tap(2, dx = 90.0)
        assertEquals(2, tap(2))
    }
}
