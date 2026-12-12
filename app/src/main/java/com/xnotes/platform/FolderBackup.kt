package com.xnotes.platform

import com.xnotes.core.util.DocumentKind
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * The `.atlasnotes` folder backup (docs/FORMAT.md §9): a zip of folders and documents copied as they are, with
 * [INDEX] first to say what it is. Writing goes through [PdfBatch] with a copy for its render; this reads one back
 * into a staging folder, never anywhere else, so a restore can be checked whole before anything reaches the library.
 */
object FolderBackup {
    const val EXTENSION = "atlasnotes"
    const val INDEX = "backup.json"
    private const val FORMAT = "atlasnotes-backup"
    private const val VERSION = 1

    /** More entries than any real library holds; past it the zip is taken for hostile. */
    const val MAX_ENTRIES = 20_000
    private const val MAX_INDEX_BYTES = 64 * 1024

    /** The [INDEX] entry for a backup made at [createdIso] (ISO-8601). */
    fun index(createdIso: String, entries: Int): ByteArray =
        """{"format":"$FORMAT","version":$VERSION,"created":"$createdIso","entries":$entries}""".toByteArray(Charsets.UTF_8)

    /** Why a backup was refused as a whole: not one at all, unsafe, or bigger than the room left for it. */
    class Rejected(message: String) : Exception(message)

    /** What [stage] left in its folder: [folders] and [documents] as relative paths with '/', parents before children; [skipped] entries were left out. */
    class Staged(val root: File, val folders: List<String>, val documents: List<String>, val skipped: Int)

    /**
     * [path] as a relative path of plain segments ("a/b.atlas"), or null when it could land outside the folder it is
     * extracted to or is not a name a file system takes: absolute, a drive, backslashes, control characters, or an
     * empty, "." or ".." segment. A trailing '/' (a folder entry) is dropped.
     */
    fun safePath(path: String): String? {
        val p = path.removeSuffix("/")
        if (p.isEmpty() || p.startsWith("/") || '\\' in p || ':' in p || p.any { it < ' ' }) return null
        val parts = p.split('/')
        if (parts.size > 64 || p.length > 1024) return null
        if (parts.any { it.isEmpty() || it == "." || it == ".." || it.isBlank() }) return null
        return p
    }

    /**
     * Unpacks backup [input] into [dir], an empty folder of its own, and checks every document with [isValid]. Rejects the
     * whole zip (and empties [dir]) when it is not a backup, holds an unsafe or repeated path, more than [MAX_ENTRIES]
     * entries, or more than [budget] bytes once inflated, counted as they come, never from the sizes it declares. A
     * document [isValid] refuses, or any other kind of file, is left out and counted in [Staged.skipped].
     * [onDocument] hears each document's name as it starts; a cancel throws [InterruptedException].
     */
    fun stage(
        input: InputStream,
        dir: File,
        budget: Long,
        isValid: (File, DocumentKind) -> Boolean,
        isCancelled: () -> Boolean = { false },
        onDocument: (String) -> Unit = {},
    ): Staged {
        if (!dir.mkdirs()) throw Rejected("staging unavailable")
        try {
            return unpack(input, dir, budget, isValid, isCancelled, onDocument)
        } catch (t: Throwable) {
            dir.deleteRecursively()
            throw t
        }
    }

