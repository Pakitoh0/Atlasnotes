package com.xnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.Tool
import androidx.compose.ui.semantics.contentDescription
import kotlin.math.abs
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.core.tools.ToolConversions
import com.xnotes.ui.icons.FocusIcons
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/*
 * The editor chrome of the AtlasNotes Focus design (AtlasNotes-UI-Focus/index.html, `editor-top` and `editor()`):
 * a slim header — back, the document's name over "Local editing", undo, redo, focus and options — over one centred
 * bar of labelled tools: the five inks as physical pens, lasso and move | the toolbar's colours and three sizes | sticky note,
 * text and shape | More. Tapping a tool only arms it; tapping it again opens its controls. The same
 * chrome serves a paged note and an infinite canvas: [FocusTools] says what the document in hand can do.
 */

/** What the document in hand offers the Focus bar; built for a note or a canvas by its pane. */
internal class FocusTools(
    val host: ToolPopupHost,
    val tool: Tool,
    val arm: (Tool) -> Unit,
    val colors: List<Rgba>,
    val activeColor: Int,
    val laserOn: Boolean,
    val toggleLaser: () -> Unit,
    val wandOn: Boolean,
    val toggleWand: () -> Unit,
    /** Arms a sticky note, or sets one down on a canvas. */
    val armSticky: (() -> Unit)?,
    val stickyOn: Boolean,
    /** Sets a table down; null on a note, whose tables are its typed text's. */
    val insertTable: (() -> Unit)? = null,
    /** The text tool; null where the document has none (a canvas). */
    val textTool: Tool?,
    val rulerOn: Boolean?,
    val toggleRuler: () -> Unit,
    val insertImage: () -> Unit,
    val takePhoto: () -> Unit,
    val insertAudio: () -> Unit,
    val recordAudio: () -> Unit,
    /** Tools only a paged note has (insert space, markup), shown under More. */
    val noteTools: List<Tool>,
)

/** Which pen silhouette the prototype draws (`penIcon(k)`). */
private enum class PenShape { PEN, FOUNTAIN, PENCIL, HIGHLIGHT, ERASER }

/** The prototype's ink tools in order, as the app's tools: the pencil is the tapered stroke, the fountain pen calligraphy. */
private data class InkSlot(val shape: PenShape, val tool: Tool, val label: Int)

private val INK_SLOTS = listOf(
    InkSlot(PenShape.PEN, Tool.PEN, R.string.focus_tool_pen),
    InkSlot(PenShape.FOUNTAIN, Tool.CALLIGRAPHY, R.string.focus_tool_fountain),
    InkSlot(PenShape.PENCIL, Tool.TAPER, R.string.focus_tool_pencil),
    InkSlot(PenShape.HIGHLIGHT, Tool.HIGHLIGHTER, R.string.focus_tool_highlighter),
    InkSlot(PenShape.ERASER, Tool.ERASER, R.string.focus_tool_eraser),
)

// --- header ---

/** The prototype's `editor-top`: 56dp, back on a soft tile, the name over "Local editing", then the document's actions. */
@Composable
internal fun FocusDocumentHeader(
    title: String,
    onBack: () -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    saveStatus: Editor.SaveStatus,
    focusOn: Boolean,
    onFocus: () -> Unit,
    onIndex: (() -> Unit)? = null,
    indexOn: Boolean = false,
    options: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(palette.surface.toComposeColor())
            .bottomHairline(palette.border.toComposeColor())
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val back = stringResource(R.string.focus_back_library)
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(palette.surfaceHi.toComposeColor())
                .clickable(role = Role.Button, onClickLabel = back, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(FocusIcons.back, back, tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title.ifBlank { stringResource(R.string.untitled) }, color = palette.text.toComposeColor(),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val failed = saveStatus == Editor.SaveStatus.FAILED
            Text(
                stringResource(when (saveStatus) {
                    Editor.SaveStatus.SAVED -> R.string.focus_saved
                    Editor.SaveStatus.UNSAVED -> R.string.focus_unsaved
                    Editor.SaveStatus.SAVING -> R.string.focus_saving
                    Editor.SaveStatus.FAILED -> R.string.focus_save_failed
                }),
                color = (if (failed) palette.danger else palette.textDim).toComposeColor(),
                fontSize = 11.sp, fontWeight = if (failed) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                // A failure is announced; the routine states change too often to interrupt TalkBack.
                modifier = if (failed) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            )
        }
        if (onIndex != null) HeaderIcon(FocusIcons.index, stringResource(R.string.focus_index), active = indexOn, onClick = onIndex)
        HeaderIcon(FocusIcons.undo, stringResource(R.string.undo), enabled = canUndo, onClick = onUndo)
        HeaderIcon(FocusIcons.redo, stringResource(R.string.redo), enabled = canRedo, onClick = onRedo)
        HeaderIcon(FocusIcons.focus, stringResource(R.string.focus_focus_mode), active = focusOn, onClick = onFocus)
        options()
    }
}

