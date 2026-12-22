package com.atlasnotes.gl

import com.atlasnotes.core.model.ImageData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Una imagen que no se pudo leer vuelve a intentarse, sin repetirlo en cada fotograma. */
class TextureRetryTest {
    private var now = 0L
    private var decodes = 0
    private val image = ImageData(File("no-existe.png"), 10, 10)
    private val cache = TextureCache(clock = { now }).also { it.onContextCreated(1) }

    private fun frame(): Boolean {
        val changed = cache.uploadPending()
        assertEquals(0, cache.textureFor(image, 100) { decodes++; it.run() })
        return changed
    }

    @Test fun aFailedImageIsTriedAgainAfterAWait() {
        frame()
        assertEquals(1, decodes)
        repeat(20) { frame() }
        assertEquals(1, decodes)
        now += 1_000
        assertTrue(frame()) // avisa para repintar las teselas donde faltaba
        assertEquals(2, decodes)
        assertFalse(frame())
    }

    @Test fun eachFailureWaitsLongerUpToALimit() {
        frame()
        repeat(12) { now += 30_000; frame() }
        assertEquals(13, decodes)
        frame()
        now += 29_000
        frame()
        assertEquals(13, decodes)
    }

    @Test fun aNewContextStartsClean() {
        frame()
        cache.onContextCreated(2)
        frame()
        assertEquals(2, decodes)
    }
}
