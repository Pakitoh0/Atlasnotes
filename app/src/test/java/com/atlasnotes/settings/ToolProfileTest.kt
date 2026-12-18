package com.atlasnotes.settings

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.Tool
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolProfileTest {

    @Test fun survivesItsOwnJson() {
        val p = ToolProfile(Tool.TAPER, mapOf(Tool.TAPER to ProfilePen(Rgba(1, 2, 3, 128), 2.5), Tool.HIGHLIGHTER to ProfilePen(null, 16.0)))
        assertEquals(p, ToolProfile.fromJson(JSONObject(p.toJson().toString())))
    }

    @Test fun damageIsDroppedRatherThanThrown() {
        assertNull(ToolProfile.fromJson(JSONObject("""{"tool":"no-such-tool","pens":{}}""")))
        assertNull(ToolProfile.fromJson(JSONObject("""{"tool":"pen"}""")))
        val p = ToolProfile.fromJson(JSONObject("""{"tool":"pen","pens":{"nope":{"width":4},"pen":{"width":-9,"color":[1]}}}"""))!!
        assertEquals(mapOf(Tool.PEN to ProfilePen(null, 1.0)), p.pens)
    }
}
