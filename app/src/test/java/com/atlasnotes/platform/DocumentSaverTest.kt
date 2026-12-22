package com.atlasnotes.platform

import com.atlasnotes.core.util.DocKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** What happens to a save while the note is renamed, moved, deleted or switched away from. */
class DocumentSaverTest {

    private class Doc(var text: String, var dirty: Boolean = true)

    private val io = Executors.newFixedThreadPool(4)
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val files = ConcurrentHashMap<String, String>()
    private val ledger = SaveLedger(DocKeys::moved)
    /** The note on screen, which no save may look at. */
    private var shown = Doc("")
    private var fails = false

    /** A write under way waits here; [entered] says it got there. */
    @Volatile private var gate: CountDownLatch? = null
    private val entered = java.util.concurrent.Semaphore(0)

    private inner class Port : DocumentSaver.Port<Doc, String> {
        override fun isDirty(doc: Doc) = doc.dirty
        override fun setDirty(doc: Doc, dirty: Boolean) { doc.dirty = dirty }
        override fun snapshot(doc: Doc) = Doc(doc.text)
        override fun write(uri: String, snapshot: Doc, owner: Doc): String? {
            gate?.let { g -> gate = null; entered.release(); g.await(5, TimeUnit.SECONDS) }
            if (fails) return null
            files[uri] = snapshot.text
            return uri
        }
        override fun ended(doc: Doc, outcome: SaveLedger.Outcome<String>) = Unit
    }

    private val scope = CoroutineScope(main + Job())
    private val saver = DocumentSaver(scope, io.asCoroutineDispatcher(), ledger, Port())

    @After fun stop() { io.shutdownNow(); main.close() }

    private fun onMain(block: () -> Unit) = runBlocking(main) { block() }
    private fun settle() = runBlocking { while (true) { val j = saver.job ?: break; j.join(); if (saver.job === j) break } }
    private fun rename(from: String, to: String) = synchronized(ledger) {
        for (k in files.keys.toList()) DocKeys.moved(k, from, to)?.let { files[it] = files.remove(k)!! }
        ledger.moved(from, to)
    }

    @Test fun switchingNoteDuringASlowSaveNeverWritesTheNewNoteOverTheOld() {
        val a = Doc("a1"); val b = Doc("b1")
        val hold = CountDownLatch(1)
        shown = a; gate = hold
        onMain { saver.flush(a, "A") }
        entered.acquire()
        onMain { a.text = "a2"; a.dirty = true; scope.launch { saver.saved(a, "A") } }
        onMain { shown = b } // another note takes the screen while the first write is still going out
        hold.countDown()
        Thread.sleep(100); settle()
        assertEquals("a2", files["A"])
    }

    @Test fun aSaveWaitingItsTurnStaysWithItsOwnNote() {
        val a = Doc("a1"); val b = Doc("b1")
        shown = a
        onMain { saver.schedule(a, "A", afterMs = 50) }
        onMain { shown = b }
        Thread.sleep(200); settle()
        assertEquals("a1", files["A"])
    }

    @Test fun renamingWhileASaveWaitsDoesNotBringTheOldFileBack() {
        val a = Doc("a2"); shown = a
        files["A"] = "a1"
        val hold = CountDownLatch(1)
        gate = hold
        onMain { saver.flush(Doc("other").also { shown = it }, "X") } // a slow save holds the file lock
        entered.acquire()
        onMain { shown = a; saver.flush(a, "A") }
        val renaming = Thread { rename("A", "B") }.apply { start() }
        hold.countDown(); renaming.join(); settle()
        // Whichever got the file first, there is one file, under the new name, with the edits.
        assertEquals(mapOf("X" to "other", "B" to "a2"), files.toMap())
    }

    @Test fun aSaveDelayedAcrossARenameLandsUnderTheNewName() {
        val a = Doc("a2"); shown = a
        files["A"] = "a1"
        onMain { saver.schedule(a, "A", afterMs = 100) }
        rename("A", "B")
        Thread.sleep(300); settle()
        assertEquals(mapOf("B" to "a2"), files.toMap())
    }

    @Test fun aSaveFollowsItsNoteWhenTheFolderAboveItMoves() {
        val a = Doc("a2"); shown = a
        files["f/A"] = "a1"
        onMain { saver.schedule(a, "f/A", afterMs = 100) }
        rename("f", "g/f")
        Thread.sleep(300); settle()
        assertEquals(mapOf("g/f/A" to "a2"), files.toMap())
    }

    @Test fun deletingANoteWhileASaveWaitsDoesNotBringItBack() {
        val a = Doc("a2"); shown = a
        files["A"] = "a1"
        onMain { saver.schedule(a, "A", afterMs = 100) }
        synchronized(ledger) { files.remove("A"); ledger.gone("A") }
        Thread.sleep(300); settle()
        assertTrue(files.isEmpty())
    }

    @Test fun aNewNoteAtADeletedAddressIsSavedAsUsual() {
        synchronized(ledger) { ledger.gone("A") }
        val a = Doc("new"); shown = a
        onMain { saver.flush(a, "A") }
        settle()
        assertEquals("new", files["A"])
    }

    @Test fun aFailedSaveSaysSoAndLeavesTheNoteUnsaved() {
        val a = Doc("a"); shown = a; fails = true
        val told = ArrayList<Boolean>()
        onMain { scope.launch { told += saver.saved(a, "A") } }
        Thread.sleep(100); settle()
        assertEquals(listOf(false), told)
        assertTrue(a.dirty)
    }

    @Test fun aWriteThatThrowsCountsAsFailed() {
        val a = Doc("a")
        val out = ledger.write<String>(ledger.begin(a, "A").also(ledger::revise)) { throw OutOfMemoryError("encode") }
        assertFalse(out.ok)
    }

    @Test fun anOlderCopyNeverLandsOverANewerOne() {
        // The same note saved from both panes: the pool may run the later write first.
        val a = Doc("old")
        val first = ledger.begin(a, "A").also(ledger::revise)
        val second = ledger.begin(a, "A").also(ledger::revise)
        assertTrue(ledger.write(second) { files[it] = "new"; it }.ok)
        assertTrue(ledger.write(first) { files[it] = "old"; it }.ok)
        assertEquals("new", files["A"])
    }
}
