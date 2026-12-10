package com.xnotes.ui

import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.infinite.ItemMesher
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TextItem
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A page's text box pasted on a canvas would be drawn by nothing and written by nothing, so it stays out. */
class InfinitePasteTest {

    @Test fun textBoxStaysOutAndInkGoesIn() {
        val text = TextItem(Pt(0.0, 0.0), text = "hola", measurer = FakeTextMeasurer())
        val ink = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(0.0, 0.0, 1.0), Sample(9.0, 9.0, 1.0)))
        assertNull(ItemMesher.mesh(text))
        assertFalse(InfiniteEditor.canvasKeeps(text))
        assertNotNull(ItemMesher.mesh(ink))
        assertTrue(InfiniteEditor.canvasKeeps(ink))
    }
}
