package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolbarItem
import com.xnotes.settings.ToolbarSize
import com.xnotes.ui.icons.FocusIcons
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

private val documentActions = setOf(ToolbarItem.HOME, ToolbarItem.UNDO, ToolbarItem.REDO)

/** Which tool a toolbar item arms, for the items that are simply a tool button. */
private val CANVAS_TOOL_OF: Map<ToolbarItem, Tool> = mapOf(
    ToolbarItem.PEN to Tool.PEN,
    ToolbarItem.DASHED to Tool.DASHED,
    ToolbarItem.CALLIGRAPHY to Tool.CALLIGRAPHY,
    ToolbarItem.SPEED to Tool.SPEED,
    ToolbarItem.TAPER to Tool.TAPER,
    ToolbarItem.HIGHLIGHTER to Tool.HIGHLIGHTER,
    ToolbarItem.ERASER to Tool.ERASER,
    ToolbarItem.PAN to Tool.PAN,
    ToolbarItem.SELECT to Tool.SELECT,
    ToolbarItem.LASSO to Tool.LASSO,
    ToolbarItem.SHAPE to Tool.SHAPE,
    ToolbarItem.TAPE to Tool.TAPE,
)

/**
 * The infinite canvas's chrome. A separate bar from the paged [Toolbar] because most of that one
 * addresses pages, viewing modes, pagination and text, none of which exist here; but it is built
 * from the same pieces, so the two look like one app rather than two.
 *
 * It draws from its own [com.xnotes.core.tools.ToolbarLayout], arranged in Preferences exactly as
 * the paged bar is. Its own, not the paged one: page navigation means nothing here and a waypoint
 * means nothing there, so the two layouts hold different items and are stored apart.
 */
