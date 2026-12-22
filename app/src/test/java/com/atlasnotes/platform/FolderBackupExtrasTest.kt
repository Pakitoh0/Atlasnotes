package com.atlasnotes.platform

import com.atlasnotes.core.links.LinkBook
import com.atlasnotes.core.tags.Tag
import com.atlasnotes.core.tags.TagBook
import com.atlasnotes.core.util.ExportZip
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/** Colours and covers travel in the backup, and what did not make it in is counted. */
class FolderBackupExtrasTest {
    private val tmp = Files.createTempDirectory("extras").toFile()

    @After fun cleanUp() { tmp.deleteRecursively() }

    private fun backup(broken: String? = null, unread: Int = 0): Pair<PdfBatch.Result, ByteArray> {
        val tree = listOf(
            ExportZip.Node("Clase", "dir", "dir", true, listOf(ExportZip.Node("Tema.atlas", "n1", "n1", false), ExportZip.Node("Tema.atlas", "n2", "n2", false))),
        )
        val colors = HashMap<String, String>(); val covers = HashMap<String, FolderBackup.Cover>()
        val plan = ExportZip.plan(tree, keepNames = true) { n, path ->
            if (n.key != "n1") colors[path] = "#ff0000"
            if (n.key == "n2") covers[path] = FolderBackup.Cover(byteArrayOf(1, 2), byteArrayOf(3))
        }
        val out = ByteArrayOutputStream()
        val to = object : PdfBatch.Destination { override fun open() = out; override fun discard() {} }
        val r = PdfBatch(File(tmp, "scratch"), { src, o, _, _ -> if (src == broken) error("unreadable") else o.write(src.toByteArray()) }, { false }) {}
            .zip(plan, to, FolderBackup.INDEX to FolderBackup.index("2026-12-22T00:00:00Z"), unread) {
                FolderBackup.extras(colors, covers, TagBook(listOf(Tag("a", "Examen", TagBook.COLORS[0]))).mark(listOf("Clase/Tema (2).atlas"), "a", true), LinkBook(mapOf("z" to "Clase/Tema.atlas")))
            }
        return r to out.toByteArray()
    }

    private fun stage(bytes: ByteArray) = FolderBackup.stage(ByteArrayInputStream(bytes), File(tmp, "stage"), Long.MAX_VALUE, { _, _ -> true }, { false })

    @Test fun coloursAndCoversComeBackByThePathOfTheirItem() {
        val staged = stage(backup().second)
        assertEquals(listOf("Clase/Tema (2).atlas", "Clase/Tema.atlas"), staged.documents.sorted())
        assertEquals(listOf("Clase"), staged.folders)
        assertEquals(0, staged.skipped)
        val (colors, covers) = FolderBackup.readExtras(staged.root)
        assertEquals(mapOf("Clase" to "#ff0000", "Clase/Tema (2).atlas" to "#ff0000"), colors)
        assertEquals(setOf("Clase/Tema (2).atlas"), covers.keys)
        assertEquals(listOf("Examen"), FolderBackup.readTags(staged.root).of("Clase/Tema (2).atlas").map { it.name })
        assertEquals("Clase/Tema.atlas", FolderBackup.readLinks(staged.root).pathOf("z"))
        assertArrayEquals(byteArrayOf(1, 2), covers.values.first().tile)
        assertArrayEquals(byteArrayOf(3), covers.values.first().page)
    }

    @Test fun whatCouldNotBeCopiedOrReadIsCounted() {
        val (r, bytes) = backup(broken = "n1", unread = 2)
        assertTrue(r.kept)
        assertEquals(3, r.missing)
        assertEquals(1, stage(bytes).documents.size)
        assertEquals(0, backup().first.missing)
    }
}
