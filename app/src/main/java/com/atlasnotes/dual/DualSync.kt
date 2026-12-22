package com.atlasnotes.dual

import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import java.util.IdentityHashMap

/**
 * What the computer already holds of a board's ink, and what it is missing (protocol v2).
 *
 * Every stroke sent gets an id that is never reused on this connection. Strokes are tracked by
 * **identity** ([CanvasItem] never overrides `equals`): an erase that splits a stroke builds new
 * fragment objects, and undo hands back the very same objects, so both are seen as what they are.
 * A stroke changed in place (moved, restyled, the wet stroke growing) no longer matches its
 * signature and is sent again under a fresh id.
 *
 * Pure Kotlin on purpose, and all of it runs off the UI thread, over a list of strokes copied on
 * it. The strokes themselves may be edited meanwhile: each read takes one consistent state of a
 * stroke, and the edit marks the board changed, so the next cycle sends what this one missed.
 */
internal class DualSync(private val sampleBudget: Int = SAMPLE_BUDGET) {

    /** A stroke the computer must draw: its id, packed colour, width and flat `x0,y0,x1,y1…`. */
    class Added(val id: Long, val argb: Int, val width: Double, val points: DoubleArray)

    /**
     * One cycle's change. The computer applies it as `reset`, then `del`, then `add` (appended on
     * top, in this order), then `order`, the full back-to-front id list, sent only when appending
     * would not already have produced it.
     */
    class Delta(
        val reset: Boolean,
        val add: List<Added>,
        val del: List<Long>,
        val order: List<Long>?,
        /** Strokes left for later cycles so one cycle stays bounded. */
        val pending: Boolean,
    ) {
        val isEmpty: Boolean get() = !reset && add.isEmpty() && del.isEmpty() && order == null
    }

    /**
     * A stroke and the affine `[a, b, c, d, e, f]` that takes its points to the shared space
     * (`x' = a·x + c·y + e`, `y' = b·x + d·y + f`); null keeps them as they are. A note's page
     * sits somewhere in the note's layout, so its ink is placed there.
     */
    class Placed(val stroke: Stroke, val map: DoubleArray? = null)

    private class Entry(val id: Long, val signature: Long)

    private val sent = IdentityHashMap<Stroke, Entry>()
    /** What the computer holds, back to front. */
    private var shown: List<Stroke> = emptyList()
    private var next = 1L
    private var fresh = true

    /** The change from what was sent to [items] (strokes only) with [wet], the ink under the pen, on top. */
    fun diff(items: List<CanvasItem>, wet: Stroke? = null): Delta =
        diffPlaced(items.mapNotNull { (it as? Stroke)?.let(::Placed) }, wet?.let(::Placed))

    /** [diff] for strokes that may each be placed in the shared space by their own map. */
    fun diffPlaced(items: List<Placed>, wet: Placed? = null): Delta {
        val current = ArrayList<Stroke>()
        val present = IdentityHashMap<Stroke, Long>()
        val maps = IdentityHashMap<Stroke, DoubleArray?>()
        fun take(p: Placed) {
            val s = p.stroke
            if (present.containsKey(s)) return
            present[s] = signature(s, p.map)
            maps[s] = p.map
            current.add(s)
        }
        for (item in items) take(item)
        wet?.let(::take)

        val reset = fresh
        if (reset) {
            sent.clear()
            shown = emptyList()
        }
        val del = ArrayList<Long>()
        for (s in shown) {
            val entry = sent[s] ?: continue
            if (present[s] != entry.signature) {
                del.add(entry.id)
                sent.remove(s)
            }
        }
        val add = ArrayList<Added>()
        val added = ArrayList<Stroke>()
        var samples = 0
        var pending = false
        for (s in current) {
            if (sent.containsKey(s)) continue
            if (add.isNotEmpty() && samples + s.sampleCount > sampleBudget) {
                pending = true
                continue
            }
            samples += s.sampleCount
            val id = next++
            // Signed as it is sent, not as it was compared: edited in between and then put back, it would pass for sent.
            val flat = s.positions()
            val argb = s.renderColor.toArgb()
            val width = s.config.baseWidth
            sent[s] = Entry(id, signature(s, maps[s], Stroke.hashOf(flat), width, argb))
            added.add(s)
            add.add(Added(id, argb, width, placed(flat, maps[s])))
        }
        val now = current.filter { sent.containsKey(it) }
        val appended = shown.filter { sent.containsKey(it) } + added
        var order: List<Long>? = null
        if (!sameIdentities(now, appended)) {
            order = now.map { sent.getValue(it).id }
            if (orderLength(order) > ORDER_LIMIT) {
                // Too long for a frame: rebuilding the computer's board puts it in order by itself.
                fresh = true
                return diffPlaced(items, wet)
            }
        }
        shown = now
        fresh = false
        return Delta(reset, add, del, order, pending)
    }

