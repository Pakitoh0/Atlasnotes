package com.atlasnotes.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.atlasnotes.settings.ToolbarLook
import com.atlasnotes.settings.ToolbarPosition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.MarkupMode
import com.atlasnotes.core.tools.Tool
import androidx.compose.ui.semantics.contentDescription
import kotlin.math.abs
import kotlin.math.roundToInt
import com.atlasnotes.core.tools.ToolDefaults
import com.atlasnotes.core.tools.ToolConversions
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.settings.Addon
import com.atlasnotes.settings.AppTheme
import com.atlasnotes.core.shapes.ConnectorPresets
import com.atlasnotes.core.tools.ShapeConfig
import androidx.compose.foundation.layout.FlowRow
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.LocalAppTheme
import com.atlasnotes.ui.theme.LocalTitleFont
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.titleWeight
import com.atlasnotes.ui.theme.toComposeColor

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
    /** What the theme puts at hand, in More when the bar does not already hold it. */
    val themeTools: List<ThemeTool> = emptyList(),
    /** Runs a theme tool that works on what the lasso holds, or hands over the lasso when it holds nothing. */
    val onSelection: (ThemeTool) -> Unit = {},
    /** The theme functions that are on and work here; [onAddon] runs one. */
    val addons: List<Addon> = emptyList(),
    val onAddon: (Addon) -> Unit = {},
)

/** One thing the theme's trade reaches for; all of them are tools the app already had. */
internal enum class ThemeTool(val label: Int, val icon: ImageVector) {
    STICKY(R.string.focus_tool_sticky, FocusIcons.note),
    TEXT(R.string.focus_tool_text, FocusIcons.text),
    SHAPE(R.string.focus_tool_shape, FocusIcons.shape),
    TABLE(R.string.insert_table, FocusIcons.table),
    CALCULATE(R.string.calculate, FocusIcons.sigma),
    LINK(R.string.theme_tool_link, FocusIcons.link),
    EYEDROPPER(R.string.theme_tool_eyedropper, AtlasNotesIcons.eyedropper),
}

/** The tools of [theme] the app already had, beside its [com.atlasnotes.settings.Addon]s; Nórdico has none. */
internal fun themeTools(theme: AppTheme): List<ThemeTool> = when (theme) {
    AppTheme.PREDETERMINADO, AppTheme.FOCUS -> listOf(ThemeTool.STICKY, ThemeTool.TEXT, ThemeTool.SHAPE)
    AppTheme.NORDICO -> emptyList()
    AppTheme.TERMINAL -> listOf(ThemeTool.TABLE)
    AppTheme.PLANO -> listOf(ThemeTool.SHAPE, ThemeTool.CALCULATE)
    AppTheme.TEOREMA -> listOf(ThemeTool.CALCULATE)
    AppTheme.MANUSCRITO -> emptyList()
    AppTheme.ESTUDIO -> listOf(ThemeTool.LINK, ThemeTool.EYEDROPPER)
}

/** Which pen silhouette the prototype draws (`penIcon(k)`). */
private enum class PenShape { PEN, HIGHLIGHT, ERASER }

/** The bar's ink tools (owner, 16 dic 2026): the pen, whose panel holds the other instruments, the highlighter and the eraser. */
private data class InkSlot(val shape: PenShape, val tool: Tool, val label: Int)

private val INK_SLOTS = listOf(
    InkSlot(PenShape.PEN, Tool.PEN, R.string.focus_tool_pen),
    InkSlot(PenShape.HIGHLIGHT, Tool.HIGHLIGHTER, R.string.focus_tool_highlighter),
    InkSlot(PenShape.ERASER, Tool.ERASER, R.string.focus_tool_eraser),
)

// --- header ---

