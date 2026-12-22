package com.atlasnotes.dual

import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DualSyncTest {

    private fun stroke(x: Double, n: Int = 2): Stroke =
        Stroke(Tool.PEN, ToolConfig(), List(n) { Sample(x + it, 2.0 * it, 1.0) })

    private fun ids(d: DualSync.Delta) = d.add.map { it.id }

    @Test fun firstSyncOfANonEmptyDocumentResetsAndAddsEveryStrokeInZOrder() {
        val a = stroke(0.0)
        val b = stroke(10.0)
        val c = stroke(20.0)
        val d = DualSync().diff(listOf<CanvasItem>(a, b, c))

        assertTrue(d.reset)
        assertEquals(listOf(1L, 2L, 3L), ids(d))
        assertEquals(emptyList<Long>(), d.del)
        assertNull(d.order)
        assertFalse(d.pending)
        assertEquals(b.config.baseWidth, d.add[1].width, 0.0)
        assertEquals(b.renderColor.toArgb(), d.add[1].argb)
        assertEquals(listOf(10.0, 0.0, 11.0, 2.0), d.add[1].points.toList())
    }

    @Test fun anAppendedStrokeIsTheOnlyAddAndTheOrderStaysImplicit() {
        val sync = DualSync()
        val a = stroke(0.0)
        val b = stroke(10.0)
        sync.diff(listOf(a, b))
        val d = sync.diff(listOf(a, b, stroke(30.0)))

        assertFalse(d.reset)
        assertEquals(listOf(3L), ids(d))
        assertEquals(emptyList<Long>(), d.del)
        assertNull(d.order)
    }

    @Test fun nothingChangedIsAnEmptyDelta() {
        val sync = DualSync()
        val items = listOf<CanvasItem>(stroke(0.0), stroke(1.0))
        sync.diff(items)
        assertTrue(sync.diff(items).isEmpty)
    }

    @Test fun undoRemovesTheStrokeByItsIdAndRedoNeverReusesIt() {
        val sync = DualSync()
        val a = stroke(0.0)
        val b = stroke(10.0)
        sync.diff(listOf(a, b))

        val undo = sync.diff(listOf(a))
        assertEquals(listOf(2L), undo.del)
        assertEquals(emptyList<Long>(), ids(undo))
        assertNull(undo.order)

        val redo = sync.diff(listOf(a, b))
        assertEquals(listOf(3L), ids(redo))
        assertEquals(emptyList<Long>(), redo.del)
    }

    @Test fun aReorderSendsTheFullOrderAndNothingElse() {
        val sync = DualSync()
        val a = stroke(0.0)
        val b = stroke(10.0)
        val c = stroke(20.0)
        sync.diff(listOf(a, b, c))
        val d = sync.diff(listOf(b, c, a))

        assertEquals(emptyList<Long>(), ids(d))
        assertEquals(emptyList<Long>(), d.del)
        assertEquals(listOf(2L, 3L, 1L), d.order)
        assertTrue(sync.diff(listOf(b, c, a)).isEmpty)
    }

    @Test fun aStrokeSplitByTheEraserIsDeletedAndItsFragmentsAddedInPlace() {
        val sync = DualSync()
        val a = stroke(0.0)
        val b = stroke(10.0, n = 4)
        val c = stroke(20.0)
        sync.diff(listOf(a, b, c))
        // Erasing builds brand-new fragment objects where the original stood.
        val left = stroke(10.0)
        val right = stroke(12.0)
        val d = sync.diff(listOf(a, left, right, c))

        assertEquals(listOf(2L), d.del)
        assertEquals(listOf(4L, 5L), ids(d))
        assertEquals(listOf(1L, 4L, 5L, 3L), d.order)
    }

    @Test fun strokesAreTrackedByIdentityNeverByEquality() {
        val sync = DualSync()
        val a = stroke(0.0)
        val twin = stroke(0.0)
        val first = sync.diff(listOf(a, twin))
        assertEquals(listOf(1L, 2L), ids(first))

        val d = sync.diff(listOf(twin))
        assertEquals(listOf(1L), d.del)
        assertNull(d.order)
    }

    @Test fun aStrokeChangedInPlaceIsSentAgainUnderAFreshId() {
        val sync = DualSync()
        val a = stroke(0.0)
        sync.diff(listOf(a))
        a.config = a.config.copy(baseWidth = 9.0)
        val d = sync.diff(listOf(a))

        assertEquals(listOf(1L), d.del)
        assertEquals(listOf(2L), ids(d))
        assertEquals(9.0, d.add.single().width, 0.0)
    }

    @Test fun theWetStrokeRidesOnTopAndIsResentAsItGrows() {
        val sync = DualSync()
        val a = stroke(0.0)
        sync.diff(listOf(a))
        val wet1 = stroke(5.0, n = 2)
        assertEquals(listOf(2L), ids(sync.diff(listOf(a), wet1)))
        val wet2 = stroke(5.0, n = 3)
        val grown = sync.diff(listOf(a), wet2)
        assertEquals(listOf(2L), grown.del)
        assertEquals(listOf(3L), ids(grown))
        assertNull(grown.order)
        // Committed: the very same object now lives in the document, so nothing is resent.
        assertTrue(sync.diff(listOf(a, wet2)).isEmpty)
    }

    @Test fun nonStrokeItemsAreNeverSent() {
        val other = object : CanvasItem by stroke(0.0) {}
        val d = DualSync().diff(listOf(other, stroke(1.0)))
        assertEquals(listOf(1L), ids(d))
    }

    @Test fun aLargeDocumentIsSplitIntoFramesBelowTheLimitWithoutLosingAStroke() {
        val sync = DualSync()
        val items = List(3000) { stroke(it * 3.0, n = 40) }
        val seen = mutableListOf<Long>()
        var first = true
        var cycles = 0
        do {
            val d = sync.diff(items)
            val frames = DualSync.frames(d, edit = true, accepted = 7)
            frames.forEachIndexed { i, frame ->
                assertTrue("frame of ${frame.length} bytes", frame.toByteArray().size <= DualSync.FRAME_LIMIT)
                val json = JSONObject(frame)
                assertEquals(2, json.getInt("v"))
                assertEquals(true, json.getBoolean("edit"))
                assertEquals(7, json.getInt("accepted"))
                assertEquals(first && i == 0, json.optBoolean("reset", false))
                val add = json.getJSONArray("add")
                for (k in 0 until add.length()) seen += add.getJSONArray(k).getLong(0)
            }
            first = false
            cycles++
        } while (d.pending && cycles < 100)
        assertEquals((1L..3000L).toList(), seen)
        assertTrue(sync.diff(items).isEmpty)
    }

    @Test fun anOversizedStrokeIsThinnedToFitOneFrame() {
        val huge = stroke(0.123456789, n = 20000)
        val d = DualSync().diff(listOf(huge))
        val frames = DualSync.frames(d, edit = false, accepted = 0)
        assertEquals(1, frames.size)
        assertTrue(frames[0].length <= DualSync.FRAME_LIMIT)
        val points = JSONObject(frames[0]).getJSONArray("add").getJSONArray(0).getJSONArray(3)
        assertEquals(0.12, points.getDouble(0), 0.0)
        assertEquals(huge.xAt(19999), points.getDouble(points.length() - 2), 0.01)
    }

    @Test fun anEmptyDeltaIsTheNoChangeMessage() {
        val sync = DualSync()
        sync.diff(emptyList())
        assertEquals(listOf("{}"), DualSync.frames(sync.diff(emptyList()), edit = false, accepted = 0))
    }

    @Test fun theFirstFrameOfAnEmptyBoardStillResets() {
        val frames = DualSync.frames(DualSync().diff(emptyList()), edit = false, accepted = 0)
        assertEquals(listOf("{\"v\":2,\"reset\":true,\"del\":[],\"add\":[],\"edit\":false,\"accepted\":0}"), frames)
    }

    @Test fun aComputerStrokeKeepsToolColourWidthAndPressure() {
        val s = DualSync.remoteStroke("highlighter", 0xFF336699, 12.0, listOf(doubleArrayOf(1.0, 2.0, 0.25), doubleArrayOf(3.0, 4.0)))
        assertEquals(Tool.HIGHLIGHTER, s.tool)
        assertEquals(12.0, s.config.baseWidth, 0.0)
        assertEquals(Rgba.fromArgb(0xFF336699.toInt()), s.config.rgba)
        assertEquals(0.25, s.pAt(0), 0.0)
        assertEquals(1.0, s.pAt(1), 0.0)
    }

    @Test fun aComputerStrokeWithoutPropertiesKeepsTheOldDefaults() {
        val s = DualSync.remoteStroke(null, null, null, listOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(3.0, 4.0)))
        assertEquals(Tool.PEN, s.tool)
        assertEquals(ToolConfig(), s.config)
        assertEquals(1.0, s.pAt(0), 0.0)
    }

    @Test fun anUnusableWidthFallsBackToTheDefault() {
        val two = listOf(doubleArrayOf(0.0, 0.0), doubleArrayOf(1.0, 1.0))
        for (width in listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.0, -3.0, 120.5)) {
            assertEquals(ToolConfig().baseWidth, DualSync.remoteStroke("pen", null, width, two).config.baseWidth, 0.0)
        }
        assertEquals(120.0, DualSync.remoteStroke("pen", null, 120.0, two).config.baseWidth, 0.0)
    }

    @Test fun computerTextIsTrimmedAndBounded() {
        assertEquals("hola", DualSync.remoteText("  hola\n", 1.0, -2.0))
        assertEquals(2000, DualSync.remoteText("ñ".repeat(2000), 0.0, 0.0).length)
        val bad = listOf<() -> Unit>(
            { DualSync.remoteText("   ", 0.0, 0.0) },
            { DualSync.remoteText("a".repeat(2001), 0.0, 0.0) },
            { DualSync.remoteText("a", 2e6, 0.0) },
            { DualSync.remoteText("a", 0.0, Double.NaN) },
        )
        for ((i, call) in bad.withIndex()) {
            try {
                call()
                fail("case $i was accepted")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test fun malformedComputerStrokesAreRejected() {
        val two = listOf(doubleArrayOf(0.0, 0.0), doubleArrayOf(1.0, 1.0))
        val bad = listOf<() -> Unit>(
            { DualSync.remoteStroke("eraser", null, null, two) },
            { DualSync.remoteStroke(null, 0x1_0000_0000, null, two) },
            { DualSync.remoteStroke(null, null, null, two.take(1)) },
            { DualSync.remoteStroke(null, null, null, List(1025) { doubleArrayOf(0.0, 0.0) }) },
            { DualSync.remoteStroke(null, null, null, listOf(doubleArrayOf(0.0, 2e6), doubleArrayOf(0.0, 0.0))) },
            { DualSync.remoteStroke(null, null, null, listOf(doubleArrayOf(0.0, 0.0, 1.5), doubleArrayOf(0.0, 0.0))) },
            { DualSync.remoteStroke(null, null, null, listOf(doubleArrayOf(0.0), doubleArrayOf(0.0, 0.0))) },
        )
        for ((i, call) in bad.withIndex()) {
            try {
                call()
                fail("case $i was accepted")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test fun aPlacedStrokeIsSentWhereItsPageSitsAndAgainWhenThePageMoves() {
        val sync = DualSync()
        val a = stroke(0.0)
        // Page moved 100 down and turned a quarter: x' = -y + 50, y' = x + 100.
        val turned = doubleArrayOf(0.0, 1.0, -1.0, 0.0, 50.0, 100.0)
        val first = sync.diffPlaced(listOf(DualSync.Placed(a, turned)))
        assertEquals(listOf(50.0, 100.0, 48.0, 101.0), first.add.single().points.toList())
        assertTrue(sync.diffPlaced(listOf(DualSync.Placed(a, turned))).isEmpty)
        val moved = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 500.0)
        val again = sync.diffPlaced(listOf(DualSync.Placed(a, moved)))
        assertEquals(listOf(1L), again.del)
        assertEquals(listOf(0.0, 500.0, 1.0, 502.0), again.add.single().points.toList())
    }

    @Test fun aStrokeEditedWhileItIsComparedEndsUpAsItIs() {
        val sync = DualSync()
        val strokes = List(50) { stroke(it.toDouble(), 200) }
        val items = strokes.map { DualSync.Placed(it) }
        val held = HashMap<Long, DoubleArray>()
        fun apply(d: DualSync.Delta) {
            if (d.reset) held.clear()
            d.del.forEach(held::remove)
            d.add.forEach { held[it.id] = it.points }
        }
        var broken: Throwable? = null
        val pen = Thread {
            val short = List(2) { Sample(it.toDouble(), 0.0, 1.0) }
            val long = List(300) { Sample(it.toDouble(), 1.0, 1.0) }
            repeat(400) { n -> for (s in strokes) s.setSamples(if (n % 2 == 0) long else short) }
        }.apply { setUncaughtExceptionHandler { _, e -> broken = e }; start() }
        while (pen.isAlive) apply(sync.diffPlaced(items))
        pen.join()
        do { val d = sync.diffPlaced(items); apply(d) } while (d.pending)
        assertNull(broken)
        assertEquals(50, held.size)
        assertTrue(held.values.all { it.toList() == strokes[0].positions().toList() })
    }
}
