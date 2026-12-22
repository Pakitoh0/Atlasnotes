package com.atlasnotes.canvas

import com.atlasnotes.core.geometry.Pt
import kotlin.math.abs

/**
 * When two fingers have moved enough to be a pinch. Until then the view holds still; once past,
 * it follows the fingers. Both canvases ask it. A gesture that turns out to be a tap after all
 * ([MultiFingerTap]) gives back whatever the view moved. [density] is the screen's px per dp.
 */
class PinchGate(private val density: () -> Double) {
    var engaged = false
        private set
    private var startGap = 0.0
    private var startMid = Pt.ZERO

    /** Two fingers are down at [a] and [b]: measure from here. */
    fun start(a: Pt, b: Pt) {
        engaged = false
        startGap = a.distanceTo(b)
        startMid = (a + b) * 0.5
    }

    /** Whether the fingers at [a] and [b] have left the still zone; once they have, it stays so. */
    fun passes(a: Pt, b: Pt): Boolean {
        if (!engaged) {
            val slop = SLOP_DP * density()
            engaged = abs(a.distanceTo(b) - startGap) > slop || ((a + b) * 0.5).distanceTo(startMid) > slop
        }
        return engaged
    }

    companion object {
        /** How far (dp) the gap between the fingers, or their midpoint, moves before the view follows. */
        const val SLOP_DP = 8.0
    }
}
