package com.xnotes.core.infinite

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.EraserSweep
import com.xnotes.core.history.Command
import com.xnotes.core.history.CompositeCommand
import com.xnotes.core.history.RefillShapes
import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.ConnectorItem
import com.xnotes.core.model.EraseRule
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.Stroke
import java.util.IdentityHashMap

/**
 * One eraser drag, from pen down to pen up.
 *
 * Both modes reduce to the same shape: an item is swapped for whatever survives it, which is
 * nothing at all in whole-item mode and the surviving fragments in area mode. That gives one undo
 * command for both, and one argument for why it is correct.
 *
 * The work per step is bounded by what the eraser is over, not by the size of the canvas: the
 * spatial index narrows the document to the items under the circle, and the record keeps only the
 * ones actually cut. The paged canvas can afford to snapshot its whole page list per gesture; here
 * the page is the entire document, so it cannot.
 *
 * A fragment can be cut again later in the same drag, so entries are coalesced as it runs: each
 * holds the item as it was at pen down and the fragments left at pen up, never the states between.
 *
 * Pure Kotlin, so the whole of the eraser's behaviour is unit-testable without a canvas.
 */
class EraseSession(private val doc: InfiniteDocument) {
    internal var denseGesture = false
        private set
    internal var onMeshPrepared: ((Stroke, MeshedItem) -> Unit)? = null

    private class Entry(val at: Int, val original: CanvasItem, val fragments: MutableList<CanvasItem>)

    // Un segundo corte de un fragmento puede desplazar las posiciones de otros originales.
    // Conservar la referencia al índice inicial solo durante el gesto.
    private var initialOrder: Map<CanvasItem, Int>? = null
    private val entries = ArrayList<Entry>()
    private val byOriginal = IdentityHashMap<CanvasItem, Entry>()

    /** Which original each live fragment came from, so a re-cut updates the right entry. */
    private val originOf = IdentityHashMap<CanvasItem, CanvasItem>()

    /** Filled shapes whose fill alone this drag took, with the fill each had. */
    private val unfilled = ArrayList<RefillShapes.Entry>()

    /** Whether the drag has taken anything at all. */
    val isEmpty: Boolean get() = entries.isEmpty() && unfilled.isEmpty()

    /**
     * Pass the eraser over ([cx], [cy]) with [radius], in content space. Returns the region that
     * changed, or null when nothing was under it.
     *
     * Images and text are left alone in both modes, matching the paged canvas: they are placed
     * deliberately and are deleted through a selection instead. So is anything locked, which is
     * what a lock is for. A fill it touches at all goes whole, in both modes; a filled shape it
     * touches inside but not on its outline loses just its fill (see [EraseRule]).
     */
    fun erase(cx: Double, cy: Double, radius: Double, area: Boolean): Rect? =
        eraseCircle(cx, cy, radius, area) { true }

    /** En la pizarra las muestras de un movimiento comparten consulta, cortes y publicación. */
    internal fun sweep(points: List<Pt>, radius: Double, area: Boolean, skip: (CanvasItem) -> Boolean) {
        if (points.isEmpty()) return
        val sweep = EraserSweep(points, radius)
        val box = sweep.bounds
        // Con zoom muy lejano el rectángulo puede abarcar millones de celdas vacías.
        val cell = doc.index.cellSize
        val candidates = if ((box.w / cell + 2) * (box.h / cell + 2) > 4096) {
            doc.items.filter { it.paintBounds().intersects(box) }
        } else doc.itemsIn(box)
        var special = false
        if (candidates.isEmpty()) return
        val positions = doc.positions()
        val batch = if (candidates.size >= 16) ArrayList<SplitCanvasItems.Split>() else null
        var shift = 0
        fun applyCut(item: Stroke, fragments: List<Stroke>) {
            if (batch != null) {
                batch.add(SplitCanvasItems.Split(positions.getValue(item), item, fragments))
                return
            }
            val at = positions.getValue(item) + shift
            replace(item, fragments, at)
            shift += fragments.size - 1
        }
        val prepare = onMeshPrepared
        val dense = if (area && prepare != null && candidates.size >= 96) ArrayList<Stroke>() else null
        for (item in candidates) {
            if (!EraseRule.erasable(item) || skip(item)) continue
            if (item !is Stroke || item.cuts.isNotEmpty()) {
                special = true
                continue
            }
            if (dense != null) dense.add(item)
            else item.erasedBy(sweep, area)?.let { applyCut(item, it) }
        }
        if (dense != null) {
            if (dense.size >= 96 && dense.all { it.finished }) {
                denseGesture = true
                DenseErase.cut(dense, sweep, checkNotNull(prepare), ::applyCut)
            } else {
                for (item in dense) item.erasedBy(sweep, area)?.let { applyCut(item, it) }
            }
        }
        if (!batch.isNullOrEmpty()) {
            val order = initialOrder ?: positions.also { initialOrder = it }
            for (cut in batch) inherit(cut.original, cut.fragments)
            if (batch.size >= 16 && doc.applySplits(batch, undo = false)) {
                for (cut in batch) record(cut.original, order[cut.original] ?: cut.at, cut.fragments)
            } else {
                for (cut in batch) {
                    replace(cut.original, cut.fragments, cut.at + shift)
                    shift += cut.fragments.size - 1
                }
            }
        }
        // Formas, conectores, cinta y trazos con máscara conservan sus reglas de recorte.
        if (special) for (point in points) {
            eraseCircle(point.x, point.y, radius, area) {
                (it !is Stroke || it.cuts.isNotEmpty()) && !skip(it)
            }
        }
    }

