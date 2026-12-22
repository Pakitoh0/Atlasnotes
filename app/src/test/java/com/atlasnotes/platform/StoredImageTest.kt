package com.atlasnotes.platform

import com.atlasnotes.core.FakeImageCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class StoredImageTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aPictureIsCopiedAndMeasured() {
        val image = StoredImage.copy(tmp.root, FakeImageCodec(), { byteArrayOf(1, 2, 3) }, turnOf = { 90 })
        assertNotNull(image)
        assertArrayEquals(byteArrayOf(1, 2, 3), image!!.file.readBytes())
        assertEquals(90, image.turn)
    }

    @Test fun aFailedReadLeavesNothingBehind() {
        assertNull(StoredImage.copy(tmp.root, FakeImageCodec(), { throw IOException() }))
        assertNull(StoredImage.copy(tmp.root, FakeImageCodec(), { null }))
        assertEquals(0, tmp.root.listFiles()!!.size)
    }
}
