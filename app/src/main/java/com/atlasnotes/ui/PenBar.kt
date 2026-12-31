package com.atlasnotes.ui

import android.os.SystemClock
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.DisposableEffect
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.atlasnotes.R
import com.atlasnotes.core.tools.InkPalette
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolbarItem
import com.atlasnotes.core.tools.ToolbarLayout
import com.atlasnotes.settings.ToolbarPosition
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.edge
import com.atlasnotes.ui.theme.toComposeColor

/*
 * AtlasNotes (AN1-06): the second bar under the toolbar, for the tool in hand. A pen gets its stroke
 * types, widths and colours one tap away; the highlighter its widths and colours; the eraser its
 * widths. Everything here calls what the pen's panel and the colour item already call.
 */

/** Where the second bar sits in the page: against the edge the toolbar is on. */
internal fun penBarAlignment(position: ToolbarPosition): Alignment =
    if (position == ToolbarPosition.BOTTOM) Alignment.BottomCenter else Alignment.TopCenter

@Composable
internal fun PenBar(editor: Editor, modifier: Modifier = Modifier) {
    if (editor.readOnly || editor.laserArmed) return
    PenBar(
        host = editor,
        tool = editor.tool,
        colours = !editor.toolbarLayout.shows(ToolbarItem.COLORS),
        cover = editor.barCoverTopBottom,
        drag = editor,
        onArm = { editor.selectTool(it) },
        onPickColor = { editor.pickColor(it) },
        onAddColour = { editor.applyToolbarColorCount(editor.toolbarColorCount + 1) },
        modifier = modifier,
    )
}

/** The canvas's second bar (AN2-04): the same bar over the canvas; colours and count stay the note editor's, which persists them. */
@Composable
internal fun CanvasPenBar(editor: Editor, modifier: Modifier = Modifier) {
    if (editor.laserArmed) return
    val canvas = editor.infinite
    PenBar(
        host = canvas,
        tool = canvas.tool,
        colours = !canvas.toolbarLayout.shows(ToolbarItem.COLORS),
        cover = editor.barCoverTopBottom,
        drag = canvas,
        onArm = { canvas.armTool(it) },
        onPickColor = { canvas.pickColor(it) },
        onAddColour = { editor.applyToolbarColorCount(editor.toolbarColorCount + 1) },
        modifier = modifier,
    )
}

/** Whether [item] is on the bar, not only in the layout. */
private fun ToolbarLayout.shows(item: ToolbarItem): Boolean = sections.any { s -> s.visibleEntries.any { it.item == item } }

/**
 * The bar itself. [colours] is off while the main bar already carries the swatches and widths (a bar
 * customised before AN2-04), so they are never shown twice; the pen types still come here.
 */
@Composable
private fun PenBar(
    host: ToolPopupHost,
    tool: Tool,
    colours: Boolean,
    cover: Pair<Double, Double>,
    drag: ColorDropHost,
    onArm: (Tool) -> Unit,
    onPickColor: (Int) -> Unit,
    onAddColour: () -> Unit,
    modifier: Modifier,
) {
    val pens = tool in PEN_TOOLS
    val selecting = tool in SELECTION_TOOLS
    if (!(pens || selecting || (colours && (tool == Tool.HIGHLIGHTER || tool == Tool.ERASER)))) return
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var switcherIndex by remember { mutableStateOf<Int?>(null) }
    val (coverTop, coverBottom) = cover
    val density = LocalDensity.current
    Row(
        modifier
            .padding(top = with(density) { coverTop.toFloat().toDp() }, bottom = with(density) { coverBottom.toFloat().toDp() })
            .padding(8.dp)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(palette.menuBg.toComposeColor())
            .edge(palette.border.toComposeColor(), shape)
            // A narrow page (portrait beside the side panel) scrolls the bar instead of cutting it.
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            // Freehand or rectangle: the two selections behind the one lasso button.
            listOf(Tool.LASSO to R.string.selection_freehand, Tool.SELECT to R.string.selection_rectangle).forEach { (t, label) ->
                ToolbarIcon(selectionIcon(t), stringResource(label), active = tool == t) { onArm(t) }
            }
            return@Row
        }
        if (pens) {
            val current = penTypeOf(tool, host.toolConfig(tool))
            PenType.entries.filter { it !in NIBS }.forEach { type ->
                ToolbarIcon(
                    ImageVector.vectorResource(type.icon),
                    stringResource(type.label),
                    active = type == current,
                    tip = ImageVector.vectorResource(type.tip) to host.inkOf(type.tool),
                ) { onArm(host.choosePenType(type)) }
            }
        }
        if (!colours) return@Row
        if (pens) Separator()
        WidthPresets(host, tool)
        if (tool != Tool.ERASER) {
            Separator()
            host.hostToolbarColors.take(host.hostToolbarColorCount).forEachIndexed { i, color ->
                Box {
                    Swatch(
                        color = color.toComposeColor(),
                        active = i == host.hostActiveColorIndex,
                        drag = drag,
                        ink = color,
                        onClick = { if (i == host.hostActiveColorIndex) switcherIndex = i else onPickColor(i) },
                    )
                    if (switcherIndex == i) ColorSwitcherPopup(host, i) { switcherIndex = null }
                }
            }
            // One more swatch on the bar; the new one is set like any other (tap it twice).
            ToolbarIcon(
                AtlasNotesIcons.plus,
                stringResource(R.string.add_colour),
                enabled = host.hostToolbarColorCount < InkPalette.BAR_SWATCHES,
            ) { onAddColour() }
        }
    }
}

