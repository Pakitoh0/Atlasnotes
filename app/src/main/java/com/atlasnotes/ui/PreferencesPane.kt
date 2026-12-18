package com.atlasnotes.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.model.Orientation
import com.atlasnotes.core.model.PageSize
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.settings.ExplorerLayout
import com.atlasnotes.core.tools.InkPalette
import com.atlasnotes.core.tools.ToolbarItem
import com.atlasnotes.core.tools.ToolbarLayout
import com.atlasnotes.core.util.NameTemplate
import com.atlasnotes.settings.Preferences
import com.atlasnotes.settings.MaterialStyle
import com.atlasnotes.settings.CornerStyle
import com.atlasnotes.settings.ToolbarPosition
import com.atlasnotes.settings.ToolbarSize
import com.atlasnotes.settings.MaterialColourMode
import com.atlasnotes.settings.SwatchRole
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.nested
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.positionInParent
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.BoxWithConstraints

/** One-tap filename templates offered beside the free-text field. */
private val NAME_TEMPLATE_PRESETS = listOf(
    NameTemplate.DEFAULT,
    "note_YYYY-MM-DD",
    "note_YYYY-MM-DD_HH-mm",
)
private val penButtonOptions = listOf("eraser" to R.string.tool_eraser, "pan" to R.string.tool_pan, "select" to R.string.tool_select, "none" to R.string.none)
private val tapGestureOptions = listOf(
    "none" to R.string.none,
    "undo" to R.string.undo,
    "redo" to R.string.redo,
    "toggle_pan" to R.string.toggle_pan,
    "toggle_eraser" to R.string.toggle_eraser,
    "toggle_lasso" to R.string.toggle_lasso,
    "toggle_previous" to R.string.toggle_previous,
    "hide_tabs" to R.string.hide_tabs,
    "debug" to R.string.show_debug_menu,
)

