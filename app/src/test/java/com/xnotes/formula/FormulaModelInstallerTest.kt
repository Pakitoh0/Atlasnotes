package com.xnotes.formula

import com.xnotes.formula.FormulaRecognizer.ModelFiles
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FormulaModelInstallerTest {
    @get:Rule val folder = TemporaryFolder()
    private val files by lazy { ModelFiles(folder.newFolder("formula")).also { model ->
        model.all.forEach { it.writeText("old") }
    } }
    private val sources = List(3) { i -> { "new$i".byteInputStream() } }

    private fun assertOld() {
        assertTrue(files.present)
        assertEquals(List(3) { "old" }, files.all.map { it.readText() })
        assertFalse(File(folder.root, "formula.pending").exists())
    }

    @Test fun validatesBeforePublishing() {
        FormulaModelInstaller.replace(files, sources, {}) { staged ->
            assertEquals("old", files.encoder.readText())
            assertEquals("new2", staged.tokenizer.readText())
        }
        assertEquals(List(3) { "new$it" }, files.all.map { it.readText() })
        assertFalse(File(folder.root, "formula.previous").exists())
    }

    @Test fun readFailureKeepsOldModel() {
        val broken = sources.toMutableList()
        broken[1] = { throw IOException() }
        assertThrows(IOException::class.java) {
            FormulaModelInstaller.replace(files, broken, {}) { fail() }
        }
        assertOld()
    }

    @Test fun oversizedTokenizerNeverReachesParserOrReplacesModel() {
        val oversized = sources.toMutableList()
        oversized[2] = { ByteArray(8 * 1024 * 1024 + 1).inputStream() }
        assertThrows(IllegalArgumentException::class.java) {
            FormulaModelInstaller.replace(files, oversized, {}) { fail() }
        }
        assertOld()
    }

    @Test fun validationFailureKeepsOldModel() {
        assertThrows(IllegalArgumentException::class.java) {
            FormulaModelInstaller.replace(files, sources, {}) { throw IllegalArgumentException() }
        }
        assertOld()
    }

    @Test fun cancellationDuringValidationPreventsPublication() {
        var cancelled = false
        assertThrows(CancellationException::class.java) {
            FormulaModelInstaller.replace(files, sources, { if (cancelled) throw CancellationException() }) {
                cancelled = true
            }
        }
        assertOld()
    }

    @Test fun interruptedSwapRestoresBackup() {
        assertTrue(files.dir.renameTo(File(folder.root, "formula.previous")))
        assertOld()
    }

    @Test fun failedSecondRenameRollsBack() {
        assertThrows(IllegalStateException::class.java) {
            FormulaModelInstaller.replace(files, sources, {}) { it.dir.deleteRecursively() }
        }
        assertOld()
    }
}
