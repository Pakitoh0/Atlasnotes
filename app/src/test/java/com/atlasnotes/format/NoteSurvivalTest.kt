package com.atlasnotes.format

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.Bookmark
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class NoteSurvivalTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun sampleNote(): Document = Document(dpi = 150).also { doc ->
        repeat(3) { p ->
            val page = Page(1240.0, 1754.0)
            repeat(20) { s ->
                page.items.add(Stroke(Tool.PEN, ToolConfig(), MutableList(30) { i -> Sample(10.0 + i * 3 + s, 20.0 + s * 5 + p, 0.4 + i * 0.01) }))
            }
            page.items.add(ShapeItem(ShapeKind.LINE, Pt(0.0, 0.0), Pt(50.0, 30.0), Rgba(1, 2, 3, 255), 2.0, null))
            doc.pages += page
        }
        doc.bookmarks.add(Bookmark(1, "dos"))
    }

    private fun bundle(doc: Document = sampleNote()): ByteArray = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()

    private fun counts(d: Document) = d.pages.size to d.pages.sumOf { it.items.size }

    /** What reading [bytes] gives: the note's counts, or null when the reader refused it. */
    private fun readOrNull(bytes: ByteArray): Pair<Int, Int>? =
        try { counts(codec.read(ByteArrayInputStream(bytes))) } catch (e: Exception) { null }

    @Test fun aNoteCutShortIsRefusedOrReadWholeNeverReadHalf() {
        val whole = bundle()
        val expected = counts(sampleNote())
        var refused = 0
        for (cut in 0..whole.size step 37) {
            val got = readOrNull(whole.copyOf(cut))
            if (got == null) refused++ else assertEquals("cut at $cut opened with part of the note", expected, got)
        }
        // The last bytes are only the zip's index, which a stream read does not need.
        assertEquals(expected, readOrNull(whole.copyOf(whole.size - 5)))
        assertTrue("a cut well inside the note must be refused", refused > 100)
    }

    @Test fun oneDamagedByteIsRefusedOrHarmlessNeverASilentLoss() {
        val whole = bundle()
        val expected = counts(sampleNote())
        for (at in 0 until whole.size step 53) {
            val hurt = whole.copyOf().also { it[at] = (it[at].toInt() xor 0x5A).toByte() }
            val got = readOrNull(hurt)
            if (got != null) assertEquals("byte $at flipped and the note lost items", expected, got)
        }
    }

    @Test fun aNoteReadAndWrittenAgainKeepsItsManifest() {
        val first = bundle()
        val second = bundle(codec.read(ByteArrayInputStream(first)))
        fun manifest(b: ByteArray): String = java.util.zip.ZipInputStream(ByteArrayInputStream(b)).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "manifest.json" }.let { z.readBytes().decodeToString() }
        }
        assertEquals(manifest(first), manifest(second))
    }

    @Test fun anEmptyOrGarbageFileIsRefusedWithAFormatError() {
        listOf(ByteArray(0), ByteArray(64) { 7 }, "not a zip at all".toByteArray()).forEach {
            assertThrows(XNoteFormatException::class.java) { codec.read(ByteArrayInputStream(it)) }
        }
    }

    /**
     * Pins the hole AN3-05 has to close. [com.atlasnotes.core.util.copyOver] opens the destination
     * emptied, so a cut during the copy leaves the note short: this is today's behaviour, not a goal.
     */
    @Test fun aCutDuringTheFinalCopyLeavesTheDestinationShortToday() {
        val temp = java.io.File.createTempFile("save", ".xnote").apply { writeBytes(bundle()); deleteOnExit() }
        val dest = ByteArrayOutputStream()
        val cutAt = temp.length() / 2
        val cutting = object : java.io.OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                val room = (cutAt - dest.size()).toInt().coerceAtLeast(0)
                dest.write(b, off, minOf(len, room))
                if (dest.size() >= cutAt) throw java.io.IOException("power lost")
            }
        }
        assertThrows(java.io.IOException::class.java) { com.atlasnotes.core.util.copyOver(temp, 8192) { cutting } }
        assertTrue("the destination holds only part of the note", dest.size() in 1 until temp.length().toInt())
        assertEquals(null, readOrNull(dest.toByteArray()))
    }
}
