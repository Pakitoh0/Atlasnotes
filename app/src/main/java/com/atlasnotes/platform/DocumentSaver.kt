package com.atlasnotes.platform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.WeakHashMap
import kotlin.coroutines.CoroutineContext

/**
 * The order in which saves reach the files, and where each file has gone meanwhile. One for the process.
 *
 * A save is asked for on the main thread and written later on another, and between the two its note can be
 * renamed, moved, deleted, or saved again. So each save holds a [Ticket], and only when its turn comes is its
 * address worked out: carried through every move made since the ticket was taken, or dropped when the note was
 * deleted. A copy older than one already written is skipped.
 *
 * Its own monitor is the lock on the files: whatever writes, renames, moves or deletes one holds it, and tells
 * of the change with [moved] or [gone] before letting go. It is slow to come by while a save goes out, so the
 * main thread takes tickets without it.
 *
 * shortcut: one lock for every note, so a save to slow storage holds up the others; a lock for each note when that is felt.
 */
internal class SaveLedger(
    /** The address [uri] has once [from] is called [to], or null when it is neither [from] nor inside it. */
    private val follow: (uri: String, from: String, to: String) -> String?,
) {
    class Ticket internal constructor(internal val owner: Any, internal val uri: String, internal val since: Long) {
        @Volatile internal var revision = since
    }

    enum class End { WROTE, FAILED, SUPERSEDED, GONE }

    class Outcome<R>(val end: End, val value: R?) {
        /** Nothing is left to save: it was written, a newer copy was, or the note is gone. */
        val ok: Boolean get() = end != End.FAILED
    }

    /** From [from] on, a note is at [to]; null when it was deleted. */
    private class Change(val at: Long, val from: String, val to: String?)

    private val books = Any()
    private var clock = 0L
    private val changes = ArrayList<Change>()
    private val written = WeakHashMap<Any, Pair<String, Long>>()

    /** A save of [owner] to the file at [uri] is wanted. */
    fun begin(owner: Any, uri: String): Ticket = synchronized(books) { Ticket(owner, uri, ++clock) }

    /** [ticket]'s copy of its note is taken now, which is what orders it among the note's saves. */
    fun revise(ticket: Ticket) = synchronized(books) { ticket.revision = ++clock }

    /** The file or folder at [from] is now at [to]. To be called holding this ledger's monitor, after whatever is bound to the old address is bound to the new. */
    fun moved(from: String, to: String) {
        if (from != to) synchronized(books) { changes.add(Change(++clock, from, to)) }
    }

    /** The file or folder at [uri] was deleted; called as [moved] is. */
    fun gone(uri: String) {
        synchronized(books) { changes.add(Change(++clock, uri, null)) }
    }

    private fun addressOf(ticket: Ticket): String? = synchronized(books) {
        var uri = ticket.uri
        for (c in changes) {
            if (c.at < ticket.since) continue
            if (c.to != null) uri = follow(uri, c.from, c.to) ?: uri
            else if (follow(uri, c.from, c.from) != null) return null
        }
        uri
    }

    /** Runs [write] with the address [ticket]'s note has now, alone with the files; a null or a throw is a failure. */
    fun <R : Any> write(ticket: Ticket, write: (String) -> R?): Outcome<R> = synchronized(this) {
        val uri = addressOf(ticket) ?: return Outcome(End.GONE, null)
        synchronized(books) { written[ticket.owner] }?.let { (where, revision) ->
            if (where == uri && revision > ticket.revision) return Outcome(End.SUPERSEDED, null)
        }
        val value = runCatching { write(uri) }.getOrNull() ?: return Outcome(End.FAILED, null)
        synchronized(books) { written[ticket.owner] = uri to ticket.revision }
        Outcome(End.WROTE, value)
    }
}

/**
 * Saves the documents of one kind that one editor has open, off the main thread and one after another. Every
 * call names the document and the file it is for, so what is on screen by the time a save goes out does not
 * matter. Called on [scope]'s thread, where the documents are edited; only the writing runs on [io].
 */
internal class DocumentSaver<D : Any, R : Any>(
    private val scope: CoroutineScope,
    private val io: CoroutineContext,
    private val ledger: SaveLedger,
    private val port: Port<D, R>,
) {
    interface Port<D : Any, R : Any> {
        fun isDirty(doc: D): Boolean
        fun setDirty(doc: D, dirty: Boolean)
        /** A copy of [doc] that edits made from here on do not reach. */
        fun snapshot(doc: D): D
        /** Write [snapshot], [owner]'s copy, to [uri]; null when it did not land. Off [scope]'s thread. */
        fun write(uri: String, snapshot: D, owner: D): R?
        fun ended(doc: D, outcome: SaveLedger.Outcome<R>)
    }

    private var debounce: Job? = null

    /** The last save started, which waits for those before it: once it has ended, all have. */
    var job: Job? = null
        private set

    val writing: Boolean get() = job?.isActive == true

    /** Save [doc] to [uri] once [afterMs] pass with no further call; only the wait is dropped by one, never a save going out. */
    fun schedule(doc: D, uri: String, afterMs: Long = 1200L) {
        debounce?.cancel()
        val ticket = ledger.begin(doc, uri)
        debounce = scope.launch {
            delay(afterMs)
            settle()
            if (port.isDirty(doc)) start(doc, ticket)
        }
    }

    /** Start saving [doc] now if it has unsaved edits. Its copy is taken before this returns. */
    fun flush(doc: D, uri: String) {
        debounce?.cancel()
        if (port.isDirty(doc)) start(doc, ledger.begin(doc, uri))
    }

    /** Save whatever [doc] has unsaved and wait for it; whether its file then holds all [doc] held when asked. */
    suspend fun saved(doc: D, uri: String): Boolean {
        debounce?.cancel()
        val ticket = ledger.begin(doc, uri)
        settle() // a save already going out may be all there is
        if (!port.isDirty(doc)) return true
        val done = CompletableDeferred<Boolean>()
        start(doc, ticket, onDone = { done.complete(it) })
        return done.await()
    }

    /** Save [doc] to [uri] whether or not it has unsaved edits, with [write] in place of the port's own. */
    fun save(doc: D, uri: String, write: (String, D) -> R?, onDone: (Boolean) -> Unit) {
        debounce?.cancel()
        start(doc, ledger.begin(doc, uri), write, onDone)
    }

    /** Waits until no save is going out. */
    suspend fun settle() {
        while (true) {
            val last = job ?: return
            last.join()
            if (job === last) return
        }
    }

    private fun start(
        doc: D,
        ticket: SaveLedger.Ticket,
        write: (String, D) -> R? = { uri, copy -> port.write(uri, copy, doc) },
        onDone: (Boolean) -> Unit = {},
    ) {
        ledger.revise(ticket)
        val copy = port.snapshot(doc)
        val wasDirty = port.isDirty(doc)
        // Clean from here, not once the bytes land: [copy] already holds these edits, so one arriving
        // mid-write marks the document again and the next save carries it.
        port.setDirty(doc, false)
        val before = job
        job = scope.launch {
            before?.join()
            val outcome = withContext(io) { ledger.write(ticket) { write(it, copy) } }
            if (!outcome.ok && wasDirty) port.setDirty(doc, true)
            port.ended(doc, outcome)
            onDone(outcome.ok)
        }
    }
}