    private fun unpack(
        input: InputStream,
        dir: File,
        budget: Long,
        isValid: (File, DocumentKind) -> Boolean,
        isCancelled: () -> Boolean,
        onDocument: (String) -> Unit,
    ): Staged {
        val folders = LinkedHashSet<String>()
        val documents = ArrayList<String>()
        val taken = HashSet<String>()
        var expected: Int? = null
        var skipped = 0
        var entries = 0
        var used = 0L
        val buf = ByteArray(64 * 1024)
        // Android's ZipInputStream itself refuses ".." and absolute names (ZipException); either way the zip is rejected.
        ZipInputStream(input).use { zis ->
            while (true) {
                val e = try { zis.nextEntry } catch (x: java.util.zip.ZipException) { throw Rejected("bad entry: ${x.message}") } ?: break
                if (isCancelled()) throw InterruptedException()
                if (++entries > MAX_ENTRIES) throw Rejected("too many entries")
                if (expected == null && e.name != INDEX) throw Rejected("missing initial index")
                if (!e.isDirectory && e.name == INDEX) {
                    if (expected != null) throw Rejected("repeated index")
                    expected = entryCount(zis) ?: throw Rejected("not a backup")
                    continue
                }
                val path = safePath(e.name) ?: throw Rejected("unsafe path")
                // Most file systems compare names without case, so two that differ only in case would collide.
                if (!taken.add(path.lowercase())) throw Rejected("repeated path")
                if (e.isDirectory) {
                    if (zis.read() != -1) throw Rejected("directory with data")
                    addParents(path, folders)
                    folders.add(path)
                    continue
                }
                val kind = DocumentKind.ofName(path.substringAfterLast('/'))
                if (kind != null) onDocument(path.substringAfterLast('/'))
                val out = File(dir, path)
                if (kind != null) {
                    out.parentFile?.mkdirs()
                    if (!out.createNewFile()) throw Rejected("conflicting path")
                }
                (if (kind == null) null else FileOutputStream(out)).use { fo ->
                    while (true) {
                        if (isCancelled()) throw InterruptedException()
                        val n = zis.read(buf)
                        if (n < 0) break
                        used += n
                        if (used > budget) throw Rejected("too big")
                        fo?.write(buf, 0, n)
                    }
                }
                if (kind == null) { skipped++; continue }
                addParents(path, folders)
                documents.add(path)
            }
        }
        if (expected != entries - 1) throw Rejected("incomplete backup")
        val kept = documents.filter { path ->
            if (isCancelled()) throw InterruptedException()
            val f = File(dir, path)
            val ok = runCatching { isValid(f, DocumentKind.ofName(f.name)!!) }.getOrDefault(false)
            if (!ok) { f.delete(); skipped++ }
            ok
        }
        if (isCancelled()) throw InterruptedException()
        return Staged(dir, folders.sortedBy { it.count { c -> c == '/' } }, kept, skipped)
    }

    /** Every folder above [path], so a zip that leaves out its folder entries still restores its tree. */
    private fun addParents(path: String, into: MutableSet<String>) {
        var i = path.indexOf('/')
        while (i >= 0) {
            into.add(path.substring(0, i))
            i = path.indexOf('/', i + 1)
        }
    }

    /** Whether the stream holds this format's index: small, and naming [FORMAT] at a version this build reads. */
    private fun entryCount(input: InputStream): Int? {
        val bytes = ByteArray(MAX_INDEX_BYTES + 1)
        var n = 0
        while (n < bytes.size) {
            val r = input.read(bytes, n, bytes.size - n)
            if (r < 0) break
            n += r
        }
        if (n > MAX_INDEX_BYTES) return null
        return runCatching {
            val p = com.xnotes.format.JsonPull(java.io.InputStreamReader(java.io.ByteArrayInputStream(bytes, 0, n), Charsets.UTF_8))
            var format = ""
            var version = 0
            var count = -1
            val keys = HashSet<String>()
            p.beginObject()
            while (p.hasNext()) {
                val key = p.nextName()
                require(keys.add(key))
                when (key) {
                    "entries" -> count = p.nextInt()
                    "format" -> format = p.nextString()
                    "version" -> version = p.nextInt()
                    else -> p.skipValue()
                }
            }
            p.endObject()
            count.takeIf { format == FORMAT && version == VERSION && it in 0 until MAX_ENTRIES }
        }.getOrNull()
    }

    /** Whether [f] starts like a PDF; the PDF engine does the real check when it is opened. */
    fun looksLikePdf(f: File): Boolean = f.inputStream().use { s ->
        val head = ByteArray(1024)
        val n = s.read(head).coerceAtLeast(0)
        String(head, 0, n, Charsets.ISO_8859_1).contains("%PDF-")
    }
}
