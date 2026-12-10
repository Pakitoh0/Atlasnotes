package com.xnotes.ui

import android.view.MotionEvent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.canvas.AxisSnap
import com.xnotes.canvas.InteractionController
import com.xnotes.canvas.Ruler
import com.xnotes.canvas.RulerMath
import com.xnotes.core.geometry.Pt
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The paged canvas's straightedge over the infinite canvas. A finger on the band drags it and two
 * turn it; the pen never grabs it, it only has its ink held to the nearest edge.
 */
class InfiniteRuler(private val density: Double) {
    private val ruler = Ruler()
    private val snap = AxisSnap()

    var visible by mutableStateOf(false)
        private set

    /** Bumped by every move, so the overlay draws again. */
    internal var revision by mutableIntStateOf(0)
        private set

    val center: Pt get() = ruler.center
    val angleRad: Double get() = ruler.angleRad
    internal val shape: Ruler get() = ruler

    private var width = 0.0
    private var height = 0.0

    fun toggle(viewWidth: Int, viewHeight: Int) {
        visible = !visible
        if (visible && !ruler.initialized) ruler.placeDefault(viewWidth.toDouble(), viewHeight.toDouble(), density)
        resize(viewWidth, viewHeight)
    }

    /** Keep the ruler within reach when the view changes size, as a turned tablet does. */
    fun resize(viewWidth: Int, viewHeight: Int) {
        width = viewWidth.toDouble()
        height = viewHeight.toDouble()
        if (ruler.initialized && width > 0.0 && height > 0.0) ruler.clampCenter(0.0, 0.0, width, height)
        revision++
    }

    // --- dragging ---

    private var holding = false
    private var grabAt = Pt.ZERO
    private var grabCenter = Pt.ZERO
    private var grabAngle = 0.0
    private var grabFingers = 0.0

    /** True when the ruler took [e]: a touch that went down on the band with a finger is its own to the end. */
    fun onTouch(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            holding = visible && e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && grabs(at(e, 0))
            if (holding) anchor(listOf(at(e, 0)))
            return holding
        }
        if (!holding) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> anchor(fingers(e))
            MotionEvent.ACTION_POINTER_UP -> anchor(fingers(e, without = e.actionIndex))
            MotionEvent.ACTION_MOVE -> drag(fingers(e), e.eventTime)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> holding = false
        }
        return true
    }

    private fun at(e: MotionEvent, i: Int) = Pt(e.getX(i).toDouble(), e.getY(i).toDouble())

    private fun fingers(e: MotionEvent, without: Int = -1): List<Pt> =
        (0 until e.pointerCount).filter { it != without }.take(2).map { at(e, it) }

    internal fun grabs(v: Pt): Boolean = visible && ruler.bodyContains(v)

    internal fun anchor(fingers: List<Pt>) {
        grabAt = middle(fingers)
        grabCenter = ruler.center
        grabAngle = ruler.angleRad
        grabFingers = angleOf(fingers)
        snap.begin()
    }

    internal fun drag(fingers: List<Pt>, timeMs: Long) {
        ruler.center = grabCenter + (middle(fingers) - grabAt)
        ruler.clampCenter(0.0, 0.0, width, height)
        if (fingers.size >= 2) ruler.angleRad = snap.angle(grabAngle + angleOf(fingers) - grabFingers, timeMs)
        revision++
    }

    private fun middle(p: List<Pt>): Pt = if (p.size >= 2) (p[0] + p[1]) * 0.5 else p[0]

    private fun angleOf(p: List<Pt>): Double = if (p.size >= 2) atan2(p[1].y - p[0].y, p[1].x - p[0].x) else 0.0

    // --- the magnet ---

    private var engaged = false
    private var topSide = false

    /** Whether the edge has held any of the stroke under the pen, which makes it a line rather than a shape or a scribble. */
    var ruledStroke = false
        private set

    fun beginStroke() {
        engaged = false
        ruledStroke = false
    }

    /** Where ink at viewport point [v] goes: onto an edge the pen is beside, and held there until it backs away. */
    fun magnetize(v: Pt): Pt {
        if (!visible) return v
        val reach = ruler.thicknessPx / 2.0 + InteractionController.RULER_SNAP_DP * density
        val across = ruler.signedAcross(v)
        if (engaged) {
            if (if (topSide) across > reach else across < -reach) engaged = false
        } else if (abs(across) <= reach) {
            engaged = true
            topSide = across >= 0.0
        }
        if (!engaged) return v
        ruledStroke = true
        return ruler.projectToEdge(v, topSide)
    }
}

