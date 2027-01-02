package com.xnotes.core.infinite

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.history.Command
import com.xnotes.core.history.History
import com.xnotes.core.model.ConnectorEnd
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.Glue
import com.xnotes.core.model.ImageData
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Routing
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.ShapeLabel
import com.xnotes.core.model.Stroke
import com.xnotes.core.model.TextStyle
import com.xnotes.core.pal.FontFace
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.format.CanvasCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * AN5-08, the model side of gate 0.5: a mixed scene (10,000 strokes, a sticky, shapes, a glued
 * connector and an image) survives a session of edits, undoing all of it, redoing all of it and a
 * save and reload, compared as the codec writes it.
 */
class MixedSceneGateTest {
    private val measurer = FakeTextMeasurer()
    private val codec = CanvasCodec(FakeImageCodec(), measurer)
    private val ink = Rgba(10, 20, 30, 255)

    private fun save(doc: InfiniteDocument) = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()

    private fun manifest(bytes: ByteArray): String = ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
        generateSequence { z.nextEntry }.first { it.name == "manifest.json" }
        z.readBytes().decodeToString()
    }

    private fun stroke(x: Double, y: Double) = Stroke(
        Tool.PEN, ToolDefaults.configFor(Tool.PEN), MutableList(6) { Sample(x + it * 4.0, y + it * 2.0, 0.6) },
    )

    private fun scene(): InfiniteDocument {
        val box = ShapeItem(ShapeKind.RECTANGLE, Pt(-400.0, -300.0), Pt(-280.0, -200.0), ink, 2.0, fillRgba = Rgba(255, 241, 150, 255)).apply {
            label = ShapeLabel("Post-it", TextStyle(ink, 16.0, FontFace.SANS), measurer)
        }
        val round = ShapeItem(ShapeKind.ELLIPSE, Pt(-200.0, -300.0), Pt(-80.0, -200.0), ink, 2.0, null)
        val link = ConnectorItem(Routing.ROUNDED, ConnectorEnd(Glue.point(box, 3)!!.at, box, 3), ConnectorEnd(Glue.point(round, 1)!!.at, round, 1), ink, 2.0)
        val png = File.createTempFile("img", null).apply { writeBytes(byteArrayOf(1, 2, 3)); deleteOnExit() }
        val image = ImageItem(ImageData(png, 8, 8), Rect(-400.0, -150.0, 80.0, 60.0), angle = 0.5)
        return InfiniteDocument().apply {
            addAll(listOf(box, round, link, image) + List(10_000) { stroke((it % 200) * 30.0, (it / 200) * 20.0) })
        }
    }

    @Test fun mixedSceneSurvivesEditsUndoRedoAndReload() {
        val doc = scene()
        val before = manifest(save(doc))
        val history = History()
        fun push(command: Command?) = history.push(command!!)

        // Move the sticky and the circle together; the glued connector follows them.
        val sel = CanvasSelection(doc).also { it.select(doc.items.take(2)) }
        sel.beginTransform()
        sel.moveLive(35.0, -12.0)
        push(sel.buildCommand(movedOnly = true, dx = 35.0, dy = -12.0))
        // Rub across the first row of ink.
        val erase = EraseSession(doc)
        for (step in 0..40) erase.erase(step * 25.0, 4.0, 10.0, area = true)
        push(erase.buildCommand())
        // Mirror a block of strokes, then add one more.
        push(CanvasSelection(doc).also { it.select(doc.items.takeLast(500)) }.mirror(upsideDown = false))
        val added = stroke(-100.0, 400.0)
        doc.add(added)
        push(AddCanvasItem(doc, added))

        val after = manifest(save(doc))
        assertNotEquals(before, after)

        repeat(4) { history.undo() }
        assertEquals("undoing everything did not give the scene back", before, manifest(save(doc)))
        assertEquals(doc.itemCount, doc.index.size)
        repeat(4) { history.redo() }
        assertEquals("redoing everything did not give the edits back", after, manifest(save(doc)))
        assertEquals(doc.itemCount, doc.index.size)

        val reloaded = codec.read(ByteArrayInputStream(save(doc)), imageDir = java.nio.file.Files.createTempDirectory("gate").toFile())
        assertEquals("reload changed the scene", after, manifest(save(reloaded)))
    }
}
