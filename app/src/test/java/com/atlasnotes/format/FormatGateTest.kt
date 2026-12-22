package com.atlasnotes.format

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Gate 0.3, formats: files written by this build with the old extensions are frozen under
 * `src/test/resources/fixtures` and must keep opening whatever the writer does later; a canvas
 * survives a cut or a damaged byte as a note does; a manifest from a newer version is read as far
 * as it is understood. A fixture is never regenerated to make a test pass: a failure here is a
 * format change, and that needs the owner.
 */
class FormatGateTest {
    private val notes = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
    private val canvases = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun fixture(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")) { "fixture $name missing" }.use { it.readBytes() }

    private fun manifestOf(bundle: ByteArray): String = ZipInputStream(ByteArrayInputStream(bundle)).use { z ->
        generateSequence { z.nextEntry }.first { it.name == "manifest.json" }.let { z.readBytes().decodeToString() }
    }

    /** The writer stamps the app's versionCode, which moves with every release and says nothing about the format. */
    private fun withoutWriter(manifest: String) = manifest.replace(Regex("\"writer\":\\d+,?"), "")

    private fun bundleOf(manifest: String): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("manifest.json")); z.write(manifest.toByteArray()); z.closeEntry()
        }
    }.toByteArray()

    private fun canvasBundle(doc: InfiniteDocument = canvases.read(ByteArrayInputStream(fixture("golden-canvas-v1.xcanvas")))) =
        ByteArrayOutputStream().also { canvases.write(doc, it) }.toByteArray()

    // --- migration: the frozen files of the old extensions ---

    @Test fun theFrozenNoteOpensWithAllItsContent() {
        val doc = notes.read(ByteArrayInputStream(fixture("golden-note-v1.xnote")))
        assertEquals(2, doc.pages.size)
        assertEquals(listOf(4, 4), doc.pages.map { it.items.size })
        assertEquals(1, doc.bookmarks.size)
        assertEquals("dos", doc.bookmarks.single().label)
        val first = doc.pages[0].items.first() as Stroke
        assertEquals(6, first.samples.size)
        assertEquals(10.0, first.samples[0].x, 1e-9)
    }

    @Test fun theFrozenCanvasOpensWithAllItsContent() {
        val doc = canvases.read(ByteArrayInputStream(fixture("golden-canvas-v1.xcanvas")))
        assertEquals(4, doc.itemCount)
        assertEquals(150, doc.dpi)
        assertEquals(3, doc.items.count { it is Stroke })
    }

    @Test fun savingTheFrozenNoteAgainChangesNoThingInItsManifest() {
        val golden = fixture("golden-note-v1.xnote")
        val again = ByteArrayOutputStream().also { notes.write(notes.read(ByteArrayInputStream(golden)), it) }.toByteArray()
        assertEquals(withoutWriter(manifestOf(golden)), withoutWriter(manifestOf(again)))
    }

    @Test fun savingTheFrozenCanvasAgainChangesNoThingInItsManifest() {
        val golden = fixture("golden-canvas-v1.xcanvas")
        assertEquals(withoutWriter(manifestOf(golden)), withoutWriter(manifestOf(canvasBundle())))
    }

    @Test fun aNoteAndACanvasAreNeverTakenForEachOther() {
        assertThrows(XNoteFormatException::class.java) { notes.read(ByteArrayInputStream(fixture("golden-canvas-v1.xcanvas"))) }
        assertThrows(XCanvasFormatException::class.java) { canvases.read(ByteArrayInputStream(fixture("golden-note-v1.xnote"))) }
    }

    // --- a manifest from the future ---

    // What a later version adds is unknown here, so opening it and saving would drop it: it is refused.

    @Test fun aNoteFromANewerVersionIsRefusedSoItIsNeverSavedOver() {
        val newer = withoutWriter(manifestOf(fixture("golden-note-v1.xnote")))
            .replace("\"version\":1", "\"version\":99,\"from_the_future\":{\"a\":[1,2,{\"b\":null}]}")
        assertTrue("the version is replaced", newer.contains("\"version\":99"))
        assertTrue(runCatching { notes.read(ByteArrayInputStream(bundleOf(newer))) }.exceptionOrNull()?.message.orEmpty().contains("99"))
    }

    @Test fun aCanvasFromANewerVersionIsRefusedSoItIsNeverSavedOver() {
        val newer = withoutWriter(manifestOf(fixture("golden-canvas-v1.xcanvas")))
            .replace("\"version\":1", "\"version\":99,\"from_the_future\":[{\"x\":1}]")
        assertTrue(newer.contains("\"version\":99"))
        assertTrue(runCatching { canvases.read(ByteArrayInputStream(bundleOf(newer))) }.exceptionOrNull()?.message.orEmpty().contains("99"))
    }

    @Test fun unknownFieldsOfThisVersionAreStillPassedOver() {
        val note = withoutWriter(manifestOf(fixture("golden-note-v1.xnote"))).replace("\"version\":1", "\"version\":1,\"extra\":{\"a\":[1]}")
        val doc: Document = notes.read(ByteArrayInputStream(bundleOf(note)))
        assertEquals(listOf(4, 4), doc.pages.map { it.items.size })
    }

    // --- corruption of a canvas ---

    private fun readOrNull(bytes: ByteArray): Int? =
        try { canvases.read(ByteArrayInputStream(bytes)).itemCount } catch (e: Exception) { null }

    @Test fun aCanvasCutShortIsRefusedOrReadWholeNeverReadHalf() {
        val whole = canvasBundle()
        var refused = 0
        for (cut in 0..whole.size step 7) {
            val got = readOrNull(whole.copyOf(cut))
            if (got == null) refused++ else assertEquals("cut at $cut opened with part of the canvas", 4, got)
        }
        assertEquals(4, readOrNull(whole.copyOf(whole.size - 5)))
        assertTrue("a cut well inside the canvas must be refused", refused > 20)
    }

    @Test fun oneDamagedByteInACanvasIsRefusedOrHarmlessNeverASilentLoss() {
        val whole = canvasBundle()
        for (at in whole.indices step 5) {
            val hurt = whole.copyOf().also { it[at] = (it[at].toInt() xor 0x5A).toByte() }
            val got = readOrNull(hurt)
            if (got != null) assertEquals("byte $at flipped and the canvas lost items", 4, got)
        }
    }

    @Test fun anEmptyOrGarbageCanvasIsRefusedWithAFormatError() {
        listOf(ByteArray(0), ByteArray(64) { 7 }, "not a zip at all".toByteArray()).forEach {
            assertThrows(XCanvasFormatException::class.java) { canvases.read(ByteArrayInputStream(it)) }
        }
        assertNotNull(canvasBundle())
    }
}