    companion object {
        /** No frame may carry more JSON than this; the transport allows 64 KiB. */
        const val FRAME_LIMIT = 48 * 1024
        /** Samples copied per cycle, so a large board reaches the computer over several cycles. */
        const val SAMPLE_BUDGET = 20_000
        private const val ORDER_LIMIT = FRAME_LIMIT - 1024
        private const val MAX_POINTS = 1024
        private const val MAX_COORD = 1e6
        private const val MAX_TEXT = 2000
        /** The daemon's own cap on a browser width. */
        private const val MAX_WIDTH = 120.0

        /** [out] taken to the shared space by [m], in place. */
        private fun placed(out: DoubleArray, m: DoubleArray?): DoubleArray {
            if (m != null) for (i in out.indices step 2) {
                val x = out[i]
                val y = out[i + 1]
                out[i] = m[0] * x + m[2] * y + m[4]
                out[i + 1] = m[1] * x + m[3] * y + m[5]
            }
            return out
        }

        /** Cheap fingerprint of what the computer draws of [s]: a change means "send it again". */
        private fun signature(
            s: Stroke, map: DoubleArray?, positions: Long = s.positionsHash(), width: Double = s.config.baseWidth, argb: Int = s.renderColor.toArgb(),
        ): Long {
            var h = s.tool.ordinal.toLong()
            fun mix(v: Long) { h = h * 1_000_003L xor v }
            map?.forEach { mix(it.toRawBits()) }
            mix(positions)
            mix(width.toRawBits())
            mix(argb.toLong())
            return h
        }

        private fun sameIdentities(a: List<Stroke>, b: List<Stroke>): Boolean {
            if (a.size != b.size) return false
            for (i in a.indices) if (a[i] !== b[i]) return false
            return true
        }

        private fun orderLength(order: List<Long>): Int = order.sumOf { it.toString().length + 1 } + 2

        /**
         * [delta] as v2 messages, none over [FRAME_LIMIT] bytes. Each frame carries `add` and `del`
         * (maybe empty), `edit` and `accepted`; `reset` only on the first, `order` only on the last.
         * No change at all is the `{}` the computer ignores.
         */
        fun frames(delta: Delta, edit: Boolean, accepted: Long, force: Boolean = false): List<String> {
            if (delta.isEmpty && !force) return listOf("{}")
            val tail = ",\"edit\":$edit,\"accepted\":$accepted}"
            val frames = ArrayList<Frame>()
            var frame = Frame(delta.reset, tail).also { frames.add(it) }
            fun place(text: String, extra: Int = 0) {
                if (!frame.fits(text.length + extra)) frame = Frame(false, tail).also { frames.add(it) }
            }
            for (id in delta.del) {
                val text = id.toString()
                place(text)
                frame.add(frame.del, text)
            }
            val roomy = FRAME_LIMIT - Frame(true, tail).size - 1
            for (a in delta.add) {
                val text = entry(a, roomy)
                place(text)
                frame.add(frame.add, text)
            }
            delta.order?.let { order ->
                val text = order.joinToString(",", "[", "]")
                place(text, ORDER_KEY.length)
                frame.order = text
                frame.size += ORDER_KEY.length + text.length
            }
            return frames.map { it.render() }
        }

        private const val ORDER_KEY = ",\"order\":"

        private class Frame(val reset: Boolean, val tail: String) {
            val del = ArrayList<String>()
            val add = ArrayList<String>()
            var order: String? = null
            var size = HEAD.length + (if (reset) RESET.length else 0) + DEL.length + ADD.length + 2 + tail.length

            fun fits(n: Int) = size + n + 1 <= FRAME_LIMIT

            fun add(list: ArrayList<String>, text: String) {
                list.add(text)
                size += text.length + 1
            }

            fun render(): String = buildString(size) {
                append(HEAD)
                if (reset) append(RESET)
                append(DEL); del.joinTo(this, ","); append(']')
                append(ADD); add.joinTo(this, ","); append(']')
                order?.let { append(ORDER_KEY).append(it) }
                append(tail)
            }

            companion object {
                const val HEAD = "{\"v\":2"
                const val RESET = ",\"reset\":true"
                const val DEL = ",\"del\":["
                const val ADD = ",\"add\":["
            }
        }

        /** `[id,argb,width,[x0,y0,…]]`, thinned (ends kept) until it fits in [max] bytes. */
        private fun entry(a: Added, max: Int): String {
            val n = a.points.size / 2
            var step = 1
            while (true) {
                val text = buildString {
                    append('[').append(a.id).append(',').append(a.argb).append(',')
                    append(number(a.width)).append(",[")
                    var i = 0
                    while (i < n) {
                        if (i > 0) append(',')
                        append(number(a.points[2 * i])).append(',').append(number(a.points[2 * i + 1]))
                        i = if (i == n - 1) n else minOf(i + step, n - 1)
                    }
                    append("]]")
                }
                if (text.length <= max || step >= n) return text
                step *= 2
            }
        }

        /** Two decimals are far below what the computer can show; JSON has no NaN. */
        private fun number(v: Double): String {
            if (!v.isFinite()) return "0"
            val r = Math.round(v * 100.0) / 100.0
            return if (r == Math.rint(r) && kotlin.math.abs(r) < 1e15) r.toLong().toString() else r.toString()
        }

        /**
         * A stroke drawn on the computer. `tool`, `argb` and `width` are optional; without them it is
         * the v1 stroke exactly: [Tool.PEN], [ToolConfig] defaults and pressure 1.0. A width outside
         * `(0, 120]` falls back to the default. Each point is
         * `[x, y]` or `[x, y, p]` with `p` in 0..1. Anything else is a protocol violation.
         */
        fun remoteStroke(tool: String?, argb: Long?, width: Double?, points: List<DoubleArray>): Stroke {
            require(points.size in 2..MAX_POINTS)
            val kind = when (tool) {
                null, "pen", "marker" -> Tool.PEN
                "highlighter" -> Tool.HIGHLIGHTER
                else -> throw IllegalArgumentException()
            }
            var config = ToolConfig()
            // An unusable width is not trusted: the stroke keeps the default one.
            if (width != null && width.isFinite() && width > 0.0 && width <= MAX_WIDTH) {
                config = config.copy(baseWidth = width)
            }
            if (argb != null) {
                require(argb in Int.MIN_VALUE.toLong()..0xFFFF_FFFFL)
                config = config.copy(rgba = Rgba.fromArgb(argb.toInt()))
            }
            // A marker is a felt tip: the same width whatever the pressure.
            if (tool == "marker") config = config.copy(pressureEnabled = false)
            val samples = points.map { p ->
                require(p.size == 2 || p.size == 3)
                val x = p[0]
                val y = p[1]
                val pressure = if (p.size == 3) p[2] else 1.0
                require(x in -MAX_COORD..MAX_COORD && y in -MAX_COORD..MAX_COORD && pressure in 0.0..1.0)
                Sample(x, y, pressure)
            }
            return Stroke(kind, config, samples)
        }

        /**
         * Texto escrito en el PC: recortado, de 1 a [MAX_TEXT] unidades UTF-16 y en un punto con
         * `|x|, |y| ≤ 1e6`. Lo demás es una violación del protocolo.
         */
        fun remoteText(text: String, x: Double, y: Double): String {
            val clean = text.trim()
            require(clean.isNotEmpty() && clean.length <= MAX_TEXT)
            require(x in -MAX_COORD..MAX_COORD && y in -MAX_COORD..MAX_COORD)
            return clean
        }
    }
}