@Composable
private fun HeaderIcon(icon: ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
            .then(if (active) Modifier.background(palette.materialColors.primaryContainer.toComposeColor()) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, label,
            tint = when { !enabled -> palette.disabled; active -> palette.accent; else -> palette.text }.toComposeColor(),
            modifier = Modifier.size(20.dp),
        )
    }
}

// --- tool bar ---

/** The prototype's `.toolbar`: one centred row of tool groups, scrolling sideways when the window is narrow. */
@Composable
internal fun FocusToolbar(t: FocusTools) {
    val palette = LocalPalette.current
    // A tool's controls open only on a second tap, or from the sliders (prototype: no panel on arming).
    var config by remember { mutableStateOf<Tool?>(null) }
    var more by remember { mutableStateOf(false) }
    val ink = t.colors.getOrNull(t.activeColor) ?: Rgba(0x31, 0x5f, 0xc0)
    fun armed(tool: Tool) = t.tool == tool && !t.laserOn && !(tool == Tool.TEXT_BOX && t.stickyOn)
    fun press(tool: Tool) {
        if (armed(tool)) config = tool else { if (t.laserOn) t.toggleLaser(); t.arm(tool); config = null }
    }
    val scroll = rememberScrollState()
    val surface = palette.surface.toComposeColor()
    Box(
        Modifier.fillMaxWidth().heightIn(min = 68.dp)
            .background(surface)
            .bottomHairline(palette.border.toComposeColor())
            // A fade at the end the bar still runs past, so a narrow screen shows there is more to reach.
            .drawWithContent {
                drawContent()
                val w = 28.dp.toPx()
                if (scroll.value < scroll.maxValue) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, surface), startX = size.width - w, endX = size.width), Offset(size.width - w, 0f), Size(w, size.height))
                if (scroll.value > 0) drawRect(Brush.horizontalGradient(listOf(surface, Color.Transparent), startX = 0f, endX = w), Offset.Zero, Size(w, size.height))
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.horizontalScroll(scroll).padding(horizontal = 13.dp, vertical = 8.dp).height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolGroup {
                INK_SLOTS.forEach { slot ->
                    Box {
                        FocusToolButton(stringResource(slot.label), armed(slot.tool), onClick = { press(slot.tool) }) { tint ->
                            // Each pen shows the colour it draws in, which is its own once another was picked.
                            PenSilhouette(slot.shape, (t.host.toolConfig(slot.tool).colorOverride ?: ink).toComposeColor())
                        }
                        if (config == slot.tool) ToolControls(t, slot.tool) { config = null }
                    }
                }
                val lasso = rememberSelectionTool(t.tool)
                Box {
                    FocusToolButton(stringResource(R.string.focus_tool_lasso), armed(lasso), onClick = { press(lasso) }) { tint ->
                        Icon(if (lasso == Tool.SELECT) XnotesIcons.selectRect else FocusIcons.lasso, null, tint = tint, modifier = Modifier.size(23.dp))
                    }
                    if (config in SELECTIONS) ToolControls(t, lasso) { config = null }
                }
                FocusToolButton(stringResource(R.string.focus_tool_move), armed(Tool.PAN), onClick = { press(Tool.PAN) }) { tint ->
                    Icon(FocusIcons.hand, null, tint = tint, modifier = Modifier.size(23.dp))
                }
            }
            ToolGroup {
                // The toolbar's own swatches: a tap arms one, a tap on the armed one opens the picker to change it.
                var editing by remember { mutableStateOf<Int?>(null) }
                val change = stringResource(R.string.focus_change_color)
                // With the eraser or the lasso in hand a colour is meant for the pen last used, never for no pen at all.
                var lastInk by remember { mutableStateOf(Tool.PEN) }
                if (t.tool in INK_TOOLS && t.tool != lastInk) SideEffect { lastInk = t.tool }
                val target = if (t.tool in INK_TOOLS) t.tool else lastInk
                // A pick recolours only that pen: the other pens are pinned at the colour they draw in now.
                fun isolate() {
                    val now = t.colors.getOrNull(t.activeColor) ?: return
                    val pins = INK_TOOLS.associateWith { t.host.toolConfig(it).colorOverride }
                    for ((o, pin) in pinChanges(target, pins, now)) t.host.updateToolConfig(o, t.host.toolConfig(o).copy(colorOverride = pin))
                }
                val own = t.host.toolConfig(target).colorOverride
                val shownOn = if (own == null) t.activeColor else t.host.shownSwatches.indexOf(own)
                t.host.shownSwatches.forEachIndexed { i, c ->
                    val on = i == shownOn
                    val name = "#%02X%02X%02X".format(c.r, c.g, c.b)
                    Box {
                        Box(
                            Modifier.size(44.dp, 48.dp)
                                .clickable(role = Role.Button, onClickLabel = if (on) change else name) {
                                    isolate()
                                    t.host.setSwatchColor(i, c)
                                    if (on) editing = i
                                }
                                .semantics { selected = on; contentDescription = name },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(27.dp).clip(CircleShape)
                                    .border(if (on) 2.dp else 1.dp, (if (on) palette.accent else palette.border).toComposeColor(), CircleShape)
                                    .padding(2.dp).clip(CircleShape).background(c.toComposeColor()),
                            )
                        }
                        if (editing == i) ColorSwitcherPopup(t.host, i) { editing = null }
                    }
                }
            }
            ToolGroup {
                FocusWidthPresets(t.host, t.tool)
            }
            ToolGroup {
                // A board has no text tool: it is left out rather than shown dead.
                t.armSticky?.let { sticky ->
                    FocusToolButton(
                        stringResource(R.string.focus_tool_sticky), t.stickyOn && !t.laserOn,
                        onClick = { if (t.laserOn) t.toggleLaser(); sticky() },
                    ) { tint -> Icon(FocusIcons.note, null, tint = tint, modifier = Modifier.size(23.dp)) }
                }
                t.textTool?.let { text ->
                    FocusToolButton(stringResource(R.string.focus_tool_text), armed(text), onClick = { press(text) }) { tint ->
                        Icon(FocusIcons.text, null, tint = tint, modifier = Modifier.size(23.dp))
                    }
                }
                Box {
                    FocusToolButton(stringResource(R.string.focus_tool_shape), armed(Tool.SHAPE), onClick = { press(Tool.SHAPE) }) { tint ->
                        Icon(FocusIcons.shape, null, tint = tint, modifier = Modifier.size(23.dp))
                    }
                    if (config == Tool.SHAPE) ToolControls(t, Tool.SHAPE) { config = null }
                }
            }
            ToolGroup(last = true) {
                // More lights up while the tool in hand is one only it offers (prototype: `current-more`).
                val inMore = t.laserOn || t.tool in setOf(Tool.DASHED, Tool.SPEED, Tool.TAPE, Tool.INSERT_SPACE, Tool.MARKUP)
                Row(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                        .then(if (inMore) Modifier.background(palette.materialColors.primaryContainer.toComposeColor()) else Modifier)
                        .clickable(role = Role.Button) { more = !more }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val fg = (if (inMore) palette.accent else palette.text).toComposeColor()
                    Icon(FocusIcons.more, null, tint = fg, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.more), color = fg, fontSize = 14.sp)
                }
            }
        }
        if (more) MorePanel(t, onArm = { press(it); more = false }, onClose = { more = false })
    }
    // The tool settings of a tool armed from More (dashed, speed, tape…) open on its second tap there.
    val c = config
    if (c != null && INK_SLOTS.none { it.tool == c } && c != Tool.SHAPE && c !in SELECTIONS) {
        Box { ToolControls(t, c) { config = null } }
    }
}

