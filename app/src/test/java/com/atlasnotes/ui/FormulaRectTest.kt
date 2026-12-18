package com.atlasnotes.ui

import com.atlasnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormulaRectTest {
    private val visible = Rect(0.0, 0.0, 800.0, 600.0)

    @Test fun besideInk() {
        val ink = Rect(60.0, 40.0, 180.0, 60.0)
        val result = formulaRect(ink, visible, 3.0, 10.0)
        assertEquals(250.0, result.left, 0.01)
        assertEquals(ink.centerY, result.centerY, 0.01)
        assertEquals(3.0, result.w / result.h, 0.01)
    }

    @Test fun wideFormulaFitsAtBottomRight() {
        val ink = Rect(600.0, 530.0, 195.0, 65.0)
        val result = formulaRect(ink, visible, 24.0, 10.0)
        assertTrue(result.bottom < ink.top && result.right <= visible.right && result.left >= visible.left)
        assertEquals(24.0, result.w / result.h, 0.01)
    }
}
