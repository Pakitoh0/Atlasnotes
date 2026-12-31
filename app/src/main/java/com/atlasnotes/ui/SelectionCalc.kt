package com.atlasnotes.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.atlasnotes.R
import com.atlasnotes.core.calc.Calculator
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Labelled
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.formula.FormulaRecognizer
import com.atlasnotes.formula.FormulaRuntime
import kotlin.math.ceil

/**
 * "Calculate" on a selection: works out what is typed there, or the ink once the formula model has read it, and puts the
 * answer beside it as a picture of maths. The ink is never touched; [say] shows what was read, since handwriting can be misread.
 */
internal class SelectionCalc(private val context: Context, private val say: (String, Pair<String, () -> Unit>?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var busy = false

    fun can(items: List<CanvasItem>): Boolean {
        if (busy) return false
        if (items.isNotEmpty() && items.all { it is Stroke }) return FormulaRecognizer.supported && FormulaRecognizer.ModelFiles(context).present
        return typed(items)?.let { Calculator.evaluate(it) } != null
    }

    /** [items] all lie in one space, over [paper] and shown within [visible]. [place] puts the answer in, unless they are gone by then, and says how to take it off. */
    fun run(items: List<CanvasItem>, paper: Rgba, visible: Rect, place: (FormulaImage, latex: String, Rect) -> (() -> Unit)?) {
        if (!can(items)) return
        val strokes = items.filterIsInstance<Stroke>()
        val box = items.map { it.bounds() }.reduce { a, b -> a.union(b) }
        // As tall as the digits: minus signs, dots and fraction bars pull the average down, a whole fraction pulls the box up.
        val digit = if (strokes.isEmpty()) minOf(box.h, TYPED_HEIGHT) else strokes.map { it.bounds().h }.sorted().let { it[it.size * 3 / 4] }
        val dark = paper.luminance() < 0.5
        val source = typed(items)
        val pixels = if (source == null) inkPixels(strokes, paper, dark) else null
        busy = true
        if (pixels != null) say(context.getString(R.string.calc_reading), null)
        Thread({
            var error = R.string.calc_none
            val read = source ?: try {
                pixels?.let { (argb, w, h) -> FormulaRuntime.read(FormulaRecognizer.ModelFiles(context), argb, w, h) { false } }
            } catch (e: OutOfMemoryError) {
                error = R.string.formula_model_no_memory
                null
            } catch (e: Exception) {
                android.util.Log.w("AtlasNotes", "calculation not read", e)
                error = R.string.formula_failed
                null
            }
            val comma = java.text.DecimalFormatSymbols.getInstance(context.resources.configuration.locales[0]).decimalSeparator == ','
            val result = read?.let { Calculator.evaluate(it, comma) }
            val latex = result?.let { (if (read.trimEnd().endsWith("=")) "" else "= ") + latexOf(it.value) }
            val image = latex?.let { runCatching { FormulaImage.render(it, dark, if (dark) BLUE_ON_DARK else BLUE) }.getOrNull() }
            main.post {
                busy = false
                if (image == null) {
                    say(if (read.isNullOrBlank()) context.getString(error) else context.getString(R.string.calc_cannot, Calculator.plain(read)), null)
                    return@post
                }
                val aspect = image.bitmap.width.toDouble() / image.bitmap.height
                val undo = place(image, latex, answerRect(box, digit, visible, aspect)) ?: return@post
                say(context.getString(R.string.calc_done, result.reading, result.value), context.getString(R.string.calc_remove) to undo)
            }
        }, "atlasnotes-calc").start()
    }

    /** What a lone text, card or formula says; null for ink, or for several things at once. */
    private fun typed(items: List<CanvasItem>): String? = when (val one = items.singleOrNull()) {
        is TextItem -> one.content.plain
        is ImageItem -> one.latex
        is Labelled -> one.label?.text
        else -> null
    }?.takeIf { it.length <= MAX_TYPED }

    companion object {
        /** [strokes] alone on [paper], as the formula model wants them: dark on light. */
        internal fun inkPixels(strokes: List<Stroke>, paper: Rgba, dark: Boolean): Triple<IntArray, Int, Int>? {
            val area = strokes.map { it.paintBounds() }.reduce { a, b -> a.union(b) }
            if (area.w <= 0.0 || area.h <= 0.0) return null
            val scale = minOf(2.0, MAX_SIDE / area.w, MAX_SIDE / area.h)
            val w = ceil(area.w * scale).toInt().coerceIn(1, MAX_SIDE.toInt())
            val h = ceil(area.h * scale).toInt().coerceIn(1, MAX_SIDE.toInt())
            val surface = com.atlasnotes.platform.AndroidRasterSurface.create(w, h)
            surface.fill(paper)
            val r = surface.renderer()
            r.scale(scale, scale)
            r.translate(-area.left, -area.top)
            for (s in strokes) s.paint(r)
            val argb = IntArray(w * h).also { surface.bitmap.getPixels(it, 0, w, 0, 0, w, h) }
            surface.bitmap.recycle()
            // The model knows dark ink on light paper.
            if (dark) for (i in argb.indices) argb[i] = argb[i] xor 0x00FFFFFF
            return Triple(argb, w, h)
        }

        private val BLUE = Rgba(0x3C, 0x69, 0xD8)
        private val BLUE_ON_DARK = Rgba(0x9D, 0xB8, 0xFF)
        private const val MAX_SIDE = 1536.0
        private const val MAX_TYPED = 500
        private const val TYPED_HEIGHT = 40.0

        /** [value] as LaTeX that sets a decimal comma tight and a power raised. */
        internal fun latexOf(value: String): String = value.replace('−', '-').replace(",", "{,}")
            .replace(Regex("""·10\^(-?\d+)"""), """ \\cdot 10^{$1}""")
            .replace("$", "\\$").replace(Regex(" ([€£])"), " \\\\text{$1}")

        /** Beside [box] on its middle line and [digit] tall when there is room, else where a formula would go. */
        internal fun answerRect(box: Rect, digit: Double, visible: Rect, aspect: Double): Rect {
            val gap = digit / 3
            val line = Rect(box.left, box.centerY - digit / 2, box.w, digit)
            val beside = box.right + gap + digit * aspect <= visible.right
            return if (beside) formulaRect(line, visible, aspect, gap)
            else Rect(box.left, box.top, box.w, box.h).let {
                val w = minOf(digit * aspect, visible.w)
                val h = w / aspect
                val y = if (it.bottom + gap + h <= visible.bottom) it.bottom + gap else it.top - gap - h
                Rect((it.right - w).coerceIn(visible.left, visible.right - w), y.coerceIn(visible.top, maxOf(visible.top, visible.bottom - h)), w, h)
            }
        }
    }
}
