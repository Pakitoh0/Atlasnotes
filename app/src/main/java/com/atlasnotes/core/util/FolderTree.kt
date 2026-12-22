package com.atlasnotes.core.util

/** One row of a folder's listing. */
class FolderRow(val id: String, val name: String, val isDir: Boolean)

/** What waits in Trash: a folder per item, holding the item and a note of where it was. */
object TrashScan {
    /** An item in its wrapper folder; [infoId] is the note beside it. */
    class Found(val wrapperId: String, val wrapperName: String, val item: FolderRow, val infoId: String?)

    /** The [items] found and the wrappers seen to hold none, [empty]; not [complete] when a folder could not be read. */
    class Result(val items: List<Found>, val empty: List<String>, val complete: Boolean)

    /** Reads Trash through [list], null for a folder that cannot be read, which is never taken for an empty one. */
    fun read(trashId: String, infoName: String, list: (String) -> List<FolderRow>?): Result {
        val wrappers = list(trashId) ?: return Result(emptyList(), emptyList(), complete = false)
        val items = ArrayList<Found>()
        val empty = ArrayList<String>()
        var complete = true
        for (w in wrappers) {
            if (!w.isDir) continue
            val rows = list(w.id)
            if (rows == null) { complete = false; continue }
            val item = rows.firstOrNull { it.isDir || it.name != infoName }
            if (item == null) { empty.add(w.id); continue }
            items.add(Found(w.id, w.name, item, rows.firstOrNull { !it.isDir && it.name == infoName }?.id))
        }
        return Result(items, empty, complete)
    }
}
