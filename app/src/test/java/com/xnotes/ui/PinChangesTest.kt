package com.xnotes.ui

import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.Tool
import org.junit.Assert.assertEquals
import org.junit.Test

class PinChangesTest {
    private val red = Rgba(255, 0, 0)

    @Test fun theTargetPenIsFreedAndTheFreeOnesKeepTheirColour() {
        val pins = mapOf(Tool.PEN to red, Tool.DASHED to null, Tool.SPEED to red)
        assertEquals(mapOf(Tool.PEN to null, Tool.DASHED to red), pinChanges(Tool.PEN, pins, red))
    }
}
