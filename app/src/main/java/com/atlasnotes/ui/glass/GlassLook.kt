package com.atlasnotes.ui.glass

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/** Whether the chrome is glass and how tinted, from 0 (more clear) to 100 (more tinted). */
@Immutable
data class GlassLook(val on: Boolean = false, val intensity: Int = 50) {
    /** Glass is drawn only where Android can blur behind the chrome. */
    val shown: Boolean get() = on && Build.VERSION.SDK_INT >= 31

    /** Where the slider sits, 0..1. */
    val level: Float get() = intensity.coerceIn(0, 100) / 100f
}

/** Glass is no longer offered in Preferences, so this stays off everywhere. */
val LocalGlassLook = compositionLocalOf { GlassLook() }
