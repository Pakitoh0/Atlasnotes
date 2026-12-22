package com.atlasnotes.ui

import com.atlasnotes.core.search.DocContents
import com.atlasnotes.core.util.DocumentKind
import com.atlasnotes.platform.DocIndexStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A document of the library and what it says; [contents] is null while it has not been read, or could not be. */
internal class Indexed(val entry: BrowseEntry, val folder: String?, val contents: DocContents?) {
    val name: String get() = DocumentKind.stripSuffix(entry.name)

    /** "Physics · Energy": the folder it is in and its name. */
    val place: String get() = listOfNotNull(folder, name).joinToString(" · ")
}

/** The library as read so far: [left] documents are still to be read. */
internal class LibraryScan(val docs: List<Indexed>, val left: Int)

/**
 * Reads the library's documents for a search, the link picker or the links that lead to a note, and only then: nothing
 * runs behind the pen. A document already read as it is now is not read again.
 */
internal class LibraryIndex(private val editor: Editor, private val store: DocIndexStore) {
    private val reading = Mutex()

    /** Files that would not read, by address and modified time, not tried again until they change. */
    private val unreadable = HashSet<Pair<String, Long>>()

    /** The library as known at once, then again as what is new or changed is read. */
    fun scan(root: String): Flow<LibraryScan> = flow {
        val tree = editor.filesUnder(root, editor.browseRootDocId(root), recursive = true)
        val rootId = editor.browseRootDocId(root)
        val docs = tree.files.map { e ->
            Indexed(e, tree.folderNames[e.parentDocId].takeIf { e.parentDocId != rootId }, store.get(editor.indexKey(e.documentUri), e.modified, e.size))
        }.toMutableList()
        val todo = docs.indices.filter { docs[it].contents == null && (docs[it].entry.documentUri to docs[it].entry.modified) !in unreadable }
        emit(LibraryScan(docs.toList(), todo.size))
        if (todo.isEmpty()) return@flow
        reading.withLock {
            var shown = System.nanoTime()
            for ((n, i) in todo.withIndex()) {
                val e = docs[i].entry
                val key = editor.indexKey(e.documentUri)
                // Another scan may have read it while this one waited.
                val contents = store.get(key, e.modified, e.size)
                    ?: editor.readContents(e)?.also { store.put(key, e.modified, e.size, it) }
                if (contents == null) unreadable += e.documentUri to e.modified else docs[i] = Indexed(e, docs[i].folder, contents)
                val now = System.nanoTime()
                if (n == todo.lastIndex || now - shown > SHOW_EVERY_NS) {
                    shown = now
                    emit(LibraryScan(docs.toList(), todo.lastIndex - n))
                }
            }
            store.keepOnly(docs.map { editor.indexKey(it.entry.documentUri) })
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val SHOW_EVERY_NS = 300_000_000L
    }
}
