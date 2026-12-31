package com.atlasnotes.ui.theme

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.settings.AppTheme
import com.atlasnotes.settings.Preferences
import com.atlasnotes.settings.ToolbarLook
import com.atlasnotes.settings.ToolbarPosition
import com.atlasnotes.ui.ThemeTool
import com.atlasnotes.ui.themeTools
import com.atlasnotes.ui.withTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ThemesTest {
    private fun ratio(a: Rgba, b: Rgba): Double {
        fun lum(c: Rgba) = listOf(c.r, c.g, c.b).map { it / 255.0 }.map { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            .let { (r, g, b) -> 0.2126 * r + 0.7152 * g + 0.0722 * b }
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun looks(check: (String, Palette) -> Unit) {
        for (t in AppTheme.entries) for (a in listOf("light", "dark", "oled")) check("$t $a", themedPalette(t, a))
    }

    @Test fun everyThemeReadsOnItsOwnGrounds() = looks { name, p ->
        for (ground in listOf(p.desk, p.surface, p.panel, p.menuBg, p.surfaceHi)) {
            assertTrue("$name text", ratio(p.text, ground) >= 4.5)
            assertTrue("$name dim ${ratio(p.textDim, ground)}", ratio(p.textDim, ground) >= 4.5)
        }
        assertTrue("$name chosen", ratio(p.selectionForeground, p.selectionBackground) >= 4.5)
        assertTrue("$name button", ratio(p.onAccent, p.accent) >= 4.5)
    }

    @Test fun lettersAreNeverTheAccentAndOnlyBlueprintInkLeansBlue() = looks { name, p ->
        assertEquals(name, p.text, p.accentText)
        // Manuscrito's petrol green is the owner's own choice.
        if (!name.startsWith("MANUSCRITO")) assertTrue("$name green", p.accent.g <= maxOf(p.accent.r, p.accent.b))
        assertTrue("$name ink", maxOf(p.text.r, p.text.g, p.text.b) - minOf(p.text.r, p.text.g, p.text.b) <= 32)
    }

    @Test fun lightFillsAChoiceWithTheAccentAndBlackKeepsItsGround() = looks { name, p ->
        assertEquals(name, if (p.isDark) p.materialColors.primaryContainer else p.accent, p.selectionBackground)
        if (name.endsWith("oled")) for (c in listOf(p.bg, p.panel, p.paper, p.menuBg)) assertEquals(name, Rgba(0, 0, 0), c)
    }

    @Test fun aThemePlacesTheBarUntilItIsMovedByHand() {
        val p = Preferences(theme = AppTheme.TERMINAL)
        assertEquals(ToolbarPosition.LEFT, p.barLook.position)
        assertTrue(p.copy(theme = AppTheme.NORDICO).barLook.floating)
        val moved = p.copy(toolbarPlaced = true, toolbarLook = ToolbarLook(position = ToolbarPosition.RIGHT))
        assertEquals(ToolbarPosition.RIGHT, moved.barLook.position)
    }

    @Test fun nothingChangesUntilAThemeIsPicked() {
        val p = Preferences.fromJson(JSONObject())
        assertEquals(AppTheme.PREDETERMINADO, p.theme)
        assertFalse(p.themesSeen || p.toolbarPlaced)
        assertEquals(ToolbarLook(), p.barLook)
        assertTrue(Preferences.fromJson(JSONObject().put("toolbar_position", "left")).toolbarPlaced)
        assertEquals(AppTheme.PREDETERMINADO, Preferences.fromJson(JSONObject().put("theme", "ruleta")).theme)
    }

    /** The values the app drew before it had themes, written down from that code (15b8bc3). */
    @Test fun theDefaultIsTheAppAsItWasBeforeThemes() {
        fun row(p: Palette) = with(p) {
            listOf(bg, panel, paper, paperBorder, accent, border, text, textDim, surface, surfaceHi, menuBg, selectionBackground, selectionForeground)
                .joinToString(" ") { "%02x%02x%02x".format(it.r, it.g, it.b) }
        }
        val was = mapOf(
            "light" to "edf0f4 ffffff ffffff e9ecf1 3c69d8 e4e8ee 202733 5c6879 ffffff f5f6f8 ffffff 3c69d8 ffffff",
            "dark" to "181c24 232933 232933 39414e 9bb6ff 39414e e7eaf0 a0a9ba 232933 2b323e 232933 34466c d4e1ff",
            "oled" to "000000 000000 000000 45474c b3c5ff 313338 e2e2e9 c5c6cd 191c20 1d2024 000000 324578 dbe1ff",
        )
        for ((appearance, colours) in was) assertEquals(appearance, colours, row(themedPalette(AppTheme.PREDETERMINADO, appearance)))
    }

    @Test fun theDefaultComesFirstAndFocusStaysOnlyWhenPicked() {
        assertEquals(AppTheme.PREDETERMINADO, AppTheme.entries.first())
        // "Not now" stored no theme, only that the screen had been seen.
        assertEquals(AppTheme.PREDETERMINADO, Preferences.fromJson(JSONObject().put("themes_seen", true)).theme)
        val focus = Preferences().withTheme(AppTheme.FOCUS, dark = false, wasDark = false)
        assertEquals(AppTheme.FOCUS, Preferences.fromJson(JSONObject(focus.toJson().toString())).theme)
        assertEquals(themeTools(AppTheme.FOCUS), themeTools(AppTheme.PREDETERMINADO))
    }

    @Test fun aPickSurvivesClosingAndKeepsTheLightChoice() {
        val picked = Preferences(uiAppearance = "system").withTheme(AppTheme.PLANO, dark = false, wasDark = false)
        assertEquals("system", picked.uiAppearance)
        assertEquals("dark", picked.withTheme(AppTheme.PLANO, dark = true, wasDark = false).uiAppearance)
        assertEquals(picked, Preferences.fromJson(JSONObject(picked.toJson().toString())))
    }

    /** The view an earlier test version could store is gone; its theme stays. */
    @Test fun aStoredViewIsDroppedAndItsThemeKept() {
        val stored = JSONObject().put("theme", "terminal").put("view", "minimalista")
        val p = Preferences.fromJson(stored)
        assertEquals(AppTheme.TERMINAL, p.theme)
        assertFalse(p.toJson().has("view"))
    }

    @Test fun onlyWhatTheAppAlreadyHadIsAThemeTool() {
        assertEquals(listOf(ThemeTool.CALCULATE), themeTools(AppTheme.TEOREMA))
        assertTrue(themeTools(AppTheme.NORDICO).isEmpty())
    }
}
