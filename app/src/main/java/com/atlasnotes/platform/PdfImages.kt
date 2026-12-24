package com.atlasnotes.platform

import android.graphics.Bitmap
import android.graphics.Color
import com.atlasnotes.core.model.PdfKey
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns a note's exported PDF into images, one per page, by rendering each page with PDFium.
 *
 * Going through the PDF rather than the note's own painters means a page looks exactly as it does
 * in the PDF export (imported PDF page, paper, ruling, ink, text) without a second render path to
 * keep in step. One page is written as the image itself; several go into a ZIP, `stem-p01.png`...
 */
object PdfImages {

    /** Print-grade but not huge: an A4 page at 200 dpi is about 1650 × 2340 px. */
    private const val DPI = 200.0
    private const val MAX_SIDE = 4096.0
    private const val JPEG_QUALITY = 92

    /** Pixel size of a [wPt] × [hPt] page: [DPI], shrunk so the longer side stays within [MAX_SIDE]. */
    internal fun pixelsFor(wPt: Float, hPt: Float): Pair<Int, Int> {
        val scale = minOf(DPI / 72.0, MAX_SIDE / max(wPt, hPt).coerceAtLeast(1f))
        return (wPt * scale).roundToInt().coerceAtLeast(1) to (hPt * scale).roundToInt().coerceAtLeast(1)
    }

    /** True when [file] starts like a ZIP, which is what [write] made of a document of several pages. */
    fun isZip(file: File): Boolean = file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }

    /**
     * Writes [pdf]'s pages to [out] as [format]. [onProgress] counts pages; [isCancelled] is polled
     * between them. Throws when the PDF does not open or a page does not render, so a failed export
     * is never mistaken for a finished one. The files are numbered from [firstPage], an index.
     */
    fun write(
        pdf: File,
        out: OutputStream,
        format: CanvasImageExporter.Format,
        stem: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        firstPage: Int = 0,
    ) {
        PdfiumDocument.open(pdf).use { doc ->
            val count = doc.pageCount
            check(count > 0) { "PDF did not open: ${doc.error}" }
            val sizes = checkNotNull(doc.pageSizes(priority = PdfPriority.INTERACTIVE)) { "no page sizes" }
            onProgress(0, count)
            val sink = BufferedOutputStream(out, 1 shl 16)
            if (count == 1) {
                encodePage(doc, 0, sizes, format, sink)
                onProgress(1, 1)
            } else {
                val zip = ZipOutputStream(sink)
                for (i in 0 until count) {
                    if (isCancelled()) return
                    zip.putNextEntry(ZipEntry("%s-p%02d.%s".format(stem, firstPage + i + 1, format.extension)))
                    encodePage(doc, i, sizes, format, zip)
                    zip.closeEntry()
                    onProgress(i + 1, count)
                }
                zip.finish()
            }
            sink.flush()
        }
    }

    private fun encodePage(doc: PdfiumDocument, index: Int, sizes: FloatArray, format: CanvasImageExporter.Format, out: OutputStream) {
        val (w, h) = pixelsFor(sizes[2 * index], sizes[2 * index + 1])
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            bmp.eraseColor(Color.WHITE)
            check(doc.render(PdfKey.of(index, 0), bmp, w, h, 0, 0, PdfPriority.INTERACTIVE)) { "page ${index + 1} did not render" }
            check(bmp.compress(format.codec, if (format == CanvasImageExporter.Format.JPEG) JPEG_QUALITY else 100, out)) { "encode failed" }
        } finally {
            bmp.recycle()
        }
    }
}
