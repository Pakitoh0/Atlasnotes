package com.atlasnotes.ui

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import com.atlasnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WritingFeelTest {

    @Test fun freshPensAreNaturalAndEachFeelReadsBack() {
        assertEquals(WritingFeel.NATURAL, WritingFeel.of(ToolDefaults::configFor))
        for (f in WritingFeel.entries) assertEquals(f, WritingFeel.of { f.on(ToolDefaults.configFor(it)) })
    }

    @Test fun onePenSetByHandIsNoFeel() {
        assertNull(WritingFeel.of { if (it == Tool.SPEED) ToolDefaults.configFor(it).copy(stabilize = true, stabilizeTrail = 7.0) else WritingFeel.SMOOTH.on(ToolDefaults.configFor(it)) })
    }

    @Test fun aFeelLeavesTheRestOfThePenAlone() {
        val pen = ToolConfig(baseWidth = 9.0, colorOverride = Rgba(1, 2, 3), pressureEnabled = false)
        val back = WritingFeel.NATURAL.on(WritingFeel.TECHNICAL.on(pen))
        assertEquals(pen, back)
    }
}
