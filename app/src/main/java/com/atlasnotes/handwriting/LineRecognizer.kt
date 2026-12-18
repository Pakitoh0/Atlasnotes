package com.atlasnotes.handwriting

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import com.atlasnotes.formula.FormulaRecognizer
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/** PP-OCRv5 latino reconoce una línea rasterizada. No necesita idioma ni conexión. */
internal object LineRecognizer {
    @Synchronized
    fun read(model: HandwritingModel, bitmap: Bitmap, dark: Boolean, cancelled: () -> Boolean): List<String> {
        if (cancelled()) return emptyList()
        val width = (bitmap.width * 40.0 / bitmap.height).roundToInt().coerceIn(1, 1528)
        val stride = maxOf(320, width + 8)
        val scaled = createBitmap(width + 8, 48)
        val pixels = IntArray(scaled.width * 48)
        try {
            val canvas = Canvas(scaled)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(bitmap, null, RectF(4f, 4f, width + 4f, 44f), Paint(Paint.FILTER_BITMAP_FLAG))
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, 48)
        } finally {
            scaled.recycle()
        }
        val data = FloatArray(3 * 48 * stride)
        for (i in pixels.indices) {
            val p = if (dark) pixels[i] xor 0xffffff else pixels[i]
            val value = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 127500f - 1f
            val offset = i / (width + 8) * stride + i % (width + 8)
            for (c in 0..2) data[c * 48 * stride + offset] = value
        }
        val env = FormulaRecognizer.environment
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            env.createSession(model.file.path, options).use { session ->
                if (cancelled()) return emptyList()
                val keys = session.metadata.customMetadata.getValue("character").trimEnd('\n').split('\n')
                val alphabet = listOf("") + keys + " "
                val shape = longArrayOf(1, 3, 48, stride.toLong())
                OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { tensor ->
                    session.run(mapOf(session.inputNames.single() to tensor)).use { output ->
                        if (cancelled()) return emptyList()
                        val result = output[0] as OnnxTensor
                        check(result.info.shape.last() == alphabet.size.toLong())
                        return LineDecoder.decode(result.floatBuffer, alphabet)
                    }
                }
            }
        }
    }
}
