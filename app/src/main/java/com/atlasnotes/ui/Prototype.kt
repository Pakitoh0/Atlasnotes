package com.atlasnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atlasnotes.R
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ConnectorItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.forExport
import com.atlasnotes.core.shapes.Head
import com.atlasnotes.platform.AndroidRasterSurface
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The screens drawn on a board and the arrows that join them: an arrow from a button leads to the screen it points at. */
internal class Prototype private constructor(val screens: List<CanvasItem>, private val links: List<Link>) {
    class Link(val from: CanvasItem, val button: CanvasItem, val to: CanvasItem)

    fun buttons(screen: CanvasItem): List<Link> = links.filter { it.from === screen }

    /** Where a tap at ([x], [y]) of [screen] leads; the smallest button wins, and an arrow from the whole screen takes any tap. */
    fun next(screen: CanvasItem, x: Double, y: Double): CanvasItem? = buttons(screen)
        .filter { l -> l.button.bounds().let { x >= it.left && x <= it.right && y >= it.top && y <= it.bottom } }
        .minByOrNull { l -> l.button.bounds().let { it.w * it.h } }?.to

    companion object {
        /** Null when no arrow joins two screens. */
        fun of(items: List<CanvasItem>): Prototype? {
            val frames = items.filterIsInstance<ShapeItem>().filter { it.shape.isClosed }
            fun Rect.holds(b: Rect) = b.left >= left - SLACK && b.top >= top - SLACK && b.right <= right + SLACK && b.bottom <= bottom + SLACK
            // The largest frame round it that leaves the other end out: past cards within a screen, short of a frame round them all.
            fun screenOf(item: CanvasItem, other: CanvasItem): CanvasItem = frames
                .filter { it !== item && it.bounds().holds(item.bounds()) && !it.bounds().holds(other.bounds()) }
                .maxByOrNull { it.bounds().let { b -> b.w * b.h } } ?: item
            val links = ArrayList<Link>()
            for (c in items.filterIsInstance<ConnectorItem>()) {
                val a = c.start.target ?: continue
                val b = c.end.target ?: continue
                if (a is ConnectorItem || b is ConnectorItem || a === b) continue
                val back = c.headStart != Head.NONE
                if (!back || c.headEnd != Head.NONE) links += Link(screenOf(a, b), a, screenOf(b, a))
                if (back) links += Link(screenOf(b, a), b, screenOf(a, b))
            }
            if (links.isEmpty()) return null
            val screens = links.flatMap { listOf(it.from, it.to) }.distinct()
            // It begins at a screen nothing leads to, the first as one reads.
            val led = links.map { it.to }.toSet()
            return Prototype(screens.sortedWith(compareBy({ it in led }, { it.bounds().left }, { it.bounds().top })), links)
        }

        private const val SLACK = 3.0
    }
}

@Composable
internal fun PrototypePlayer(editor: Editor, onClose: () -> Unit) {
    val board = editor.infinite
    val items = remember { board.document.items.toList().forExport() }
    val play = remember { Prototype.of(items) }
    if (play == null) {
        SheetDialog(
            title = stringResource(R.string.addon_prototype), onDismiss = onClose, text = stringResource(R.string.addon_prototype_none),
            foot = { DialogButtons { DialogButton(stringResource(R.string.done), ButtonKind.CONFIRM, onClick = onClose) } },
        )
        return
    }
    val palette = LocalPalette.current
    val paper = board.hostPaperColor
    val been = remember { mutableStateListOf(play.screens.first()) }
    // Counts the taps that hit nothing: each shows for a moment where one can tap.
    var missed by remember { mutableIntStateOf(0) }
    var forward by remember { mutableIntStateOf(1) }
    fun back() { if (been.size > 1) { forward = -1; been.removeAt(been.lastIndex) } else onClose() }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MatchActivityWindow()
        BackHandler(onBack = ::back)
        Column(Modifier.fillMaxSize().background(palette.bg.toComposeColor()).safeDrawingPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.addon_prototype_text), Modifier.weight(1f), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
                if (been.size > 1) SheetButton(stringResource(R.string.addon_prototype_back), onClick = ::back)
                SheetButton(stringResource(R.string.addon_prototype_leave), onClick = onClose)
            }
            AnimatedContent(
                been.last(), Modifier.weight(1f),
                transitionSpec = { slideInHorizontally(tween(260)) { it * forward } togetherWith slideOutHorizontally(tween(260)) { -it * forward } }, label = "screen",
            ) { screen ->
                val area = screen.bounds()
                val picture by produceState<ImageBitmap?>(null, screen) { value = withContext(Dispatchers.Default) { paint(items, area, paper).asImageBitmap() } }
                LaunchedEffect(missed) { if (missed > 0) { delay(900); missed = 0 } }
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    val hint = palette.accent.toComposeColor()
                    Box(
                        Modifier.aspectRatio((area.w / area.h).toFloat().coerceIn(0.1f, 10f), matchHeightConstraintsFirst = area.h > area.w)
                            .pointerInput(screen) {
                                detectTapGestures { at ->
                                    val to = play.next(screen, area.left + at.x / size.width * area.w, area.top + at.y / size.height * area.h)
                                    if (to == null) missed++ else { forward = 1; missed = 0; been += to }
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val k = size.width / area.w.toFloat()
                                if (missed > 0) for (l in play.buttons(screen)) l.button.bounds().let { b ->
                                    drawRoundRect(hint, Offset((b.left - area.left).toFloat() * k, (b.top - area.top).toFloat() * k), Size(b.w.toFloat() * k, b.h.toFloat() * k), CornerRadius(8.dp.toPx()), Stroke(3.dp.toPx()))
                                }
                            },
                    ) { picture?.let { Image(it, null, Modifier.fillMaxSize()) } }
                }
            }
        }
    }
}

/** What lies on [area] of the board, without the arrows. */
private fun paint(items: List<CanvasItem>, area: Rect, paper: Rgba): android.graphics.Bitmap {
    val k = 1600.0 / maxOf(area.w, area.h, 1.0)
    val surface = AndroidRasterSurface.create((area.w * k).toInt().coerceAtLeast(1), (area.h * k).toInt().coerceAtLeast(1))
    surface.fill(paper)
    val r = surface.renderer()
    r.scale(k, k)
    r.translate(-area.left, -area.top)
    for (item in items) if (item !is ConnectorItem && item.bounds().let { it.centerX in area.left..area.right && it.centerY in area.top..area.bottom && it.w <= area.w * 1.2 && it.h <= area.h * 1.2 }) item.paint(r)
    return surface.bitmap
}
