package com.atlasnotes.core.tape

import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.TapeItem

object TapeReview {
    /** The tapes of [items] as one reads: line by line, those side by side from left to right. */
    fun order(items: List<CanvasItem>): List<TapeItem> {
        val lines = ArrayList<MutableList<TapeItem>>()
        for (t in items.filterIsInstance<TapeItem>().sortedBy { it.bounds().top }) {
            val line = lines.lastOrNull()
            if (line != null && t.bounds().top < line[0].bounds().centerY) line += t else lines += mutableListOf(t)
        }
        return lines.flatMap { l -> l.sortedBy { it.bounds().left } }
    }
}