/** The prototype's `editor-top`: 56dp, back on a soft tile, the name over "Local editing", then the document's actions. */
@Composable
internal fun FocusDocumentHeader(
    title: String,
    onBack: () -> Unit,
    saveFailed: Boolean,
    focusOn: Boolean,
    onFocus: () -> Unit,
    onIndex: (() -> Unit)? = null,
    indexOn: Boolean = false,
    /** Undo and redo, here while the bar is too short for them. */
    history: (@Composable () -> Unit)? = null,
    options: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val look = LocalAppTheme.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(palette.surface.toComposeColor())
            .then(if (look.edge == 0f) Modifier else Modifier.bottomHairline(palette.border.toComposeColor()))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val back = stringResource(R.string.focus_back_library)
        Box(
            Modifier.size(44.dp).clip(controlShape(12)).background(palette.surfaceHi.toComposeColor())
                .clickable(role = Role.Button, onClickLabel = back, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(FocusIcons.back, back, tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title.ifBlank { stringResource(R.string.untitled) }, color = palette.text.toComposeColor(),
                fontSize = 16.sp, fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.SemiBold), letterSpacing = (-0.015).em, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (saveFailed) {
                Text(
                    stringResource(R.string.focus_save_failed), color = palette.danger.toComposeColor(),
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        history?.invoke()
        if (onIndex != null) HeaderIcon(FocusIcons.index, stringResource(R.string.focus_index), active = indexOn, onClick = onIndex)
        HeaderIcon(FocusIcons.focus, stringResource(R.string.focus_focus_mode), active = focusOn, onClick = onFocus)
        options()
    }
}

@Composable
internal fun HeaderIcon(icon: ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(44.dp).clip(controlShape(12))
            .focusSelection(active)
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

@Composable
internal fun FocusToolbar(
    t: FocusTools,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPlace: (ToolbarPosition) -> Unit,
    /** The header is away, so a short bar's undo and redo go in More. */
    historyInMore: Boolean = false,
) {
    val short = LocalAppTheme.current.pill
    // A tool's controls open only on a second tap, or from the sliders (prototype: no panel on arming).
    var config by remember { mutableStateOf<Tool?>(null) }
    var more by remember { mutableStateOf(false) }
    val ink = t.colors.getOrNull(t.activeColor) ?: Rgba(0x31, 0x5f, 0xc0)
    // The pen button stands for its stroke types: it shows, opens and arms the one last in hand.
    var lastPen by remember { mutableStateOf(Tool.PEN) }
    if (t.tool in PEN_FAMILY && t.tool != lastPen) SideEffect { lastPen = t.tool }
    val pen = if (t.tool in PEN_FAMILY) t.tool else lastPen
    // Disappearing ink has no button here: left on from a split's bar, it could not be turned off.
    LaunchedEffect(t.wandOn) { if (t.wandOn) t.toggleWand() }
    fun armed(tool: Tool) = t.tool == tool && !t.laserOn && !(tool == Tool.TEXT_BOX && t.stickyOn)
    // A new stroke type keeps the colour the pen draws in, never a stale one of its own.
    fun carryInk(to: Tool) {
        for ((o, pin) in penSwitchPin(pen, to, PEN_FAMILY.associateWith { t.host.toolConfig(it).colorOverride }))
            t.host.updateToolConfig(o, t.host.toolConfig(o).copy(colorOverride = pin))
    }
    fun press(tool: Tool) {
        if (armed(tool)) config = tool else { if (t.laserOn) t.toggleLaser(); carryInk(tool); t.arm(tool); config = null }
    }
    fun use(addon: Addon) {
        if (t.laserOn) t.toggleLaser()
        if (addon == Addon.CONNECTOR) {
            // The shape tool draws them: it takes the connector up when a shape was last in hand.
            val shape = t.host.hostShapeConfig
            if (shape.connector != null) press(Tool.SHAPE)
            else { t.host.updateShapeConfig(shape.choose(ConnectorPresets.byKey("conn_elbow_arrow")!!)); if (!armed(Tool.SHAPE)) press(Tool.SHAPE) }
        } else t.onAddon(addon)
    }
    fun use(tool: ThemeTool) {
        val shape = t.host.hostShapeConfig
        when (tool) {
            ThemeTool.STICKY -> { if (t.laserOn) t.toggleLaser(); t.armSticky?.invoke() }
            ThemeTool.TEXT -> t.textTool?.let(::press)
            // The shape tool draws both: each button puts back its own kind when the other was last in hand.
            ThemeTool.SHAPE -> if (shape.connector != null) { t.host.updateShapeConfig(shape.copy(preset = ShapeConfig().preset)); if (!armed(Tool.SHAPE)) press(Tool.SHAPE) } else press(Tool.SHAPE)
            ThemeTool.TABLE -> { if (t.laserOn) t.toggleLaser(); t.insertTable?.invoke() }
            ThemeTool.CALCULATE, ThemeTool.LINK -> { if (t.laserOn) t.toggleLaser(); t.onSelection(tool) }
            ThemeTool.EYEDROPPER -> { val i = t.host.hostActiveColorIndex; Eyedropper.arm { c -> t.host.setSwatchColor(i, c); t.host.rememberSwatchColor(i) } }
        }
    }
    val lasso = rememberSelectionTool(t.tool)
    // With the eraser or the lasso in hand a colour is meant for the pen last used, never for no pen at all.
    var lastInk by remember { mutableStateOf(Tool.PEN) }
    if (t.tool in INK_TOOLS && t.tool != lastInk) SideEffect { lastInk = t.tool }
    val inkTarget = if (t.tool == Tool.MARKUP) Tool.HIGHLIGHTER else if (t.tool in INK_TOOLS) t.tool else lastInk
    // Reserve long presses for tool descriptions. Edge selection stays reachable while scrolling.
    CompositionLocalProvider(LocalToolbarMove provides null) {
        ToolbarFrame(trailing = if (short) null else ({
            FocusToolButton(stringResource(R.string.undo), false, canUndo, onUndo) {
                Icon(FocusIcons.undo, null, tint = it, modifier = Modifier.size(barDp(22)))
            }
            FocusToolButton(stringResource(R.string.redo), false, canRedo, onRedo) {
                Icon(FocusIcons.redo, null, tint = it, modifier = Modifier.size(barDp(22)))
            }
            DockButton(onPlace)
        })) {
            ToolGroup(last = short) {
                INK_SLOTS.forEach { slot ->
                    val tool = if (slot.tool == Tool.PEN) pen else slot.tool
                    Box {
                        // A calligraphy or taper pen still in hand from before has no button of its own: the pen's stands for it.
                        val held = armed(tool) || slot.tool == Tool.PEN && !t.laserOn && (t.tool == Tool.CALLIGRAPHY || t.tool == Tool.TAPER)
                        FocusToolButton(stringResource(if (tool != slot.tool) tool.labelRes else slot.label), held, onClick = { press(tool) }) { _ ->
                            // Each pen shows the colour it draws in, which is its own once another was picked.
                            // Sketch B (owner, 16 dic 2026): the pen button shows the carousel instrument in hand.
                            val (fill, nib, outline) = instrumentLayers(tool)
                            val tint = when (slot.shape) {
                                PenShape.HIGHLIGHT -> Color(0xFFE7B73C)
                                PenShape.ERASER -> Color(0xFFE58AA8)
                                else -> (t.host.toolConfig(tool).colorOverride ?: ink).toComposeColor()
                            }
                            LayeredIcon(fill, nib, outline, tint, barDp(32))
                        }
                        // Picking another stroke type rebuilds the panel for it, so the pick shows as marked.
                        if (config == tool) ToolControls(t, tool, onPenType = { p -> carryInk(p); t.arm(p); config = p }) { config = null }
                    }
                }
                if (!short) {
                    Box {
                        FocusToolButton(stringResource(R.string.focus_tool_lasso), armed(lasso), onClick = { press(lasso) }) { tint ->
                            Icon(if (lasso == Tool.SELECT) AtlasNotesIcons.selectRect else FocusIcons.lasso, null, tint = tint, modifier = Modifier.size(barDp(23)))
                        }
                        if (config in SELECTIONS) ToolControls(t, lasso) { config = null }
                    }
                    FocusToolButton(stringResource(R.string.focus_tool_move), armed(Tool.PAN), onClick = { press(Tool.PAN) }) { tint ->
                        Icon(FocusIcons.hand, null, tint = tint, modifier = Modifier.size(barDp(23)))
                    }
                }
            }
            if (short) {
                InkDot(t, inkTarget)
            } else {
                ToolGroup { InkSwatches(t, inkTarget) }
                ToolGroup { FocusWidthPresets(t.host, t.tool) }
                ToolGroup {
                    // A board has no text tool: it is left out rather than shown dead.
                    t.armSticky?.let { sticky ->
                        FocusToolButton(
                            stringResource(R.string.focus_tool_sticky), t.stickyOn && !t.laserOn,
                            onClick = { if (t.laserOn) t.toggleLaser(); sticky() },
                        ) { tint -> Icon(FocusIcons.note, null, tint = tint, modifier = Modifier.size(barDp(23))) }
                    }
                    t.textTool?.let { text ->
                        FocusToolButton(stringResource(R.string.focus_tool_text), armed(text), onClick = { press(text) }) { tint ->
                            Icon(FocusIcons.text, null, tint = tint, modifier = Modifier.size(barDp(23)))
                        }
                    }
                    Box {
                        FocusToolButton(stringResource(R.string.focus_tool_shape), armed(Tool.SHAPE), onClick = { press(Tool.SHAPE) }) { tint ->
                            Icon(FocusIcons.shape, null, tint = tint, modifier = Modifier.size(barDp(23)))
                        }
                        if (config == Tool.SHAPE) ToolControls(t, Tool.SHAPE) { config = null }
                    }
                }
            }
            if (!short && t.addons.isNotEmpty()) ToolGroup {
                var open by remember { mutableStateOf(false) }
                Box {
                    FocusToolButton(stringResource(R.string.addons), false, onClick = { open = true }) {
                        Icon(FocusIcons.addons, null, tint = it, modifier = Modifier.size(barDp(22)))
                    }
                    if (open) ToolMenu(stringResource(R.string.addons), { open = false }, width = 310.dp) { ToolGrid(addonEntries(t.addons) { open = false; use(it) }) }
                }
            }
            ToolGroup(last = true) {
                // More lights up while the tool in hand is one only it offers (prototype: `current-more`).
                val moreOnly = setOf(Tool.TAPE, Tool.INSERT_SPACE, Tool.MARKUP) +
                    if (short) SELECTIONS + Tool.PAN + Tool.TEXT_BOX + Tool.SHAPE else emptySet()
                val inMore = t.laserOn || t.tool in moreOnly && !(t.tool == Tool.TEXT_BOX && t.stickyOn)
                Box {
                    FocusToolButton(stringResource(R.string.more), inMore, onClick = { more = true }) {
                        Icon(FocusIcons.more, null, tint = it, modifier = Modifier.size(barDp(22)))
                    }
                    if (more) MorePanel(
                        t, onArm = { press(it); more = false }, onClose = { more = false },
                        onTheme = { more = false; use(it) }, onAddon = { more = false; use(it) },
                        lasso = lasso.takeIf { short },
                        history = if (short && historyInMore) listOf(
                            Triple(R.string.undo, FocusIcons.undo, onUndo.takeIf { canUndo }), Triple(R.string.redo, FocusIcons.redo, onRedo.takeIf { canRedo }),
                        ) else emptyList(),
                        onPlace = onPlace.takeIf { short },
                    )
                }
                // The controls of what a short bar keeps in More.
                if (short && config in SELECTIONS) {
                    Box { ToolControls(t, lasso) { config = null } }
                } else if (short && config == Tool.SHAPE) {
                    Box { ToolControls(t, Tool.SHAPE) { config = null } }
                }
            }
        }
    }
    // The tool settings of a tool armed from More (dashed, speed, tape…) open on its second tap there.
    val c = config
    if (c != null && INK_SLOTS.none { it.tool == c } && c !in PEN_FAMILY && c != Tool.SHAPE && c !in SELECTIONS) {
        Box { ToolControls(t, c) { config = null } }
    }
}

/** The bar's own swatches: a tap arms one for [target], a tap on the armed one opens the picker to change it. */
@Composable
private fun InkSwatches(t: FocusTools, target: Tool) {
    val palette = LocalPalette.current
    var editing by remember { mutableStateOf<Int?>(null) }
    val change = stringResource(R.string.focus_change_color)
    // A pick recolours that pen, or the whole carousel for one of its instruments (owner, 16 dic 2026);
    // every other pen is pinned at the colour it draws in now.
    fun isolate() {
        val now = t.colors.getOrNull(t.activeColor) ?: return
        val pins = INK_TOOLS.associateWith { t.host.toolConfig(it).colorOverride }
        for ((o, pin) in pinChanges(inkGroup(target), pins, now)) t.host.updateToolConfig(o, t.host.toolConfig(o).copy(colorOverride = pin))
    }
    val own = t.host.toolConfig(target).colorOverride
    val shownOn = if (own == null) t.activeColor else t.host.shownSwatches.indexOf(own)
    t.host.shownSwatches.forEachIndexed { i, c ->
        val on = i == shownOn
        val name = "#%02X%02X%02X".format(c.r, c.g, c.b)
        Box {
            Box(
                Modifier.size(barDp(48))
                    .clickable(role = Role.Button, onClickLabel = if (on) change else name) {
                        isolate()
                        t.host.setSwatchColor(i, c)
                        if (on) editing = i
                    }
                    .semantics { selected = on; contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(barDp(27)).clip(CircleShape)
                        .border(if (on) 2.dp else 1.dp, (if (on) palette.accent else palette.border).toComposeColor(), CircleShape)
                        .padding(2.dp).clip(CircleShape).background(c.toComposeColor()),
                )
            }
            if (editing == i) ColorSwitcherPopup(t.host, i) { editing = null }
        }
    }
}

/** A short bar's one dot, in the colour [target] draws in: it opens the six colours and the three widths. */
@Composable
private fun InkDot(t: FocusTools, target: Tool) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val color = t.host.toolConfig(target).colorOverride ?: t.colors.getOrNull(t.activeColor) ?: return
    val label = stringResource(R.string.ink_dot)
    Box {
        FocusToolButton(label, false, onClick = { open = true }) {
            Box(
                Modifier.size(barDp(27)).clip(CircleShape).border(1.dp, palette.border.toComposeColor(), CircleShape)
                    .padding(2.dp).clip(CircleShape).background(color.toComposeColor()),
            )
        }
        if (open) ToolMenu(label, { open = false }, width = barDp(48) * t.host.shownSwatches.size.coerceIn(4, 6) + 20.dp) {
            FlowRow { InkSwatches(t, target) }
            Row { FocusWidthPresets(t.host, if (t.tool == Tool.ERASER) t.tool else target) }
        }
    }
}

/** The very popups the old bars open for a tool, so the controls never drift from the engine's. */
@Composable
private fun ToolControls(t: FocusTools, tool: Tool, onPenType: (Tool) -> Unit = t.arm, onDismiss: () -> Unit) {
    when {
        tool == Tool.ERASER -> EraserConfigPopup(t.host, onDismiss)
        tool == Tool.SHAPE -> ShapeConfigPopup(t.host, onDismiss)
        tool == Tool.SELECT || tool == Tool.LASSO -> SelectionPopup(t, onDismiss)
        tool == Tool.TAPE -> TapeConfigPopup(t.host, onDismiss)
        tool.isStroke -> ToolConfigPopup(
            t.host, tool, onPenType = if (tool in PEN_FAMILY) onPenType else null, nibs = true,
            onSnapToText = if (tool == Tool.HIGHLIGHTER && Tool.MARKUP in t.noteTools) ({ t.armTextHighlight(); onDismiss() }) else null,
            onDismiss = onDismiss,
        )
        else -> onDismiss()
    }
}

/** The PDF text markup in the highlighter's place, set to highlight; it marks in the highlighter's colour. */
private fun FocusTools.armTextHighlight() {
    host.updateToolConfig(Tool.MARKUP, host.toolConfig(Tool.MARKUP).copy(markupMode = MarkupMode.HIGHLIGHT))
    arm(Tool.MARKUP)
}

/** The two selections the one lasso button stands for. */
private val SELECTIONS = setOf(Tool.LASSO, Tool.SELECT)

/** The stroke types behind the pen button, the fountain nib included. */
private val PEN_FAMILY = PEN_TOOLS - Tool.CALLIGRAPHY - Tool.TAPER + Tool.FOUNTAIN

/** The pin [to] takes when the pen switches to it from [from]: the colour [from] draws in, or none if that is already its own. */
internal fun penSwitchPin(from: Tool, to: Tool, pins: Map<Tool, Rgba?>): Map<Tool, Rgba?> =
    if (from == to || to !in pins || from !in pins || pins[to] == pins[from]) emptyMap() else mapOf(to to pins[from])

/** The tools that leave ink, each with its own colour. */
private val INK_TOOLS = PEN_TOOLS + listOf(Tool.HIGHLIGHTER, Tool.FOUNTAIN)

/** The pens one swatch tap recolours: the whole carousel for any of its instruments, else [target] alone. */
internal fun inkGroup(target: Tool): Set<Tool> = if (target in PEN_FAMILY) PEN_FAMILY.toSet() else setOf(target)

/** The pins a swatch tap for [group] changes: it follows the bar again, every other free pen keeps [now]. */
internal fun pinChanges(group: Set<Tool>, pins: Map<Tool, Rgba?>, now: Rgba): Map<Tool, Rgba?> = buildMap {
    for ((tool, pin) in pins) {
        if (tool in group && pin != null) put(tool, null)
        if (tool !in group && pin == null) put(tool, now)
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

internal fun slotWidth(tool: Tool, slot: Int): Double =
    FocusKit.slots[FocusKit.slotKey(tool, slot)] ?: ToolConversions.snapWidth(tool, ToolDefaults.configFor(tool).baseWidth * SIZE_FACTORS[slot])

/** The quick size [width] is, or the nearest one when it is none of them. */
internal fun nearestSlot(tool: Tool, width: Double): Int = SIZE_FACTORS.indices.minBy { abs(slotWidth(tool, it) - width) }

/**
 * Fine, medium and thick for the tool in hand, the toolbar's quick sizes; dimmed while the tool has no width.
 * A tap applies one; a second tap, or a long press, opens a slider that changes what that size means.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FocusWidthPresets(host: ToolPopupHost, tool: Tool) {
    val palette = LocalPalette.current
    val sized = tool in INK_TOOLS || tool == Tool.ERASER
    val current = host.toolConfig(tool).baseWidth
    var editing by remember(tool) { mutableStateOf<Int?>(null) }
    // (label, drawn line thickness in dp)
    listOf(R.string.width_thin to 2, R.string.width_medium to 4, R.string.width_thick to 7).forEachIndexed { slot, (label, line) ->
        val width = slotWidth(tool, slot)
        val on = sized && abs(current - width) < ToolConversions.WIDTH_STEP / 2
        val name = stringResource(label)
        Box {
            Box(
                Modifier.size(barDp(48)).clip(controlShape(11))
                    .focusSelection(on)
                    .combinedClickable(
                        enabled = sized, role = Role.RadioButton,
                        onLongClick = { editing = slot },
                        onClick = {
                            if (on) editing = slot else host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = width))
                        },
                    )
                    .semantics { contentDescription = name; selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.width(barDp(22)).height(line.dp).clip(RoundedCornerShape(50))
                        .background((if (!sized) palette.disabled else if (on) palette.accent else palette.textDim).toComposeColor()),
                )
            }
            if (editing == slot) {
                ToolMenu(name, { editing = null }) {
                    if (tool.isStroke) {
                        val cfg = host.toolConfig(tool)
                        StrokePreview(tool, cfg.copy(baseWidth = width, rgba = cfg.colorOverride ?: host.hostToolbarColors.getOrNull(host.hostActiveColorIndex) ?: cfg.rgba), host)
                    }
                    val readout = if (tool == Tool.ERASER) eraserReadout(host.toolConfig(tool).scale, host.hostZoom) else null
                    InkWidthSlider(tool, width.toFloat(), readout) {
                        FocusKit.slots[FocusKit.slotKey(tool, slot)] = it.toDouble()
                        host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = it.toDouble()))
                    }
                }
            }
        }
    }
}

/** [size] dp of the original bar, at the size the bar is set to. */
@Composable
private fun barDp(size: Int): Dp = size.dp * LocalBar.current.scale

/** How much a [screen] shrinks to fit [maxWidth] by [maxHeight]; one factor for both sides, so nothing on it changes proportion. */
internal fun sampleScale(screen: IntSize, maxWidth: Int, maxHeight: Int): Float =
    minOf(1f, maxWidth / screen.width.toFloat(), maxHeight / screen.height.toFloat())

/**
 * A note's whole screen in miniature, for Preferences: its own header and bar as [look] draws it, laid out at their
 * real size and shrunk together, so the bar takes the share of the drawing it takes of the screen. No touch, focus or name.
 */
@Composable
internal fun ToolbarSample(editor: Editor, look: ToolbarLook) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    // Out of fullscreen a note has the window less the system's bars.
    val bars = if (editor.fullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.systemBars
    val screen = with(LocalDensity.current) {
        val window = LocalWindowInfo.current.containerSize
        IntSize(window.width - bars.getLeft(this, LayoutDirection.Ltr) - bars.getRight(this, LayoutDirection.Ltr), window.height - bars.getTop(this) - bars.getBottom(this))
    }
    if (screen.width <= 0 || screen.height <= 0) return
    Box(
        Modifier.clip(shape).border(1.dp, palette.border.toComposeColor(), shape)
            .focusProperties { canFocus = false }.clearAndSetSemantics {},
    ) {
        Column(
            Modifier.layout { measurable, room ->
                val k = sampleScale(screen, room.maxWidth, SAMPLE_HEIGHT.roundToPx())
                val note = measurable.measure(Constraints.fixed(screen.width, screen.height))
                layout((screen.width * k).roundToInt(), (screen.height * k).roundToInt()) {
                    note.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }
                }
            }.background(palette.desk.toComposeColor()),
        ) {
            // A short bar leaves undo and redo to the header, as in a note.
            val history: @Composable () -> Unit = { HeaderIcon(FocusIcons.undo, "") {}; HeaderIcon(FocusIcons.redo, "") {} }
            FocusDocumentHeader("", onBack = {}, saveFailed = false, focusOn = false, onFocus = {}, onIndex = {}, history = history.takeIf { LocalAppTheme.current.pill }) {
                HeaderIcon(FocusIcons.more, "") {}
            }
            CompositionLocalProvider(LocalToolbarLook provides look) {
                ToolbarAround(
                    bar = {
                        FocusToolbar(
                            FocusTools(
                                host = editor, tool = Tool.PEN, arm = {}, colors = editor.toolbarColors, activeColor = editor.activeColorIndex,
                                laserOn = false, toggleLaser = {}, wandOn = false, toggleWand = {}, armSticky = {}, stickyOn = false,
                                textTool = Tool.TEXT_BOX, rulerOn = null, toggleRuler = {}, insertImage = {}, takePhoto = {},
                                insertAudio = {}, recordAudio = {}, noteTools = emptyList(),
                            ),
                            canUndo = true, canRedo = true, onUndo = {}, onRedo = {}, onPlace = {},
                        )
                    },
                    onCover = { _, _, _, _ -> }, onPlace = { _, _ -> },
                ) { bar ->
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(LocalToolbarCover.current).fillMaxSize().padding(vertical = 40.dp).background(palette.paper.toComposeColor()))
                        bar()
                    }
                }
            }
        }
        Box(Modifier.matchParentSize().keepsTouches())
    }
}

/** The tallest the miniature gets: a third of a tablet held upright. */
private val SAMPLE_HEIGHT = 460.dp

@Composable
private fun ToolGroup(last: Boolean = false, content: @Composable () -> Unit) {
    Island(content)
    if (!last) Separator()
}

@Composable
private fun DockButton(onPlace: (ToolbarPosition) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val edge = LocalToolbarLook.current.position
    Box {
        FocusToolButton(stringResource(R.string.pref_toolbar_position), false, onClick = { open = true }) { tint ->
            Canvas(Modifier.size(barDp(22))) {
                val w = size.width
                drawRoundRect(tint, cornerRadius = CornerRadius(w * .16f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                val horizontal = !edge.vertical
                val x = if (edge == ToolbarPosition.RIGHT) .66f else .14f
                val y = if (edge == ToolbarPosition.BOTTOM) .66f else .14f
                drawRoundRect(tint, Offset(x*w, y*w), if (horizontal) Size(.72f*w,.2f*w) else Size(.2f*w,.72f*w), CornerRadius(.06f*w))
            }
        }
        DropdownMenu(open, { open = false }) {
            listOf(ToolbarPosition.TOP to R.string.edge_top, ToolbarPosition.BOTTOM to R.string.edge_bottom,
                ToolbarPosition.LEFT to R.string.edge_left, ToolbarPosition.RIGHT to R.string.edge_right).forEach { (position, name) ->
                DropdownMenuItem(text = { Text(stringResource(name)) }, selected = edge == position,
                    onClick = { open = false; onPlace(position) })
            }
        }
    }
}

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
    val context = LocalContext.current
    Tooltip(label) {
        Box(
            Modifier.size(barDp(48)).clip(controlShape(11))
                .focusSelection(active)
                .combinedClickable(enabled = enabled, role = Role.Button, onClick = onClick,
                    onLongClickLabel = label,
                    onLongClick = { android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show() })
                .semantics { selected = active; contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { icon(tint) }
    }
}

@Composable
private fun MorePanel(
    t: FocusTools,
    onArm: (Tool) -> Unit,
    onClose: () -> Unit,
    onTheme: (ThemeTool) -> Unit,
    onAddon: (Addon) -> Unit,
    /** The selection tool, when the bar is too short to hold it and the others a full one has. */
    lasso: Tool?,
    history: List<Triple<Int, ImageVector, (() -> Unit)?>>,
    onPlace: ((ToolbarPosition) -> Unit)?,
) {
    ToolMenu(stringResource(R.string.focus_all_tools), onClose, width = 310.dp) {
        val entries = buildList<Triple<String, ImageVector, () -> Unit>> {
            history.forEach { (label, icon, act) -> if (act != null) add(Triple(stringResource(label), icon, act)) }
            val short = lasso != null
            if (lasso != null) {
                add(Triple(stringResource(R.string.focus_tool_lasso), if (lasso == Tool.SELECT) AtlasNotesIcons.selectRect else FocusIcons.lasso, { onArm(lasso) }))
                add(Triple(stringResource(R.string.focus_tool_move), FocusIcons.hand, { onArm(Tool.PAN) }))
            }
            // What a full bar would hold on a short one; on a full one, what the theme adds to it.
            val held = listOfNotNull(ThemeTool.STICKY.takeIf { t.armSticky != null }, ThemeTool.TEXT.takeIf { t.textTool != null }, ThemeTool.SHAPE)
            val offered = if (short) held else t.themeTools - held.toSet()
            offered.filterNot { it == ThemeTool.TABLE || it == ThemeTool.TEXT && t.textTool == null }
                // Beside the typed text it needs its full name.
                .forEach { tool -> add(Triple(stringResource(if (tool == ThemeTool.TEXT) R.string.tool_text_box else tool.label), tool.icon, { onTheme(tool) })) }
            // Calligraphy, taper and disappearing ink are no longer offered (owner, 26 dic 2026); their ink still opens and draws.
            add(Triple(stringResource(R.string.tool_laser), FocusIcons.laser, { if (!t.laserOn) t.toggleLaser(); onClose() }))
            if (t.rulerOn != null) add(Triple(stringResource(R.string.tool_ruler), FocusIcons.ruler, { t.toggleRuler(); onClose() }))
            add(Triple(stringResource(Tool.TAPE.labelRes), FocusIcons.tape, { onArm(Tool.TAPE) }))
            t.insertTable?.let { table -> add(Triple(stringResource(R.string.insert_table), FocusIcons.table, { onClose(); if (t.laserOn) t.toggleLaser(); table() })) }
            add(Triple(stringResource(R.string.focus_insert_image), FocusIcons.image, { onClose(); t.insertImage() }))
            add(Triple(stringResource(R.string.take_photo), AtlasNotesIcons.camera, { onClose(); t.takePhoto() }))
            add(Triple(stringResource(R.string.focus_insert_audio), AtlasNotesIcons.music, { onClose(); t.insertAudio() }))
            add(Triple(stringResource(R.string.focus_record_audio), AtlasNotesIcons.mic, { onClose(); t.recordAudio() }))
            t.noteTools.forEach { tool -> add(Triple(stringResource(tool.labelRes), toolGlyph(tool), { onArm(tool) })) }
            // A short bar has no button for them.
            if (short) addAll(addonEntries(t.addons, onAddon))
        }
        ToolGrid(entries)
        if (onPlace != null) MenuRow(stringResource(R.string.pref_toolbar_position)) { DockButton { onClose(); onPlace(it) } }
    }
}

@Composable
private fun addonEntries(addons: List<Addon>, onPick: (Addon) -> Unit): List<Triple<String, ImageVector, () -> Unit>> =
    addons.map { addon -> Triple(stringResource(addon.label), addon.icon, { onPick(addon) }) }

/** Tools by name under their icon, three to a row. */
@Composable
private fun ToolGrid(entries: List<Triple<String, ImageVector, () -> Unit>>) {
    val palette = LocalPalette.current
    entries.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.forEach { (label, icon, act) ->
                Box(Modifier.weight(1f)) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(controlShape(11))
                            .clickable(role = Role.Button, onClick = act).padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        Icon(icon, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(23.dp))
                        Text(label, color = palette.text.toComposeColor(), fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private fun toolGlyph(tool: Tool): ImageVector = when (tool) {
    Tool.INSERT_SPACE -> AtlasNotesIcons.insertSpace
    Tool.MARKUP -> AtlasNotesIcons.markup
    else -> AtlasNotesIcons.edit
}

private fun Modifier.bottomHairline(color: Color): Modifier = drawBehind {
    drawLine(color, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
}


