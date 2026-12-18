package com.atlasnotes.gl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasVisibilityTest {
    @Test fun cursorDoesNotInvalidateVisibilityButCameraAndSizeDo() {
        val frame = FrameState.EMPTY.copy(widthPx = 1024, heightPx = 768)
        assertFalse(frame.sameViewport(null))
        assertTrue(frame.sameViewport(frame.copy(cursorVisible = true, cursorX = 12.0)))
        assertFalse(frame.sameViewport(frame.copy(scrollX = 0.01)))
        assertFalse(frame.sameViewport(frame.copy(scrollY = -0.01)))
        assertFalse(frame.sameViewport(frame.copy(zoom = 1.01)))
        assertFalse(frame.sameViewport(frame.copy(widthPx = 1025)))
        assertFalse(frame.sameViewport(frame.copy(heightPx = 767)))
    }

    @Test fun depthRejectsUnknownAlphaAndSubpixelWidths() {
        assertFalse(BufferSlice(0, 4, 0, 6).opaqueAt(100.0))
        val slice = BufferSlice(0, 4, 0, 6, 1.0)
        assertFalse(slice.opaqueAt(0.1))
        assertFalse(slice.opaqueAt(0.5))
        assertTrue(slice.opaqueAt(1.0))
    }
}
