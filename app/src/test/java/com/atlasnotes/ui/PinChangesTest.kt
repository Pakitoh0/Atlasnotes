package com.atlasnotes.ui

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.Tool
import org.junit.Assert.assertEquals
import org.junit.Test

class PinChangesTest {
    private val red = Rgba(255, 0, 0)

    @Test fun theTargetPenIsFreedAndTheFreeOnesKeepTheirColour() {
        val pins = mapOf(Tool.PEN to red, Tool.DASHED to null, Tool.HIGHLIGHTER to null)
        assertEquals(mapOf(Tool.PEN to null, Tool.DASHED to red, Tool.HIGHLIGHTER to red), pinChanges(setOf(Tool.PEN), pins, red))
    }

    @Test fun aColourForOneInstrumentRecoloursTheWholeCarousel() {
        val pins = mapOf(Tool.PEN to null, Tool.SPEED to red, Tool.FOUNTAIN to red, Tool.HIGHLIGHTER to null)
        assertEquals(
            mapOf(Tool.SPEED to null, Tool.FOUNTAIN to null, Tool.HIGHLIGHTER to red),
            pinChanges(inkGroup(Tool.PEN), pins, red),
        )
        assertEquals(setOf(Tool.HIGHLIGHTER), inkGroup(Tool.HIGHLIGHTER))
    }

    @Test fun theCarouselHasThreeInstrumentsAndNoPencil() {
        assertEquals(listOf(Tool.SPEED, Tool.FOUNTAIN, Tool.PEN), INSTRUMENTS.map { it.type.tool })
        assertEquals(setOf(Tool.PEN, Tool.DASHED, Tool.SPEED, Tool.FOUNTAIN), inkGroup(Tool.PEN))
        assertEquals(setOf(Tool.GRAPHITE), inkGroup(Tool.GRAPHITE))
    }

    @Test fun aNewStrokeTypeTakesThePensColourOrFollowsTheBarWithIt() {
        val blue = Rgba(0, 0, 255)
        assertEquals(mapOf(Tool.SPEED to red), penSwitchPin(Tool.PEN, Tool.SPEED, mapOf(Tool.PEN to red, Tool.SPEED to blue)))
        assertEquals(mapOf(Tool.SPEED to null), penSwitchPin(Tool.PEN, Tool.SPEED, mapOf(Tool.PEN to null, Tool.SPEED to blue)))
        assertEquals(emptyMap<Tool, Rgba?>(), penSwitchPin(Tool.PEN, Tool.SPEED, mapOf(Tool.PEN to red, Tool.SPEED to red)))
        // Arming a tool that is not a stroke type touches no colour.
        assertEquals(emptyMap<Tool, Rgba?>(), penSwitchPin(Tool.PEN, Tool.ERASER, mapOf(Tool.PEN to red, Tool.SPEED to blue)))
    }
}
