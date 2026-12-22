package com.atlasnotes.ui

import com.atlasnotes.core.geometry.Rect
import org.junit.Assert.assertFalse
import org.junit.Test

class ChipSideTest {
    @Test
    fun aChipNeverCoversWhatItLinks() {
        val box = Rect(100.0, 100.0, 80.0, 20.0)
        for (side in ChipSide.entries) assertFalse(side.name, side.of(box, 150.0, 28.0, 6.0).intersects(box))
    }
}