/** The very popups the old bars open for a tool, so the controls never drift from the engine's. */
@Composable
private fun ToolControls(t: FocusTools, tool: Tool, onDismiss: () -> Unit) {
    when {
        tool == Tool.ERASER -> EraserConfigPopup(t.host, onDismiss)
        tool == Tool.SHAPE -> ShapeConfigPopup(t.host, onDismiss)
        tool == Tool.SELECT || tool == Tool.LASSO -> SelectionPopup(t, onDismiss)
        tool == Tool.TAPE -> TapeConfigPopup(t.host, onDismiss)
        tool.isStroke -> ToolConfigPopup(t.host, tool, onPenType = if (tool in PEN_TOOLS && tool != Tool.CALLIGRAPHY && tool != Tool.TAPER) { p -> t.arm(p) } else null, onDismiss = onDismiss)
        else -> onDismiss()
    }
}

/** The two selections the one lasso button stands for. */
private val SELECTIONS = setOf(Tool.LASSO, Tool.SELECT)

/** The tools that leave ink, each with its own colour. */
private val INK_TOOLS = PEN_TOOLS + Tool.HIGHLIGHTER

/** The pins a swatch tap for [target] changes: it follows the bar again, every other free pen keeps [now]. */
internal fun pinChanges(target: Tool, pins: Map<Tool, Rgba?>, now: Rgba): Map<Tool, Rgba?> = buildMap {
    for ((tool, pin) in pins) {
        if (tool == target && pin != null) put(tool, null)
        if (tool != target && pin == null) put(tool, now)
    }
}

