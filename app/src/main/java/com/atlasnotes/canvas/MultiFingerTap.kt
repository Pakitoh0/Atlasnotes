package com.atlasnotes.canvas

import android.view.MotionEvent
import com.atlasnotes.core.geometry.Pt

/**
 * Recognizes a clean two- or three-finger tap (finger-only, brief, near-stationary) for the
 * configurable gesture actions. Both canvases' views feed it, so the gesture cannot drift apart.
 *
 * It never swallows a gesture mid-flight, so pinch-zoom keeps working: it only names the terminal
 * UP of a recognized tap, and the view then cancels the (already-ended) pinch and consumes that UP.
 * The cancel also puts back a view the pinch had started to move, which is why a tap may wander
 * past [PinchGate] and still be one. [density] is the screen's px per dp.
 */
class MultiFingerTap(density: Float) {
    private val slop = TAP_SLOP_DP * density
    private var firstMs = 0L
    private var lastMs = 0L
    private var maxPointers = 0
    private val downAt = HashMap<Int, Pt>()
    private var spoiled = false

    /** Feed every touch event; returns 2 or 3 when [e] ends a clean tap of that many fingers, else 0. */
    fun tapEndedBy(e: MotionEvent): Int {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                if (e.actionMasked == MotionEvent.ACTION_DOWN) start()
                down(e.getPointerId(i), at(e, i), e.eventTime, e.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER)
            }
            // The points batched into a move count too, or a quick slide there and back would pass.
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                for (h in 0 until e.historySize) move(e.getPointerId(i), Pt(e.getHistoricalX(i, h).toDouble(), e.getHistoricalY(i, h).toDouble()))
                move(e.getPointerId(i), at(e, i))
            }
            MotionEvent.ACTION_UP -> return up(e.eventTime)
            MotionEvent.ACTION_CANCEL -> spoiled = true
        }
        return 0
    }

    internal fun start() {
        maxPointers = 0
        downAt.clear()
        spoiled = false
    }

    internal fun down(id: Int, at: Pt, ms: Long, finger: Boolean) {
        if (maxPointers == 0) firstMs = ms
        lastMs = ms
        // A finger that comes back down is a second tap, or a hand resting: not one clean tap.
        if (!finger || downAt.put(id, at) != null) spoiled = true
        maxPointers++
    }

    internal fun move(id: Int, at: Pt) {
        val from = downAt[id] ?: return
        if (from.distanceTo(at) > slop) spoiled = true
    }

    /** The last finger is up at [ms]: how many fingers tapped, or 0. */
    internal fun up(ms: Long): Int {
        val quick = lastMs - firstMs <= LANDING_MS && ms - lastMs <= HOLD_MS
        return if (!spoiled && quick && maxPointers in 2..3) maxPointers else 0
    }

    private fun at(e: MotionEvent, index: Int) = Pt(e.getX(index).toDouble(), e.getY(index).toDouble())

    companion object {
        /** How long (ms) after the first finger the others may still land, since they never land at once. */
        const val LANDING_MS = 250L

        /** How long (ms) the fingers may rest once all are down. */
        const val HOLD_MS = 400L

        /** The longest a whole tap can take. */
        const val LONGEST_MS = LANDING_MS + HOLD_MS

        /** How far (dp) a finger may wander from where it landed and still tap. */
        const val TAP_SLOP_DP = 16f
    }
}
