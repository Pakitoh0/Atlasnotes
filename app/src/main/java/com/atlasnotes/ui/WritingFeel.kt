package com.atlasnotes.ui

import com.atlasnotes.R
import com.atlasnotes.core.stroke.Stabilizer
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig

/**
 * AtlasNotes: how every pen answers the hand, as presets of the one engine's stabilization. Widths,
 * colours and pressure stay each pen's own; sliders set by hand match none of these.
 */
enum class WritingFeel(val label: Int, private val on: Boolean, private val trail: Double, private val crossover: Double) {
    NATURAL(R.string.feel_natural, false, Stabilizer.DEFAULT_TRAIL, Stabilizer.DEFAULT_CROSSOVER),
    SMOOTH(R.string.feel_smooth, true, Stabilizer.DEFAULT_TRAIL, Stabilizer.DEFAULT_CROSSOVER),

    /** Takes out the tremor with the line close behind the nib, for small symbols. */
    PRECISE(R.string.feel_precise, true, Stabilizer.DEFAULT_TRAIL / 3.0, Stabilizer.DEFAULT_CROSSOVER),

    /** Steadied hardest, for long drafted lines. */
    TECHNICAL(R.string.feel_technical, true, Stabilizer.DEFAULT_TRAIL * 2.0, Stabilizer.DEFAULT_CROSSOVER * 2.0);

    fun on(c: ToolConfig): ToolConfig = c.copy(stabilize = on, stabilizeTrail = trail, stabilizeCrossover = crossover)

    private fun fits(c: ToolConfig): Boolean =
        c.stabilize == on && (!on || (near(c.stabilizeTrail, trail) && near(c.stabilizeCrossover, crossover)))

    private fun near(a: Double, b: Double) = kotlin.math.abs(a - b) <= b * 0.01

    fun applyTo(host: ToolPopupHost) = PEN_TOOLS.forEach { host.updateToolConfig(it, on(host.toolConfig(it))) }

    companion object {
        /** The feel every pen is set to, or null when they differ or were set by hand. */
        fun of(config: (Tool) -> ToolConfig): WritingFeel? = entries.firstOrNull { f -> PEN_TOOLS.all { f.fits(config(it)) } }
    }
}
