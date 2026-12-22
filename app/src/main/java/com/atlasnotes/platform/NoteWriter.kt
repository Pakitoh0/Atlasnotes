package com.atlasnotes.platform

import com.atlasnotes.core.util.copyOver
import com.atlasnotes.format.AtlasNotesPdf
import com.atlasnotes.format.TailStage
import com.atlasnotes.format.ZipTail
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.CRC32

/** The stored files a save writes, reached by address; null where the storage will not open one. */
internal interface NoteFiles {
    /** Empties the file and returns a stream to fill it with. */
    fun overwrite(uri: String): OutputStream?
    fun <T : Any> read(uri: String, block: (FileChannel) -> T?): T?

    /** The file open for reading and writing in place. */
    fun <T : Any> edit(uri: String, block: (FileChannel) -> T?): T?
}

/**
 * Puts finished bytes into the stored notes so that a cut at any point can be put right: the bytes wait in
 * [pending] until the note is seen to hold them, and [recover] finishes whatever was left waiting. The caller
 * holds the lock on the files.
 */
internal class NoteWriter(
    private val files: NoteFiles,
    private val pending: PendingWrites,
    private val buffer: Int = 64 * 1024,
) {
    /**
     * Copy [temp], a finished bundle in [pending]'s folder, over the note at [uri] and check it landed, twice at
     * most. True once it has, with [temp] gone; false leaves it waiting for [recover].
     */
    fun replace(uri: String, temp: File): Boolean {
        pending.begin(uri, temp)
        repeat(2) {
            if (copyWhole(uri, temp)) { pending.clear(uri); return true }
        }
        return false
    }

    private fun copyWhole(uri: String, temp: File): Boolean =
        runCatching { copyOver(temp, buffer) { files.overwrite(uri) } }.getOrDefault(false) && holds(uri, temp)

    /** Whether the note at [uri] is the bundle in [temp]: as long, and ending in the same directory, checksums and all. */
    private fun holds(uri: String, temp: File): Boolean {
        val mine = directoryIn(temp) ?: return false
        return runCatching {
            files.read(uri) { ch -> ch.size() == temp.length() && ZipTail.read(ch)?.sameAs(mine) == true }
        }.getOrNull() == true
    }

    /**
     * Rewrite the note at [uri], open as [ch], from [at] on. [write] makes the new end on the channel it is given,
     * which reads as the file does up to [at] and touches none of it; only then does it go into the file. Null
     * when [write] gives none, with the file as it was. A throw while it goes in leaves it waiting for [recover].
     */
    fun <T : Any> patch(uri: String, ch: FileChannel, at: Long, write: (FileChannel) -> T?): T? {
        val temp = File.createTempFile("tail", ".part", pending.dir)
        var keep = false
        try {
            return RandomAccessFile(temp, "rw").use { raf ->
                val made = write(TailStage(ch, at, raf.channel)) ?: return null
                pending.begin(uri, temp, PendingWrites.Tail(at, ch.size(), guard(ch, at)))
                keep = true
                put(raf.channel, ch, at)
                pending.clear(uri)
                made
            }
        } finally {
            if (!keep) temp.delete()
        }
    }

    private fun put(tail: FileChannel, ch: FileChannel, at: Long) {
        val buf = ByteBuffer.allocate(buffer)
        var done = 0L
        while (true) {
            buf.clear()
            if (tail.read(buf, done) < 0) break
            buf.flip()
            while (buf.hasRemaining()) {
                val n = ch.write(buf, at + done)
                if (n <= 0) throw java.io.IOException("short write")
                done += n
            }
        }
        ch.truncate(at + done)
    }

    /** What tells the file a tail was made for from another put in its place: a checksum of the bytes just before [at]. */
    private fun guard(ch: FileChannel, at: Long): Long {
        val from = maxOf(0L, at - GUARD_BYTES)
        return CRC32().apply { update(bytes(ch, from, (at - from).toInt())) }.value
    }

    private fun bytes(ch: FileChannel, at: Long, count: Int): ByteArray {
        val buf = ByteBuffer.allocate(count)
        while (buf.hasRemaining()) if (ch.read(buf, at + buf.position()) < 0) break
        return buf.array().copyOf(buf.position())
    }

    /**
     * Finish the saves a cut left half done, or just the one of the note at [only]. A note that something else has
     * rewritten since is left as it is; one that cannot be reached now keeps its record for later.
     */
    fun recover(only: String? = null) {
        for (e in pending.entries()) {
            if (only != null && e.uri != only) continue
            val done = runCatching { if (e.tail != null) finishTail(e, e.tail) else finishWhole(e) }.getOrDefault(false)
            if (done) pending.drop(e)
        }
    }

    /** True when nothing is left to do for [e]. */
    private fun finishWhole(e: PendingWrites.Entry): Boolean {
        if (directoryIn(e.temp) == null) return true // the encode itself was cut: nothing to restore from
        if (files.read(e.uri) { it.size() } == null) return false
        return holds(e.uri, e.temp) || copyWhole(e.uri, e.temp)
    }

    private fun finishTail(e: PendingWrites.Entry, t: PendingWrites.Tail): Boolean {
        if (!e.temp.exists()) return true
        return files.edit(e.uri) { ch ->
            val end = t.at + e.temp.length()
            val size = ch.size()
            val theirs = size < t.at || guard(ch, t.at) != t.guard || (size != t.was && size != end && isWhole(ch))
            if (!theirs) FileInputStream(e.temp).use { put(it.channel, ch, t.at) }
            true
        } ?: false
    }

    /** Whether [ch] reads as a finished note, which a file cut part way through its tail does not. */
    private fun isWhole(ch: FileChannel): Boolean {
        if (String(bytes(ch, 0L, 5), Charsets.ISO_8859_1) != "%PDF-") return ZipTail.read(ch) != null
        val seen = AtlasNotesPdf.inspect(ch)
        return seen !is AtlasNotesPdf.Inspection.Torn && seen !is AtlasNotesPdf.Inspection.Unreadable
    }

    /** The zip directory of [temp], or null when it is not a finished bundle. */
    fun directoryIn(temp: File): ZipTail.Directory? =
        runCatching { FileInputStream(temp).use { ZipTail.read(it.channel) } }.getOrNull()

    private companion object {
        const val GUARD_BYTES = 64 * 1024L
    }
}
