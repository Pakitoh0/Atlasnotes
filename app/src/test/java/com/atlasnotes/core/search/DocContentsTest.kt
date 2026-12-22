package com.atlasnotes.core.search

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.infinite.Waypoint
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.ItemLink
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.ShapeLabel
import com.atlasnotes.core.model.snapshot
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.FlowLayout
import com.atlasnotes.core.text.PageBox
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.format.CanvasCodec
import com.atlasnotes.format.DocumentCodec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/** What the library reads of a document, through a save, and what a search finds in it. */
class DocContentsTest {
    private val measurer = FakeTextMeasurer()
    private val png = File(Files.createTempDirectory("contents").toFile(), "f.png").also { it.writeBytes(byteArrayOf(1, 2, 3)) }

    private fun card(text: String, x: Double) = ShapeItem(ShapeKind.RECTANGLE, Pt(x, 0.0), Pt(x + 50, 50.0), strokeRgba = Rgba(0, 0, 0), strokeWidth = 1.0)
        .also { it.label = ShapeLabel(text, ShapeLabel.styleFor(it, 12.0, com.atlasnotes.core.pal.FontFace.SANS), measurer) }

    private fun formula(latex: String?) = ImageItem(ImageData(png, 10, 10), Rect(0.0, 0.0, 10.0, 10.0)).also { it.latex = latex }

    private fun DocContents.again() = DocContents.fromJson(JSONObject(toJson().toString()))
    private fun DocContents.find(q: String) = LibrarySearch.find(this, SearchQuery(q)).map { it.piece.kind to it.piece.page }

    @Test fun aNoteIsReadWithoutItsPicturesAndFoundByWhatItSays() {
        val doc = Document(pages = mutableListOf(Page(600.0, 800.0), Page(600.0, 800.0), Page(600.0, 800.0, pdfPage = 0)))
        doc.flow.paragraphs += Paragraph(mutableListOf(Run("Termodinámica"))).also { it.headingLevel = 1 }
        doc.flow.paragraphs += Paragraph(mutableListOf(Run("La energía es "), Run("E = mc^{2}", CharStyle(math = true))))
        doc.pages[1].items += card("Segunda ley", 0.0)
        doc.pages[1].items += formula("\\frac{Q}{T}").also { it.link = ItemLink(5, "abc", label = "x") }
        val out = ByteArrayOutputStream()
        DocumentCodec(FakeImageCodec(), measurer).write(doc.snapshot(), out)
        val read = DocumentCodec(FakeImageCodec(), measurer).read(ByteArrayInputStream(out.toByteArray()), bare = true)

        val frame = FlowLayout(measurer).layout(read.flow, read.pages.map { PageBox(it.width, it.height) }, read.dpi)
        val c = DocContents.of(read, frame) { "Texto del PDF con entropía" }.again()
        assertEquals("Termodinámica", c.titleOf(0))
        assertEquals("Segunda ley", c.titleOf(1))
        assertEquals(listOf(-1, -1, 0), c.pdfPages)
        assertEquals(doc.pages.map { it.fixedId }, c.pageIds)
        assertEquals(listOf("abc" to 1), c.links.map { it.link.doc to it.page })
        // Accents and case do not matter.
        assertEquals(listOf(PieceKind.TITLE to 0), c.find("termodinamica"))
        assertEquals(listOf(PieceKind.PDF to 2), c.find("ENTROPIA"))
        assertEquals(listOf(PieceKind.FORMULA to 0), c.find("mc^2"))
        assertEquals(listOf(PieceKind.FORMULA to 1), c.find("\\frac Q T"))
        assertTrue(c.find("nada").isEmpty() && c.find(" ").isEmpty())
    }

    @Test fun aBoardIsReadWithWhereEachThingIs() {
        val board = InfiniteDocument()
        board.addAll(listOf(card("Mapa", 100.0), formula("x+1"), formula(null)))
        board.waypoints += Waypoint("Inicio", 1.0, 2.0, 1.5)
        val out = ByteArrayOutputStream()
        CanvasCodec(FakeImageCodec(), measurer).write(board.snapshotForWrite(), out)
        val c = DocContents.of(CanvasCodec(FakeImageCodec(), measurer).read(ByteArrayInputStream(out.toByteArray()), bare = true)).again()
        assertTrue(c.board)
        assertEquals("Inicio", c.points.single().name)
        assertEquals(125.0, LibrarySearch.find(c, SearchQuery("mapa")).single().piece.at!!.x, 1.0)
        assertEquals(1, c.find("x + 1").size)
    }

    @Test fun formulasMatchByWhatTheyAre() {
        assertEquals(LibrarySearch.bare("x^2+1"), LibrarySearch.bare("\\left x^{2} \\, + 1"))
        assertFalse(LibrarySearch.bare("\\leftarrow") == LibrarySearch.bare("arrow"))
    }
}
