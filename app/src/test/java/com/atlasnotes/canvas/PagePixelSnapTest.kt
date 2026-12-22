package com.atlasnotes.canvas

import com.atlasnotes.core.FakeSurfaceFactory
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.Document
import com.atlasnotes.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.round
import org.junit.Assert.assertEquals
import org.junit.Test

/** How far a page may sit from where the layout puts it, so that it starts on a whole pixel. */
internal const val WHOLE_PIXEL = 0.5 + 1e-6

/** A page's cached ink is laid down one to one, so the page has to start on a whole pixel or the ink blurs as the pen lifts. */
class PagePixelSnapTest {
    private fun state() = CanvasState(Document.blank(4), FakeSurfaceFactory(), Palette.DEFAULT).apply {
        viewportW = 1320
        viewportH = 2028
        relayout()
        zoom = 1.3717
    }

    private fun offPixel(st: CanvasState): Double {
        val at = st.contentToViewport(Pt(st.pageRects[st.currentPageIndex()].left, st.pageRects[st.currentPageIndex()].top))
        return maxOf(abs(at.x - round(at.x)), abs(at.y - round(at.y)))
    }

    @Test fun thePageBeingReadStartsOnAWholePixel() {
        val st = state()
        for (y in listOf(0.0, 10.37, 1500.5, 3333.77)) {
            st.scrollY = y
            assertEquals("scroll $y", 0.0, offPixel(st), 1e-6)
        }
    }

    @Test fun aPinchFollowsTheFingersBetweenPixels() {
        val st = state().apply { scrollX = 200.0; scrollY = 10.37; zoomingInProgress = true }
        assertEquals(-10.37, st.origin().y, 1e-9)
    }

    @Test fun aPointStillGoesThereAndBack() {
        val st = state().apply { scrollY = 777.77 }
        val p = Pt(123.4, 987.6)
        val back = st.viewportToContent(st.contentToViewport(p))
        assertEquals(p.x, back.x, 1e-9)
        assertEquals(p.y, back.y, 1e-9)
    }
}
