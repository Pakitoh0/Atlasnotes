package com.atlasnotes.platform

import com.atlasnotes.format.ZipTail
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Saves cut short by the app being killed or the storage filling up: the note must open again with the newest edits. */
class NoteWriterTest {

    private val root = Files.createTempDirectory("notewriter").toFile()
    private val pendingDir = File(root, "pending")
    private val pending = PendingWrites(pendingDir)
    private val disk = Disk()
    private val writer = NoteWriter(disk, pending, buffer = 512)
    private val note = File(root, "note.atlas")
    private val uri = note.path

    @After fun cleanUp() { root.deleteRecursively() }

    /** Real files, with room for only [room] more bytes; the write that runs out stops part way. */
    private inner class Disk : NoteFiles {
        var room = Long.MAX_VALUE
        /** What the app left in its own folder when it was killed: taken as the room runs out. */
        var killed: File? = null
        var kills = false

        private fun take(n: Int): Int {
            if (killed != null) throw IOException("dead")
            val got = minOf(room, n.toLong()).toInt()
            room -= got
            return got
        }

        private fun out(): Nothing {
            if (kills) killed = File(root, "after").also { pendingDir.copyRecursively(it) }
            throw IOException("no space left")
        }

        override fun overwrite(uri: String): OutputStream? {
            if (killed != null) throw IOException("dead")
            val raf = RandomAccessFile(uri, "rw").apply { setLength(0) }
            return object : OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                override fun write(b: ByteArray, off: Int, len: Int) {
                    val n = take(len)
                    raf.write(b, off, n)
                    if (n < len) out()
                }
                override fun close() = raf.close()
            }
        }

        override fun <T : Any> read(uri: String, block: (FileChannel) -> T?): T? =
            if (!File(uri).exists()) null else FileInputStream(uri).use { block(it.channel) }

        override fun <T : Any> edit(uri: String, block: (FileChannel) -> T?): T? =
            RandomAccessFile(uri, "rw").use { block(Limited(it.channel)) }