    private fun eraseCircle(cx: Double, cy: Double, radius: Double, area: Boolean, accept: (CanvasItem) -> Boolean): Rect? {
        val box = Rect(cx - radius, cy - radius, radius * 2, radius * 2)
        var dirty: Rect? = null
        for (item in doc.itemsIn(box)) {
            if (!EraseRule.erasable(item) || !accept(item)) continue
            if (EraseRule.takesFill(item, cx, cy, radius)) {
                val shape = item as ShapeItem
                unfilled.add(RefillShapes.Entry(shape, shape.fillRgba, null))
                shape.fillRgba = null
                doc.itemsChanged(listOf(shape))
                dirty = dirty?.union(shape.paintBounds()) ?: shape.paintBounds()
                continue
            }
            val whole = EraseRule.whole(item)
            val fragments: List<CanvasItem> = if (area && !whole) {
                when (item) {
                    is Stroke -> item.erasedBy(cx, cy, radius) ?: continue
                    // A cut shape's label stays behind as drawn text.
                    is ShapeItem -> item.erasedBy(cx, cy, radius)?.let { it + listOfNotNull(item.labelAsGlyphs()) } ?: continue
                    is ConnectorItem -> item.erasedBy(cx, cy, radius)?.let { it + listOfNotNull(item.labelAsGlyphs()) } ?: continue
                    else -> continue
                }
            } else {
                if (!EraseRule.takes(item, cx, cy, radius)) continue
                emptyList()
            }
            val touched = item.paintBounds()
            replace(item, fragments, doc.indexOfRef(item))
            dirty = dirty?.union(touched) ?: touched
        }
        return dirty
    }

    private fun inherit(item: CanvasItem, fragments: List<CanvasItem>) {
        for (f in fragments) {
            f.sync = item.sync
            f.group = item.group
        }
    }

    private fun replace(item: CanvasItem, fragments: List<CanvasItem>, at: Int) {
        inherit(item, fragments)
        val order = initialOrder ?: doc.positions().also { initialOrder = it }
        check(doc.replaceAt(at, item, fragments) >= 0)
        record(item, order[item] ?: at, fragments)
    }

    /**
     * The single undoable edit for the whole drag, or null when it took nothing. A fill comes off
     * before any cut, as it did in the drag, so undo puts it back on a shape that is on the canvas.
     */
    fun buildCommand(): Command? {
        val parts = ArrayList<Command>(2)
        if (unfilled.isNotEmpty()) parts += OnCanvas(doc, RefillShapes(unfilled.toList()), unfilled.map { it.shape })
        if (entries.isNotEmpty()) {
            // Al deshacer se restauran primero las posiciones inferiores.
            val splits = entries.sortedByDescending { it.at }.map {
                SplitCanvasItems.Split(it.at, it.original, it.fragments.toList())
            }
            parts += SplitCanvasItems(doc, splits)
        }
        return when (parts.size) {
            0 -> null
            1 -> parts[0]
            else -> CompositeCommand(parts)
        }
    }

    /** Fold this cut into the entry for whichever item it ultimately came from. */
    private fun record(item: CanvasItem, at: Int, fragments: List<CanvasItem>) {
        val original = originOf[item]
        val entry = original?.let { byOriginal[it] }
        if (entry == null) {
            // First contact: this item is itself the original, so the slot recorded is its own.
            val fresh = Entry(at, item, fragments.toMutableList())
            entries.add(fresh)
            byOriginal[item] = fresh
            for (fragment in fragments) originOf[fragment] = item
            return
        }
        // A fragment cut again: swap it for its own fragments inside the entry, in place, so the
        // entry always describes the original's net result rather than a chain of intermediates.
        val slot = entry.fragments.indexOfFirst { it === item }
        if (slot >= 0) {
            entry.fragments.removeAt(slot)
            entry.fragments.addAll(slot, fragments)
        }
        originOf.remove(item)
        for (fragment in fragments) originOf[fragment] = entry.original
    }
}
