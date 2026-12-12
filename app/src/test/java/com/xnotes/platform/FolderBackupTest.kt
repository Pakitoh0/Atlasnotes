package com.xnotes.platform

import com.xnotes.core.util.ExportZip
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** AN6-06: the `.atlasnotes` folder backup, written by [PdfBatch] as a copy and read back by [FolderBackup.stage]. */
class FolderBackupTest {

    private val tmp = Files.createTempDirectory("backup").toFile()
    private val stageDir get() = File(tmp, "stage")

    @After
    fun cleanUp() {
        tmp.deleteRecursively()
    }

    private class Sink : PdfBatch.Destination {
        val bytes = ByteArrayOutputStream()
        var discarded = false
        override fun open(): OutputStream = bytes
        override fun discard() { discarded = true }
    }

    /** What each source "file" holds, as the explorer's documents would. */
    private val files = mapOf(
        "n1" to "note one".toByteArray(),
        "c1" to "board".toByteArray(),
        "p1" to "%PDF-1.7 pdf".toByteArray(),
        "n2" to ByteArray(200_000) { (it % 251).toByte() },
    )

    private val copy: (String, OutputStream, (Int, Int) -> Unit, () -> Boolean) -> Unit = { src, out, _, _ -> out.write(files.getValue(src)) }

    private fun node(name: String, src: String) = ExportZip.Node(name, src, src, false)

    private fun makeBackup(): ByteArray {
        val tree = listOf(
            ExportZip.Node(
                "Clase", "dir1", "dir1", true,
                listOf(node("Tema 1.atlas", "n1"), ExportZip.Node("Sub", "dir2", "dir2", true, listOf(node("Mapa.atlascanvas", "c1")))),
            ),
            node("Libro.pdf", "p1"),
            node("Vieja.xnote", "n2"),
        )
        val sink = Sink()
        val plan = ExportZip.plan(tree, keepNames = true)
        val r = PdfBatch(File(tmp, "scratch"), copy, { false }) {}
            .zip(plan, sink, FolderBackup.INDEX to FolderBackup.index("2026-12-12T00:00:00Z", plan.size))
        assertTrue(r.kept)
        assertEquals(4, r.written)
        return sink.bytes.toByteArray()
    }

    private fun stage(bytes: ByteArray, budget: Long = Long.MAX_VALUE, valid: (File) -> Boolean = { true }, cancel: () -> Boolean = { false }) =
        FolderBackup.stage(ByteArrayInputStream(bytes), stageDir, budget, { f, _ -> valid(f) }, cancel)

