package com.atlasnotes.ui

import androidx.compose.ui.unit.IntSize
import com.atlasnotes.core.tools.Tool
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class QuickSizesTest {
    @After fun reset() = FocusKit.slots.clear()

    @Test fun theHighlighterStartsOnItsShippedSizes() {
        assertEquals(listOf(8.0, 24.0, 56.0), (0..2).map { slotWidth(Tool.HIGHLIGHTER, it) })
    }

    @Test fun aWidthGoesToItsOwnSizeOrTheNearestOne() {
        assertEquals(1, nearestSlot(Tool.HIGHLIGHTER, 24.0))
        assertEquals(0, nearestSlot(Tool.HIGHLIGHTER, 10.0))
        assertEquals(2, nearestSlot(Tool.HIGHLIGHTER, 104.0))
        FocusKit.slots[FocusKit.slotKey(Tool.HIGHLIGHTER, 0)] = 100.0
        assertEquals(0, nearestSlot(Tool.HIGHLIGHTER, 104.0))
    }

    @Test fun theBarShrinksInProportionAndItsLabelsStayReadable() {
        assertEquals(50f, barMetrics(100).thickness.value, 1e-3f)
        assertEquals(42.5f, barMetrics(85).thickness.value, 1e-3f)
        assertEquals(10f, barMetrics(70).label.value, 1e-3f)
    }

    /** The Preferences miniature lays the bar out at its real size and shrinks it with the screen, so its share never changes. */
    @Test fun theSampleGivesTheBarItsShareOfTheScreen() {
        val density = 1.5f
        for (screen in listOf(IntSize(1320, 2112), IntSize(2112, 1320), IntSize(720, 1480))) for (maxWidth in listOf(300, 774, 1400)) {
            val k = sampleScale(screen, maxWidth, 690)
            val width = (screen.width * k).roundToInt()
            assertTrue("$screen", width <= maxWidth && (screen.height * k).roundToInt() <= 690 && k <= 1f)
            for (percent in listOf(70, 85, 100, 120)) {
                val bar = barMetrics(percent).thickness.value * density
                assertEquals("$screen $percent", bar / screen.width, bar * k / width, 0.01f)
            }
        }
    }
}
