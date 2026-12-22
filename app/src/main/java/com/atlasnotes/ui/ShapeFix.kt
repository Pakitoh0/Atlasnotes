package com.atlasnotes.ui

import com.atlasnotes.canvas.InteractionController
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.HighlighterShape
import com.atlasnotes.core.stroke.ShapeRecognizer
import com.atlasnotes.core.tools.ShapeConfig
import com.atlasnotes.core.tools.Tool

/**
 * The shape [path] of [stroke] reads as, in the style "hold to snap" gives it, or null when it reads
 * as none. [path] is the stroke's samples, plus the nib for a stroke still being drawn.
 */
internal fun snapShapeFor(stroke: Stroke, path: List<Sample>, shapes: ShapeConfig): CanvasItem? {
    if (path.size < InteractionController.SHAPE_MIN_SAMPLES) return null
    val rec = ShapeRecognizer.recognize(path) ?: return null
    if (stroke.tool == Tool.HIGHLIGHTER) return HighlighterShape.trace(stroke, rec)
    val color = stroke.config.rgba // the as-drawn colour, not the alpha-scaled render one
    return rec.toShape(
        color, InteractionController.snappedShapeWidth(stroke), shapes.fillFor(rec.kind, color),
        stroke.config.neon, stroke.config.neonStrength,
        stroke.tool == Tool.DASHED, stroke.config.dashLength, stroke.config.dashGap, // a dashed pen snaps to a dashed shape
    )
}

/**
 * "Correct shapes" asked for on a selection: each selected stroke that reads as a shape, paired
 * with that shape. Nothing changes until it is applied; [bounds] tell whether the strokes have
 * moved or changed since, which makes the proposal stale.
 */
internal class ShapeFixProposal private constructor(
    val strokes: List<CanvasItem>,
    val fixes: Map<Stroke, CanvasItem>,
    private val bounds: List<Rect>,
) {
    fun stillFits(selected: List<CanvasItem>): Boolean =
        selected == strokes && strokes.map { it.paintBounds() } == bounds

    /** [items] with every corrected stroke swapped for its shape in place. */
    fun applyTo(items: List<CanvasItem>): List<CanvasItem> = items.map { fixes[it] ?: it }

    companion object {
        /** The proposal for [selected], or null when no unlocked stroke in it reads as a shape. */
        fun of(selected: List<CanvasItem>, shapes: ShapeConfig): ShapeFixProposal? {
            val fixes = LinkedHashMap<Stroke, CanvasItem>()
            for (s in selected) {
                if (s !is Stroke || s.locked) continue
                snapShapeFor(s, s.samples, shapes)?.let { it.group = s.group; it.link = s.link; fixes[s] = it }
            }
            if (fixes.isEmpty()) return null
            return ShapeFixProposal(selected.toList(), fixes, selected.map { it.paintBounds() })
        }
    }
}