    private fun zipOf(vararg entries: Pair<String, ByteArray?>, index: Boolean = true, count: Int = entries.size): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            if (index) { z.putNextEntry(ZipEntry(FolderBackup.INDEX)); z.write(FolderBackup.index("x", count)); z.closeEntry() }
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name))
                data?.let { z.write(it) }
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun assertRejected(bytes: ByteArray, budget: Long = Long.MAX_VALUE) {
        try {
            stage(bytes, budget)
            fail("expected a rejection")
        } catch (_: FolderBackup.Rejected) {
        }
        assertFalse("nothing is left staged", stageDir.exists())
    }

    @Test
    fun roundTripKeepsTreeNamesAndBytes() {
        val staged = stage(makeBackup())
        assertEquals(listOf("Clase", "Clase/Sub"), staged.folders)
        assertEquals(setOf("Clase/Tema 1.atlas", "Clase/Sub/Mapa.atlascanvas", "Libro.pdf", "Vieja.xnote"), staged.documents.toSet())
        assertEquals(0, staged.skipped)
        assertArrayEquals(files["n1"], File(stageDir, "Clase/Tema 1.atlas").readBytes())
        assertArrayEquals(files["c1"], File(stageDir, "Clase/Sub/Mapa.atlascanvas").readBytes())
        assertArrayEquals(files["p1"], File(stageDir, "Libro.pdf").readBytes())
        assertArrayEquals(files["n2"], File(stageDir, "Vieja.xnote").readBytes())
    }

    @Test
    fun legacyDocumentsKeepTheirContent() {
        val sink = Sink()
        val names = listOf("golden-note-v1.xnote", "golden-canvas-v1.xcanvas")
        val batch = PdfBatch(tmp, { name, output, _, _ ->
            checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")).use { it.copyTo(output) }
        }, { false }) {}
        val plan = ExportZip.plan(names.map { node(it, it) }, keepNames = true)
        assertTrue(batch.zip(plan, sink, FolderBackup.INDEX to FolderBackup.index("x", plan.size)).kept)
        val images = com.xnotes.core.FakeImageCodec()
        val text = com.xnotes.core.FakeTextMeasurer()
        val notes = com.xnotes.format.DocumentCodec(images, text)
        val boards = com.xnotes.format.CanvasCodec(images, text)
        val result = stage(sink.bytes.toByteArray(), valid = { file ->
            file.inputStream().use { if (file.name.endsWith(".xnote")) notes.peek(it) != null else boards.peek(it) != null }
        })
        assertEquals(2, result.documents.size)
        val note = File(stageDir, names.first()).inputStream().use { notes.read(it) }
        assertEquals(listOf(4, 4), note.pages.map { it.items.size })
        assertEquals("dos", note.bookmarks.single().label)
        val board = File(stageDir, names.last()).inputStream().use { boards.read(it) }
        assertEquals(4, board.itemCount)
        assertEquals(3, board.items.count { it is com.xnotes.core.model.Stroke })
    }

    @Test
    fun partialBackupIsDiscarded() {
        val sink = Sink()
        val plan = ExportZip.plan(listOf(node("a.atlas", "n1"), node("b.atlas", "missing")), keepNames = true)
        val result = PdfBatch(tmp, copy, { false }) {}.zip(plan, sink, FolderBackup.INDEX to FolderBackup.index("x", plan.size))
        assertFalse(result.kept)
        assertTrue(sink.discarded)
    }

    @Test
    fun skippedPayloadCountsTowardsLimit() = assertRejected(zipOf("extra.txt" to ByteArray(4096)), budget = 32)

    @Test
    fun folderWithPayloadIsRejected() = assertRejected(zipOf("dir/" to ByteArray(42)))

    @Test
    fun missingLastDocumentIsRejected() = assertRejected(zipOf("a.atlas" to byteArrayOf(1), count = 2))

    @Test
    fun backupStartsWithItsIndex() {
        ZipInputStream(ByteArrayInputStream(makeBackup())).use { assertEquals(FolderBackup.INDEX, it.nextEntry!!.name) }
    }

    @Test
    fun unreadableDocumentsAreLeftOutNotFatal() {
        val staged = stage(makeBackup(), valid = { it.name != "Libro.pdf" })
        assertEquals(3, staged.documents.size)
        assertEquals(1, staged.skipped)
        assertFalse(File(stageDir, "Libro.pdf").exists())
    }

    @Test
    fun otherFilesAreSkipped() {
        val staged = stage(zipOf("a.atlas" to byteArrayOf(1), "notes.txt" to byteArrayOf(2), "run.sh" to byteArrayOf(3)))
        assertEquals(listOf("a.atlas"), staged.documents)
        assertEquals(2, staged.skipped)
        assertFalse(File(stageDir, "run.sh").exists())
    }

    @Test
    fun missingParentFoldersAreInferred() {
        val staged = stage(zipOf("x/y/z.atlas" to byteArrayOf(1)))
        assertEquals(listOf("x", "x/y"), staged.folders)
    }

    @Test
    fun aZipWithoutIndexIsNotABackup() = assertRejected(zipOf("a.atlas" to byteArrayOf(1), index = false))

    @Test
    fun aForeignIndexIsNotABackup() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry(FolderBackup.INDEX)); z.write("""{"format":"other","version":1}""".toByteArray()); z.closeEntry() }
        assertRejected(out.toByteArray())
    }

    @Test
    fun pathTraversalIsRejected() = assertRejected(zipOf("../evil.atlas" to byteArrayOf(1)))

    @Test
    fun absolutePathIsRejected() = assertRejected(zipOf("/etc/evil.atlas" to byteArrayOf(1)))

    @Test
    fun backslashPathIsRejected() = assertRejected(zipOf("a\\..\\..\\evil.atlas" to byteArrayOf(1)))

    @Test
    fun namesDifferingOnlyInCaseAreRejected() = assertRejected(zipOf("A.atlas" to byteArrayOf(1), "a.atlas" to byteArrayOf(2)))

    @Test
    fun aZipBombStopsAtTheBudget() {
        // 8 MiB of zeros deflates to a few KiB; the declared size is never trusted, the bytes are counted.
        assertRejected(zipOf("bomb.atlas" to ByteArray(8 shl 20)), budget = 1L shl 20)
    }

    @Test
    fun tooManyEntriesAreRejected() {
        val entries = Array(FolderBackup.MAX_ENTRIES + 1) { "d$it/" to null as ByteArray? }
        assertRejected(zipOf(*entries))
    }

    @Test
    fun cancelLeavesNothingStaged() {
        try {
            stage(makeBackup(), cancel = { true })
            fail("expected a cancel")
        } catch (_: InterruptedException) {
        }
        assertFalse(stageDir.exists())
    }

    @Test
    fun safePath() {
        assertEquals("a/b.atlas", FolderBackup.safePath("a/b.atlas"))
        assertEquals("a", FolderBackup.safePath("a/"))
        for (bad in listOf("", "/", "/a", "a//b", "./a", "a/../b", "..", "C:/a", "a\\b", "a/\u0000b", " /a")) {
            assertNull(bad, FolderBackup.safePath(bad))
        }
    }

    @Test
    fun keepNamesPlanKeepsEachExtension() {
        val plan = ExportZip.plan(listOf(node("x.atlas", "1"), node("x.atlascanvas", "2"), node("X.ATLAS", "3")), keepNames = true)
        assertEquals(setOf("X.ATLAS", "x (2).atlas", "x.atlascanvas"), plan.map { it.path }.toSet())
    }
}
