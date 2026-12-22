package com.atlasnotes.format

import com.atlasnotes.canvas.ItemClipboard
import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.FixedId
import com.atlasnotes.core.model.Groups
import com.atlasnotes.core.model.ItemLink
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.model.deepCopy
import com.atlasnotes.core.model.deepCopyAll
import com.atlasnotes.core.model.snapshot
import com.atlasnotes.core.shapes.Axis
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

/** Fixed ids and links, through a save of a note and of a board, and through copies. */
class TiesJsonTest {
    private val measurer = FakeTextMeasurer()
    private val notes = DocumentCodec(FakeImageCodec(), measurer)
    private val boards = CanvasCodec(FakeImageCodec(), measurer)

    private fun stroke() = Stroke(Tool.PEN, ToolConfig(), listOf(Sample(1.0, 1.0, 0.5), Sample(9.0, 9.0, 0.5)))
    private fun note(vararg items: CanvasItem) = Document(pages = mutableListOf(Page(100.0, 100.0, items.toMutableList())))
    private fun dir() = Files.createTempDirectory("ties").toFile()

    private fun saved(doc: Document): Document {
        val out = ByteArrayOutputStream()
        notes.write(doc.snapshot(), out)
        return notes.read(ByteArrayInputStream(out.toByteArray()), imageDir = dir())
    }

    @Test fun aFirstSaveGivesIdsThatEveryLaterOneKeeps() {
        val doc = note(stroke(), stroke())
        val first = saved(doc)
        val ids = first.pages[0].items.map { it.fixedId }
        assertTrue(ids.all { it != FixedId.NONE } && ids.toSet().size == 2)
        assertEquals(ids, doc.pages[0].items.map { it.fixedId })
        assertNotEquals(FixedId.NONE, first.pages[0].fixedId)
        val again = saved(first)
        assertEquals(ids, again.pages[0].items.map { it.fixedId })
        assertEquals(first.pages[0].fixedId, again.pages[0].fixedId)
    }

    @Test fun aNoteWithoutIdsStillOpens() {
        val out = ByteArrayOutputStream()
        notes.write(note(stroke()), out) // written as it stands: no snapshot, no ids
        val read = notes.read(ByteArrayInputStream(out.toByteArray()), imageDir = dir())
        assertEquals(FixedId.NONE, read.pages[0].fixedId)
        assertEquals(FixedId.NONE, read.pages[0].items[0].fixedId)
        assertNull(read.pages[0].items[0].link)
    }

    @Test fun linksSurviveInANoteAndOnABoard() {
        val toPage = ItemLink(7, "abc", page = 99, index = 3, label = "Física · p. 4")
        val toPoint = ItemLink(8, null, at = Pt(-12.5, 40.0), zoom = 1.5)
        val doc = saved(note(stroke().also { it.link = toPage }, stroke().also { it.link = toPoint }))
        assertEquals(listOf(toPage, toPoint), doc.pages[0].items.map { it.link })

        val board = InfiniteDocument()
        board.addAll(listOf(stroke().also { it.link = toPage }, stroke()))
        val out = ByteArrayOutputStream()
        boards.write(board.snapshotForWrite(), out)
        val read = boards.read(ByteArrayInputStream(out.toByteArray()), imageDir = dir())
        assertEquals(listOf(toPage, null), read.items.map { it.link })
        assertEquals(board.items.map { it.fixedId }, read.items.map { it.fixedId })
        assertTrue(read.items.all { it.fixedId != FixedId.NONE })
    }

    @Test fun aCopyIsAnotherThingAndACutIsTheSameOne() {
        val item = stroke().also { it.fixedId = 5; it.link = ItemLink(7, "abc") }
        val copy = listOf<CanvasItem>(item).deepCopyAll(measurer)
        assertEquals(FixedId.NONE, copy[0].fixedId)
        assertEquals(item.link, copy[0].link)
        Groups.refresh(copy, listOf(item))
        assertNotEquals(7L, copy[0].link!!.id)
        assertEquals("abc", copy[0].link!!.doc)

        val doc = note(item)
        fun pasted(cut: Boolean): CanvasItem {
            val clip = ItemClipboard.Clip(listOf<CanvasItem>(item).deepCopyAll(measurer), doc.dpi, doc, cut, listOf(item))
            return ItemClipboard.copiesFor(clip, doc.dpi, true, measurer).single()
        }
        assertEquals(5L, pasted(cut = true).fixedId)
        assertEquals(FixedId.NONE, pasted(cut = false).fixedId)
        assertEquals(FixedId.NONE, doc.pages[0].also { it.fixedId = 3 }.deepCopy(measurer).fixedId)
    }

    @Test fun aLinkFindsItsPageWhereverItMoved() {
        val pages = listOf(Page(1.0, 1.0), Page(1.0, 1.0).also { it.fixedId = 9 })
        assertEquals(1, ItemLink(1, null, page = 9, index = 0).pageIn(pages))
        assertEquals(0, ItemLink(1, null, page = 8, index = 0).pageIn(pages)) // never saved with ids: where it was
        assertNull(ItemLink(1, null, page = 8, index = 1).pageIn(pages)) // another page now
        assertNull(ItemLink(1, null).pageIn(pages))
    }

    @Test fun aDamagedLinkIsLeftOut() {
        fun read(s: String) = TiesJson.readLink(JsonPull(s.reader()))
        assertNull(read("""{"doc":"abc"}"""))
        assertNull(read(""""nope""""))
        assertEquals(ItemLink(1, null), read("""{"id":"1","doc":4,"at":[1],"zoom":-2,"later":{"x":[1]}}"""))
    }
}
