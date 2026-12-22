package com.atlasnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PendingWritesTest {
    private val dir = Files.createTempDirectory("pending").toFile()
    private val pending = PendingWrites(dir)
    private fun temp(name: String) = File(dir, name).apply { writeText("bytes of $name") }

    @Test fun aBegunWriteIsFoundAgainWithItsTempAndAddress() {
        val t = temp("save1.xnote")
        pending.begin("content://tree/Notes%2Fa.atlas", t)
        // A new instance on the same folder, as after a relaunch.
        val e = PendingWrites(dir).entries().single()
        assertEquals("content://tree/Notes%2Fa.atlas", e.uri)
        assertEquals(t, e.temp)
        assertEquals("bytes of save1.xnote", e.temp.readText())
    }

    @Test fun aNewerSaveOfTheSameNoteReplacesTheOlderAndDeletesItsTemp() {
        val old = temp("old.xnote")
        val new = temp("new.xnote")
        pending.begin("uri-a", old)
        pending.begin("uri-a", new)
        assertEquals(listOf(new), pending.entries().map { it.temp })
        assertFalse(old.exists())
    }

    @Test fun differentNotesKeepTheirOwnRecords() {
        pending.begin("uri-a", temp("a.xnote"))
        pending.begin("uri-b", temp("b.xnote"))
        assertEquals(setOf("uri-a", "uri-b"), pending.entries().map { it.uri }.toSet())
    }

    @Test fun clearingANoteForgetsItsRecordAndTemp() {
        val t = temp("a.xnote")
        pending.begin("uri-a", t)
        pending.clear("uri-a")
        assertTrue(pending.entries().isEmpty())
        assertFalse(t.exists())
        pending.clear("never-begun") // nothing to forget is not an error
    }

    @Test fun aMarkerThatCannotBeReadIsRemovedNotTrusted() {
        File(dir, "junk.pending").writeText("{not json")
        assertTrue(pending.entries().isEmpty())
        assertFalse(File(dir, "junk.pending").exists())
    }

    @Test fun droppingARecordRemovesBothFiles() {
        val t = temp("a.xnote")
        pending.begin("uri-a", t)
        pending.drop(pending.entries().single())
        assertFalse(t.exists())
        assertTrue(pending.entries().isEmpty())
    }

    @Test fun sweepingDropsOnlyWhatNoRecordNames() {
        val kept = temp("kept.xnote")
        pending.begin("uri-a", kept)
        val stray = temp("stray.part")
        pending.sweep()
        assertTrue(kept.exists())
        assertFalse(stray.exists())
        assertEquals(listOf(kept), pending.entries().map { it.temp })
    }
}
