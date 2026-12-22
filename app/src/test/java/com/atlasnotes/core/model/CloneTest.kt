package com.atlasnotes.core.model

import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CloneTest {

    private fun denseDoc(): Document {
        val doc = Document(dpi = 150)
        repeat(3) { p ->
            val page = Page(100.0, 200.0)
            repeat(4) { i ->
                page.items.add(
                    Stroke(
                        Tool.PEN,
                        ToolConfig(),
                        mutableListOf(Sample(p + i + 0.5, 2.0, 1.0), Sample(p + i + 1.5, 3.0, 0.5)),
                    ),
                )
            }
            page.items.add(TextItem(Pt(1.0, 2.0), text = "t$p", measurer = FakeTextMeasurer()))
            doc.pages.add(page)
        }
        doc.bookmarks.add(Bookmark(1, "b"))
        return doc
    }

    @Test fun deepCopyGivesEveryStrokeStorageOfItsOwn() {
        val doc = denseDoc()
        val copy = doc.deepCopy(FakeTextMeasurer())

        assertEquals(doc.pages.size, copy.pages.size)
        for (pi in doc.pages.indices) {
            val a = doc.pages[pi]
            val b = copy.pages[pi]
            assertEquals(a.items.size, b.items.size)
            for (ii in a.items.indices) {
                val sa = a.items[ii] as? Stroke ?: continue
                val sb = b.items[ii] as Stroke
                assertNotSame(sa, sb) // items are cloned...
                assertEquals(sa.samples, sb.samples) // ...carrying the same sample values...
                // ...over storage of their own: clearing the original leaves the copy intact.
                val copied = sb.samples.toList()
                sa.setSamples(emptyList())
                assertEquals(copied, sb.samples)
            }
        }
        assertEquals(1, copy.bookmarks.size)
        assertEquals("b", copy.bookmarks[0].label)
    }

    /** A save that writes while the note is edited puts the note as it stood in the file, never half an edit. */
    @Test fun editsAfterTheSnapshotDoNotReachIt() {
        val stroke = Stroke(Tool.PEN, ToolConfig(), listOf(Sample(1.0, 2.0, 1.0), Sample(3.0, 4.0, 1.0))).also { it.locked = true; it.group = 7 }
        val text = TextItem(Pt(5.0, 5.0), 100.0, "hola", measurer = FakeTextMeasurer())
        val shape = ShapeItem(com.atlasnotes.core.shapes.ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(10.0, 10.0), Rgba(1, 2, 3), 1.0)
        val wire = ConnectorItem(Routing.STRAIGHT, ConnectorEnd(Pt(10.0, 5.0), shape, 1), ConnectorEnd(Pt(50.0, 5.0)), Rgba(1, 2, 3), 1.0)
        val doc = Document(mutableListOf(Page(100.0, 100.0, mutableListOf(stroke, text, shape, wire))))
        val snap = doc.snapshot().pages[0].items

        for (item in doc.pages[0].items.take(3)) { item.translate(20.0, 0.0); item.locked = false; item.group = null }
        text.flow.paragraphs.clear()

        assertEquals(1.0, (snap[0] as Stroke).xAt(0), 0.0)
        assertTrue(snap[0].locked && snap[0].group == 7)
        assertEquals(Pt(5.0, 5.0), (snap[1] as TextItem).pos)
        assertEquals(1, (snap[1] as TextItem).flow.paragraphs.size)
        assertEquals(Pt(0.0, 0.0), (snap[2] as ShapeItem).start)
        assertSame("still joined, to the copy", snap[2], (snap[3] as ConnectorItem).start.target)
    }

    @Test fun snapshotCopiesEveryItemInItsOrder() {
        val doc = denseDoc()
        val snap = doc.snapshot()

        assertEquals(doc.pages.size, snap.pages.size)
        for (pi in doc.pages.indices) {
            assertNotSame(doc.pages[pi], snap.pages[pi]) // its own page...
            assertNotSame(doc.pages[pi].items, snap.pages[pi].items) // ...and its own list...
            for (ii in doc.pages[pi].items.indices) {
                assertNotSame(doc.pages[pi].items[ii], snap.pages[pi].items[ii]) // ...of its own items
                assertEquals(doc.pages[pi].items[ii].bounds(), snap.pages[pi].items[ii].bounds())
            }
        }
    }

    @Test fun snapshotSurvivesPagesAndItemsGoingAway() {
        val doc = denseDoc()
        val snap = doc.snapshot()

        doc.pages[1].items.clear()
        doc.pages.removeAt(2)

        assertEquals(3, snap.pages.size)
        assertEquals(5, snap.pages[1].items.size)
    }

    @Test fun copiesKeepThePagesMarkups() {
        val doc = denseDoc()
        val m = TextMarkup(
            TextMarkup.newId(), MarkupType.UNDERLINE, Rgba(255, 92, 92), 1.0,
            listOf(com.atlasnotes.core.pdf.TextQuad(1f, 2f, 3f, 4f, 0)), "x", null, 1L, 1L,
        )
        doc.pages[1].markups = listOf(m)

        assertSame(m, doc.pages[1].deepCopy(FakeTextMeasurer()).markups.single())
        assertSame(m, doc.deepCopy(FakeTextMeasurer()).pages[1].markups.single())
        val snap = doc.snapshot()
        doc.pages[1].markups = emptyList()
        assertSame(m, snap.pages[1].markups.single())
    }

    /** The flow has no volatile-publish discipline, so it is the one thing still copied. */
    @Test fun snapshotCopiesTheFlow() {
        val doc = denseDoc()
        doc.flow.paragraphs.clear()
        doc.flow.paragraphs.add(com.atlasnotes.core.text.Paragraph(mutableListOf(com.atlasnotes.core.text.Run("hi"))))
        val snap = doc.snapshot()

        doc.flow.paragraphs.clear()

        assertEquals(1, snap.flow.paragraphs.size)
        assertEquals("hi", snap.flow.paragraphs[0].runs[0].text)
    }

    @Test fun documentCopiesKeepTheCoverButACopiedPageIsNeverOne() {
        val doc = denseDoc()
        doc.pages[0].cover = true
        doc.templatePackages = mapOf("k" to java.io.File("pkg"))

        assertEquals(true, doc.deepCopy(FakeTextMeasurer()).pages[0].cover)
        assertEquals(true, doc.snapshot().pages[0].cover)
        assertEquals(doc.templatePackages, doc.snapshot().templatePackages)
        assertEquals(doc.templatePackages, doc.deepCopy(FakeTextMeasurer()).templatePackages)
        assertEquals(false, doc.pages[0].deepCopy(FakeTextMeasurer()).cover)
    }
}
