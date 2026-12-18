package com.atlasnotes.core.util

import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.Orientation
import com.atlasnotes.core.model.PageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasPagingTest {

    private val dpi = 150
    private val a4 = PageSize.A4.pixels(Orientation.PORTRAIT, dpi) // (w, h) in content px

    private fun coversAll(cover: Rect, pages: List<Rect>) {
        assertEquals(cover.left, pages.minOf { it.left }, 1e-6)
        assertEquals(cover.top, pages.minOf { it.top }, 1e-6)
        assertTrue(pages.maxOf { it.right } >= cover.right - 1e-6)
        assertTrue(pages.maxOf { it.bottom } >= cover.bottom - 1e-6)
    }

    @Test fun smallDrawingIsOnePortraitPageAtOneToOne() {
        val cover = Rect(100.0, 200.0, 300.0, 400.0)
        val p = CanvasPaging.of(cover, dpi)
        assertEquals(1, p.pages.size)
        assertEquals(Orientation.PORTRAIT, p.orientation)
        assertEquals(72.0 / dpi, p.scale, 1e-9)
        assertEquals(cover.left, p.pages[0].left, 1e-9)
        assertEquals(a4.first, p.pages[0].w, 1e-9)
    }

    @Test fun exactFitDoesNotSpillOntoASecondPage() {
        val cover = Rect(0.0, 0.0, a4.first, a4.second)
        assertEquals(1, CanvasPaging.of(cover, dpi).pages.size)
    }

    @Test fun wideDrawingPicksLandscapeWhenItNeedsFewerPages() {
        val cover = Rect(0.0, 0.0, a4.second * 2, a4.first) // two landscape pages, three portrait
        val p = CanvasPaging.of(cover, dpi)
        assertEquals(Orientation.LANDSCAPE, p.orientation)
        assertEquals(2, p.pages.size)
        coversAll(cover, p.pages)
    }

    @Test fun pagesGoRowByRowAndTileWithoutGaps() {
        val cover = Rect(-50.0, -70.0, a4.first * 2.5, a4.second * 1.5)
        val p = CanvasPaging.of(cover, dpi)
        assertEquals(6, p.pages.size) // 3 columns × 2 rows, portrait
        assertEquals(p.pages[0].right, p.pages[1].left, 1e-9)
        assertEquals(p.pages[0].bottom, p.pages[3].top, 1e-9)
        coversAll(cover, p.pages)
    }

    @Test fun hugeDrawingShrinksToStayUnderThePageCap() {
        val cover = Rect(0.0, 0.0, a4.first * 100, a4.second * 100)
        val p = CanvasPaging.of(cover, dpi, maxPages = 50)
        assertTrue(p.pages.size <= 50)
        assertTrue(p.scale < 72.0 / dpi)
        coversAll(cover, p.pages)
        // The page keeps A4's proportions whatever the shrink.
        assertEquals(a4.second / a4.first, p.pages[0].h / p.pages[0].w, 1e-9)
    }

    @Test fun badDpiFallsBackToTheDefault() {
        val p = CanvasPaging.of(Rect(0.0, 0.0, 10.0, 10.0), 0)
        assertEquals(72.0 / PageSize.DEFAULT_DPI, p.scale, 1e-9)
    }
}