/**
 * Preferences as a backstage pane (spec 10 §8). Edits apply live — each change is
 * pushed straight to the [Editor] (and persisted), so theme/page tweaks are seen
 * immediately, including in the surrounding backstage.
 *
 * [only] shows that one group, for a host that has its own index of [PREF_GROUPS].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreferencesPane(
    editor: Editor,
    compact: Boolean,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    onBackToHome: () -> Unit,
    onImportCodeTheme: () -> Unit = {},
    onImportFont: () -> Unit = {},
    onBackup: (export: Boolean) -> Unit = {},
    onClose: (() -> Unit)? = null,
    only: Int? = null,
) {
    val palette = LocalPalette.current
    val focusManager = LocalFocusManager.current
    var prefs by remember { mutableStateOf(editor.preferences) }
    fun update(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
    }
    // Home, explorer and export settings leave the open note alone, so they skip its canvas refresh.
    fun updateHome(p: Preferences) {
        prefs = p
        editor.applyHomePreferences(p)
    }
    var namingColor by remember { mutableStateOf<Rgba?>(null) }
    namingColor?.let { c -> ColorNameDialog(editor, c) { namingColor = null } }
    // Follow out-of-pane preference changes too (the .scm import round-trips a picker).
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }

    val scrollState = rememberScrollState()
    // Which bar the toolbar section is arranging. The two are separate layouts, so the drag state
    // below always belongs to whichever is on screen.
    var canvasTab by remember { mutableStateOf(false) }
    val layout = if (canvasTab) editor.canvasToolbarLayout else editor.toolbarLayout
    // Toolbar drag state, hoisted here so the floating "ghost" chip can be drawn at the pane
    // root (above and outside the scroll, so it is never clipped). Bounds are plain maps read
    // only at drag time; observable state is just the dragged item, finger, and drop slot.
    var dragItem by remember { mutableStateOf<ToolbarItem?>(null) }
    var dragFinger by remember { mutableStateOf(Offset.Zero) }
    var dragGrab by remember { mutableStateOf(Offset.Zero) }
    var dropTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val chipBounds = remember { mutableMapOf<ToolbarItem, Rect>() }
    val sectionBounds = remember { mutableMapOf<Int, Rect>() }
    val sectionGrabBounds = remember { mutableMapOf<Int, Rect>() }
    // Section-drag state (the whole card, by its grip handle); shares the finger/grab with the
    // chip drag since only one gesture runs at a time. The drop slot is an insertion index.
    var dragSection by remember { mutableStateOf<Int?>(null) }
    var sectionDropTarget by remember { mutableStateOf<Int?>(null) }
    var paneTopLeft by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    fun editedLayout(): ToolbarLayout = if (canvasTab) editor.canvasToolbarLayout else editor.toolbarLayout
    fun applyEdited(next: ToolbarLayout) {
        if (canvasTab) editor.applyCanvasToolbarLayout(next) else editor.applyToolbarLayout(next)
    }
    fun retarget() {
        dropTarget = toolbarDropTarget(editedLayout(), dragFinger, chipBounds, sectionBounds)
    }
    fun retargetSection() {
        sectionDropTarget = toolbarSectionDropTarget(editedLayout(), dragFinger, sectionBounds)
    }
    fun showTab(canvas: Boolean) {
        if (canvasTab == canvas) return
        canvasTab = canvas
        // The bounds maps are keyed by item and the two bars share most items, so stale entries
        // from the other tab would aim a drop at a chip that is no longer there.
        chipBounds.clear()
        sectionBounds.clear()
        sectionGrabBounds.clear()
        dragItem = null
        dragSection = null
        dropTarget = null
        sectionDropTarget = null
    }

    // AN1-06: resetting every preference at once is asked first (it cannot be undone).
    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) {
        SheetDialog(
            title = stringResource(R.string.reset_to_defaults_confirm),
            onDismiss = { confirmReset = false },
            text = stringResource(R.string.reset_to_defaults_body),
            foot = {
                ConfirmButtons(stringResource(R.string.reset), { confirmReset = false }, ButtonKind.DESTROY) {
                    confirmReset = false
                    update(Preferences())
                }
            },
        )
    }

    // Each group's top within the scrolling page, so the index can jump to it and follow the scroll.
    val anchors = remember { mutableStateMapOf<Int, Int>() }
    val scope = rememberCoroutineScope()
    val currentGroup by remember {
        derivedStateOf {
            if (scrollState.maxValue > 0 && scrollState.value >= scrollState.maxValue) PREF_GROUPS.last()
            else PREF_GROUPS.lastOrNull { (anchors[it] ?: Int.MAX_VALUE) <= scrollState.value + 1 } ?: PREF_GROUPS.first()
        }
    }

    // Cards are composed one per frame after the pane first shows, so opening it never freezes on the
    // whole page at once (one ~450 ms frame on the tablet in a debug build, ~140 ms in release).
    var cardsShown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (cardsShown < PREF_GROUPS.size) {
            withFrameNanos { }
            cardsShown++
        }
    }

    @Composable
    fun PrefCard(title: Int, content: @Composable ColumnScope.() -> Unit) {
        if (if (only != null) title != only else PREF_GROUPS.indexOf(title) >= cardsShown) return
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.fillMaxWidth()
                .onGloballyPositioned { val y = it.positionInParent().y.toInt(); if (anchors[title] != y) anchors[title] = y }
                .clip(shape)
                .background(palette.surface.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (only == null) SectionTitle(stringResource(title))
            content()
        }
    }

    // A tap on empty space dismisses the template field's focus; children consume their own taps.
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .onGloballyPositioned { paneTopLeft = it.boundsInRoot().topLeft },
    ) {
    Column(Modifier.fillMaxSize()) {
        if (only != null) {
            Text(stringResource(only), color = palette.text.toComposeColor(), fontSize = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.04).em)
            Spacer(Modifier.height(20.dp))
        } else {
            // Leading button inline with the title, at a constant row height so toggling the sidebar never
            // shifts the settings below: a back arrow to Home on compact, else a hamburger when hidden.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface.toComposeColor())
                    .border(1.dp, palette.border.toComposeColor(), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onClose != null) {
                    val closeLabel = stringResource(R.string.tray_close_preferences)
                    Tooltip(closeLabel) {
                        IconButton(onClick = onClose) {
                            Icon(AtlasNotesIcons.close, closeLabel, tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                } else if (compact) {
                    Tooltip(stringResource(R.string.back_to_home)) {
                        IconButton(onClick = onBackToHome) {
                            Icon(AtlasNotesIcons.prev, stringResource(R.string.back_to_home), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                } else if (!sidebarOpen) {
                    Tooltip(stringResource(R.string.show_sidebar)) {
                        IconButton(onClick = onShowSidebar) {
                            Icon(AtlasNotesIcons.menu, stringResource(R.string.show_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(stringResource(R.string.preferences), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            Spacer(Modifier.height(12.dp))
        }
        // AN1-06: on a wide pane an index of the cards sits beside the one scrolling page.
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = only == null && maxWidth >= 720.dp
        Row(Modifier.fillMaxSize()) {
        if (wide) {
            PrefIndex(PREF_GROUPS, currentGroup) { id ->
                anchors[id]?.let { y -> scope.launch { scrollState.animateScrollTo(y) } }
            }
        }
        Column(
            // Ending at the keyboard's edge scrolls a focused field up out from under it.
            Modifier.weight(1f, fill = only == null).widthIn(max = if (only == null) Dp.Unspecified else 760.dp)
                .fillMaxHeight().imePadding().verticalScroll(scrollState)
                .onGloballyPositioned { viewport = it.boundsInRoot() },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PrefCard(R.string.pref_appearance) {
                // Below Android 13 there is no per-app language; the app follows the system language there.
                if (Build.VERSION.SDK_INT >= 33) {
                    FieldLabel(stringResource(R.string.pref_language))
                    LanguageChips()
                }
                FieldLabel(stringResource(R.string.pref_ui_theme))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.theme_system), prefs.uiAppearance == "system") { update(prefs.copy(uiAppearance = "system")) }
                    Chip(stringResource(R.string.theme_dark), prefs.uiAppearance == "dark") { update(prefs.copy(uiAppearance = "dark")) }
                    Chip(stringResource(R.string.theme_light), prefs.uiAppearance == "light") { update(prefs.copy(uiAppearance = "light")) }
                    Chip(stringResource(R.string.theme_oled), prefs.uiAppearance == "oled") { update(prefs.copy(uiAppearance = "oled")) }
                }
                val systemColours = prefs.materialMode == MaterialColourMode.SYSTEM
                FieldLabel(stringResource(R.string.material_tone))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.material_system_colours), systemColours) {
                        update(prefs.copy(materialMode = MaterialColourMode.SYSTEM))
                    }
                    Chip(stringResource(R.string.material_custom), !systemColours) {
                        update(prefs.copy(materialMode = MaterialColourMode.CUSTOM))
                    }
                }
                if (!systemColours) {
                    MaterialColourPicker(prefs, ::update)
                    CustomMaterialControls(prefs, ::update)
                } else if (Build.VERSION.SDK_INT < 31) {
                    Text(stringResource(R.string.material_system_fallback), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                }
                FieldLabel(stringResource(R.string.pref_corners))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((style, label) in listOf(CornerStyle.SHARP to R.string.corners_sharp, CornerStyle.ROUNDED to R.string.corners_rounded, CornerStyle.SOFT to R.string.corners_soft)) {
                        Chip(stringResource(label), prefs.cornerStyle == style) { updateHome(prefs.copy(cornerStyle = style)) }
                    }
                }
                // Below Android 12 nothing can blur behind the chrome, so glass is not offered there.
                if (Build.VERSION.SDK_INT >= 31) {
                    CheckRow(stringResource(R.string.pref_liquid_glass), prefs.liquidGlass) { updateHome(prefs.copy(liquidGlass = it)) }
                    if (prefs.liquidGlass) GlassIntensity(prefs.glassIntensity) { updateHome(prefs.copy(glassIntensity = it)) }
                }
            }
            PrefCard(R.string.pref_input) {
                CheckRow(stringResource(R.string.pref_finger_draws), prefs.fingerDraws) { update(prefs.copy(fingerDraws = it)) }
                CheckRow(stringResource(R.string.pref_scroll_momentum), prefs.scrollMomentum) { update(prefs.copy(scrollMomentum = it)) }
                FieldLabel(stringResource(R.string.pref_zoom_lock_pan))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Chip(stringResource(R.string.pan_single), prefs.zoomLockPan == "single") { update(prefs.copy(zoomLockPan = "single")) }
                    Chip(stringResource(R.string.pan_two), prefs.zoomLockPan == "double") { update(prefs.copy(zoomLockPan = "double")) }
                    Chip(stringResource(R.string.pan_none), prefs.zoomLockPan == "none") { update(prefs.copy(zoomLockPan = "none")) }
                }
                CheckRow(stringResource(R.string.pref_detect_shapes), prefs.detectShapes) { update(prefs.copy(detectShapes = it)) }
                val allTapOptions = tapGestureOptions.map { (id, res) -> id to stringResource(res) }
                // AN1-06: the debug menu is not offered to everyday users unless a gesture already runs it.
                fun tapOptions(current: String) = if (current == "debug") allTapOptions else allTapOptions.filter { it.first != "debug" }
                PenButtonRows(
                    stringResource(R.string.pref_pen_button_1),
                    prefs.penButtonTool, { update(prefs.copy(penButtonTool = it)) },
                    tapOptions(prefs.stylusButtonTap), prefs.stylusButtonTap, { update(prefs.copy(stylusButtonTap = it)) },
                )
                PenButtonRows(
                    stringResource(R.string.pref_pen_button_2),
                    prefs.penButton2Tool, { update(prefs.copy(penButton2Tool = it)) },
                    tapOptions(prefs.stylusButton2Tap), prefs.stylusButton2Tap, { update(prefs.copy(stylusButton2Tap = it)) },
                )
                if (listOf(prefs.penButtonTool, prefs.penButton2Tool).any { it == "eraser" || it == "pan" }) {
                    CheckRow(stringResource(R.string.pref_pen_button_hover), prefs.penButtonHover) {
                        update(prefs.copy(penButtonHover = it))
                    }
                }
                OptionRow(stringResource(R.string.pref_stylus_double_tap), tapOptions(prefs.stylusDoubleTap), prefs.stylusDoubleTap) { update(prefs.copy(stylusDoubleTap = it)) }
                OptionRow(stringResource(R.string.pref_two_finger_tap), tapOptions(prefs.twoFingerTap), prefs.twoFingerTap) { update(prefs.copy(twoFingerTap = it)) }
                OptionRow(stringResource(R.string.pref_three_finger_tap), tapOptions(prefs.threeFingerTap), prefs.threeFingerTap) { update(prefs.copy(threeFingerTap = it)) }
                OptionRow(stringResource(R.string.pref_four_finger_tap), tapOptions(prefs.fourFingerTap), prefs.fourFingerTap) { update(prefs.copy(fourFingerTap = it)) }
                CheckRow(stringResource(R.string.pref_volume_keys_turn_pages), prefs.volumeKeysTurnPages) { update(prefs.copy(volumeKeysTurnPages = it)) }
            }
            PrefCard(R.string.pref_notes_pages) {
                SubTitle(stringResource(R.string.pref_new_notes))
                FieldLabel(stringResource(R.string.pref_filename_template))
                // AN1-06: the codes are for those who ask for them; the presets cover everyone else.
                var customName by remember { mutableStateOf(prefs.newNoteNameTemplate !in NAME_TEMPLATE_PRESETS) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NAME_TEMPLATE_PRESETS.forEach { t ->
                        Chip(t, !customName && prefs.newNoteNameTemplate == t) { customName = false; update(prefs.copy(newNoteNameTemplate = t)) }
                    }
                    Chip(stringResource(R.string.material_custom), customName) { customName = true }
                }
                if (customName) {
                    Text(
                        stringResource(R.string.pref_filename_template_help),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 12.sp,
                    )
                    OutlinedTextField(
                        value = prefs.newNoteNameTemplate,
                        onValueChange = { update(prefs.copy(newNoteNameTemplate = it)) },
                        singleLine = true,
                        placeholder = { Text(NameTemplate.DEFAULT) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.width(280.dp),
                    )
                }
                Text(
                    stringResource(R.string.pref_next_note_named, "${editor.newNoteStem(emptySet())}${com.atlasnotes.core.util.DocumentKind.NOTE.suffix}"),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                )
                SubTitle(stringResource(R.string.pref_page))
                FieldLabel(stringResource(R.string.pref_default_page_size))
                SizeDropdown(prefs.defaultPageSize) { it?.let { size -> update(prefs.copy(defaultPageSize = size)) } }
                if (prefs.defaultPageSize == PageSize.CUSTOM) {
                    // A custom page is taken as typed, so the orientation chips have nothing to say
                    // about it and are left out rather than shown doing nothing.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MillimetreField(stringResource(R.string.width_mm), prefs.customPageWidthMm) {
                            update(prefs.copy(customPageWidthMm = it))
                        }
                        MillimetreField(stringResource(R.string.height_mm), prefs.customPageHeightMm) {
                            update(prefs.copy(customPageHeightMm = it))
                        }
                    }
                } else {
                    FieldLabel(stringResource(R.string.pref_orientation))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(stringResource(R.string.orientation_portrait), prefs.defaultPageOrientation == Orientation.PORTRAIT) {
                            update(prefs.copy(defaultPageOrientation = Orientation.PORTRAIT))
                        }
                        Chip(stringResource(R.string.orientation_landscape), prefs.defaultPageOrientation == Orientation.LANDSCAPE) {
                            update(prefs.copy(defaultPageOrientation = Orientation.LANDSCAPE))
                        }
                    }
                }
                CheckRow(stringResource(R.string.pref_hide_page_borders), prefs.hidePageBorders) {
                    update(prefs.copy(hidePageBorders = it))
                }
                FieldLabel(stringResource(R.string.pref_side_margin_px, prefs.sideMargin.toInt()))
                Slider(
                    value = prefs.sideMargin.toFloat(),
                    onValueChange = { update(prefs.copy(sideMargin = it.toDouble())) },
                    valueRange = 0f..64f,
                    modifier = Modifier.width(280.dp),
                )
                FieldLabel(stringResource(R.string.pref_page_colour))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwatchCircles(editor, SwatchRole.PAPER, prefs.pageColor) { update(prefs.copy(pageColor = it)) }
                }
                CheckRow(stringResource(R.string.pref_page_colour_follows_theme), prefs.pageColor == null) {
                    update(prefs.copy(pageColor = if (it) null else editor.swatches(SwatchRole.PAPER).first()))
                }
                OptionRow(
                    stringResource(R.string.pref_import_pdfs),
                    listOf(
                        "ask" to stringResource(R.string.import_as_ask),
                        "pdf" to stringResource(R.string.import_as_pdf),
                        "note" to stringResource(R.string.import_as_note),
                    ),
                    prefs.importPdfAs,
                ) { updateHome(prefs.copy(importPdfAs = it)) }
            }
            PrefCard(R.string.pref_home_explorer) {
                Text(
                    stringResource(R.string.pref_home_explorer_help),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                )
                FieldLabel(stringResource(R.string.pref_default_layout))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExplorerLayout.entries.forEach { l -> Chip(stringResource(l.labelRes), editor.explorerView.layout == l) { editor.setDefaultLayout(l) } }
                }
                FieldLabel(stringResource(R.string.pref_switcher_layouts))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExplorerLayout.entries.forEach { l ->
                        val on = l in prefs.switcherLayouts
                        ExplorerChip(stringResource(l.labelRes), on, icon = if (on) AtlasNotesIcons.check else AtlasNotesIcons.plus) {
                            val next = if (on) prefs.switcherLayouts - l else prefs.switcherLayouts + l
                            if (next.isNotEmpty()) updateHome(prefs.copy(switcherLayouts = ExplorerLayout.entries.filter { it in next }))
                        }
                    }
                }
                FieldLabel(stringResource(R.string.pref_sidebar_sections))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable
                    fun section(label: String, on: Boolean, flip: () -> Preferences) =
                        ExplorerChip(label, on, icon = if (on) AtlasNotesIcons.check else AtlasNotesIcons.plus) { updateHome(flip()) }
                    section(stringResource(R.string.recent), prefs.sidebarRecent) { prefs.copy(sidebarRecent = !prefs.sidebarRecent) }
                    section(stringResource(R.string.pinned), prefs.sidebarPinned) { prefs.copy(sidebarPinned = !prefs.sidebarPinned) }
                    section(stringResource(R.string.toolbar_colours), prefs.sidebarColours) { prefs.copy(sidebarColours = !prefs.sidebarColours) }
                    if (prefs.trashDays != 0) section(stringResource(R.string.trash), prefs.sidebarTrash) { prefs.copy(sidebarTrash = !prefs.sidebarTrash) }
                }
                FieldLabel(stringResource(R.string.pref_home_opens_to))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.top_folder), prefs.homeOpensTo == "top") { updateHome(prefs.copy(homeOpensTo = "top")) }
                    Chip(stringResource(R.string.last_folder), prefs.homeOpensTo == "last") { updateHome(prefs.copy(homeOpensTo = "last")) }
                    Chip(stringResource(R.string.recent_and_pinned), prefs.homeOpensTo == "shelves") { updateHome(prefs.copy(homeOpensTo = "shelves")) }
                }
                val words = rememberExplorerWords()
                FieldLabel(stringResource(R.string.pref_dates))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(words.daysAgo(2), prefs.dateStyle == "relative") { updateHome(prefs.copy(dateStyle = "relative")) }
                    Chip("${words.shortWeekday(java.time.DayOfWeek.WEDNESDAY)} ${clockText(words, java.time.LocalTime.of(17, 30), true)}", prefs.dateStyle == "day") { updateHome(prefs.copy(dateStyle = "day")) }
                    Chip(words.dayMonthYear(16, java.time.Month.SEPTEMBER, 2026), prefs.dateStyle == "date") { updateHome(prefs.copy(dateStyle = "date")) }
                }
                FieldLabel(stringResource(R.string.pref_tapping_file))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.tap_opens), !prefs.tapPreviews) { updateHome(prefs.copy(tapPreviews = false)) }
                    Chip(stringResource(R.string.tap_previews), prefs.tapPreviews) { updateHome(prefs.copy(tapPreviews = true)) }
                }
                FieldLabel(stringResource(R.string.pref_keep_deleted))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.off), prefs.trashDays == 0) { updateHome(prefs.copy(trashDays = 0)) }
                    Chip(pluralStringResource(R.plurals.days_count, 7, 7), prefs.trashDays == 7) { updateHome(prefs.copy(trashDays = 7)) }
                    Chip(pluralStringResource(R.plurals.days_count, 30, 30), prefs.trashDays == 30) { updateHome(prefs.copy(trashDays = 30)) }
                    Chip(stringResource(R.string.until_emptied), prefs.trashDays == Preferences.TRASH_FOREVER) { updateHome(prefs.copy(trashDays = Preferences.TRASH_FOREVER)) }
                }
                if (editor.browseRoot != null) {
                    FieldLabel(stringResource(R.string.pref_colour_names))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        editor.colorNames.entries.sortedBy { it.value.lowercase() }.forEach { (c, name) ->
                            Row(
                                Modifier.clip(MaterialTheme.shapes.small).background(palette.surface.toComposeColor())
                                    .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
                                    .clickable { namingColor = c }.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(codeTint(c, palette)))
                                Text(name, color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 1)
                            }
                        }
                        var picking by remember { mutableStateOf(false) }
                        Box {
                            ExplorerChip(stringResource(R.string.name_a_colour), false, icon = AtlasNotesIcons.plus) { picking = true }
                            DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                                ColorCodeMenuContent { c -> picking = false; if (c != null) namingColor = c }
                            }
                        }
                    }
                }
                CheckRow(stringResource(R.string.pref_per_folder_views), prefs.perFolderViews) { updateHome(prefs.copy(perFolderViews = it)) }
                CheckRow(stringResource(R.string.pref_show_folder_counts), prefs.showFolderCounts) { updateHome(prefs.copy(showFolderCounts = it)) }
                CheckRow(stringResource(R.string.pref_show_extensions), prefs.showExtensions) { updateHome(prefs.copy(showExtensions = it)) }
            }
            PrefCard(R.string.pref_toolbar) {
                // The look, like the swatch count below, is one setting for both bars.
                val look = prefs.toolbarLook
                FieldLabel(stringResource(R.string.pref_toolbar_style))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.toolbar_docked), !look.floating) { updateHome(prefs.copy(toolbarLook = look.copy(floating = false))) }
                    Chip(stringResource(R.string.toolbar_floating), look.floating) { updateHome(prefs.copy(toolbarLook = look.copy(floating = true))) }
                }
                FieldLabel(stringResource(R.string.pref_toolbar_position))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((position, label) in listOf(
                        ToolbarPosition.TOP to R.string.edge_top,
                        ToolbarPosition.BOTTOM to R.string.edge_bottom,
                        ToolbarPosition.LEFT to R.string.edge_left,
                        ToolbarPosition.RIGHT to R.string.edge_right,
                    )) {
                        Chip(stringResource(label), look.position == position) { updateHome(prefs.copy(toolbarLook = look.copy(position = position))) }
                    }
                }
                FieldLabel(stringResource(R.string.pref_toolbar_size))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((size, label) in listOf(
                        ToolbarSize.COMPACT to R.string.toolbar_size_compact,
                        ToolbarSize.REGULAR to R.string.toolbar_size_regular,
                        ToolbarSize.COMFORTABLE to R.string.toolbar_size_comfortable,
                    )) {
                        Chip(stringResource(label), look.size == size) { updateHome(prefs.copy(toolbarLook = look.copy(size = size))) }
                    }
                }
                FieldLabel(stringResource(R.string.pref_toolbar_colours_n, editor.toolbarColorCount))
                Slider(
                    value = editor.toolbarColorCount.toFloat(),
                    onValueChange = { editor.applyToolbarColorCount(Math.round(it)) },
                    valueRange = 1f..InkPalette.BAR_SWATCHES.toFloat(),
                    steps = InkPalette.BAR_SWATCHES - 2,
                    modifier = Modifier.width(280.dp),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Chip(stringResource(R.string.kind_note), selected = !canvasTab) { showTab(false) }
                    Chip(stringResource(R.string.kind_canvas), selected = canvasTab) { showTab(true) }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            applyEdited(if (canvasTab) ToolbarLayout.CANVAS_DEFAULT else ToolbarLayout.DEFAULT)
                        },
                    ) { Text(stringResource(R.string.reset), fontSize = 13.sp) }
                }
                Text(
                    stringResource(R.string.pref_toolbar_help),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                )
                ToolbarCustomizerBody(
                    layout = layout,
                    dragItem = dragItem,
                    dropTarget = dropTarget,
                    dragSection = dragSection,
                    sectionDropTarget = sectionDropTarget,
                    chipBounds = chipBounds,
                    sectionBounds = sectionBounds,
                    sectionGrabBounds = sectionGrabBounds,
                    onToggle = { s, i -> applyEdited(editedLayout().toggleVisible(s, i)) },
                    onDelete = { s -> applyEdited(editedLayout().removeSection(s)) },
                    onAdd = { applyEdited(editedLayout().addSection()) },
                    onDragStart = { item, local ->
                        dragItem = item
                        dragGrab = local
                        dragFinger = (chipBounds[item]?.topLeft ?: Offset.Zero) + local
                        retarget()
                    },
                    onDrag = { delta -> dragFinger += delta; retarget() },
                    onDrop = {
                        val target = dropTarget
                        val moving = dragItem
                        if (target != null && moving != null) {
                            val cur = editedLayout()
                            val fSec = cur.sections.indexOfFirst { s -> s.entries.any { it.item == moving } }
                            val fIdx = if (fSec >= 0) cur.sections[fSec].entries.indexOfFirst { it.item == moving } else -1
                            if (fSec >= 0 && fIdx >= 0) {
                                applyEdited(cur.moveItem(fSec, fIdx, target.first, target.second))
                            }
                        }
                        dragItem = null
                        dropTarget = null
                    },
                    onCancel = {
                        dragItem = null
                        dropTarget = null
                    },
                    onSectionDragStart = { sec, local ->
                        dragSection = sec
                        val grab = sectionGrabBounds[sec]?.topLeft ?: sectionBounds[sec]?.topLeft ?: Offset.Zero
                        val card = sectionBounds[sec]?.topLeft ?: Offset.Zero
                        dragFinger = grab + local
                        dragGrab = dragFinger - card
                        retargetSection()
                    },
                    onSectionDrag = { delta -> dragFinger += delta; retargetSection() },
                    onSectionDrop = {
                        val from = dragSection
                        val insertAt = sectionDropTarget
                        if (from != null && insertAt != null) {
                            val cur = editedLayout()
                            val to = (if (insertAt > from) insertAt - 1 else insertAt).coerceIn(0, cur.sections.lastIndex)
                            if (to != from) applyEdited(cur.moveSection(from, to))
                        }
                        dragSection = null
                        sectionDropTarget = null
                    },
                    onSectionCancel = {
                        dragSection = null
                        sectionDropTarget = null
                    },
                )
            }
            PrefCard(R.string.focus_general) {
                CheckRow(stringResource(R.string.pref_start_fullscreen), editor.fullscreen) { editor.setFullscreenPref(it) }
                CheckRow(stringResource(R.string.pref_open_in_tabs), prefs.openInTabs) { update(prefs.copy(openInTabs = it)) }
                CheckRow(stringResource(R.string.pref_keep_screen_on), prefs.keepScreenOn) { update(prefs.copy(keepScreenOn = it)) }
                SubTitle(stringResource(R.string.pref_backup))
                Text(stringResource(R.string.pref_backup_help), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onBackup(true) }) { Text(stringResource(R.string.export_settings), fontSize = 13.sp) }
                    TextButton(onClick = { onBackup(false) }) { Text(stringResource(R.string.import_settings), fontSize = 13.sp) }
                }
                TextButton(onClick = { confirmReset = true }) { Text(stringResource(R.string.reset_to_defaults), fontSize = 13.sp) }
                HandwritingSettings()
                FormulaModelSettings()
            }
            Spacer(Modifier.size(8.dp))
        }
        }
        }
    }
        // The dragged chip/section's floating copy: a pane-root sibling so the scroll never clips it.
        val gx = (dragFinger.x - dragGrab.x - paneTopLeft.x).toInt()
        val gy = (dragFinger.y - dragGrab.y - paneTopLeft.y).toInt()
        val ghostChip = dragItem
        val ghostSecIdx = dragSection
        if (ghostChip != null) {
            Box(Modifier.offset { IntOffset(gx, gy) }) { ToolbarDragGhost(ghostChip) }
        } else if (ghostSecIdx != null) {
            val sectionG = (if (canvasTab) editor.canvasToolbarLayout else editor.toolbarLayout)
                .sections.getOrNull(ghostSecIdx)
            val widthG = sectionBounds[ghostSecIdx]?.width
            if (sectionG != null && widthG != null) {
                Box(Modifier.offset { IntOffset(gx, gy) }) { SectionCardGhost(sectionG, widthG) }
            }
        }
    }

    // While dragging near a vertical edge of the scroll viewport, ease the list along so items
    // off-screen can be reached without lifting the finger.
    LaunchedEffect(dragItem != null || dragSection != null) {
        while (dragItem != null || dragSection != null) {
            val band = 90f
            val y = dragFinger.y
            val delta = when {
                y < viewport.top + band -> -((viewport.top + band - y) / band) * 14f
                y > viewport.bottom - band -> ((y - (viewport.bottom - band)) / band) * 14f
                else -> 0f
            }
            if (delta != 0f) {
                scrollState.scrollBy(delta)
                if (dragItem != null) retarget() else retargetSection()
            }
            delay(16L)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = LocalPalette.current.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
}

/** A part inside a group card (e.g. «Página» inside «Notas y páginas»). */
@Composable
private fun SubTitle(text: String) {
    Text(text, color = LocalPalette.current.text.toComposeColor(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
}

/**
 * The preference groups, in page order; each is a card titled with its string. Text & code and Performance
 * are not shown (owner, AN1-06: the app is for everyday users); their stored values still apply.
 */
internal val PREF_GROUPS = listOf(
    R.string.pref_appearance, R.string.pref_input, R.string.pref_notes_pages,
    R.string.pref_home_explorer, R.string.pref_toolbar, R.string.focus_general,
)

/** The index beside the page: tap to jump to a group; the one in view is highlighted (not only by colour). */
@Composable
private fun PrefIndex(groups: List<Int>, current: Int, onPick: (Int) -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.width(200.dp).padding(end = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (id in groups) {
            val on = id == current
            Text(
                stringResource(id),
                color = (if (on) palette.accent else palette.textDim).toComposeColor(),
                fontSize = 14.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape)
                    .background(if (on) palette.accent.toComposeColor().copy(alpha = 0.12f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onPick(id) }
                    .semantics { selected = on }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
    }
}

/**
 * The per-app language (Android 13+). The system keeps the choice and recreates the activity,
 * which saves open notes through onPause like any other configuration change.
 */
@androidx.annotation.RequiresApi(33)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageChips() {
    val locales = LocalContext.current.getSystemService(LocaleManager::class.java)
    // Each language in its own name, so it can be found whatever language is showing.
    val options = listOf("" to stringResource(R.string.theme_system), "en" to "English", "es" to "Español", "zh-Hans" to "简体中文")
    val current = remember { locales.applicationLocales.toLanguageTags() }
    val selected = options.firstOrNull { it.first.isNotEmpty() && current.startsWith(it.first) }?.first ?: ""
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((tag, label) in options) {
            Chip(label, selected == tag) { if (selected != tag) locales.applicationLocales = LocaleList.forLanguageTags(tag) }
        }
    }
}

/** One stylus side button: the tool it arms while held, and the action a click of it runs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PenButtonRows(
    title: String,
    hold: String,
    onHold: (String) -> Unit,
    tapOptions: List<Pair<String, String>>,
    tap: String,
    onTap: (String) -> Unit,
) {
    val dim = LocalPalette.current.textDim.toComposeColor()
    FieldLabel(title)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pen_button_hold), color = dim, fontSize = 12.sp, modifier = Modifier.widthIn(min = 64.dp).padding(end = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                penButtonOptions.forEach { (id, label) -> Chip(stringResource(label), hold == id) { onHold(id) } }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pen_button_tap), color = dim, fontSize = 12.sp, modifier = Modifier.widthIn(min = 64.dp).padding(end = 8.dp))
            OptionDropdown(tapOptions, tap, onTap)
        }
    }
}

/** The glass slider, as iOS has it: one sweep from more clear to more tinted, held at Default near the middle. */
@Composable
private fun GlassIntensity(value: Int, onChange: (Int) -> Unit) {
    val palette = LocalPalette.current
    val name = when {
        value == Preferences.GLASS_DEFAULT -> stringResource(R.string.glass_default)
        value < Preferences.GLASS_DEFAULT -> stringResource(R.string.glass_more_clear)
        else -> stringResource(R.string.glass_more_tinted)
    }
    FieldLabel(stringResource(R.string.pref_glass_intensity, name))
    Column(Modifier.width(280.dp)) {
        Slider(
            value = value.toFloat(),
            onValueChange = { v ->
                val at = Math.round(v)
                onChange(if (kotlin.math.abs(at - Preferences.GLASS_DEFAULT) <= GLASS_DETENT) Preferences.GLASS_DEFAULT else at)
            },
            valueRange = 0f..100f,
        )
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.glass_more_clear), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.glass_more_tinted), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }
    }
    if (Build.VERSION.SDK_INT < 33) Text(stringResource(R.string.glass_blur_only), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
}

/** How near the middle the glass slider holds at Default. */
private const val GLASS_DETENT = 3

@Composable
private fun FieldLabel(text: String) {
    // Text colour, not the accent: an accent label reads as a link (AN1-06).
    Text(text, color = LocalPalette.current.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomMaterialControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val palette = LocalPalette.current
    val styles = listOf(
        MaterialStyle.TONAL_SPOT to R.string.material_style_soft,
        MaterialStyle.VIBRANT to R.string.material_style_vivid,
        MaterialStyle.FIDELITY to R.string.material_style_original,
        MaterialStyle.EXPRESSIVE to R.string.material_style_playful,
        MaterialStyle.FRUIT_SALAD to R.string.material_style_fresh,
        MaterialStyle.RAINBOW to R.string.material_style_clean,
        MaterialStyle.NEUTRAL to R.string.material_style_muted,
        MaterialStyle.MONOCHROME to R.string.material_style_grayscale,
    )
    // The light theme takes the accent as picked, so only a theme that can turn dark offers a style.
    if (prefs.uiAppearance != "light") {
        FieldLabel(stringResource(R.string.material_style))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            styles.forEach { (style, label) ->
                Chip(stringResource(label), prefs.materialStyle == style) {
                    update(prefs.copy(materialStyle = style))
                }
            }
        }
        val description = when (prefs.materialStyle) {
            MaterialStyle.TONAL_SPOT -> R.string.material_style_soft_description
            MaterialStyle.VIBRANT -> R.string.material_style_vivid_description
            MaterialStyle.FIDELITY -> R.string.material_style_original_description
            MaterialStyle.EXPRESSIVE -> R.string.material_style_playful_description
            MaterialStyle.FRUIT_SALAD -> R.string.material_style_fresh_description
            MaterialStyle.RAINBOW -> R.string.material_style_clean_description
            MaterialStyle.NEUTRAL -> R.string.material_style_muted_description
            MaterialStyle.MONOCHROME -> R.string.material_style_grayscale_description
        }
        Text(stringResource(description), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    }
    val percent = Math.round(prefs.materialContrast * 100).toInt()
    FieldLabel(stringResource(R.string.material_contrast, if (percent > 0) "+$percent%" else "$percent%"))
    Slider(
        value = prefs.materialContrast.toFloat(),
        onValueChange = { update(prefs.copy(materialContrast = Math.round(it * 10) / 10.0)) },
        valueRange = -1f..1f,
        steps = 19,
        modifier = Modifier.width(280.dp),
    )
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
            .border(1.dp, if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
            fontSize = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun ColorDot(color: Color, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val label = Rgba.toHex(Rgba.fromArgb(color.toArgb()))
    Box(
        Modifier
            .size(30.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .then(if (selected) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, palette.border.toComposeColor(), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
    )
}

/** A spectrum wheel signals that this dot opens the full picker. */
private val spectrumBrush = Brush.sweepGradient(
    listOf(
        Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
        Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
    ),
)

/**
 * A spectrum dot that opens [grid], a popup of colour swatches — shared by the accent and
 * page-colour rows. Until a colour outside the row's presets is chosen the dot shows the
 * spectrum wheel; once one is, it fills with that colour and reads as selected.
 */
@Composable
internal fun ColorPickerDot(
    current: Rgba?,
    custom: Boolean,
    onPick: (Rgba) -> Unit,
    dismissOnPick: Boolean = true,
    enabled: Boolean = true,
    grid: @Composable (onDismiss: () -> Unit, onPick: (Rgba) -> Unit) -> Unit,
) {
    val palette = LocalPalette.current
    val label = stringResource(R.string.material_custom_colour)
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(30.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .semantics { contentDescription = label }
                .then(if (custom) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
                .padding(4.dp)
                .clip(CircleShape)
                .then(if (custom && current != null) Modifier.background(current.toComposeColor()) else Modifier.background(spectrumBrush))
                .border(1.dp, palette.border.toComposeColor(), CircleShape)
                .clickable(enabled = enabled) { open = true },
        )
        // A live picker (e.g. the page/ink popup) edits across several taps, so it stays open until a
        // tap outside; a one-shot grid (the accent swatches) closes the moment a colour is chosen.
        if (open) grid({ open = false }, { onPick(it); if (dismissOnPick) open = false })
    }
}

/**
 * "None, or a colour" as one control: [noneLabel] (Off, Default, Auto) beside the colour, each a
 * tap away. A tap on the colour while it is chosen opens [picker]. While none is chosen the colour
 * side shows the one last used here, else [suggested], and a tap brings that back.
 */
@Composable
internal fun ColorOrNone(
    noneLabel: String,
    value: Rgba?,
    suggested: Rgba,
    onChange: (Rgba?) -> Unit,
    picker: @Composable (onDismiss: () -> Unit, onPick: (Rgba) -> Unit) -> Unit,
) {
    val palette = LocalPalette.current
    val label = stringResource(R.string.material_custom_colour)
    var kept by remember { mutableStateOf<Rgba?>(null) }
    var open by remember { mutableStateOf(false) }
    val on = value != null
    val shown = value ?: kept ?: suggested
    val outer = MaterialTheme.shapes.small
    val inner = outer.nested(3.dp, LocalDensity.current)
    val chosen = palette.selectionBackground.toComposeColor()
    val onChosen = palette.selectionForeground.toComposeColor()
    Row(
        Modifier
            .height(36.dp)
            .clip(outer)
            .background(palette.bg.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), outer)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .clip(inner)
                .background(if (on) Color.Transparent else chosen)
                .semantics { selected = !on }
                .clickable(role = Role.RadioButton) {
                    kept = value ?: kept
                    onChange(null)
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                noneLabel,
                color = if (on) palette.textDim.toComposeColor() else onChosen,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.Normal else FontWeight.Medium,
                maxLines = 1,
            )
        }
        Box {
            Row(
                Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .clip(inner)
                    .background(if (on) chosen else Color.Transparent)
                    .semantics {
                        selected = on
                        contentDescription = label
                    }
                    .clickable(role = Role.RadioButton) { if (on) open = true else onChange(shown) },
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(shown.toComposeColor()).border(1.dp, palette.border.toComposeColor(), CircleShape))
                if (on) Icon(AtlasNotesIcons.chevronDown, null, tint = onChosen, modifier = Modifier.size(12.dp))
            }
            // The picker edits live across several taps, so it stays until a tap outside.
            if (open) picker({ open = false }, { onChange(it) })
        }
    }
}

/** Where each [SwatchRole]'s circles are kept: the settings file, shared by every row of that role. */
interface SwatchStore {
    fun swatches(role: SwatchRole): List<Rgba>
    fun setSwatch(role: SwatchRole, index: Int, color: Rgba)
}

/**
 * A role's five colour circles. A tap applies one; a tap on the one already [selected] opens the
 * picker and recolours that circle, as the toolbar's pen swatches do. Emits the circles straight
 * into the caller's row, so a Default chip can sit before them.
 */
@Composable
internal fun SwatchCircles(store: SwatchStore, role: SwatchRole, selected: Rgba?, onPick: (Rgba) -> Unit) {
    var swatches by remember(role) { mutableStateOf(store.swatches(role)) }
    var editing by remember { mutableStateOf<Int?>(null) }
    swatches.forEachIndexed { i, c ->
        Box {
            ColorDot(c.toComposeColor(), selected == c) { if (selected == c) editing = i else onPick(c) }
            if (editing == i) PageColorGridPopup(c, onDismiss = { editing = null }) { picked ->
                swatches = swatches.toMutableList().also { it[i] = picked }
                store.setSwatch(role, i, picked)
                onPick(picked)
            }
        }
    }
}

/** One tappable colour cell in a picker grid. */
/**
 * The colour-code picker shown inside a note/folder's overflow menu: a None row to clear the colour,
 * then the picker's full matrix (pale tints through near-black plus the greyscale row). [onPick] is
 * called with null for None. Rendered directly inside the menu's own dropdown column, under a row
 * leading back to the menu's own rows when it has them ([onBack]).
 */
@Composable
internal fun ColorCodeMenuContent(onBack: (() -> Unit)? = null, onPick: (Rgba?) -> Unit) {
    val palette = LocalPalette.current
    if (onBack != null) MenuBack(stringResource(R.string.colour_code), onBack)
    DropdownMenuItem(
        text = { Text(stringResource(R.string.none)) },
        onClick = { onPick(null) },
        leadingIcon = { Box(Modifier.size(18.dp).border(1.5.dp, palette.textDim.toComposeColor(), CircleShape)) },
    )
    Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)) { FullSwatchGrid { onPick(it) } }
}

/**
 * Page/pattern colour picker: the shared [ColorPickerPopup] (Swatches + Spectrum tabs, full
 * 13×13 range from pale tint to near-black plus a greyscale row, and HEX/RGB fields), so paper-like
 * and muted page backgrounds are reachable, not just the saturated ones. It keeps no recents list.
 */
@Composable
internal fun PageColorGridPopup(initial: Rgba?, onDismiss: () -> Unit, onPick: (Rgba) -> Unit) {
    ColorPickerPopup(initial = initial, recents = emptyList(), onDismiss = onDismiss, onPick = onPick)
}

/** A setting on one line: its [label], and the control at the end. */
@Composable
private fun SettingRow(label: String, modifier: Modifier = Modifier, control: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Text(label, color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f))
        control()
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(label, Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onChange)) { Checkbox(checked, onCheckedChange = null) }

