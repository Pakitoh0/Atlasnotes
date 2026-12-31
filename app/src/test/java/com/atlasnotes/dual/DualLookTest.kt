package com.atlasnotes.dual

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.FlowLayout
import com.atlasnotes.core.text.PageBox
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.ui.formulaPoints
import com.atlasnotes.ui.formulaSpot
import com.atlasnotes.core.FakeTextMeasurer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DualLookTest {
    private fun page(vararg paras: Paragraph): Long {
        val flow = TextFlow().also { it.paragraphs.clear(); it.paragraphs.addAll(paras) }
        return DualLook.of(FlowLayout(FakeTextMeasurer()).layout(flow, listOf(PageBox(400.0, 400.0)), 150), 0)
    }

    private fun words(text: String, color: Rgba? = null) = Paragraph(mutableListOf(Run(text, CharStyle(color = color))))

    @Test fun typedTextIsSeenByItsLettersAndColourNotOnlyItsPlace() {
        assertEquals(page(words("aaa")), page(words("aaa")))
        assertNotEquals(page(words("aaa")), page(words("aab")))
        assertNotEquals(page(words("aaa")), page(words("aaa", Rgba(200, 0, 0))))
        assertNotEquals(page(Paper.display("x^2")), page(Paper.display("x^3")))
    }

    @Test fun anItemEditedInPlaceLooksDifferent() {
        val image = ImageItem(ImageData(File("a.png"), 10, 10), Rect(0.0, 0.0, 10.0, 10.0))
        val was = DualLook.of(image)
        assertEquals(was, DualLook.of(image))
        image.translate(5.0, 0.0)
        assertNotEquals(was, DualLook.of(image))

        val box = TextItem(Pt(0.0, 0.0), text = "a", measurer = FakeTextMeasurer())
        val before = DualLook.of(box)
        box.text = "b"
        assertNotEquals(before, DualLook.of(box))
    }

    @Test fun typingIsHeldTogetherUntilAPauseOrTheLimit() {
        val pace = DualPace(pause = 600, most = 3000)
        assertTrue(pace.ready(0))
        for (t in 0L..2900L step 100) { pace.changed(t); assertFalse(pace.ready(t + 50)) }
        assertTrue(pace.ready(3000))
        pace.painted()
        pace.changed(3100)
        assertFalse(pace.ready(3500))
        assertTrue(pace.ready(3700))
    }

    @Test fun aReadFormulaGoesWhereItsInkIs() {
        val sheet = Rect(0.0, 0.0, 1000.0, 1400.0)
        val ink = Rect(300.0, 400.0, 200.0, 80.0)
        val pt = formulaPoints(ink, Rect(0.0, 0.0, 100.0, 40.0), 12.0, sheet)
        assertEquals(24.0, pt, 1e-9)
        val box = Rect(0.0, 0.0, 200.0, 80.0)
        assertEquals(Pt(300.0, 400.0), formulaSpot(ink, box, sheet, replace = true, gap = 10.0))
        assertEquals(Pt(300.0, 490.0), formulaSpot(ink, box, sheet, replace = false, gap = 10.0))
        val low = Rect(300.0, 1310.0, 200.0, 80.0)
        assertEquals(Pt(300.0, 1220.0), formulaSpot(low, box, sheet, replace = false, gap = 10.0))
        assertTrue(formulaPoints(ink, Rect(0.0, 0.0, 4000.0, 20.0), 12.0, sheet) <= 3.0)
    }
}
