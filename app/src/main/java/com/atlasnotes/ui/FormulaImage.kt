package com.atlasnotes.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.platform.MathRendering
import java.io.ByteArrayOutputStream

/** La vista previa y la imagen insertada proceden del mismo renderizado. */
internal class FormulaImage(val bitmap: Bitmap, val png: ByteArray) {
    /** The picture as a file of its own in [dir], which a note keeps; null when it cannot be written. */
    fun toFile(dir: java.io.File): java.io.File? {
        val file = runCatching { java.io.File.createTempFile("formula", ".png", dir) }.getOrNull() ?: return null
        return file.takeIf { runCatching { it.writeBytes(png) }.isSuccess } ?: null.also { file.delete() }
    }

    companion object {
        fun render(latex: String, darkPaper: Boolean, color: Rgba = if (darkPaper) Rgba(255, 255, 255) else Rgba(0, 0, 0)): FormulaImage? {
            val start = SystemClock.elapsedRealtime()
            val (bitmap, _) = MathRendering.formulaBitmap(latex, 40.0, color, true) ?: return null
            val painted = SystemClock.elapsedRealtime()
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return null
            Log.i("AtlasNotes", "F19 renderMs=${painted - start} pngMs=${SystemClock.elapsedRealtime() - painted}")
            return FormulaImage(bitmap, output.toByteArray())
        }
    }
}

internal fun formulaRect(ink: Rect, visible: Rect, aspect: Double, gap: Double): Rect {
    val h = minOf(ink.h.coerceAtLeast(gap * 3), visible.h * 0.4, visible.w * 0.75 / aspect)
    val w = h * aspect
    val right = ink.right + gap
    val below = ink.bottom + gap
    val x = if (right + w <= visible.right) right else ink.centerX - w / 2
    val y = when {
        right + w <= visible.right -> ink.centerY - h / 2
        below + h <= visible.bottom -> below
        else -> ink.top - gap - h
    }
    return Rect(x.coerceIn(visible.left, visible.right - w), y.coerceIn(visible.top, visible.bottom - h), w, h)
}
