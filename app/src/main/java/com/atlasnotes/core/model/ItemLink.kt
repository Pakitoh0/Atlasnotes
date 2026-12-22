package com.atlasnotes.core.model

import com.atlasnotes.core.geometry.Pt

/** The fixed ids of items and pages: random, so one made here never meets one made on another device or in another note. */
object FixedId {
    const val NONE = 0L

    fun next(): Long = java.util.concurrent.ThreadLocalRandom.current().nextLong(1L, 1L shl 50)

    fun write(id: Long): String = id.toString(36)

    fun read(s: String?): Long = s?.toLongOrNull(36)?.takeIf { it > 0 } ?: NONE
}

/**
 * Where linked items lead. Items linked together carry equal links, whose [id] tells them from others going to the same
 * place. [doc] is the target document's id in the library ([com.atlasnotes.core.links.LinkBook]), null for the one the
 * items are in. In a note [page] is a page's fixed id, and [index] where it was, which is all a PDF has; on a board [at]
 * is the point to centre at [zoom]. With none of them it leads to the document as a whole. [label] is what the link says.
 */
data class ItemLink(
    val id: Long,
    val doc: String?,
    val page: Long = FixedId.NONE,
    val index: Int = -1,
    val at: Pt? = null,
    val zoom: Double? = null,
    val label: String = "",
) {
    /** The page it leads to among [pages]: by its id, else where it was; null when it is gone or names none. */
    fun pageIn(pages: List<Page>): Int? {
        if (page != FixedId.NONE) pages.indexOfFirst { it.fixedId == page }.takeIf { it >= 0 }?.let { return it }
        return index.takeIf { it in pages.indices && (page == FixedId.NONE || pages[it].fixedId == FixedId.NONE) }
    }

    companion object {
        /** [items] by the link they share, those without one left out. */
        fun groups(items: List<CanvasItem>): Map<ItemLink, List<CanvasItem>> {
            val out = LinkedHashMap<ItemLink, MutableList<CanvasItem>>()
            for (i in items) i.link?.let { out.getOrPut(it) { ArrayList() }.add(i) }
            return out
        }
    }
}