/** The smallest tick, in millimetres, that leaves [minPx] between ticks when a millimetre is [mmPx] wide. */
internal fun rulerStepMm(mmPx: Double, minPx: Double): Int {
    var decade = 1
    while (decade < 100_000) {
        for (k in intArrayOf(1, 2, 5)) if (mmPx * k * decade >= minPx) return k * decade
        decade *= 10
    }
    return decade
}

/** Draws the ruler over the canvas. It takes no touches: those reach [InfiniteRuler.onTouch] through the view. */
@Composable
internal fun InfiniteRulerOverlay(canvas: InfiniteEditor) {
    val ruler = canvas.ruler
    if (!ruler.visible) return
    val palette = LocalPalette.current
    val measurer = rememberTextMeasurer()
    val ink = palette.text.toComposeColor()
    val style = TextStyle(color = ink, fontSize = 11.sp)
    Spacer(
        Modifier.fillMaxSize().onSizeChanged { ruler.resize(it.width, it.height) }.drawBehind {
            // Read so a drag of the ruler and a change of zoom draw again.
            ruler.revision
            canvas.zoomPercent
            val shape = ruler.shape
            fun Pt.o() = Offset(x.toFloat(), y.toFloat())
            val far = hypot(size.width, size.height).toDouble() + shape.thicknessPx
            val quad = shape.bodyQuad(-far, far).map { it.o() }
            drawPath(
                Path().apply { moveTo(quad[0].x, quad[0].y); for (q in quad.drop(1)) lineTo(q.x, q.y); close() },
                palette.panel.toComposeColor().copy(alpha = 0.8f),
            )
            val hair = 1.dp.toPx()
            drawLine(ink, quad[0], quad[1], hair)
            drawLine(ink, quad[3], quad[2], hair)
            val mmPx = RulerMath.contentPxPerCm(canvas.dpi) / 10.0 * canvas.liveZoom
            val step = rulerStepMm(mmPx, 5.dp.toPx().toDouble())
            val d = shape.direction()
            val n = shape.normal()
            val half = shape.thicknessPx / 2.0
            for (i in ceil(-far / (step * mmPx)).toInt()..floor(far / (step * mmPx)).toInt()) {
                val mid = shape.center + d * (i * step * mmPx)
                val len = half * (if (i % 10 == 0) 0.46 else if (i % 5 == 0) 0.3 else 0.18)
                drawLine(ink, (mid + n * half).o(), (mid + n * (half - len)).o(), hair)
                drawLine(ink, (mid - n * half).o(), (mid - n * (half - len)).o(), hair)
                // Only a label that lies inside the view: drawText throws on one laid out past its edge.
                if (i % 10 == 0 && i != 0) {
                    val text = measurer.measure("${abs(i) * step / 10}", style)
                    val p = mid.o() - Offset(text.size.width / 2f, text.size.height / 2f)
                    if (p.x >= 0 && p.y >= 0 && p.x + text.size.width <= size.width && p.y + text.size.height <= size.height) drawText(text, topLeft = p)
                }
            }
            val degrees = ((Math.toDegrees(-shape.angleRad).roundToInt() % 180) + 180) % 180
            val text = measurer.measure("$degrees°", style.copy(fontSize = 16.sp))
            drawText(text, topLeft = shape.center.o() - Offset(text.size.width / 2f, text.size.height / 2f))
        },
    )
}
