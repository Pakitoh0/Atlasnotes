package com.atlasnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atlasnotes.R
import com.atlasnotes.core.paper.Numbering
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.paper.PaperKind
import com.atlasnotes.core.paper.SymbolTable
import com.atlasnotes.core.paper.Symbols
import com.atlasnotes.platform.AndroidTextMeasurer
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.LocalTitleFont
import com.atlasnotes.ui.theme.titleWeight
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The note as a printed page, in one of three shapes. A tap picks a block, to move it, cite it or take it out. */
@Composable
internal fun LayoutPanel(editor: Editor, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val accent = palette.accent.let { if (it.luminance() > 0.45) com.atlasnotes.core.model.Rgba(29, 95, 84) else it }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var citing by remember { mutableStateOf<Int?>(null) }
    val writes = editor.addonWrites
    val sheet by produceState<PaperSheet?>(null, kind, version) {
        val flow = editor.addonFlow().deepCopy()
        val figures = editor.addonFigures()
        value = withContext(Dispatchers.Default) { PaperSheet(flow, figures, PaperKind.entries[kind], accent, AndroidTextMeasurer(), editor::paperLayout) }
    }
    // Moving a block leaves it picked where it lands.
    fun move(down: Boolean) {
        val from = picked ?: return
        val blocks = Paper.blocks(editor.addonFlow())
        val at = blocks.indexOfFirst { it.first == from }
        if (blocks.getOrNull(if (down) at + 1 else at - 1) == null) return
        editor.addonEdit { Paper.move(it, from, down) }
        picked = Paper.blocks(editor.addonFlow()).getOrNull(if (down) at + 1 else at - 1)?.first
        version++
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MatchActivityWindow()
        BackHandler { if (citing != null) citing = null else if (picked != null) picked = null else onClose() }
        Column(Modifier.fillMaxSize().background(palette.bg.toComposeColor()).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().background(palette.surface.toComposeColor()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.addon_layout), Modifier.weight(1f), color = palette.text.toComposeColor(), fontSize = 20.sp,
                    fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.SemiBold), maxLines = 1,
                )
                Box(Modifier.weight(2f).widthIn(max = 420.dp)) { PanelSegmented(paperKinds(), kind, { kind = it; picked = null; citing = null }, height = 48.dp) }
                SheetButton(stringResource(R.string.done), onClick = onClose)
            }
            // One line under the title says what a tap does now, or holds what can be done with the block picked.
            Row(
                Modifier.fillMaxWidth().background(palette.surface.toComposeColor()).heightIn(min = 60.dp).padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val from = picked
                val said = when {
                    citing != null -> stringResource(R.string.addon_layout_cite_where)
                    from != null -> symbolsOf(editor, from)
                    !writes -> stringResource(R.string.addon_layout_board)
                    else -> stringResource(R.string.addon_layout_text)
                }
                Text(said, Modifier.weight(1f), color = palette.textDim.toComposeColor(), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2)
                if (citing != null) SheetButton(stringResource(R.string.cancel)) { citing = null }
                else if (from != null && writes) {
                    SheetButton(stringResource(R.string.addon_move_up)) { move(down = false) }
                    SheetButton(stringResource(R.string.addon_move_down)) { move(down = true) }
                    val flow = editor.addonFlow()
                    val block = Paper.blocks(flow).firstOrNull { it.first == from }
                    if (block != null && Numbering.of(flow).parts.any { it.para in block.first..block.last }) SheetButton(stringResource(R.string.addon_cite)) { citing = from }
                    SheetButton(stringResource(R.string.delete), kind = ButtonKind.DISCARD) { editor.addonEdit { Paper.remove(it, from) }; picked = null; version++ }
                }
            }
            val set = sheet
            if (set == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = palette.accent.toComposeColor()) }
            else LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                items(set.pages) { page ->
                    SheetPage(set, page, picked, accent.toComposeColor()) { block ->
                        val source = citing
                        if (source == null) picked = block
                        else if (block != null && block != source) {
                            editor.addonEdit { Paper.cite(it, source, block) }
                            citing = null
                            picked = null
                            version++
                        }
                    }
                }
            }
        }
    }
}

/** What the letters of the block's formulas mean, as far as the note says. */
@Composable
private fun symbolsOf(editor: Editor, first: Int): String {
    val flow = editor.addonFlow()
    val block = Paper.blocks(flow).firstOrNull { it.first == first } ?: return ""
    val known = SymbolTable.entries(flow)
    return (block.first..block.last).flatMap { flow.paragraphs[it].runs }.filter { it.style.math }.flatMap { Symbols.names(it.text) }.distinct()
        .mapNotNull { n -> known[n]?.let { e -> n.replace(Regex("""\\(mathrm|vec|mathbf)|[\\{}]"""), "") + ": " + e.meaning + if (e.unit.isEmpty()) "" else " (${e.unit})" } }
        .joinToString("  ·  ")
}

@Composable
private fun SheetPage(set: PaperSheet, page: Int, picked: Int?, accent: Color, onPick: (Int?) -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = if (set.width > set.height) 1180.dp else 860.dp).fillMaxWidth()) {
        val pixels = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceIn(200, 2200)
        val image by produceState<ImageBitmap?>(null, set, page, pixels) { value = withContext(Dispatchers.Default) { set.paint(page, pixels).asImageBitmap() } }
        Box(
            Modifier.fillMaxWidth().aspectRatio((set.width / set.height).toFloat()).background(Color.White)
                .pointerInput(set, page) {
                    detectTapGestures { at ->
                        val k = set.width / size.width
                        val x = at.x * k
                        val y = at.y * k
                        onPick(set.spots.filter { it.page == page && x >= it.rect.left && x <= it.rect.right }.minByOrNull { maxOf(it.rect.top - y, y - it.rect.bottom, 0.0) }?.takeIf { maxOf(it.rect.top - y, y - it.rect.bottom) < 24 }?.block)
                    }
                }
                .drawWithContent {
                    drawContent()
                    val k = (size.width / set.width).toFloat()
                    for (s in set.spots) if (s.page == page && s.block == picked) {
                        drawRoundRect(
                            accent, Offset(s.rect.left.toFloat() * k - 6.dp.toPx(), s.rect.top.toFloat() * k - 4.dp.toPx()),
                            Size(s.rect.w.toFloat() * k + 12.dp.toPx(), s.rect.h.toFloat() * k + 8.dp.toPx()), CornerRadius(6.dp.toPx()), Stroke(2.dp.toPx()),
                        )
                    }
                },
        ) { image?.let { Image(it, stringResource(R.string.addon_layout_page, page + 1, set.pages), Modifier.fillMaxSize()) } }
    }
}
