package com.atlasnotes.ui

import com.atlasnotes.core.history.Command
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.CanvasItem

/**
 * La goma necesita cada corte en el índice para la muestra siguiente. La pantalla solo
 * necesita los fragmentos que sobreviven al evento y una copia del orden final.
 */
internal fun InfiniteDocument.publishEraseEvent(erase: () -> Unit) {
    val target = listener ?: return erase()
    val added = LinkedHashSet<CanvasItem>()
    var reordered = false
    listener = object : InfiniteDocument.Listener by target {
        override fun onItemAdded(item: CanvasItem) {
            added.add(item)
        }

        override fun onItemRemoved(item: CanvasItem) {
            if (!added.remove(item)) target.onItemRemoved(item)
        }

        override fun onItemChanged(item: CanvasItem) {
            if (item !in added) target.onItemChanged(item)
        }

        override fun onOrderChanged() {
            reordered = true
        }
    }
    try {
        erase()
    } finally {
        listener = target
        for (item in added) target.onItemAdded(item)
        if (reordered) target.onOrderChanged()
    }
}

/** Deshacer y rehacer también sustituyen los trazos uno a uno. */
internal class ErasePublication(
    private val edit: Command,
    private val publish: (() -> Unit) -> Unit,
) : Command by edit {
    override fun undo() = publish(edit::undo)
    override fun redo() = publish(edit::redo)
}
