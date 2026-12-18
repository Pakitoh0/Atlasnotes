package com.atlasnotes.platform

import android.graphics.Bitmap
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.Rgba
import java.io.BufferedOutputStream
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Flattens an infinite canvas into one PNG or JPEG, the raster sibling of [CanvasPdfExporter]: the
 * same items, the same area (content plus margin, not the infinite plane) and the same ruling, drawn
 * on the CPU through [AndroidRasterSurface] rather than read back from the GL view, so the result
 * does not depend on what was on screen or at what zoom.
 *
 * The paper is always painted, so a PNG is opaque like the board it shows.
 */
object CanvasImageExporter {

    enum class Format(val mime: String, val extension: String, internal val codec: Bitmap.CompressFormat) {
        PNG("image/png", "png", Bitmap.CompressFormat.PNG),
        JPEG("image/jpeg", "jpg", Bitmap.CompressFormat.JPEG),
    }

    /** Output pixels per content pixel when the board is small enough: sharp on a tablet screen. */
    private const val PREFERRED_SCALE = 2.0

    /** Caps that keep one ARGB bitmap well inside the heap (24 MP ≈ 96 MB). */
    private const val MAX_SIDE = 8192.0
    private const val MAX_PIXELS = 24_000_000.0

    private const val JPEG_QUALITY = 92

    /** Output pixels per content pixel for a [w] × [h] area: [PREFERRED_SCALE], shrunk to the caps. */
    internal fun scaleFor(w: Double, h: Double): Double {
        if (w <= 0.0 || h <= 0.0) return PREFERRED_SCALE
        return minOf(PREFERRED_SCALE, MAX_SIDE / w, MAX_SIDE / h, sqrt(MAX_PIXELS / (w * h)))
    }

    /** [onProgress] counts items as [CanvasPdfExporter.export] does; [isCancelled] is polled per item. */
    fun export(
        doc: InfiniteDocument,
        out: OutputStream,
        paperColor: Rgba,
        format: Format,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) {
        val items = CanvasPdfExporter.exportItems(doc)
        val layout = CanvasPdfExporter.layoutOf(doc, items)
        val cover = layout.cover
        val res = scaleFor(cover.w, cover.h)
        val w = ceil(cover.w * res).toInt().coerceIn(1, MAX_SIDE.toInt())
        val h = ceil(cover.h * res).toInt().coerceIn(1, MAX_SIDE.toInt())
        onProgress(0, items.size)
        val surface = AndroidRasterSurface.create(w, h)
        try {
            surface.fill(paperColor.copy(a = 255))
            val r = surface.renderer()
            r.scale(res, res)
            r.translate(-cover.left, -cover.top) // content (left, top) -> pixel (0, 0)
            CanvasPdfExporter.paintRuling(doc, r, layout)
            items.forEachIndexed { index, item ->
                if (isCancelled()) return
                item.paint(r)
                PdfItemRaster.releaseInkGeometry(item)
                onProgress(index + 1, items.size)
            }
            if (isCancelled()) return
            val sink = BufferedOutputStream(out, 1 shl 16)
            check(surface.bitmap.compress(format.codec, if (format == Format.JPEG) JPEG_QUALITY else 100, sink)) { "encode failed" }
            sink.flush()
        } finally {
            surface.recycle()
        }
    }
}