/** The lasso's menu: freehand or rectangle, the two selections behind the one button, then the engine's own option. */
@Composable
private fun SelectionPopup(t: FocusTools, onDismiss: () -> Unit) {
    val base = remember { t.host.toolConfig(Tool.SELECT) }
    var switchBack by remember { mutableStateOf(base.switchBackAfterSelect) }
    ToolMenu(stringResource(R.string.title_select), onDismiss) {
        MenuCard(listOf(
            {
                IconSegmented(
                    listOf(selectionIcon(Tool.LASSO), selectionIcon(Tool.SELECT)),
                    listOf(stringResource(R.string.selection_freehand), stringResource(R.string.selection_rectangle)),
                    if (t.tool == Tool.SELECT) 1 else 0,
                ) { i -> t.arm(if (i == 1) Tool.SELECT else Tool.LASSO) }
            },
            {
                MenuSwitch(stringResource(R.string.caption_switch_back), switchBack) {
                    switchBack = it
                    t.host.updateToolConfig(Tool.SELECT, base.copy(switchBackAfterSelect = it))
                }
            },
        ))
    }
}

/**
 * The widths the three quick sizes stand for, per tool: the shipped width times 0.5, 1.5 and 3.5 until the owner
 * sets one, kept in the settings through [FocusKit].
 */
private val SIZE_FACTORS = doubleArrayOf(0.5, 1.5, 3.5)

private fun slotWidth(tool: Tool, slot: Int): Double =
    FocusKit.slots[FocusKit.slotKey(tool, slot)] ?: ToolConversions.snapWidth(tool, ToolDefaults.configFor(tool).baseWidth * SIZE_FACTORS[slot])

