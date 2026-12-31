package com.atlasnotes.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.util.Log
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.BoxStyle
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.pal.FontFace
import com.atlasnotes.core.text.CharStyle
import com.atlasnotes.core.text.HighlightSpan
import com.atlasnotes.core.text.HighlightTheme
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.platform.AndroidRenderer
import com.atlasnotes.platform.AndroidText
import com.atlasnotes.platform.AndroidTextMeasurer
import com.atlasnotes.platform.MathRendering
import java.io.ByteArrayOutputStream

/** La vista previa y la imagen insertada proceden del mismo renderizado. */
internal class FormulaImage(val bitmap: Bitmap, val png: ByteArray, /** One em of its letters, in its own pixels. */ val emPx: Double = EM_PX) {
    /** The picture as a file of its own in [dir], which a note keeps; null when it cannot be written. */
    fun toFile(dir: java.io.File): java.io.File? {
        val file = runCatching { java.io.File.createTempFile("formula", ".png", dir) }.getOrNull() ?: return null
        return file.takeIf { runCatching { it.writeBytes(png) }.isSuccess } ?: null.also { file.delete() }
    }

    companion object {
        /** Code in its colours over the theme's ground, or on nothing when it has none; null when it cannot be drawn. */
        fun code(text: String, spans: List<HighlightSpan>, theme: HighlightTheme, darkPaper: Boolean): FormulaImage? = runCatching {
            val flow = codeFlow(text, spans, theme)
            val ground = theme.background
            flow.defaultColor = if (ground?.let { it.luminance() < 0.5 } ?: darkPaper) TextFlow.DEFAULT_COLOR else Rgba(28, 28, 28)
            val item = TextItem(Pt.ZERO, TextItem.DEFAULT_WIDTH, true, flow, AndroidTextMeasurer())
            ground?.let { item.box = BoxStyle(fill = it, corner = 8.0) }
            val b = item.bounds()
            val scale = minOf(3.0, CODE_MAX_PX / maxOf(b.w, b.h))
            val bitmap = Bitmap.createBitmap((b.w * scale).toInt().coerceAtLeast(1), (b.h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val r = AndroidRenderer(Canvas(bitmap))
            r.scale(scale, scale)
            r.translate(-b.left, -b.top)
            item.paint(r)
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return null
            FormulaImage(bitmap, output.toByteArray(), flow.defaultSizePt * AndroidText.POINTS_TO_PX * scale)
        }.onFailure { Log.w("AtlasNotes", "code picture", it) }.getOrNull()

        private const val CODE_MAX_PX = 4096.0

        /** One em of a [render]ed picture, in its own pixels: 40 points at the exporter's three times. */
        const val EM_PX = 40.0 * 150.0 / 72.0 * 3.0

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

/**
 * The picture of [latex] to stand where [old] shows in [rect]: the same size of letters, the same ink and the same top left
 * corner as turned by [angle]. Null when it cannot be set or kept.
 */
internal fun formulaPicture(latex: String, old: com.atlasnotes.core.model.ImageData, part: Rect?, rect: Rect, angle: Double, dir: java.io.File): Pair<com.atlasnotes.core.model.ImageData, Rect>? {
    val ink = runCatching { inkOf(old.file) }.getOrNull() ?: return null
    val image = runCatching { FormulaImage.render(latex, false, ink) }.getOrNull() ?: return null
    val file = image.toFile(dir) ?: return null
    val (w, h) = image.bitmap.width to image.bitmap.height
    return com.atlasnotes.core.model.ImageData(file, w, h) to refit(rect, rect.w / (old.width * (part?.w ?: 1.0)), rect.h / (old.height * (part?.h ?: 1.0)), w, h, angle)
}

/** Where a picture of [w] by [h] pixels goes to keep the top left corner of [rect], turned by [angle] about its centre as each is. */
internal fun refit(rect: Rect, scaleX: Double, scaleY: Double, w: Int, h: Int, angle: Double): Rect {
    val nw = w * scaleX
    val nh = h * scaleY
    val dx = (nw - rect.w) / 2
    val dy = (nh - rect.h) / 2
    val cx = rect.centerX + dx * kotlin.math.cos(angle) - dy * kotlin.math.sin(angle)
    val cy = rect.centerY + dx * kotlin.math.sin(angle) + dy * kotlin.math.cos(angle)
    return Rect(cx - nw / 2, cy - nh / 2, nw, nh)
}

/** The colour a formula's picture is drawn in: that of its most opaque pixel. */
private fun inkOf(file: java.io.File): Rgba? {
    val b = android.graphics.BitmapFactory.decodeFile(file.path) ?: return null
    val row = IntArray(b.width)
    var best = 0
    for (y in 0 until b.height) {
        b.getPixels(row, 0, b.width, 0, y, b.width, 1)
        for (p in row) if (p ushr 24 > best ushr 24) best = p
        if (best ushr 24 == 255) break
    }
    b.recycle()
    return Rgba(best shr 16 and 255, best shr 8 and 255, best and 255)
}

/** The points at which a formula whose box is [box] at [usual] points comes out as large as its [ink], within reading sizes and the page. */
internal fun formulaPoints(ink: Rect, box: Rect, usual: Double, page: Rect): Double {
    val fit = usual * minOf(ink.w / box.w, ink.h / box.h)
    return fit.coerceIn(8.0, 48.0).coerceAtMost(usual * page.w / box.w)
}

/** Where the top left of [box] goes: over the [ink] it replaces, or else under it, above it when the [page] ends there. */
internal fun formulaSpot(ink: Rect, box: Rect, page: Rect, replace: Boolean, gap: Double): Pt {
    val y = when {
        replace -> ink.centerY - box.h / 2
        ink.bottom + gap + box.h <= page.bottom -> ink.bottom + gap
        else -> ink.top - gap - box.h
    }
    val x = if (replace) ink.centerX - box.w / 2 else ink.left
    return Pt(x.coerceIn(page.left, maxOf(page.left, page.right - box.w)), y.coerceIn(page.top, maxOf(page.top, page.bottom - box.h)))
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

/** Code letters on a board, on screen: smaller than a formula's, as code runs to many lines. */
internal const val CODE_EM_DP = 16.0

/** [text] as monospaced paragraphs, each letter in the colour [theme] gives its innermost span. */
internal fun codeFlow(text: String, spans: List<HighlightSpan>, theme: HighlightTheme): TextFlow {
    val colors = arrayOfNulls<Rgba>(text.length)
    for (s in spans.sortedByDescending { it.end - it.start }) theme.colorFor(s.capture)?.let { c -> for (k in s.start until minOf(s.end, text.length)) colors[k] = c }
    val flow = TextItem.boxFlow(null, TextItem.DEFAULT_POINT_SIZE, FontFace.MONO)
    var at = 0
    for (line in text.split('\n')) {
        val runs = mutableListOf<Run>()
        for (k in line.indices) {
            val c = colors[at + k]
            if (runs.isNotEmpty() && runs.last().style.color == c) runs.last().text += line[k] else runs += Run(line[k].toString(), CharStyle(color = c))
        }
        flow.paragraphs += Paragraph(runs)
        at += line.length + 1
    }
    return flow
}
