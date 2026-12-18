package com.atlasnotes.ui

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.shapes.ShapeKind
import kotlin.math.abs

/**
 * AtlasNotes: the canvas's sticky notes and tables. Both are the rectangles with a typed label the
 * canvas already draws, saves and undoes, so no file changes: a sticky is one filled yellow, a table
 * a group of them set as a grid. Their outline's opacity is what tells them from a drawn rectangle.
 */
object CanvasCards {

    // Opacities no picker offers, so a drawn rectangle is never taken for a card.
    private const val STICKY_EDGE_ALPHA = 41
    private const val CELL_EDGE_ALPHA = 253

    private val STICKY_FILL = Rgba(255, 241, 150, 255)
    private val STICKY_EDGE = Rgba(33, 33, 36, STICKY_EDGE_ALPHA)

    /** A cell's side may stray this much, in content px, before its grid stops being one. */
    private const val SLACK = 0.5

    fun isSticky(item: CanvasItem) = isRectWithAlpha(item, STICKY_EDGE_ALPHA)

    fun isCell(item: CanvasItem) = isRectWithAlpha(item, CELL_EDGE_ALPHA)

    /** What ink written on it belongs to and the eraser leaves alone. */
    fun isCard(item: CanvasItem) = isSticky(item) || isCell(item)

    private fun isRectWithAlpha(item: CanvasItem, alpha: Int) =
        item is ShapeItem && item.shape == ShapeKind.RECTANGLE && item.strokeRgba.a == alpha

    fun sticky(centre: Pt, side: Double): ShapeItem {
        val h = side / 2.0
        return ShapeItem(
            ShapeKind.RECTANGLE, Pt(centre.x - h, centre.y - h), Pt(centre.x + h, centre.y + h),
            strokeRgba = STICKY_EDGE, strokeWidth = side / 180.0, fillRgba = STICKY_FILL,
        )
    }

    fun table(centre: Pt, rows: Int, cols: Int, cellW: Double, cellH: Double, paper: Rgba, group: Int): List<ShapeItem> {
        val left = centre.x - cols * cellW / 2.0
        val top = centre.y - rows * cellH / 2.0
        val edge = (if (paper.luminance() > 0.5) Rgba(40, 44, 52) else Rgba(214, 218, 226)).withAlpha(CELL_EDGE_ALPHA)
        return List(rows * cols) { i ->
            val x = left + (i % cols) * cellW
            val y = top + (i / cols) * cellH
            ShapeItem(ShapeKind.RECTANGLE, Pt(x, y), Pt(x + cellW, y + cellH), strokeRgba = edge, strokeWidth = cellH / 32.0)
                .also { it.group = group }
        }
    }

    /** The cells of [items] as rows of equal length, top to bottom and left to right; null unless they are one whole upright grid. */
    fun gridOf(items: List<CanvasItem>): List<List<ShapeItem>>? {
        val cells = items.filter(::isCell).map { it as ShapeItem }
        if (cells.isEmpty() || cells.any { it.rotation != 0.0 || it.group == null || it.group != cells[0].group }) return null
        val rows = ArrayList<MutableList<ShapeItem>>()
        for (c in cells.sortedBy { it.box.top }) {
            if (rows.isEmpty() || abs(rows.last()[0].box.top - c.box.top) > SLACK) rows.add(mutableListOf(c)) else rows.last().add(c)
        }
        rows.forEach { r -> r.sortBy { it.box.left } }
        val first = rows[0]
        val whole = rows.all { r ->
            r.size == first.size && r.indices.all { abs(r[it].box.left - first[it].box.left) <= SLACK && abs(r[it].box.w - first[it].box.w) <= SLACK }
        }
        return rows.takeIf { whole }
    }

    /** A new last row for [grid], blank, as tall as the one above it. */
    fun rowAfter(grid: List<List<ShapeItem>>): List<ShapeItem> = grid.last().map { blankBeside(it, 0.0, it.box.h) }

    /** A new last column for [grid], blank, as wide as the one before it. */
    fun columnAfter(grid: List<List<ShapeItem>>): List<ShapeItem> = grid.map { r -> r.last().let { blankBeside(it, it.box.w, 0.0) } }

    private fun blankBeside(c: ShapeItem, dx: Double, dy: Double) = ShapeItem(
        c.shape, Pt(c.box.left + dx, c.box.top + dy), Pt(c.box.right + dx, c.box.bottom + dy),
        strokeRgba = c.strokeRgba, strokeWidth = c.strokeWidth, fillRgba = c.fillRgba,
    ).also { it.group = c.group }

    /** The topmost card of [under] that [ink] lies wholly on, which it then moves with; a table counts as one card. */
    fun cardFor(ink: Rect, under: List<CanvasItem>): ShapeItem? {
        val centre = under.lastOrNull { isCard(it) && !it.locked && it.bounds().contains(ink.center) } as? ShapeItem ?: return null
        val whole = if (isCell(centre) && centre.group != null) under.filter { isCell(it) && it.group == centre.group } else listOf(centre)
        val area = whole.map { it.bounds() }.reduce { a, b -> a.union(b) }
        return centre.takeIf { ink.left >= area.left && ink.top >= area.top && ink.right <= area.right && ink.bottom <= area.bottom }
    }
}

/** What the selection bar can do to a table on the canvas. */
enum class TableEdit { ADD_ROW, ADD_COLUMN, REMOVE_ROW, REMOVE_COLUMN }