/** One laser point, in window px: where, when (uptime ms) and which stroke, so separate strokes are never joined. */
internal class LaserDot(val at: Offset, val time: Long, val stroke: Int)

private const val LASER_FADE_MS = 1000L

/** A finger landing this soon after the pen hovered or lifted is the hand resting on the screen, not a gesture. */
private const val PALM_WINDOW_MS = 600L
private val LASER_RED = Color(0xFFFF3B30)

/** What a gesture does while the laser is up: reach the app as usual, point, or be dropped as a palm. */
internal enum class LaserMode { PASS, POINT, DROP }

/** Decides at touch-down; pure, so it is tested on the JVM (LaserTest). */
internal fun laserMode(onPage: Boolean, onBar: Boolean, pen: Boolean, sincePenMs: Long): LaserMode = when {
    !onPage || onBar -> LaserMode.PASS
    pen -> LaserMode.POINT
    sincePenMs < PALM_WINDOW_MS -> LaserMode.DROP
    else -> LaserMode.PASS
}

/**
 * The laser pointer's input (AN1-06), fed from the activity's touch dispatch like the eyedropper, so
 * only the pen draws the trail: fingers keep panning and zooming the page, and a palm that lands
 * while the pen is down or hovering is dropped. Nothing reaches the note while the pen points.
 */
object Laser {
    /** The page the laser points at, in window px; null while no laser is up. */
    internal var bounds: Rect? = null

    /** The toolbar, in window px: the pen keeps tapping it while the laser is up. */
    internal var bar: Rect? = null
    internal val dots = mutableStateListOf<LaserDot>()

    /** The pen is on the glass: its head stays lit however long it rests. */
    internal var down by mutableStateOf(false)
        private set
    private var stroke = 0
    private var lastPen = 0L
    private var mode = LaserMode.PASS

    /** A hovering pen marks the hand near the glass as a palm (see [PALM_WINDOW_MS]). */
    fun hover(ev: MotionEvent) {
        if (ev.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) lastPen = SystemClock.uptimeMillis()
    }

    fun dispatch(ev: MotionEvent, pass: (MotionEvent) -> Boolean): Boolean {
        val page = bounds
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val at = Offset(ev.x, ev.y)
            mode = laserMode(
                onPage = page?.contains(at) == true,
                onBar = bar?.contains(at) == true,
                pen = ev.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS,
                sincePenMs = SystemClock.uptimeMillis() - lastPen,
            )
            if (mode == LaserMode.POINT) {
                stroke++
                down = true
            }
        }
        return when (mode) {
            LaserMode.PASS -> pass(ev)
            LaserMode.DROP -> {
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) mode = LaserMode.PASS
                true
            }
            LaserMode.POINT -> {
                // The pen is pointer 0 of its own gesture; a palm joining it is ignored.
                val t = SystemClock.uptimeMillis()
                for (h in 0 until ev.historySize) dots += LaserDot(Offset(ev.getHistoricalX(0, h), ev.getHistoricalY(0, h)), t, stroke)
                dots += LaserDot(Offset(ev.x, ev.y), t, stroke)
                lastPen = t
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    down = false
                    mode = LaserMode.PASS
                }
                true
            }
        }
    }

    internal fun clear() {
        bounds = null
        dots.clear()
        down = false
        mode = LaserMode.PASS
    }
}

/** Draws the laser's trail over the page and tells [Laser] where the page is; Back puts the laser away. */
@Composable
internal fun LaserOverlay(editor: Editor) {
    if (!editor.laserArmed) return
    BackHandler { editor.toggleLaser() }
    DisposableEffect(Unit) { onDispose { Laser.clear() } }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val live = Laser.dots.isNotEmpty()
    LaunchedEffect(live) {
        while (Laser.dots.isNotEmpty()) {
            withFrameMillis {
                now = SystemClock.uptimeMillis()
                // The head stays while the pen rests; everything else fades.
                val head = Laser.dots.lastOrNull()
                Laser.dots.removeAll { it !== head && now - it.time > LASER_FADE_MS }
                if (head != null && !Laser.down && now - head.time > LASER_FADE_MS) Laser.dots.remove(head)
            }
        }
    }
    // No semantics of its own: the bar's laser button already says the laser is on.
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow(); Laser.bounds = it.boundsInWindow() }
            .drawBehind {
                val glow = 14.dp.toPx()
                val core = 4.dp.toPx()
                val dots = Laser.dots
                fun fade(d: LaserDot) = (1f - (now - d.time).toFloat() / LASER_FADE_MS).coerceIn(0f, 1f)
                for (i in 1 until dots.size) {
                    val a = dots[i - 1]
                    val b = dots[i]
                    if (a.stroke != b.stroke) continue
                    val k = fade(b)
                    drawLine(LASER_RED.copy(alpha = 0.25f * k), a.at - origin, b.at - origin, glow, StrokeCap.Round)
                    drawLine(LASER_RED.copy(alpha = k), a.at - origin, b.at - origin, core, StrokeCap.Round)
                }
                dots.lastOrNull()?.let {
                    val k = if (Laser.down) 1f else fade(it)
                    drawCircle(LASER_RED.copy(alpha = 0.3f * k), 10.dp.toPx(), it.at - origin)
                    drawCircle(LASER_RED.copy(alpha = k), 5.dp.toPx(), it.at - origin)
                }
            },
    )
}
