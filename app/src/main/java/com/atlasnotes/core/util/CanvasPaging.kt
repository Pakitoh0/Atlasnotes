package com.atlasnotes.core.util

import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.Orientation
import com.atlasnotes.core.model.PageSize
import kotlin.math.ceil

/**
 * How a board's content is cut into A4 pages for a paged PDF export.
 *
 * Pages tile the content at the same 1:1 size the one-page export uses (one point per content pixel
 * at the document dpi), in the orientation that needs fewer pages. A board too big for [maxPages]
 * at that size shrinks uniformly until it fits, rather than producing thousands of pages.
 * Pure, so the arithmetic is testable without a PDF writer.
 */
object CanvasPaging {

    const val MAX_PAGES = 200

    /** [pages] are content-space rects, row by row; [scale] is points per content pixel. */
    data class Paging(val pages: List<Rect>, val orientation: Orientation, val scale: Double)

    fun of(cover: Rect, dpi: Int, maxPages: Int = MAX_PAGES): Paging {
        val safeDpi = if (dpi > 0) dpi else PageSize.DEFAULT_DPI
        val portrait = PageSize.A4.pixels(Orientation.PORTRAIT, safeDpi)
        val landscape = PageSize.A4.pixels(Orientation.LANDSCAPE, safeDpi)
        var shrink = 1.0
        while (true) {
            val p = count(cover, portrait.first * shrink, portrait.second * shrink)
            val l = count(cover, landscape.first * shrink, landscape.second * shrink)
            val (orientation, size) = if (l < p) Orientation.LANDSCAPE to landscape else Orientation.PORTRAIT to portrait
            if (minOf(p, l) <= maxPages) {
                val pw = size.first * shrink
                val ph = size.second * shrink
                return Paging(tiles(cover, pw, ph), orientation, 72.0 / safeDpi / shrink)
            }
            shrink *= 1.25
        }
    }

    private fun cols(span: Double, page: Double) = ceil(span / page - 1e-9).toInt().coerceAtLeast(1)

    private fun count(cover: Rect, pw: Double, ph: Double): Long =
        cols(cover.w, pw).toLong() * cols(cover.h, ph).toLong()

    private fun tiles(cover: Rect, pw: Double, ph: Double): List<Rect> {
        val nx = cols(cover.w, pw)
        val ny = cols(cover.h, ph)
        return List(nx * ny) { i -> Rect(cover.left + (i % nx) * pw, cover.top + (i / nx) * ph, pw, ph) }
    }
}