/**
 * Fine, medium and thick for the tool in hand, the toolbar's quick sizes; dimmed while the tool has no width.
 * A tap applies one; a second tap, or a long press, opens a slider that changes what that size means.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FocusWidthPresets(host: ToolPopupHost, tool: Tool) {
    val palette = LocalPalette.current
    val sized = tool in PEN_TOOLS || tool == Tool.HIGHLIGHTER || tool == Tool.ERASER
    // The engine's config is not observable, so the mark follows what was picked here; a pen switch re-reads it.
    var current by remember(tool) { mutableDoubleStateOf(host.toolConfig(tool).baseWidth) }
    var editing by remember(tool) { mutableStateOf<Int?>(null) }
    // (label, drawn line thickness in dp)
    listOf(R.string.width_thin to 2, R.string.width_medium to 4, R.string.width_thick to 7).forEachIndexed { slot, (label, line) ->
        val width = slotWidth(tool, slot)
        val on = sized && abs(current - width) < ToolConversions.WIDTH_STEP / 2
        val name = stringResource(label)
        Box {
            Box(
                Modifier.size(44.dp, 48.dp).clip(RoundedCornerShape(11.dp))
                    .then(if (on) Modifier.background(palette.materialColors.primaryContainer.toComposeColor()) else Modifier)
                    .combinedClickable(
                        enabled = sized, role = Role.RadioButton,
                        onLongClick = { editing = slot },
                        onClick = {
                            if (on) editing = slot else { current = width; host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = width)) }
                        },
                    )
                    .semantics { contentDescription = name; selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.width(22.dp).height(line.dp).clip(RoundedCornerShape(50))
                        .background((if (!sized) palette.disabled else if (on) palette.accent else palette.textDim).toComposeColor()),
                )
            }
            if (editing == slot) {
                val range = ToolConversions.widthRange(tool)
                ToolMenu(name, { editing = null }) {
                    MenuSlider(
                        stringResource(R.string.caption_width), width.toFloat(),
                        range.start.toFloat()..range.endInclusive.toFloat(), step = ToolConversions.WIDTH_STEP.toFloat(),
                    ) {
                        FocusKit.slots[FocusKit.slotKey(tool, slot)] = it.toDouble()
                        current = it.toDouble()
                        host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = it.toDouble()))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolGroup(last: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val line = LocalPalette.current.border.toComposeColor()
    Row(
        Modifier.fillMaxHeight()
            .then(if (last) Modifier else Modifier.drawBehind { drawLine(line, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx()) })
            .padding(end = if (last) 0.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        content = content,
    )
}

/** The prototype's `.tool`: an icon over a 10sp label, 47dp wide and 52dp tall, the armed one on the accent's tint. */
@Composable
private fun FocusToolButton(
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    icon: @Composable (tint: Color) -> Unit,
) {
    val palette = LocalPalette.current
    val tint = when { !enabled -> palette.disabled; active -> palette.accent; else -> palette.textDim }.toComposeColor()
    Column(
        Modifier.widthIn(min = 52.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(11.dp))
            .then(if (active) Modifier.background(palette.materialColors.primaryContainer.toComposeColor()) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { icon(tint) }
        Text(label, color = tint, fontSize = 10.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

/** `penIcon(k)` of the prototype, drawn path for path on its 32×40 box: a coloured body, its tip and a highlight. */
@Composable
private fun PenSilhouette(shape: PenShape, ink: Color) {
    val body = when (shape) {
        PenShape.HIGHLIGHT -> Color(0xFFE7B73C)
        PenShape.PENCIL -> Color(0xFF8A929F)
        PenShape.ERASER -> Color(0xFFD9A1AE)
        else -> ink
    }
    val tipFill = when (shape) {
        PenShape.ERASER -> Color(0xFFCFD5DF)
        PenShape.PENCIL -> Color(0xFFD3B38A)
        PenShape.HIGHLIGHT -> body
        else -> Color(0xFF9EA8B7)
    }
    val tip = remember(shape) {
        PathParser().parsePathString(
            when (shape) {
                PenShape.HIGHLIGHT -> "M8 26v11l16-6v-5"
                PenShape.ERASER -> "M11 23h10v12H11z"
                PenShape.FOUNTAIN -> "M8 26l8 13 8-13-8-4z"
                else -> "M11 26l5 12 5-12z"
            },
        ).toPath()
    }
    Canvas(Modifier.size(26.dp, 32.dp)) {
        scale(size.width / 32f, size.height / 40f, pivot = Offset.Zero) {
            val wide = shape == PenShape.HIGHLIGHT
            drawRoundRect(body, Offset(if (wide) 8f else 11f, 2f), Size(if (wide) 16f else 10f, 25f), CornerRadius(4f))
            drawPath(tip, tipFill)
            drawLine(Color.White.copy(alpha = 0.45f), Offset(14f, 6f), Offset(14f, 22f), 2f)
            if (shape == PenShape.FOUNTAIN) drawLine(Color(0xFF4D586A), Offset(16f, 26f), Offset(16f, 36f), 1f)
        }
    }
}

/** The prototype's "All tools" panel: floating at the top end over the page, three columns of every tool. */
@Composable
private fun MorePanel(t: FocusTools, onArm: (Tool) -> Unit, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    Popup(
        alignment = Alignment.TopEnd,
        offset = with(density) { IntOffset(-12.dp.roundToPx(), 78.dp.roundToPx()) },
        onDismissRequest = onClose,
        properties = PopupProperties(focusable = true),
    ) {
        val shape = RoundedCornerShape(17.dp)
        Column(
            Modifier.width(310.dp).heightIn(max = 560.dp)
                .shadow(12.dp, shape).clip(shape)
                .background(palette.surface.toComposeColor()).border(1.dp, palette.border.toComposeColor(), shape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 17.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.focus_all_tools), Modifier.weight(1f), color = palette.text.toComposeColor(),
                    fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em,
                )
                HeaderIcon(FocusIcons.close, stringResource(R.string.cancel), onClick = onClose)
            }
            Spacer(Modifier.height(12.dp))
            val entries = buildList<Triple<String, ImageVector, () -> Unit>> {
                add(Triple(stringResource(Tool.DASHED.labelRes), ImageVector.vectorResource(R.drawable.ic_stroke_dashed), { onArm(Tool.DASHED) }))
                add(Triple(stringResource(Tool.SPEED.labelRes), ImageVector.vectorResource(R.drawable.ic_stroke_speed), { onArm(Tool.SPEED) }))
                add(Triple(stringResource(R.string.tool_laser), FocusIcons.laser, { if (!t.laserOn) t.toggleLaser(); onClose() }))
                if (t.rulerOn != null) add(Triple(stringResource(R.string.tool_ruler), FocusIcons.ruler, { t.toggleRuler(); onClose() }))
                add(Triple(stringResource(Tool.TAPE.labelRes), FocusIcons.tape, { onArm(Tool.TAPE) }))
                add(Triple(stringResource(R.string.tool_wand), FocusIcons.spark, { t.toggleWand(); onClose() }))
                t.insertTable?.let { table -> add(Triple(stringResource(R.string.insert_table), FocusIcons.table, { onClose(); if (t.laserOn) t.toggleLaser(); table() })) }
                add(Triple(stringResource(R.string.focus_insert_image), FocusIcons.image, { onClose(); t.insertImage() }))
                add(Triple(stringResource(R.string.take_photo), XnotesIcons.camera, { onClose(); t.takePhoto() }))
                add(Triple(stringResource(R.string.focus_insert_audio), XnotesIcons.music, { onClose(); t.insertAudio() }))
                add(Triple(stringResource(R.string.focus_record_audio), XnotesIcons.mic, { onClose(); t.recordAudio() }))
                t.noteTools.forEach { tool -> add(Triple(stringResource(tool.labelRes), toolGlyph(tool), { onArm(tool) })) }
            }
            ProfilesSection(t, onClose)
            Spacer(Modifier.height(10.dp))
            FeelSection(t)
            Spacer(Modifier.height(10.dp))
            entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { (label, icon, act) ->
                        Box(Modifier.weight(1f)) {
                            Column(
                                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(11.dp))
                                    .clickable(role = Role.Button, onClick = act).padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                            ) {
                                Icon(icon, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(23.dp))
                                Text(label, color = palette.textDim.toComposeColor(), fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private fun toolGlyph(tool: Tool): ImageVector = when (tool) {
    Tool.INSERT_SPACE -> XnotesIcons.insertSpace
    Tool.MARKUP -> XnotesIcons.markup
    else -> XnotesIcons.edit
}

private fun Modifier.bottomHairline(color: Color): Modifier = drawBehind {
    drawLine(color, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
}


/** The tool profiles: a tap sets the pens and the tool to a kind of work, a long press saves what is set now over it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProfilesSection(t: FocusTools, onClose: () -> Unit) {
    val palette = LocalPalette.current
    var saving by remember { mutableStateOf<String?>(null) }
    Text(
        stringResource(R.string.profiles), color = palette.textDim.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 6.dp),
    )
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FocusKit.IDS.forEach { id ->
            val name = stringResource(profileName(id))
            val own = id in FocusKit.saved
            Box {
                Text(
                    name, color = palette.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(palette.surfaceHi.toComposeColor())
                        .border(if (own) 1.5.dp else 1.dp, (if (own) palette.accent else palette.border).toComposeColor(), RoundedCornerShape(50))
                        .combinedClickable(role = Role.Button, onLongClick = { saving = id }) { applyProfile(t, id); onClose() }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
                DropdownMenu(expanded = saving == id, onDismissRequest = { saving = null }) {
                    MenuItem(stringResource(R.string.profile_save_here), XnotesIcons.save, onClick = { saveProfile(t, id); saving = null })
                    if (own) MenuItem(stringResource(R.string.profile_reset), XnotesIcons.undo, onClick = { FocusKit.saved.remove(id); saving = null })
                }
            }
        }
    }
}

/** The writing feels; none is marked while the pens were set by hand. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FeelSection(t: FocusTools) {
    val palette = LocalPalette.current
    var now by remember { mutableStateOf(WritingFeel.of(t.host::toolConfig)) }
    Text(
        stringResource(R.string.writing_feel) + (if (now == null) " · " + stringResource(R.string.feel_custom) else ""),
        color = palette.textDim.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 6.dp),
    )
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WritingFeel.entries.forEach { feel ->
            val on = feel == now
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50))
                    .background((if (on) palette.materialColors.primaryContainer else palette.surfaceHi).toComposeColor())
                    .border(if (on) 1.5.dp else 1.dp, (if (on) palette.accent else palette.border).toComposeColor(), RoundedCornerShape(50))
                    .clickable(role = Role.RadioButton) { feel.applyTo(t.host); now = feel }
                    .semantics { selected = on }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(feel.label), color = (if (on) palette.accent else palette.text).toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

private fun profileName(id: String): Int = when (id) {
    "notes" -> R.string.profile_notes
    "math" -> R.string.profile_math
    "engineering" -> R.string.profile_engineering
    "review" -> R.string.profile_review
    else -> R.string.profile_focus
}

/** Set every pen the profile names to its colour and width, then arm the profile's tool. */
private fun applyProfile(t: FocusTools, id: String) {
    val p = FocusKit.profile(id)
    p.pens.forEach { (tool, pen) ->
        val cfg = t.host.toolConfig(tool)
        t.host.updateToolConfig(tool, cfg.copy(baseWidth = ToolConversions.snapWidth(tool, pen.width), colorOverride = pen.color))
    }
    t.arm(p.tool)
}

/** Keep what the ink tools are set to now (each one's colour and width) as profile [id]. */
private fun saveProfile(t: FocusTools, id: String) {
    val now = t.colors.getOrNull(t.activeColor)
    val pens = INK_TOOLS.associateWith { tool ->
        val cfg = t.host.toolConfig(tool)
        com.xnotes.settings.ProfilePen(cfg.colorOverride ?: now, cfg.baseWidth)
    }
    FocusKit.saved[id] = com.xnotes.settings.ToolProfile(if (t.tool in INK_TOOLS) t.tool else Tool.PEN, pens)
}
