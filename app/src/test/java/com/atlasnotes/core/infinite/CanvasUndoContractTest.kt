package com.atlasnotes.core.infinite

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.history.Command
import com.atlasnotes.core.history.History
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolDefaults
import com.atlasnotes.format.CanvasCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * AN3-04 on the infinite canvas: the same contract the paged note keeps. Whatever the selection does,
 * undoing it puts the saved canvas back as it was, redoing it puts the edit back, and the pair runs
 * again and again without drift. The canvas is compared as the codec writes it.
 */
class CanvasUndoContractTest {
    private val codec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun manifest(doc: InfiniteDocument): String {
        val out = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        ZipInputStream(ByteArrayInputStream(out)).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "manifest.json" }
            return z.readBytes().decodeToString()
        }
    }

    private fun stroke(x: Double, y: Double) = Stroke(
        Tool.PEN,
        ToolDefaults.configFor(Tool.PEN),
        MutableList(6) { Sample(x + it * 8.0, y + it * 3.0, 0.6) },
    )

    private fun line(x: Double, y: Double) = ShapeItem(ShapeKind.LINE, Pt(x, y), Pt(x + 60, y + 25), Rgba(10, 20, 30, 255), 3.0, null)

    private fun canvas() = InfiniteDocument().apply { addAll(listOf(stroke(0.0, 0.0), line(200.0, 40.0), stroke(90.0, 120.0))) }

    /** Do the edit, record its command, and hold the contract over three undo/redo rounds. */
    private fun holds(name: String, doc: InfiniteDocument, edit: () -> Command?) {
        val before = manifest(doc)
        val command = edit()
        assertNotNull("$name made no command", command)
        val history = History()
        history.push(command!!)
        val after = manifest(doc)
        assertNotEquals("$name changed nothing, so it proves nothing", before, after)
        repeat(3) { round ->
            history.undo()
            assertEquals("$name: undo $round did not restore the canvas", before, manifest(doc))
            assertEquals("$name: undo $round left the index out of step", doc.itemCount, doc.index.size)
            history.redo()
            assertEquals("$name: redo $round did not restore the edit", after, manifest(doc))
            assertEquals("$name: redo $round left the index out of step", doc.itemCount, doc.index.size)
        }
    }

    private fun select(doc: InfiniteDocument, items: List<CanvasItem>) = CanvasSelection(doc).also { it.select(items) }

    @Test fun newInksSurviveDrawingErasingAndReplay() {
        val doc = canvas()
        for (tool in listOf(Tool.GRAPHITE, Tool.FOUNTAIN)) {
            val ink = Stroke(tool, ToolDefaults.configFor(tool), mutableListOf(Sample(2.0, 1.0, 0.3), Sample(20.0, 21.0, 0.8, 10.0)))
            holds(tool.id, doc) { AddCanvasItem(doc, ink).also { it.redo() } }
            holds("erase", doc) { EraseCanvasItems.capture(doc, listOf(ink)).also { it.redo() } }
        }
    }

    @Test fun movingTheSelection() {
        val doc = canvas()
        holds("move", doc) {
            val sel = select(doc, doc.items.take(2))
            sel.beginTransform()
            sel.moveLive(35.0, -12.0)
            sel.buildCommand(movedOnly = true, dx = 35.0, dy = -12.0)
        }
    }

    @Test fun movingOneItemInSeveralDragSteps() {
        val doc = canvas()
        holds("drag", doc) {
            val sel = select(doc, listOf(doc.items[2]))
            sel.beginTransform()
            sel.moveLive(10.0, 0.0)
            sel.moveLive(20.0, 5.0)
            sel.moveLive(30.0, 9.0)
            sel.buildCommand(movedOnly = true, dx = 30.0, dy = 9.0)
        }
    }

    @Test fun mirroringLeftToRight() {
        val doc = canvas()
        holds("mirror", doc) { select(doc, doc.items.toList()).mirror(upsideDown = false) }
    }

    @Test fun mirroringUpsideDown() {
        val doc = canvas()
        holds("flip", doc) { select(doc, doc.items.drop(1)).mirror(upsideDown = true) }
    }

    @Test fun anEmptySelectionMakesNoCommand() {
        val doc = canvas()
        val sel = select(doc, emptyList())
        assertEquals(null, sel.buildCommand(movedOnly = true))
    }
}
