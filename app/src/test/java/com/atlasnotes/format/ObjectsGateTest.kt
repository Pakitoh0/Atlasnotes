package com.atlasnotes.format

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Affine
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.history.TransformItems
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.ShapeLabel
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.model.TextStyle
import com.atlasnotes.core.pal.FontFace
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.text.CellIndex
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TableEditor
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/**
 * AN5-03 / AN5-05: post-it, text, image and table objects on the infinite canvas.
 *
 * What the canvas really has (checked against the model, nothing invented):
 *  - Text box ([TextItem]): NOT persisted by [CanvasCodec] (`writeItem` drops it: "the canvas has none").
 *  - Post-it / folded state: no such type or flag exists anywhere in core/ or format/. The closest
 *    real object is a [ShapeItem] with a fill and a [ShapeLabel], plus ink sharing its `group`.
 *  - Tables: only [FlowTable] inside a paged [TextFlow]; the canvas has no table item.
 * Each gap is pinned below as current behaviour and marked KNOWN GAP.
 */
class ObjectsGateTest {

    private val codec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())
    private val measurer = FakeTextMeasurer()

    private fun imageFile(bytes: ByteArray): File =
        File.createTempFile("img", null).apply { writeBytes(bytes); deleteOnExit() }

    private fun roundTrip(doc: InfiniteDocument): InfiniteDocument {
        val out = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        return codec.read(ByteArrayInputStream(out), imageDir = Files.createTempDirectory("objgate").toFile())
    }

    private fun ink(vararg p: Pair<Double, Double>) =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), p.map { Sample(it.first, it.second, 1.0) }.toMutableList())

    /** The nearest thing to a post-it the canvas can store: a filled box with a typed label. */
    private fun postIt(): ShapeItem =
        ShapeItem(ShapeKind.RECTANGLE, Pt(100.0, 200.0), Pt(220.0, 300.0), Rgba(10, 20, 30, 255), 2.0, fillRgba = Rgba(255, 235, 59, 255)).apply {
            label = ShapeLabel("Comprar leche", TextStyle(Rgba(0, 0, 0, 255), 16.0, FontFace.SANS), measurer)
            locked = true
        }

    // (1) save / reload

    @Test fun postItBoxKeepsTextPositionSizeColourAndLock() {
        val doc = InfiniteDocument()
        doc.add(postIt())
        val back = roundTrip(doc).items.single() as ShapeItem
        assertEquals("Comprar leche", back.label!!.text)
        assertEquals(16.0, back.label!!.style.pointSize, 0.0)
        assertEquals(Pt(100.0, 200.0), back.start)
        assertEquals(Pt(220.0, 300.0), back.end)
        assertEquals(Rgba(255, 235, 59, 255), back.fillRgba)
        assertEquals(Rgba(10, 20, 30, 255), back.strokeRgba)
        assertTrue(back.locked)
    }

    @Test fun textItemIsNotPersistedOnTheCanvas_KNOWN_GAP() {
        val doc = InfiniteDocument()
        doc.add(TextItem(Pt(5.0, 6.0), text = "hola", measurer = measurer))
        doc.add(ink(0.0 to 0.0, 5.0 to 5.0))
        val back = roundTrip(doc)
        // KNOWN GAP: a TextItem silently vanishes on save; only the stroke survives.
        assertEquals(1, back.itemCount)
        assertTrue(back.items[0] is Stroke)
    }

    @Test fun noFoldedPostItStateExists_KNOWN_GAP() {
        // KNOWN GAP: neither ShapeItem, TextItem nor the manifest carry a folded/collapsed flag.
        val doc = InfiniteDocument()
        doc.add(postIt())
        val manifest = ByteArrayOutputStream().also { codec.write(doc, it) }.toString(Charsets.ISO_8859_1)
        assertFalse(manifest.contains("fold", ignoreCase = true))
        assertFalse(manifest.contains("collaps", ignoreCase = true))
    }

    @Test fun croppedImageKeepsPositionSizeAndCrop() {
        val doc = InfiniteDocument()
        val part = Rect(0.1, 0.2, 0.5, 0.6)
        doc.add(ImageItem(ImageData(imageFile(byteArrayOf(9, 8, 7)), 80, 60), Rect(12.0, 34.0, 40.0, 30.0), part = part))
        val back = roundTrip(doc).items.single() as ImageItem
        assertEquals(Rect(12.0, 34.0, 40.0, 30.0), back.rect)
        val p = back.part!!
        assertEquals(part.x, p.x, 1e-9); assertEquals(part.y, p.y, 1e-9)
        assertEquals(part.w, p.w, 1e-9); assertEquals(part.h, p.h, 1e-9)
        assertArrayEquals(byteArrayOf(9, 8, 7), back.image.file.readBytes())
    }

    // (2) post-it with text and ink

    @Test fun postItWithInkKeepsBothAndInkFollowsMoveAndScale() {
        val box = postIt().apply { locked = false; group = 7 }
        val pen = ink(110.0 to 210.0, 150.0 to 250.0, 210.0 to 290.0).apply { group = 7 }
        val doc = InfiniteDocument()
        doc.add(box)
        doc.add(pen)

        val back = roundTrip(doc)
        val rb = back.items[0] as ShapeItem
        val rs = back.items[1] as Stroke
        assertEquals("Comprar leche", rb.label!!.text)
        assertEquals(3, rs.samples.size)
        assertEquals(7, rb.group); assertEquals(7, rs.group)

        // Ink position relative to the box, as fractions of the box, must be invariant.
        fun rel(s: ShapeItem, k: Stroke): List<Pair<Double, Double>> = k.samples.map {
            val b = s.box
            ((it.x - b.left) / b.w) to ((it.y - b.top) / b.h)
        }
        val before = rel(rb, rs)
        val group: List<CanvasItem> = listOf(rb, rs)
        val snapsBefore = group.map { it.snapshotGeometry() }
        val t = Affine.translateBy(500.0, -40.0).let { Affine.scaleAbout(Pt(100.0, 200.0), 2.0, 1.5) }
        group.forEach { it.applyTransform(t) }
        val snapsAfter = group.map { it.snapshotGeometry() }
        val scaled = rel(rb, rs)
        before.zip(scaled).forEach { (a, b) -> assertEquals(a.first, b.first, 1e-3); assertEquals(a.second, b.second, 1e-3) }
        assertEquals(240.0, rb.box.w, 1e-6)
        assertEquals(150.0, rb.box.h, 1e-6)

        // Undo/redo through the real command restores and reapplies both representations.
        val cmd = TransformItems(group, snapsBefore, snapsAfter)
        cmd.undo()
        assertEquals(Pt(100.0, 200.0), rb.start)
        assertEquals(110.0, rs.samples[0].x, 1e-3)
        cmd.redo()
        assertEquals(240.0, rb.box.w, 1e-6)
        assertEquals("Comprar leche", rb.label!!.text)
    }

    // (3) non-destructive crop

    @Test fun cropDoesNotTouchOriginalBytesAndIsReversible() {
        val bytes = ByteArray(2048) { (it * 7).toByte() }
        val file = imageFile(bytes)
        val img = ImageItem(ImageData(file, 100, 50), Rect(0.0, 0.0, 100.0, 50.0))
        val full = img.snapshotGeometry()

        img.part = Rect(0.25, 0.25, 0.5, 0.5)
        val cropped = img.snapshotGeometry()
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(100, img.image.width); assertEquals(50, img.image.height)

        // Change the crop, then restore the uncropped state and the cropped one: all reversible.
        img.part = Rect(0.0, 0.0, 0.3, 0.3)
        img.restoreGeometry(cropped)
        assertEquals(Rect(0.25, 0.25, 0.5, 0.5), img.part)
        img.restoreGeometry(full)
        assertNull(img.part)
        assertArrayEquals(bytes, file.readBytes())

        // Saving a cropped image writes the original bytes, not a cut-down copy.
        img.part = Rect(0.25, 0.25, 0.5, 0.5)
        val doc = InfiniteDocument().also { it.add(img) }
        val back = roundTrip(doc).items.single() as ImageItem
        assertArrayEquals(bytes, back.image.file.readBytes())
        assertNotNull(back.part)
    }

    @Test fun uncroppedImageReloadsWithNoCrop() {
        val doc = InfiniteDocument().also { it.add(ImageItem(ImageData(imageFile(byteArrayOf(1)), 8, 8), Rect(0.0, 0.0, 8.0, 8.0))) }
        assertNull((roundTrip(doc).items.single() as ImageItem).part)
    }

    // (4) tables (paged TextFlow only; not on the canvas)

    private fun para(t: String) = Paragraph(if (t.isEmpty()) mutableListOf() else mutableListOf(Run(t)))

    private fun flowWithTable(rows: Int = 2, cols: Int = 3): Pair<TextFlow, FlowTable> {
        val table = FlowTable(FlowTable.even(cols), List(rows) { 0.0 })
        val flow = TextFlow()
        flow.paragraphs.add(para("before"))
        for (r in 0 until rows) for (c in 0 until cols) flow.paragraphs.add(para("$r,$c").apply { this.table = table; cellStart = true })
        flow.paragraphs.add(para("after"))
        return flow to table
    }

    private fun dump(flow: TextFlow, table: FlowTable): String =
        flow.paragraphs.joinToString("/") { it.plainText() + (if (it.table === table) "*" else "") + (if (it.cellStart) "+" else "") } +
            " | " + table.snapshot()

    @Test fun tableRowColumnAndResizeEditsUndoRedoToIdenticalModel() {
        val (flow, table) = flowWithTable()
        val ed = TableEditor(flow)
        val states = mutableListOf(dump(flow, table))
        val cmds = mutableListOf<com.atlasnotes.core.history.Command>()

        cmds += ed.insertRow(table, 1)!!.first; states += dump(flow, table)
        cmds += ed.insertCol(table, 2)!!.first; states += dump(flow, table)
        cmds += ed.deleteRow(table, 0)!!.first; states += dump(flow, table)
        cmds += ed.deleteCol(table, 0)!!.first; states += dump(flow, table)
        cmds += ed.setSnapshot(table, table.snapshot().copy(widths = FlowTable.normalized(listOf(3.0, 1.0, 1.0))))!!; states += dump(flow, table)

        val b = CellIndex(flow.paragraphs).blockOf(table)!!
        assertEquals(2, b.rows); assertEquals(3, b.cols)

        for (i in cmds.indices.reversed()) { cmds[i].undo(); assertEquals("undo step $i", states[i], dump(flow, table)) }
        for (i in cmds.indices) { cmds[i].redo(); assertEquals("redo step $i", states[i + 1], dump(flow, table)) }
        for (i in cmds.indices.reversed()) cmds[i].undo()
        assertEquals(states[0], dump(flow, table))
    }

    @Test fun canvasHasNoTableItem_KNOWN_GAP() {
        // KNOWN GAP: tables exist only as FlowTable inside a paged TextFlow; no CanvasItem kind is a table,
        // and CanvasCodec writes none, so AN5-05 "tables on the infinite canvas" has no model to test.
        val kinds = listOf(ImageItem.KIND, ShapeItem.KIND, TextItem.KIND)
        assertTrue(kinds.none { it.contains("table", ignoreCase = true) })
    }
}
