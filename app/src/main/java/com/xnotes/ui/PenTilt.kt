package com.xnotes.ui

import kotlin.math.PI

/**
 * AtlasNotes (Fase 5): a stylus laid over widens its line, as a pencil does when shaded with its side.
 * The tilt is folded into the pressure the stroke already records, so the format does not change and a
 * reopened board draws the same line. Ordinary writing tilt does nothing; a pen that reports no tilt
 * (0) does nothing either.
 */
object PenTilt {
    /** Below this tilt from upright (radians) the line is left alone: everyday handwriting sits here. */
    const val START = 50.0 * PI / 180.0

    /** At this tilt and flatter the effect is full. */
    const val FULL = 80.0 * PI / 180.0

    /** How much of the way to full pressure a flat pen goes. */
    const val STRENGTH = 0.8

    /** [pressure] in [0, 1] raised by [tilt] (radians, 0 upright, π/2 flat); stays in [0, 1]. */
    fun pressure(pressure: Double, tilt: Double): Double {
        val p = pressure.coerceIn(0.0, 1.0)
        if (tilt.isNaN() || tilt <= START) return p
        val x = ((tilt - START) / (FULL - START)).coerceIn(0.0, 1.0)
        val s = x * x * (3 - 2 * x) * STRENGTH
        return p + (1 - p) * s
    }
}