@Composable
fun InfiniteToolbar(
    editor: InfiniteEditor,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenBackstage: () -> Unit,
    onInsertImage: () -> Unit = {},
    onClosePane: (() -> Unit)? = null,
    onInsertAudio: () -> Unit = {},
    onRecordAudio: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    tabs: OpenTabs? = null,
    // AtlasNotes (AN2-04): the laser lives on the note editor that hosts the canvas.
    laserOn: Boolean = false,
    onToggleLaser: () -> Unit = {},
    documentHeader: Boolean = false,
) {
    val toolIcons = toolIcons()
    var eraserOpen by remember { mutableStateOf(false) }
    var shapeOpen by remember { mutableStateOf(false) }
    var penOpen by remember { mutableStateOf<Tool?>(null) }
    var selectOpen by remember { mutableStateOf(false) }
    var tapeOpen by remember { mutableStateOf(false) }
    // Which swatch has the colour picker open, as on the paged bar: tapping the armed swatch again
    // opens it, so the five colours are both the ink and the way to change it.
    var switcherIndex by remember { mutableStateOf<Int?>(null) }

    // Pinned outside the scrolling strip, so closing a split pane is always one tap away.
    ToolbarFrame(
        trailing = {
            onClosePane?.let {
                ClosePaneButton(it)
                BarEndGap()
            }
        },
    ) {
        val sections = editor.toolbarLayout.visibleSections.map { section ->
            section.visibleEntries.filterNot { documentHeader && it.item in documentActions }
        }.filter { it.isNotEmpty() }
        sections.forEachIndexed { i, entries ->
            if (i > 0) Separator()
            Island {
                for (entry in entries) {
                    when (val item = entry.item) {
                        ToolbarItem.HOME -> ToolbarIcon(XnotesIcons.prev, stringResource(R.string.toolbar_home)) { onOpenBackstage() }

                        in CANVAS_TOOL_OF -> {
                            // AtlasNotes: the pen item stands for every stroke type and shows the one in hand.
                            val tool = when (item) {
                                ToolbarItem.PEN -> rememberPenTool(editor.tool)
                                // The lasso stands for both selections, freehand and rectangle (AN2-04).
                                ToolbarItem.LASSO -> rememberSelectionTool(editor.tool)
                                else -> CANVAS_TOOL_OF.getValue(item)
                            }
                            val pen = penIcons(editor, tool)
                            val icon = pen?.first ?: if (item == ToolbarItem.LASSO) selectionIcon(tool) else toolIcons[tool]
                            if (icon != null) {
                                Box {
                                    // Tapping the armed tool again opens its settings, as the paged bar does.
                                    // Under the laser no tool shows armed; a tap puts the laser away and arms it.
                                    val armed = editor.tool == tool && !laserOn
                                    val configurable = tool.isStroke || tool == Tool.ERASER || tool == Tool.SHAPE || tool == Tool.SELECT || tool == Tool.TAPE
                                    ToolbarIcon(
                                        icon,
                                        stringResource(tool.labelRes),
                                        active = armed,
                                        hint = if (armed && configurable) stringResource(R.string.tip_tap_for_settings) else null,
                                        tip = pen?.let { it.second to it.third },
                                    ) {
                                        when {
                                            laserOn -> { onToggleLaser(); editor.armTool(tool) }
                                            tool == Tool.ERASER && editor.tool == tool -> eraserOpen = true
                                            tool == Tool.SHAPE && editor.tool == tool -> shapeOpen = true
                                            tool == Tool.SELECT && editor.tool == tool -> selectOpen = true
                                            tool == Tool.TAPE && editor.tool == tool -> tapeOpen = true
                                            tool.isStroke && editor.tool == tool -> penOpen = tool
                                            else -> editor.armTool(tool)
                                        }
                                    }
                                    // The very popups the paged toolbar opens, not lookalikes: same
                                    // controls, same wording, same ranges, and they cannot drift apart.
                                    if (tool == Tool.ERASER && eraserOpen) EraserConfigPopup(editor) { eraserOpen = false }
                                    if (tool == Tool.SHAPE && shapeOpen) ShapeConfigPopup(editor) { shapeOpen = false }
                                    if (tool == Tool.SELECT && selectOpen) SelectConfigPopup(editor) { selectOpen = false }
                                    if (tool == Tool.TAPE && tapeOpen) TapeConfigPopup(editor) { tapeOpen = false }
                                    if (penOpen == tool) {
                                        ToolConfigPopup(
                                            editor, tool,
                                            onPenType = if (tool in PEN_TOOLS) { t -> editor.armTool(t); penOpen = t } else null,
                                        ) { penOpen = null }
                                    }
                                }
                            }
                        }

                        ToolbarItem.WAND -> ToolbarIcon(
                            XnotesIcons.magicWand,
                            stringResource(R.string.tool_wand),
                            active = editor.wandEnabled,
                        ) { editor.toggleWand() }

                        ToolbarItem.IMAGE -> InsertButton(
                            owner = editor,
                            imageRows = listOf(
                                InsertRow(XnotesIcons.image, stringResource(R.string.insert_image_ellipsis)) { onInsertImage() },
                                InsertRow(XnotesIcons.camera, stringResource(R.string.take_photo)) { onTakePhoto() },
                                InsertRow(FocusIcons.table, stringResource(R.string.insert_table)) { editor.insertTable() },
                            ),
                            onAudioFromFile = onInsertAudio,
                            onRecord = onRecordAudio,
                        )

                        ToolbarItem.COLORS -> {
                            editor.toolbarColors.take(editor.toolbarColorCount).forEachIndexed { i, color ->
                                Box {
                                    Swatch(color.toComposeColor(), active = editor.activeColorIndex == i, drag = editor, ink = color) {
                                        if (editor.activeColorIndex == i) switcherIndex = i else editor.pickColor(i)
                                    }
                                    if (switcherIndex == i) ColorSwitcherPopup(editor, i) { switcherIndex = null }
                                }
                            }
                            Separator()
                            WidthPresets(editor, editor.tool)
                        }

                        ToolbarItem.LASER ->
                            ToolbarIcon(XnotesIcons.laser, stringResource(R.string.tool_laser), active = laserOn) { onToggleLaser() }

                        ToolbarItem.RULER ->
                            ToolbarIcon(XnotesIcons.ruler, stringResource(R.string.tool_ruler), active = editor.ruler.visible) { editor.toggleRuler() }

                        ToolbarItem.STICKY_NOTE ->
                            ToolbarIcon(XnotesIcons.stickyNote, stringResource(R.string.tool_sticky_note)) { if (laserOn) onToggleLaser(); editor.insertSticky() }

                        ToolbarItem.UNDO ->
                            ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = editor.canUndo, shortcut = Keys.UNDO) { editor.undo() }
                        ToolbarItem.REDO ->
                            ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = editor.canRedo, shortcut = Keys.REDO) { editor.redo() }

                        // Everything else belongs to the paged bar; a canvas layout never holds one.
                        else -> Unit
                    }
                }
            }
        }
        if (!documentHeader) {
            Separator()
            Island { CanvasSettingsButton(editor, fullscreen, onToggleFullscreen, tabs) }
        }

        if (!LocalBar.current.vertical) editor.renderFailure?.let {
            Separator()
            Label(stringResource(R.string.gl_unavailable))
        }
        if (!LocalBar.current.vertical && editor.outOfMemory) {
            Separator()
            Label(stringResource(R.string.canvas_out_of_memory))
        }
        Spacer(Modifier.padding(horizontal = 2.dp))
    }
}

@Composable
internal fun CanvasDocumentHeader(
    editor: InfiniteEditor,
    title: String,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenBackstage: () -> Unit,
    tabs: OpenTabs,
) {
    val palette = LocalPalette.current
    val entries = editor.toolbarLayout.visibleSections.flatMap { it.visibleEntries }.map { it.item }
    Column(Modifier.fillMaxWidth().background(palette.surface.toComposeColor())) {
        CompositionLocalProvider(LocalBar provides barMetrics(ToolbarSize.COMFORTABLE)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ToolbarItem.HOME in entries) {
                    ToolbarIcon(XnotesIcons.prev, stringResource(R.string.toolbar_home), onClick = onOpenBackstage)
                }
                Text(
                    title.ifBlank { stringResource(R.string.untitled) },
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                    color = palette.text.toComposeColor(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (ToolbarItem.UNDO in entries) {
                    ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = editor.canUndo, shortcut = Keys.UNDO) { editor.undo() }
                }
                if (ToolbarItem.REDO in entries) {
                    ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = editor.canRedo, shortcut = Keys.REDO) { editor.redo() }
                }
                CanvasSettingsButton(editor, fullscreen, onToggleFullscreen, tabs)
            }
        }
        HorizontalDivider(color = palette.border.toComposeColor())
    }
}
