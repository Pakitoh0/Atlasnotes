package com.atlasnotes.ui

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.ConnectorEnd
import com.atlasnotes.core.model.ConnectorItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.Routing
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.shapes.Head
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.settings.Addon
import com.atlasnotes.settings.AppTheme
import com.atlasnotes.settings.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.paper.PaperKind
import com.atlasnotes.core.text.FlowLayout
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.HighlightSpan
import com.atlasnotes.core.text.HighlightTheme
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow
import org.junit.Test

class AddonToolsTest {
    private fun box(l: Double, t: Double, r: Double, b: Double) = ShapeItem(ShapeKind.RECTANGLE, Pt(l, t), Pt(r, b), strokeRgba = Rgba(0, 0, 0), strokeWidth = 1.0)
    private fun arrow(a: ShapeItem, b: ShapeItem, start: Head = Head.NONE, end: Head = Head.OPEN) =
        ConnectorItem(Routing.STRAIGHT, ConnectorEnd(Pt(0.0, 0.0), a, 0), ConnectorEnd(Pt(1.0, 1.0), b, 0), Rgba(0, 0, 0), headStart = start, headEnd = end)

    @Test fun aButtonLeadsToTheScreenItsArrowPointsAt() {
        val all = box(-50.0, -50.0, 900.0, 500.0)
        val one = box(0.0, 0.0, 200.0, 400.0)
        val card = box(20.0, 200.0, 180.0, 380.0)
        val go = box(40.0, 300.0, 160.0, 340.0)
        val two = box(400.0, 0.0, 600.0, 400.0)
        val back = box(420.0, 20.0, 480.0, 50.0)
        val p = Prototype.of(listOf(two, all, one, card, go, back, arrow(go, two), arrow(one, back, start = Head.OPEN, end = Head.NONE)))!!
        assertSame(one, p.buttons(one).single().from)
        assertSame(two, p.next(one, 100.0, 320.0))
        assertNull(p.next(one, 100.0, 20.0))
        assertSame(one, p.next(two, 450.0, 30.0))
        assertSame(one, p.screens.first())
    }

    @Test fun withoutArrowsThereIsNothingToWalkThrough() {
        assertNull(Prototype.of(listOf(box(0.0, 0.0, 10.0, 10.0))))
    }

    @Test fun metresFollowTheScale() {
        // An inch at 150 dpi drawn at 1:50.
        assertEquals(1.27, Scale.metres(150.0, 150, 50), 1e-12)
        assertEquals(2.54, Scale.metres(150.0, 150, 100), 1e-12)
        assertEquals("1,27 m", Scale.write(1.27, java.util.Locale("es")))
    }

    @Test fun aNearlyLevelLineIsLevelAndEndsMeet() {
        val a = Pt(0.0, 0.0)
        assertEquals(Pt(100.0, 0.0), Scale.snap(a, Pt(100.0, 6.0), emptyList(), 10.0))
        assertEquals(Pt(0.0, 100.0), Scale.snap(a, Pt(-6.0, 100.0), emptyList(), 10.0))
        assertEquals(Pt(98.0, 97.0), Scale.snap(a, Pt(100.0, 100.0), listOf(a, Pt(98.0, 97.0)), 10.0))
        assertEquals(Pt(50.0, 60.0), Scale.snap(a, Pt(50.0, 60.0), emptyList(), 10.0))
    }

    @Test fun eachPlaceOffersWhatItCanUse() {
        val p = Preferences(theme = AppTheme.MANUSCRITO, addons = mapOf(Addon.PROTOTYPE to true, Addon.EXPORT to false))
        assertEquals(listOf(Addon.LAYOUT, Addon.SYMBOLS, Addon.STEPS, Addon.TABLE, Addon.CHEMISTRY, Addon.SHORTCUTS, Addon.FIND), addonsFor(p, board = false))
        assertEquals(addonsFor(p, board = false) + Addon.FROM_PDF, addonsFor(p, board = false, pdf = true))
        assertEquals(listOf(Addon.LAYOUT, Addon.STEPS, Addon.CHEMISTRY, Addon.SHORTCUTS, Addon.PROTOTYPE), addonsFor(p, board = true, pdf = true))
        assertEquals(emptyList<Addon>(), addonsFor(Preferences(), board = true))
    }

    @Test fun aPosterFillsItsColumnsEvenly() {
        val flow = TextFlow().also { f -> repeat(9) { f.paragraphs += Paragraph(mutableListOf(Run("line $it"))) } }
        for ((kind, columns) in listOf(PaperKind.ARTICLE to 2, PaperKind.POSTER to 3)) {
            val sheet = PaperSheet(flow.deepCopy(), emptyList(), kind, Rgba(0, 0, 0), FakeTextMeasurer()) { FlowLayout(FakeTextMeasurer(), null) }
            assertEquals(1, sheet.pages)
            assertEquals(9, sheet.spots.size)
            assertEquals(columns, sheet.spots.map { it.rect.left }.distinct().size)
        }
    }

    @Test fun levellingTheColumnsLeavesTablesWhole() {
        val t = FlowTable(listOf(0.5, 0.5))
        val flow = TextFlow().also { f ->
            repeat(3) { f.paragraphs += Paragraph(mutableListOf(Run("line $it"))) }
            f.paragraphs += Paper.named("Table", "tab:a", "words")
            repeat(12) { f.paragraphs += Paragraph(mutableListOf(Run("$it")), table = t, cellStart = true) }
            repeat(3) { f.paragraphs += Paragraph(mutableListOf(Run("after $it"))) }
        }
        for ((kind, columns) in listOf(PaperKind.ARTICLE to 2, PaperKind.POSTER to 3)) {
            val sheet = PaperSheet(flow.deepCopy(), emptyList(), kind, Rgba(0, 0, 0), FakeTextMeasurer()) { FlowLayout(FakeTextMeasurer(), null) }
            // Caption and table are one block: in one column it shows once.
            assertEquals(1, sheet.spots.count { it.block == 3 })
            assertEquals(columns, sheet.spots.map { it.rect.left }.distinct().size)
        }
    }

    @Test fun codeKeepsItsTextAndItsColours() {
        val red = Rgba(200, 0, 0)
        val f = codeFlow("if x\n\ny", listOf(HighlightSpan(0, 2, "keyword")), HighlightTheme(mapOf("keyword" to red)))
        assertEquals(listOf("if x", "", "y"), f.paragraphs.map { it.plainText() })
        assertEquals(listOf(red, null), f.paragraphs[0].runs.map { it.style.color })
        // A page's margins would leave the picture half empty and break its lines.
        assertEquals(com.atlasnotes.core.text.FlowMargins(0.0, 0.0, 0.0, 0.0), f.margins)
    }

    @Test fun aBoardGivesItsCodeBackAsCode() {
        val picture = ImageItem(ImageData(java.io.File("x.png"), 10, 10), com.atlasnotes.core.geometry.Rect(0.0, 0.0, 10.0, 10.0)).also { it.latex = Paper.codeSource("a\nb", "c") }
        assertEquals(listOf("a" to "c", "b" to "c"), boardFlow(listOf(picture)).first.paragraphs.map { it.plainText() to it.codeLang })
    }
}
