package com.atlasnotes.settings

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonTest {
    private fun stored(p: Preferences) = Preferences.fromJson(JSONObject(p.toJson().toString()))

    @Test fun aThemeBringsItsOwn() {
        val p = Preferences(theme = AppTheme.MANUSCRITO)
        assertEquals(Addon.entries.filter { it.theme == AppTheme.MANUSCRITO }, Addon.entries.filter { p.has(it) })
        assertTrue(Addon.entries.none { Preferences().has(it) })
    }

    @Test fun whatWasChosenByHandOutlivesAChangeOfTheme() {
        val p = Preferences(theme = AppTheme.MANUSCRITO).withAddon(Addon.LAYOUT, false).withAddon(Addon.CODE, true)
        for (theme in AppTheme.entries) {
            val q = stored(p.copy(theme = theme))
            assertFalse(q.has(Addon.LAYOUT))
            assertTrue(q.has(Addon.CODE))
        }
        assertTrue(p.has(Addon.SYMBOLS))
        assertFalse(p.copy(theme = AppTheme.FOCUS).has(Addon.SYMBOLS))
    }

    @Test fun switchingBackLeavesNothingStored() {
        val p = Preferences(theme = AppTheme.TERMINAL).withAddon(Addon.CODE, false).withAddon(Addon.CODE, true)
        assertEquals(emptyMap<Addon, Boolean>(), p.addons)
        assertFalse(p.toJson().has("addons"))
    }

    @Test fun whatAnotherVersionWroteIsForgiven() {
        val p = Preferences.fromJson(JSONObject("""{"addons":{"ruleta":true,"codigo":"si","bloque":true}}"""))
        assertEquals(mapOf(Addon.BLOCK to true), p.addons)
        assertEquals(emptyMap<Addon, Boolean>(), Preferences.fromJson(JSONObject("""{"addons":[1]}""")).addons)
    }

    @Test fun shortcutsAreKeptAndForgiven() {
        val one = com.atlasnotes.core.paper.Shortcut("\\norma", "\\| #1 \\|")
        assertEquals(listOf(one), stored(Preferences(shortcuts = listOf(one))).shortcuts)
        assertFalse(Preferences().toJson().has("shortcuts"))
        val p = Preferences.fromJson(JSONObject("""{"shortcuts":[3,{"name":"x","body":"y"},{"name":"\\a","body":" "},{"name":"\\b","body":"z"},{"name":"\\b","body":"w"}]}"""))
        assertEquals(listOf(com.atlasnotes.core.paper.Shortcut("\\b", "z")), p.shortcuts)
    }
}
