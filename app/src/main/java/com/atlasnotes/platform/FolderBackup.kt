package com.atlasnotes.platform

import com.atlasnotes.core.links.LinkBook
import com.atlasnotes.core.tags.TagBook
import com.atlasnotes.core.util.DocumentKind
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

    /** What the library keeps beside the documents, last in the zip: a build without it skips these as files of no kind it knows. */
    private const val EXTRAS = ".extras/"
    private const val EXTRAS_LIST = "${EXTRAS}extras.json"

    /** A cover's two pictures, as PNG: the square tile and the whole page. */
    class Cover(val tile: ByteArray, val page: ByteArray)

    /** The entries keeping [colors] (as hex), [covers], [tags] and where [links] lead, all by the path of what they are of; none when there are none. */
    fun extras(colors: Map<String, String>, covers: Map<String, Cover>, tags: TagBook = TagBook.EMPTY, links: LinkBook = LinkBook.EMPTY): List<Pair<String, ByteArray>> {
        if (colors.isEmpty() && covers.isEmpty() && tags.marks.isEmpty() && links.docs.isEmpty()) return emptyList()
        val out = ArrayList<Pair<String, ByteArray>>()
        val named = org.json.JSONObject()
        covers.entries.forEachIndexed { i, (path, c) ->
            named.put(path, "$i")
            out.add("$EXTRAS$i.png" to c.tile)
            out.add("$EXTRAS$i.page.png" to c.page)
        }
        val list = org.json.JSONObject().put("version", 1).put("colors", org.json.JSONObject(colors)).put("covers", named)
        if (tags.marks.isNotEmpty()) list.put("tags", tags.toJson())
        if (links.docs.isNotEmpty()) list.put("links", links.toJson())
        return out + (EXTRAS_LIST to list.toString().toByteArray(Charsets.UTF_8))
    }

    /** The colours and covers a backup staged in [root] brought, by path; what does not read is left out. */
    fun readExtras(root: File): Pair<Map<String, String>, Map<String, Cover>> {
        val list = runCatching { org.json.JSONObject(File(root, EXTRAS_LIST).readText()) }.getOrNull() ?: return emptyMap<String, String>() to emptyMap()
        fun entries(key: String): Map<String, String> {
            val o = list.optJSONObject(key) ?: return emptyMap()
            return o.keys().asSequence().associateWith { o.optString(it) }
        }
        val covers = HashMap<String, Cover>()
        for ((path, n) in entries("covers")) {
            if (n.isEmpty() || !n.all { it in '0'..'9' }) continue
            runCatching { Cover(File(root, "$EXTRAS$n.png").readBytes(), File(root, "$EXTRAS$n.page.png").readBytes()) }.onSuccess { covers[path] = it }
        }
        return entries("colors") to covers
    }

    /** The tags a backup staged in [root] brought, marking its documents by their path in it. */
    fun readTags(root: File): TagBook = TagBook.fromJson(extra(root, "tags"))

    /** The documents links lead to that a backup staged in [root] brought, by their path in it. */
    fun readLinks(root: File): LinkBook = LinkBook.fromJson(extra(root, "links"))

    private fun extra(root: File, name: String): org.json.JSONObject? =
        runCatching { org.json.JSONObject(File(root, EXTRAS_LIST).readText()) }.getOrNull()?.optJSONObject(name)

    /** The [INDEX] entry for a backup made at [createdIso] (ISO-8601). */
    fun index(createdIso: String): ByteArray =
        """{"format":"$FORMAT","version":$VERSION,"created":"$createdIso"}""".toByteArray(Charsets.UTF_8)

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
        dir.mkdirs()
        val folders = LinkedHashSet<String>()
        val documents = ArrayList<String>()
        val taken = HashSet<String>()
        var sawIndex = false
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
                if (!e.isDirectory && e.name == INDEX) {
                    if (sawIndex) throw Rejected("repeated index")
                    sawIndex = isIndex(zis)
                    if (!sawIndex) throw Rejected("not a backup")
                    continue
                }
                val path = safePath(e.name) ?: throw Rejected("unsafe path")
                // Most file systems compare names without case, so two that differ only in case would collide.
                if (!taken.add(path.lowercase())) throw Rejected("repeated path")
                if (e.isDirectory) {
                    addParents(path, folders)
                    folders.add(path)
                    continue
                }
                val extra = path.startsWith(EXTRAS)
                if (!extra && DocumentKind.ofName(path.substringAfterLast('/')) == null) { skipped++; continue }
                if (!extra) onDocument(path.substringAfterLast('/'))
                val out = File(dir, path)
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { fo ->
                    while (true) {
                        if (isCancelled()) throw InterruptedException()
                        val n = zis.read(buf)
                        if (n < 0) break
                        used += n
                        if (used > budget) throw Rejected("too big")
                        fo.write(buf, 0, n)
                    }
                }
                if (extra) continue
                addParents(path, folders)
                documents.add(path)
            }
        }
        if (!sawIndex) throw Rejected("not a backup")
        val kept = documents.filter { path ->
            if (isCancelled()) throw InterruptedException()
            val f = File(dir, path)
            val ok = runCatching { isValid(f, DocumentKind.ofName(f.name)!!) }.getOrDefault(false)
            if (!ok) { f.delete(); skipped++ }
            ok
        }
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
    private fun isIndex(input: InputStream): Boolean {
        val bytes = ByteArray(MAX_INDEX_BYTES + 1)
        var n = 0
        while (n < bytes.size) {
            val r = input.read(bytes, n, bytes.size - n)
            if (r < 0) break
            n += r
        }
        if (n > MAX_INDEX_BYTES) return false
        return runCatching {
            val p = com.atlasnotes.format.JsonPull(java.io.InputStreamReader(java.io.ByteArrayInputStream(bytes, 0, n), Charsets.UTF_8))
            var format = ""
            var version = 0
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "format" -> format = p.nextString()
                    "version" -> version = p.nextInt()
                    else -> p.skipValue()
                }
            }
            format == FORMAT && version in 1..VERSION
        }.getOrDefault(false)
    }

    /** Whether [f] starts like a PDF; the PDF engine does the real check when it is opened. */
    fun looksLikePdf(f: File): Boolean = f.inputStream().use { s ->
        val head = ByteArray(1024)
        val n = s.read(head).coerceAtLeast(0)
        String(head, 0, n, Charsets.ISO_8859_1).contains("%PDF-")
    }
}
