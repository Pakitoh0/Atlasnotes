package com.atlasnotes.ui

import com.atlasnotes.core.util.NaturalOrder
import com.atlasnotes.settings.ExplorerSortKey

/**
 * Orders explorer entries: folders first when [foldersFirst] (rendered on their own), then files,
 * with the chosen [key]/[descending] sort applied within each group. [createdOf] supplies the
 * creation time (see [com.atlasnotes.platform.CreationTimeStore]); it breaks ties on the modified/size
 * keys, and name is the final ascending tiebreaker so the order is always stable.
 *
 * Pure (no Android), so it's unit-tested directly on [BrowseEntry] lists.
 */
internal fun explorerComparator(
    key: ExplorerSortKey,
    descending: Boolean,
    foldersFirst: Boolean = true,
    createdOf: (BrowseEntry) -> Long,
): Comparator<BrowseEntry> {
    val base: Comparator<BrowseEntry> = when (key) {
        ExplorerSortKey.NAME -> compareBy(NaturalOrder) { it.name }
        ExplorerSortKey.MODIFIED -> compareBy({ it.modified }, { createdOf(it) })
        ExplorerSortKey.CREATED -> compareBy({ createdOf(it) }, { it.modified })
        ExplorerSortKey.SIZE -> compareBy({ it.size }, { createdOf(it) })
    }
    val within = (if (descending) base.reversed() else base).thenBy(NaturalOrder) { it.name }
    if (!foldersFirst) return within
    return Comparator { a, b ->
        when {
            a.isDir && !b.isDir -> -1
            !a.isDir && b.isDir -> 1
            else -> within.compare(a, b)
        }
    }
}

/** The library's order: by name, or newest first. [recent] already arrives by when each note was last opened. */
internal fun libraryOrder(entries: List<BrowseEntry>, byName: Boolean, recent: Boolean): List<BrowseEntry> = when {
    byName -> entries.sortedWith(explorerComparator(ExplorerSortKey.NAME, descending = false) { it.created })
    recent -> entries
    else -> entries.sortedWith(explorerComparator(ExplorerSortKey.MODIFIED, descending = true) { it.created })
}
