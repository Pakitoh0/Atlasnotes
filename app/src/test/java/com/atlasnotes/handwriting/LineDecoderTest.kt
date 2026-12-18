package com.atlasnotes.handwriting

import java.nio.FloatBuffer
import org.junit.Assert.*
import org.junit.Test

class LineDecoderTest {
    private val chars = listOf("", "ñ", "a", " ")
    private fun read(vararg ids: Int) = LineDecoder.decode(
        FloatBuffer.wrap(FloatArray(ids.size * chars.size) { if (ids[it / chars.size] == it % chars.size) 1f else 0f }), chars,
    )

    @Test fun repeatedLettersAndSpaces() = assertEquals(listOf("aña aa"), read(2, 2, 1, 2, 3, 3, 2, 0, 2))
    @Test fun blankSelection() = assertTrue(read(0, 0, 0).isEmpty())
    @Test fun orderedAlternatives() {
        assertEquals(listOf("a", "ñ"), LineDecoder.decode(FloatBuffer.wrap(floatArrayOf(0f, .3f, .7f, 0f)), chars))
    }
    @Test fun invalidImportKeepsPreviousFile() {
        val file = java.io.File.createTempFile("test-model", ".onnx")
        try {
            file.writeText("previous")
            assertThrows(IllegalArgumentException::class.java) { HandwritingModel(file).install("bad".byteInputStream()) }
            assertEquals("previous", file.readText())
        } finally { file.delete() }
    }
}
