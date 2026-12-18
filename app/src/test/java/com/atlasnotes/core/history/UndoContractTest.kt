package com.atlasnotes.core.history

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.PageShape
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import com.atlasnotes.format.DocumentCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * AN3-04: the contract every edit keeps. Whatever the edit, undoing it puts the saved note back byte for
 * byte as it was, redoing it puts the edited note back, and the pair can be run again and again without
 * drift. The note is compared as the codec writes it, so anything the file would lose or keep shows.
 */
class UndoContractTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun manifest(doc: Document): String {
        val out = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        ZipInputStream(ByteArrayInputStream(out)).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "manifest.json" }
            return z.readBytes().decodeToString()
        }
    }

    private fun line(x: Double = 0.0) = ShapeItem(ShapeKind.LINE, Pt(x, 0.0), Pt(x + 50, 30.0), Rgba(1, 2, 3, 255), 2.0, null)
    private fun stroke(y: Double) = Stroke(Tool.PEN, ToolConfig(), MutableList(8) { Sample(10.0 + it * 4, y, 0.5) })

    private fun twoPageNote() = Document(dpi = 150).also {
        it.pages += Page(1240.0, 1754.0).also { p -> p.items.add(stroke(40.0)); p.items.add(line()) }
        it.pages += Page(1240.0, 1754.0)
    }

    /** Make the edit, record [command] for it, and hold the contract over three undo/redo rounds. */
    private fun holds(name: String, doc: Document, edit: () -> Command) {
        val before = manifest(doc)
        val history = History()
        history.push(edit())
        val after = manifest(doc)
        assertNotEquals("$name changed nothing, so it proves nothing", before, after)
        repeat(3) { round ->
            history.undo()
            assertEquals("$name: undo $round did not restore the note", before, manifest(doc))
            history.redo()
            assertEquals("$name: redo $round did not restore the edit", after, manifest(doc))
        }
    }

    @Test fun addingAnItem() {
        val doc = twoPageNote(); val item = stroke(90.0)
        holds("AddItem", doc) { doc.pages[1].items.add(item); AddItem(doc.pages[1], item) }
    }

    @Test fun insertingAnItemUnderTheOthers() {
        val doc = twoPageNote(); val item = line(7.0)
        holds("InsertItem", doc) { doc.pages[0].items.add(0, item); InsertItem(doc.pages[0], item, 0) }
    }

    @Test fun addingSeveralItemsAsOneStep() {
        val doc = twoPageNote(); val items = listOf<CanvasItem>(stroke(100.0), line(5.0), stroke(120.0))
        holds("AddItems", doc) { items.forEach { doc.pages[1].items.add(it) }; AddItems(doc.pages[1], items) }
    }

    /** Take [gone] off [page] one by one, noting where each stood as the ones before it left, as the callers do. */
    private fun erase(page: Page, gone: List<CanvasItem>): EraseItems {
        val at = gone.map { g -> page.items.indexOfFirst { it === g }.also { page.items.remove(g) } }
        return EraseItems(gone.map { page to it }, at)
    }

    @Test fun erasingTheTopItem() {
        val doc = twoPageNote(); val page = doc.pages[0]; val gone = page.items.last()
        holds("EraseItems", doc) { erase(page, listOf(gone)) }
    }

    @Test fun erasingAnItemUnderTheOthersPutsItBackInItsLayer() {
        val doc = twoPageNote(); val page = doc.pages[0]; val gone = page.items.first()
        holds("EraseItems under", doc) { erase(page, listOf(gone)) }
    }

    @Test fun erasingItemsFromTheMiddleOfALongStackKeepsTheStackIntact() {
        val doc = twoPageNote(); val page = doc.pages[0]
        repeat(6) { page.items.add(stroke(300.0 + it * 10)) }
        val gone = listOf(page.items[1], page.items[4], page.items[2], page.items.last()) // taken in this order
        holds("EraseItems middle", doc) { erase(page, gone) }
    }

    @Test fun anEraseScribbleComesBackOnTopOfTheInkItErased() {
        val doc = twoPageNote(); val page = doc.pages[0]
        val under = page.items.first(); val scribble = stroke(500.0)
        val before = page.items.toList()
        val at = listOf(page.items.indexOfFirst { it === under }.also { page.items.remove(under) }, EraseItems.ON_TOP)
        val history = History()
        history.push(EraseItems(listOf(page to under, page to scribble), at))
        history.undo()
        assertEquals("the ink is back in its layer, the scribble above it", before + scribble, page.items.toList())
    }

    @Test fun anEraseMadeWithoutPositionsStillPutsItemsBackOnTop() {
        val doc = twoPageNote(); val page = doc.pages[0]
        val under = page.items.first(); val over = page.items.last()
        val history = History()
        page.items.remove(under); history.push(EraseItems(listOf(page to under)))
        history.undo()
        assertEquals(listOf(over, under), page.items.toList())
    }

    @Test(expected = IllegalArgumentException::class) fun anEraseNeedsOnePositionPerRemoval() {
        val page = twoPageNote().pages[0]
        EraseItems(listOf(page to page.items.first()), listOf(0, 1))
    }

    @Test fun movingAnItemToAnotherPage() {
        val doc = twoPageNote(); val from = doc.pages[0]; val to = doc.pages[1]; val item = from.items.last()
        holds("TransferItems", doc) {
            from.items.remove(item); item.translate(12.0, 34.0); to.items.add(item)
            TransferItems(listOf(TransferItems.Transfer(from, to, item, 12.0, 34.0)))
        }
    }

    @Test fun turningAPageOnItsSide() {
        val doc = twoPageNote(); val page = doc.pages[0]
        holds("ReshapePages", doc) {
            val before = PageShape.of(page)
            val w = page.width; page.width = page.height; page.height = w
            ReshapePages(listOf(page), listOf(before), listOf(PageShape.of(page)))
        }
    }

    @Test fun deletingAPage() {
        val doc = twoPageNote(); val page = doc.pages[1]
        holds("DeletePage", doc) { doc.removePage(page); DeletePage(doc, page, 1) }
    }

    @Test fun severalEditsFoldedIntoOneStepUndoTogether() {
        val doc = twoPageNote(); val a = stroke(70.0); val b = line(9.0)
        holds("CompositeCommand", doc) {
            doc.pages[1].items.add(a); doc.pages[0].items.add(b)
            CompositeCommand(listOf(AddItem(doc.pages[1], a), AddItem(doc.pages[0], b)))
        }
    }

    @Test fun aNewEditAfterAnUndoDropsWhatWasUndone() {
        val doc = twoPageNote(); val history = History()
        val first = stroke(60.0); val second = stroke(80.0)
        doc.pages[1].items.add(first); history.push(AddItem(doc.pages[1], first))
        history.undo()
        assertTrue(history.canRedo)
        doc.pages[1].items.add(second); history.push(AddItem(doc.pages[1], second))
        assertFalse("the undone edit must not come back over the new one", history.canRedo)
        history.undo(); history.redo()
        assertEquals(listOf<CanvasItem>(second), doc.pages[1].items.toList())
    }

    @Test fun theStackKeepsTheNewestEditsWhenItIsFull() {
        val doc = twoPageNote(); val history = History(limit = 3)
        val items = List(5) { stroke(200.0 + it) }
        items.forEach { doc.pages[1].items.add(it); history.push(AddItem(doc.pages[1], it)) }
        repeat(10) { history.undo() }
        assertEquals("the three oldest edits stay, they fell off the stack", items.take(2), doc.pages[1].items.toList())
    }
}