@Composable
private fun OptionRow(label: String, options: List<Pair<String, String>>, selectedId: String, onSelect: (String) -> Unit) =
    SettingRow(label) { OptionDropdown(options, selectedId, onSelect) }

/**
 * One side of a custom page, in millimetres. The field keeps whatever is typed so a number can be
 * cleared and retyped; only a value that parses inside the settable range reaches the preference.
 */
@Composable
private fun MillimetreField(label: String, value: Double, onChange: (Double) -> Unit) {
    var text by remember { mutableStateOf(formatMm(value)) }
    // Adopt an outside change (Reset to defaults) without ever rewriting what is being typed.
    LaunchedEffect(value) { if (text.trim().toDoubleOrNull() != value) text = formatMm(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            parseMm(raw)?.let(onChange)
        },
        singleLine = true,
        label = { Text(label, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        modifier = Modifier.width(136.dp),
    )
}

@Composable
private fun OptionDropdown(options: List<Pair<String, String>>, selectedId: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val palette = LocalPalette.current
    val label = options.firstOrNull { it.first == selectedId }?.second ?: options.first().second
    Box {
        Box(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
                .clickable(role = Role.DropdownList) { expanded = true }
                .heightIn(min = 44.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(label, color = palette.text.toComposeColor(), fontSize = 14.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, lbl) ->
                ChoiceMenuItem(id == selectedId, onClick = { onSelect(id); expanded = false }) { fg -> Text(lbl, color = fg) }
            }
        }
    }
}
