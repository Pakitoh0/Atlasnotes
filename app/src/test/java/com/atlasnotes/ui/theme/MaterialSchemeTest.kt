package com.atlasnotes.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.settings.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class MaterialSchemeTest {
    private val seeds = listOf(0x800000, 0xf2b8b5, 0xff5733, 0x00e676, 0x0000ff, 0xffff00, 0x000000, 0xffffff, 0x808080)
    private fun rgb(value: Int) = Rgba.fromArgb(value or (0xff shl 24))

    private fun rgba(c: Color) = Rgba.fromArgb(c.toArgb())

    private fun luminance(c: Rgba): Double {
        fun linear(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * linear(c.r) + 0.7152 * linear(c.g) + 0.0722 * linear(c.b)
    }

    private fun contrast(a: Rgba, b: Rgba): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    @Test fun lightAccentKeepsThePickedColour() {
        // Already dark enough for white text: the pick itself.
        val maroon = rgb(0x800000)
        val primary = MaterialColors.seeded(maroon, false).primary
        val close = listOf(primary.r - maroon.r, primary.g - maroon.g, primary.b - maroon.b).all { kotlin.math.abs(it) <= 2 }
        assertTrue("$primary", close)
        // Too light for white text: the same hue and strength, darkened to tone 48, not Material's mauve.
        val pink = MaterialColors.seeded(rgb(0xff6b9a), false)
        val hct = com.atlasnotes.vendor.materialcolor.hct.Hct.fromInt(pink.primary.toArgb())
        assertEquals(48.0, hct.tone, 0.5)
        assertTrue("chroma ${hct.chroma}", hct.chroma > 55)
        assertTrue(contrast(pink.onPrimary, pink.primary) >= 4.5)
    }

    @Test fun lightSurfacesStayNeutralWhateverTheAccent() {
        fun neutral(c: Rgba) = c.r == c.g && c.g == c.b
        for (seed in seeds) {
            val m = MaterialColors.seeded(rgb(seed), false)
            val roles = listOf(
                m.background, m.surface, m.surfaceDim, m.surfaceContainerLowest, m.surfaceContainer,
                m.surfaceContainerHighest, m.onSurface, m.onSurfaceVariant, m.outline, m.outlineVariant,
            )
            assertTrue("${seed.toString(16)} $roles", roles.all(::neutral))
        }
    }

    @Test fun composeReceivesTheThemesPairsInsteadOfDefaultPurple() {
        val p = themedPalette(AppTheme.TERMINAL, "oled")
        val m = p.materialColors
        val scheme = p.composeColorScheme()
        assertEquals(m.onPrimary.toComposeColor(), scheme.onPrimary)
        assertEquals(m.primaryContainer.toComposeColor(), scheme.primaryContainer)
        assertEquals(m.onPrimaryContainer.toComposeColor(), scheme.onPrimaryContainer)
        assertEquals(m.secondary.toComposeColor(), scheme.secondary)
        assertEquals(m.onSecondary.toComposeColor(), scheme.onSecondary)
        assertEquals(m.tertiaryContainer.toComposeColor(), scheme.tertiaryContainer)
        assertEquals(m.onTertiaryContainer.toComposeColor(), scheme.onTertiaryContainer)
        assertEquals(m.error.toComposeColor(), scheme.error)
        assertEquals(m.onError.toComposeColor(), scheme.onError)
        assertEquals(m.primaryFixed.toComposeColor(), scheme.primaryFixed)
        assertEquals(m.outline.toComposeColor(), scheme.outline)
        assertEquals(p.menuBg.toComposeColor(), scheme.surface)
        assertEquals(rgb(0).toComposeColor(), scheme.background)
    }

    // An off switch is an outline-coloured thumb and ring on a surfaceContainerHighest track, so
    // those two roles have to stay apart or the control reads as a blank bar. palette.border is the
    // muted hairline and lands within 1.03 of the track; the scheme's own outline clears 3.4.
    @Test fun offSwitchThumbStaysVisibleAgainstItsTrack() {
        for (theme in AppTheme.entries) for (appearance in listOf("light", "dark", "oled")) {
            val scheme = themedPalette(theme, appearance).composeColorScheme()
            val ratio = contrast(rgba(scheme.outline), rgba(scheme.surfaceContainerHighest))
            assertTrue("$theme $appearance thumb $ratio", ratio >= 3.0)
        }
    }

    @Test fun greyAccentSeedKeepsAccentsUntinted() {
        fun neutral(c: Rgba) = c.r == c.g && c.g == c.b
        for (dark in listOf(false, true)) for (grey in listOf(0x000000, 0x404040, 0x7f7f80, 0x808080, 0xc0c0c0, 0xffffff)) {
            val m = MaterialColors.seeded(rgb(grey), dark)
            val roles = listOf(m.primary, m.onPrimary, m.primaryContainer, m.onPrimaryContainer, m.secondary, m.secondaryContainer, m.tertiary)
            assertTrue("dark=$dark grey=${grey.toString(16)} $roles", roles.all(::neutral))
        }
    }

    @Test fun seedAlphaCannotMakeChromeTransparent() {
        assertEquals(MaterialColors.seeded(rgb(0xff5733), false), MaterialColors.seeded(rgb(0xff5733).copy(a = 0), false))
    }
}