        private inner class Limited(private val ch: FileChannel) : FileChannel() {
            override fun write(src: ByteBuffer, position: Long): Int {
                val want = src.remaining()
                val n = take(want)
                val part = src.duplicate().apply { limit(position() + n) }
                var at = position
                while (part.hasRemaining()) at += ch.write(part, at)
                src.position(src.position() + n)
                if (n < want) out()
                return n
            }
            override fun size() = ch.size()
            override fun read(dst: ByteBuffer, position: Long) = ch.read(dst, position)
            override fun truncate(size: Long): FileChannel { take(0); ch.truncate(size); return this }
            override fun read(dst: ByteBuffer) = error("unused")
            override fun read(d: Array<ByteBuffer>, o: Int, l: Int) = error("unused")
            override fun write(src: ByteBuffer) = error("unused")
            override fun write(s: Array<ByteBuffer>, o: Int, l: Int) = error("unused")
            override fun position() = error("unused")
            override fun position(p: Long) = error("unused")
            override fun force(m: Boolean) = Unit
            override fun transferTo(p: Long, c: Long, t: java.nio.channels.WritableByteChannel) = error("unused")
            override fun transferFrom(s: java.nio.channels.ReadableByteChannel, p: Long, c: Long) = error("unused")
            override fun map(m: MapMode, p: Long, s: Long) = error("unused")
            override fun lock(p: Long, s: Long, x: Boolean) = error("unused")
            override fun tryLock(p: Long, s: Long, x: Boolean) = error("unused")
            override fun implCloseChannel() = Unit
        }
    }

    // --- a bundle as a save makes it: a stored asset, then the manifest ---

    private val asset = ByteArray(20_000) { (it * 31).toByte() }

    private fun bundle(manifest: String, to: File, withAsset: Boolean = true): File {
        ZipOutputStream(to.outputStream()).use { z ->
            if (withAsset) {
                z.putNextEntry(ZipEntry("asset").apply {
                    method = ZipEntry.STORED; size = asset.size.toLong(); compressedSize = size
                    crc = CRC32().apply { update(asset) }.value
                })
                z.write(asset); z.closeEntry()
            }
            z.setLevel(0)
            z.putNextEntry(ZipEntry("manifest.json")); z.write(manifest.toByteArray()); z.closeEntry()
        }
        return to
    }

    private fun manifestOf(f: File): String? = runCatching {
        ZipFile(f).use { z ->
            assertTrue(asset.contentEquals(z.getInputStream(z.getEntry("asset")).readBytes()))
            z.getInputStream(z.getEntry("manifest.json")).readBytes().toString(Charsets.UTF_8)
        }
    }.getOrNull()

    private fun text(tag: String, n: Int) = tag.repeat(n)

    /** The editor's fast save: only what follows the asset is written. */
    private fun fastSave(manifest: String): Boolean = runCatching {
        val tail = bundle(manifest, File(root, "tail.zip"), withAsset = false)
        disk.edit(uri) { ch ->
            val dir = ZipTail.read(ch)!!.entries.sortedBy { it.localOffset }
            val at = dir[1].localOffset
            FileInputStream(tail).use { t ->
                writer.patch(uri, ch, at) { ZipTail.splice(it, at, dir.take(1), t.channel, ZipTail.read(t.channel)!!).takeIf { n -> n > 0 } }
            }
        } != null
    }.getOrDefault(false)

    private fun fullSave(manifest: String): Boolean {
        val temp = bundle(manifest, File.createTempFile("save", ".atlas", pendingDir))
        return writer.replace(uri, temp)
    }

    private fun relaunch(from: File = disk.killed!!) {
        disk.room = Long.MAX_VALUE
        disk.kills = false
        disk.killed = null
        val left = PendingWrites(from)
        NoteWriter(disk, left).recover()
        assertEquals("nothing is left waiting", 0, left.entries().size)
    }

    @Test fun aFullSaveKilledPartWayIsFinishedAtTheNextLaunch() {
        bundle(text("old", 3000), note)
        disk.kills = true; disk.room = 9_000
        fullSave(text("new", 3000))
        assertNull(manifestOf(note))
        relaunch()
        assertEquals(text("new", 3000), manifestOf(note))
    }

    @Test fun aFastSaveKilledAtAnyPointIsFinishedAtTheNextLaunch() {
        for (sizes in listOf(3000 to 3500, 3500 to 3000, 3000 to 3000)) for (room in listOf(0L, 1L, 700L, 5_000L, 8_900L)) {
            bundle(text("old", sizes.first), note)
            disk.kills = true; disk.room = room
            fastSave(text("new", sizes.second))
            relaunch()
            assertEquals("$sizes killed after $room bytes", text("new", sizes.second), manifestOf(note))
            File(root, "after").deleteRecursively()
            pendingDir.listFiles()?.forEach { it.delete() }
        }
    }

    @Test fun aFastSaveThatRunsOutOfRoomKeepsTheEditsUntilThereIsSome() {
        bundle(text("old", 3000), note)
        disk.room = 4_000
        assertFalse(fastSave(text("new", 3500)))
        relaunch(pendingDir)
        assertEquals(text("new", 3500), manifestOf(note))
    }

    @Test fun aFullSaveThatRunsOutOfRoomKeepsTheEditsUntilThereIsSome() {
        bundle(text("old", 3000), note)
        disk.room = 4_000
        assertFalse(fullSave(text("new", 3500)))
        relaunch(pendingDir)
        assertEquals(text("new", 3500), manifestOf(note))
    }

    @Test fun recoveringLeavesAloneANoteSomethingElseHasReplacedSince() {
        bundle(text("old", 3000), note)
        disk.kills = true; disk.room = 0
        fastSave(text("new", 3500))
        bundle(text("theirs", 4000), note)
        relaunch()
        assertEquals(text("theirs", 4000), manifestOf(note))
    }

    @Test fun aSaveThatLandsLeavesNothingWaiting() {
        bundle(text("old", 3000), note)
        assertTrue(fastSave(text("new", 2000)))
        assertEquals(text("new", 2000), manifestOf(note))
        assertTrue(fullSave(text("newer", 2000)))
        assertEquals(text("newer", 2000), manifestOf(note))
        assertEquals(0, pendingDir.listFiles()!!.size)
    }

    @Test fun aWaitingSaveFollowsItsNoteToANewAddress() {
        bundle(text("old", 3000), note)
        disk.kills = true; disk.room = 100
        fullSave(text("new", 3000))
        val moved = File(root, "renamed.atlas")
        note.renameTo(moved)
        PendingWrites(disk.killed!!).follow { if (it == uri) moved.path else it }
        relaunch()
        assertEquals(text("new", 3000), manifestOf(moved))
        assertFalse(note.exists())
    }
}
