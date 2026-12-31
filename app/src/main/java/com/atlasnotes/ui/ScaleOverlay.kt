package com.atlasnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.settings.Addon
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.edge
import com.atlasnotes.ui.theme.panelShape
import com.atlasnotes.ui.theme.toComposeColor
import kotlin.math.abs

internal object Scale {
    val SCALES = listOf(20, 50, 100, 200, 500)

    /** The scale last measured at, for as long as the app is open. */
    var last by mutableIntStateOf(50)

    /** What [length] pixels of a page of [dpi] stand for, in metres, drawn at 1:[scale]. */
    fun metres(length: Double, dpi: Int, scale: Int): Double = length / dpi * 0.0254 * scale

    fun write(metres: Double, locale: java.util.Locale): String = String.format(locale, "%.2f m", metres)

    /** Where a line from [a] towards [b] ends: on an earlier end within [reach], else level or plumb when it is nearly so. */
    fun snap(a: Pt, b: Pt, ends: List<Pt>, reach: Double): Pt {
        ends.filter { it != a }.minByOrNull { it.distanceTo(b) }?.takeIf { it.distanceTo(b) <= reach }?.let { return it }
        return if (abs(b.y - a.y) <= reach && abs(b.x - a.x) > reach) Pt(b.x, a.y) else if (abs(b.x - a.x) <= reach && abs(b.y - a.y) > reach) Pt(a.x, b.y) else b
    }
}

/** A measured line as an ordinary connector: loose ends, a head at each and its length as the label. */
internal fun dimensionItem(a: Pt, b: Pt, text: String, ink: com.atlasnotes.core.model.Rgba, measurer: com.atlasnotes.core.pal.TextMeasurer) =
    com.atlasnotes.core.model.ConnectorItem(
        com.atlasnotes.core.model.Routing.STRAIGHT, com.atlasnotes.core.model.ConnectorEnd(a), com.atlasnotes.core.model.ConnectorEnd(b), ink, strokeWidth = 2.0,
        headStart = com.atlasnotes.core.shapes.Head.OPEN, headEnd = com.atlasnotes.core.shapes.Head.OPEN,
    ).also { it.label = com.atlasnotes.core.model.ShapeLabel(text, com.atlasnotes.core.model.ShapeLabel.styleFor(it, 11.0, com.atlasnotes.core.pal.FontFace.SANS), measurer) }

/** The scale ruler over a page or board: each drag is a line with its real length, all of them redone when the scale changes. */
@Composable
internal fun BoxScope.ScaleOverlay(editor: Editor) {
    if (editor.addonOpen != Addon.SCALE) return
    val palette = LocalPalette.current
    val lines = remember { mutableStateListOf<Pair<Pt, Pt>>() }
    var drawing by remember { mutableStateOf<Pair<Pt, Pt>?>(null) }
    val close = { editor.addonOpen = null }
    BackHandler(onBack = close)
    val board = editor.infinite.takeIf { editor.canvasOpen }
    val dpi = board?.document?.dpi ?: editor.documentDpi
    fun toPage(p: Offset): Pt = Pt(p.x.toDouble(), p.y.toDouble()).let { board?.viewport?.viewportToContent(it) ?: editor.viewportToContent(it) }
    fun toView(p: Pt): Offset = (board?.viewport?.contentToViewport(p) ?: editor.contentToViewport(p)).let { Offset(it.x.toFloat(), it.y.toFloat()) }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val text = rememberTextMeasurer()
    val ink = palette.accent.toComposeColor()
    val ground = palette.surface.toComposeColor()
    val words = palette.text.toComposeColor()
    Canvas(
        Modifier.fillMaxSize().pointerInput(editor, board) {
            val reach = 14.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val k = toPage(down.position).distanceTo(toPage(down.position + Offset(reach, 0f)))
                val ends = lines.flatMap { listOf(it.first, it.second) }
                val a = toPage(down.position).let { p -> ends.minByOrNull { it.distanceTo(p) }?.takeIf { it.distanceTo(p) <= k } ?: p }
                drawing = a to a
                val ended = drag(down.id) { c -> c.consume(); drawing = a to Scale.snap(a, toPage(c.position), ends, k) }
                drawing?.takeIf { ended && it.first.distanceTo(it.second) > k / 2 }?.let(lines::add)
                drawing = null
            }
        },
    ) {
        for ((a, b) in lines + listOfNotNull(drawing)) {
            val p = toView(a)
            val q = toView(b)
            val d = q - p
            val length = d.getDistance()
            if (length < 1f) continue
            drawLine(ink, p, q, 2.dp.toPx())
            val tick = Offset(-d.y, d.x) / length * 9.dp.toPx()
            for (end in listOf(p, q)) drawLine(ink, end - tick, end + tick, 2.dp.toPx())
            val label = text.measure(Scale.write(Scale.metres(a.distanceTo(b), dpi, Scale.last), locale), TextStyle(color = words, fontSize = 14.sp))
            val at = (p + q) / 2f - Offset(label.size.width / 2f, label.size.height / 2f)
            val pad = 5.dp.toPx()
            drawRoundRect(ground, at - Offset(pad, pad / 2), androidx.compose.ui.geometry.Size(label.size.width + 2 * pad, label.size.height + pad), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            drawText(label, topLeft = at)
        }
    }
    Row(
        Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(panelShape(18)).background(ground).edge(palette.border.toComposeColor(), panelShape(18))
            .horizontalScroll(rememberScrollState()).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (lines.isEmpty()) Text(stringResource(R.string.addon_scale_text), Modifier.padding(horizontal = 8.dp).width(180.dp), color = palette.textDim.toComposeColor(), fontSize = 13.sp, lineHeight = 17.sp)
        for (s in Scale.SCALES) SheetButton("1:$s", kind = if (s == Scale.last) ButtonKind.CHOICE else ButtonKind.PLAIN) { Scale.last = s }
        if (lines.isNotEmpty()) {
            SheetButton(stringResource(R.string.undo)) { lines.removeAt(lines.lastIndex) }
            if (!editor.readOnly) SheetButton(stringResource(R.string.addon_scale_keep)) {
                editor.addonDimensions(lines.map { (a, b) -> Triple(a, b, Scale.write(Scale.metres(a.distanceTo(b), dpi, Scale.last), locale)) })
                close()
            }
        }
        SheetButton(stringResource(R.string.done), kind = ButtonKind.CONFIRM, onClick = close)
    }
}
