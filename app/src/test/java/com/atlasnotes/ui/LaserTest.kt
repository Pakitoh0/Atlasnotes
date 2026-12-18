package com.atlasnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** AN1-06: who gets a touch while the laser is up (found on the tablet: palms drew trails, fingers could not pan). */
class LaserTest {
    @Test fun penOnThePagePoints() {
        assertEquals(LaserMode.POINT, laserMode(onPage = true, onBar = false, pen = true, sincePenMs = 10_000))
    }

    @Test fun fingerOnThePageStillPans() {
        assertEquals(LaserMode.PASS, laserMode(onPage = true, onBar = false, pen = false, sincePenMs = 10_000))
    }

    @Test fun palmRightAfterThePenIsDropped() {
        assertEquals(LaserMode.DROP, laserMode(onPage = true, onBar = false, pen = false, sincePenMs = 200))
    }

    @Test fun theBarAndOutsideThePageAreLeftAlone() {
        assertEquals(LaserMode.PASS, laserMode(onPage = true, onBar = true, pen = true, sincePenMs = 0))
        assertEquals(LaserMode.PASS, laserMode(onPage = false, onBar = false, pen = true, sincePenMs = 0))
    }
}
