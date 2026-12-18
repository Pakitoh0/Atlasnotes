package com.atlasnotes.formula

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The picture TexTeller reads, made the way its own `texteller/utils/image.py` makes it: the ink
 * trimmed to its bounds against the corners' colour, in grey, scaled so the short side is 447 px
 * unless that takes the long side past 448, normalised, and padded with zeros to 448 × 448.
 * The model was trained with bicubic scaling; bilinear read the same on the spike's 38 formulas.
 */
object FormulaInput {
    const val SIZE = 448
    private const val MEAN = 0.9545467f
    private const val STD = 0.15394445f
    private const val TRIM_THRESHOLD = 15

    /** [argb] is [w] × [h] pixels, row by row. Returns [SIZE]² floats, row by row. */
    fun tensor(argb: IntArray, w: Int, h: Int): FloatArray {
        require(argb.size == w * h && w > 0 && h > 0)
        val bg = background(argb, w, h)
        var left = w; var top = h; var right = -1; var bottom = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (differs(argb[y * w + x], bg)) {
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
            }
        }
        if (right < 0) { left = 0; top = 0; right = w - 1; bottom = h - 1 } // blank: keep it all
        val cw = right - left + 1
        val ch = bottom - top + 1
        val grey = FloatArray(cw * ch) { i -> luma(argb[(top + i / cw) * w + left + i % cw]) }

        var scale = (SIZE - 1).toFloat() / min(cw, ch)
        if (max(cw, ch) * scale > SIZE) scale = SIZE.toFloat() / max(cw, ch)
        val nw = (cw * scale).roundToInt().coerceIn(1, SIZE)
        val nh = (ch * scale).roundToInt().coerceIn(1, SIZE)

        val out = FloatArray(SIZE * SIZE) // zero is the padding, as v2.functional.pad leaves it
        for (y in 0 until nh) {
            val sy = ((y + 0.5f) * ch / nh - 0.5f).coerceIn(0f, (ch - 1).toFloat())
            val y0 = sy.toInt(); val y1 = min(y0 + 1, ch - 1); val fy = sy - y0
            for (x in 0 until nw) {
                val sx = ((x + 0.5f) * cw / nw - 0.5f).coerceIn(0f, (cw - 1).toFloat())
                val x0 = sx.toInt(); val x1 = min(x0 + 1, cw - 1); val fx = sx - x0
                val top0 = grey[y0 * cw + x0] * (1 - fx) + grey[y0 * cw + x1] * fx
                val bot0 = grey[y1 * cw + x0] * (1 - fx) + grey[y1 * cw + x1] * fx
                val v = top0 * (1 - fy) + bot0 * fy
                out[y * SIZE + x] = (v - MEAN) / STD
            }
        }
        return out
    }

    /** The most common of the four corners, as the reference picks the paper's colour. */
    private fun background(p: IntArray, w: Int, h: Int): Int {
        val corners = listOf(p[0], p[w - 1], p[(h - 1) * w], p[h * w - 1]).map { it or 0xFF000000.toInt() }
        return corners.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
    }

    private fun differs(c: Int, bg: Int): Boolean {
        // The reference thresholds the grey of the per-channel difference; the largest channel is as strict.
        val dr = abs((c shr 16 and 0xFF) - (bg shr 16 and 0xFF))
        val dg = abs((c shr 8 and 0xFF) - (bg shr 8 and 0xFF))
        val db = abs((c and 0xFF) - (bg and 0xFF))
        return max(dr, max(dg, db)) > TRIM_THRESHOLD
    }

    /** Grey in 0..1 with the weights torchvision's Grayscale uses. */
    private fun luma(c: Int): Float =
        (0.299f * (c shr 16 and 0xFF) + 0.587f * (c shr 8 and 0xFF) + 0.114f * (c and 0xFF)) / 255f
}
