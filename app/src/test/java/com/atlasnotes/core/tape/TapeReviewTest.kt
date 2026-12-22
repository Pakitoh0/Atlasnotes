package com.atlasnotes.core.tape

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.TapeItem
import com.atlasnotes.core.model.TapeMode
import com.atlasnotes.core.model.TapeShape
import org.junit.Assert.assertEquals
import org.junit.Test

class TapeReviewTest {
    private fun tape(x: Double, y: Double) = TapeItem(TapeShape(TapeMode.STRAIGHT, listOf(Pt(x, y), Pt(x + 50, y)), 36.0), Rgba(0, 0, 0))

    @Test
    fun `tapes on a line go left to right though laid by hand at different heights`() {
        val right = tape(200.0, 100.0)
        val left = tape(0.0, 106.0)
        val below = tape(0.0, 160.0)
        assertEquals(listOf(left, right, below), TapeReview.order(listOf(below, right, left)))
    }
}
