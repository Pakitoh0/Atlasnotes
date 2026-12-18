package com.atlasnotes.handwriting

import java.nio.FloatBuffer
import kotlin.math.ln

/** CTC con un haz pequeño. Los blancos separan letras iguales y no se muestran. */
internal object LineDecoder {
    private data class Path(val text: String, val previous: Int, val score: Double)

    fun decode(scores: FloatBuffer, alphabet: List<String>): List<String> {
        val count = alphabet.size
        require(count > 1 && scores.remaining() % count == 0)
        var beam = listOf(Path("", 0, 0.0))
        val row = FloatArray(count)
        while (scores.hasRemaining()) {
            scores.get(row)
            val best = row.indices.maxBy { row[it] }
            val choices = row.indices.filter { it == best || row[it] >= 0.02f }.sortedByDescending { row[it] }.take(4)
            beam = beam.flatMap { path ->
                choices.map { id ->
                    val text = if (id == 0 || path.previous == id) path.text else path.text + alphabet[id]
                    Path(text, id, path.score + ln(row[id].coerceAtLeast(1e-10f).toDouble()))
                }
            }.sortedByDescending { it.score }.distinctBy { it.text to it.previous }.take(6)
        }
        return beam.map { it.text.trim() }.filter { it.isNotBlank() }.distinct().take(3)
    }
}
