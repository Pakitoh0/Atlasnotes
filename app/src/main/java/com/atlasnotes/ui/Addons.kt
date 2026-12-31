package com.atlasnotes.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.paper.LatexExport
import com.atlasnotes.core.paper.Numbering
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.paper.PaperFigure
import com.atlasnotes.core.paper.PaperKind
import com.atlasnotes.core.paper.Part
import com.atlasnotes.core.paper.PartKind
import com.atlasnotes.core.paper.Steps
import com.atlasnotes.core.paper.SymbolTable
import com.atlasnotes.core.paper.Symbols
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TableStyle
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.platform.MathRendering
import com.atlasnotes.platform.SystemClipboard
import com.atlasnotes.platform.mathMlOf
import com.atlasnotes.settings.Addon
import com.atlasnotes.settings.Preferences
import com.atlasnotes.settings.has
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The functions that are on and have something to work on: a board has no running text nor a search, a note no screens to walk through. */
internal fun addonsFor(prefs: Preferences, board: Boolean, pdf: Boolean = false): List<Addon> = Addon.entries.filter {
    prefs.has(it) && if (board) it != Addon.SYMBOLS && it != Addon.TABLE && it != Addon.BLOCK && it != Addon.FIND && it != Addon.FROM_PDF else it != Addon.PROTOTYPE && (pdf || it != Addon.FROM_PDF)
}

/** The panel of whichever function was picked on the bar. */
@Composable
internal fun AddonPanels(editor: Editor) {
    val close = { editor.addonOpen = null }
    // An open function belongs to its document: the next one starts without it.
    editor.pageAt(editor.pageIndex)
    val document: Any = if (editor.canvasOpen) editor.infinite.document else editor.state.document
    androidx.compose.runtime.DisposableEffect(document) { onDispose(close) }
    when (editor.addonOpen) {
        Addon.LAYOUT -> LayoutPanel(editor, close)
        Addon.SYMBOLS -> SymbolsDialog(editor, close)
        Addon.STEPS -> StepsDialog(editor, close)
        Addon.TABLE -> TableDialog(editor, close)
        Addon.CHEMISTRY -> FormulaDialog(editor, chemistry = true, close)
        Addon.EXPORT -> ExportDialog(editor, close)
        Addon.SHORTCUTS -> ShortcutsDialog(editor, close)
        Addon.FIND -> FindFormulaDialog(editor, close)
        Addon.BLOCK -> BlockDialog(editor, close)
        Addon.FORMULA -> FormulaDialog(editor, chemistry = false, close)
        Addon.CODE -> CodeDialog(editor, close)
        Addon.PROTOTYPE -> PrototypePlayer(editor, close)
        // The ruler and the loop round a formula lie over the page itself, and the connector is a shape in hand.
        Addon.SCALE, Addon.FROM_PDF, Addon.CONNECTOR, null -> Unit
    }
}

/** [latex] set off the main thread, shown as large as it was asked for or narrower to fit; its source when it does not set. */
@Composable
internal fun Formula(latex: String, modifier: Modifier = Modifier, points: Double = 13.0, display: Boolean = false) {
    val palette = LocalPalette.current
    val ink = palette.text
    val picture by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap, Boolean>?>(null, latex, ink, points) {
        value = withContext(Dispatchers.Default) { MathRendering.formulaBitmap(latex, points, ink, display)?.let { it.first.asImageBitmap() to true } }
    }
    val image = picture?.first
    if (image == null) {
        Text(latex, modifier, color = palette.textDim.toComposeColor(), fontSize = 13.sp)
    } else {
        // The picture is three times the size on paper, where a point is 150/72 px; on screen a point is a sp.
        val dp = with(LocalDensity.current) { (1.sp.toPx() * 72f / 150f / 3f) }
        val w = with(LocalDensity.current) { (image.width * dp).toDp() }
        val h = with(LocalDensity.current) { (image.height * dp).toDp() }
        Image(image, latex, modifier.size(w, h), contentScale = ContentScale.Fit, alignment = Alignment.CenterStart)
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, Modifier.padding(horizontal = 10.dp), color = LocalPalette.current.textDim.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
internal fun IconAction(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Tooltip(label) {
        Box(Modifier.size(48.dp).clip(controlShape(11)).clickable(enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(20.dp), (if (enabled) palette.textDim else palette.disabled).toComposeColor())
        }
    }
}

private fun TextFieldValue.typed(piece: String): TextFieldValue {
    val at = selection.min
    // The caret goes to the first gap the piece leaves.
    val gap = piece.indexOf("{}").let { if (it < 0) piece.length else it + 1 }
    return TextFieldValue(text.replaceRange(selection.min, selection.max, piece), TextRange(at + gap))
}

// --- formula and reactions ---

private val FORMULA_PIECES = listOf("\\frac{}{}", "^{}", "_{}", "\\sqrt{}", "\\int_{}^{}", "\\sum_{}^{}", "\\alpha", "\\Delta", "\\cdot", "=")
private val FORMULA_FACES = listOf("\\frac{a}{b}", "x^{n}", "x_{n}", "\\sqrt{x}", "\\int_a^b", "\\sum_a^b", "\\alpha", "\\Delta", "\\cdot", "=")
private val REACTION_PIECES = listOf(" -> ", " <=> ", " ->[k] ", " <=>[k_1][k_{-1}] ", " + ", "^{+}", "^{2-}", "(aq)", "(s)", " v", " ^")
private val REACTION_FACES = listOf("\\ce{->}", "\\ce{<=>}", "\\ce{->[k]}", "\\ce{<=>[k_1][k_{-1}]}", "+", "\\ce{X^{+}}", "\\ce{X^{2-}}", "\\ce{(aq)}", "\\ce{(s)}", "\\downarrow", "\\uparrow")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormulaDialog(editor: Editor, chemistry: Boolean, onClose: () -> Unit) {
    val board = editor.infinite.takeIf { editor.canvasOpen }
    // Ink already circled is read at once, as the selection's own menu does.
    val reads = remember { !chemistry && (board ?: editor).canReadFormula() }
    if (reads) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onClose(); (board ?: editor).readFormula() }
        return
    }
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val unset = stringResource(R.string.formula_render_error)
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var alone by remember { mutableStateOf(true) }
    val source = field.text.replace('\n', ' ').trim()
    val latex = if (source.isEmpty()) "" else if (chemistry) "\\ce{$source}" else source
    val sets by produceState(true, latex) {
        value = true
        value = latex.isEmpty() || withContext(Dispatchers.Default) { MathRendering.Blocking.measure(latex, 12.0, true) != null }
    }
    SheetDialog(
        title = stringResource(if (chemistry) R.string.addon_chemistry else R.string.theme_tool_formula), onDismiss = onClose, typed = true, width = 560.dp,
        foot = {
            ConfirmButtons(stringResource(R.string.insert), onClose, enabled = latex.isNotEmpty() && sets) {
                if (board == null) {
                    editor.addonInsertMath(latex, alone)
                    onClose()
                } else {
                    val dark = board.hostPaperColor.luminance() < 0.5
                    scope.launch {
                        val image = withContext(Dispatchers.Default) { FormulaImage.render(latex, dark) }
                        if (image == null || !board.insertLatex(image, latex)) editor.say(unset)
                        onClose()
                    }
                }
            }
        },
    ) {
        DialogField(
            field, { field = it }, label = stringResource(if (chemistry) R.string.addon_chemistry_field else R.string.formula_source),
            placeholder = if (chemistry) "E + S <=>[k_1][k_{-1}] ES ->[k_2] E + P" else "v = \\frac{V_m [S]}{K_m + [S]}",
            error = if (sets) null else stringResource(R.string.formula_render_error), lines = 2, autoFocus = true,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val faces = if (chemistry) REACTION_FACES else FORMULA_FACES
            (if (chemistry) REACTION_PIECES else FORMULA_PIECES).forEachIndexed { i, piece ->
                Box(
                    Modifier.heightIn(min = 48.dp).clip(controlShape(11)).background(palette.surfaceHi.toComposeColor())
                        .clickable(role = Role.Button) { field = field.typed(piece) }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Formula(faces[i], points = 11.0) }
            }
        }
        if (latex.isNotEmpty() && sets) Box(Modifier.fillMaxWidth().padding(10.dp).heightIn(min = 60.dp), Alignment.Center) { Formula(latex, points = 17.0, display = true) }
        if (board == null) {
            MenuCard(listOf({ MenuSwitch(stringResource(R.string.addon_formula_alone), alone) { alone = it } }))
            Citations(editor, onClose)
        }
        if (!chemistry) Hint(stringResource(R.string.addon_formula_read))
    }
}

// --- numbers ---

@Composable
private fun partName(part: Part, flow: TextFlow): String {
    val p = flow.paragraphs[part.para]
    val words = (if (part.kind.named) Paper.words(p) else p.plainText()).trim()
    return when {
        part.kind == PartKind.EQUATION -> "(${part.number})"
        part.kind == PartKind.SECTION -> "§ ${part.number}"
        else -> "${p.runs.first().text.trim()} ${part.number}"
    } + if (part.kind == PartKind.EQUATION || words.isEmpty()) "" else " · " + if (words.length > 28) words.take(28).trimEnd() + "…" else words
}

/** The numbered things of the note; a tap puts a reference to one where the caret is, which follows its number from then on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Citations(editor: Editor, onClose: () -> Unit) {
    val flow = editor.addonFlow()
    val parts = remember { Numbering.of(flow).parts }
    if (parts.isEmpty()) return
    Hint(stringResource(R.string.addon_cite_text))
    FlowRow(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (part in parts) SheetButton(partName(part, flow)) {
            editor.addonCite(part)
            onClose()
        }
    }
}

// --- blocks ---

@Composable
private fun BlockDialog(editor: Editor, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val kinds = listOf(PartKind.DEFINITION, PartKind.THEOREM, PartKind.EXAMPLE, PartKind.FIGURE)
    val names = listOf(stringResource(R.string.addon_definition), stringResource(R.string.addon_theorem), stringResource(R.string.addon_example), stringResource(R.string.addon_figure))
    var kind by remember { mutableIntStateOf(0) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var version by remember { mutableIntStateOf(0) }
    val flow = editor.addonFlow()
    val parts = remember(version) { Numbering.of(flow).parts.filter { it.kind.statement || it.kind == PartKind.FIGURE } }
    SheetDialog(
        title = stringResource(R.string.addon_block), onDismiss = onClose, typed = true, width = 560.dp,
        foot = {
            // Once something was moved there is nothing left to cancel.
            ConfirmButtons(stringResource(R.string.insert), onClose, cancel = stringResource(if (version > 0) R.string.done else R.string.cancel)) {
                val label = Numbering.of(flow).freeLabel(kinds[kind])
                editor.addonInsert(listOf(Paper.named(names[kind], label, field.text.trim())))
                onClose()
            }
        },
    ) {
        PanelSegmented(names, kind, { kind = it }, height = 48.dp)
        DialogField(field, { field = it }, placeholder = stringResource(R.string.addon_block_field), lines = 3)
        if (parts.isNotEmpty()) MenuCard(
            parts.map<_, MenuGroup> { part ->
                {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(partName(part, flow), Modifier.weight(1f), color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 2)
                        for (down in listOf(false, true)) IconAction(if (down) FocusIcons.down else FocusIcons.up, stringResource(if (down) R.string.addon_move_down else R.string.addon_move_up)) {
                            editor.addonEdit { Paper.move(it, part.para, down) }
                            version++
                        }
                    }
                }
            },
        )
        Citations(editor, onClose)
    }
}

// --- symbols ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolsDialog(editor: Editor, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val flow = editor.addonFlow()
    var version by remember { mutableIntStateOf(0) }
    val rows = remember(version) { SymbolTable.rows(flow) }
    var picked by remember { mutableStateOf(rows.firstOrNull()?.name) }
    val row = rows.firstOrNull { it.name == picked }
    var meaning by remember(picked) { mutableStateOf(TextFieldValue(row?.entry?.meaning.orEmpty())) }
    var unit by remember(picked) { mutableStateOf(TextFieldValue(row?.entry?.unit.orEmpty())) }
    val heads = listOf(stringResource(R.string.addon_symbol), stringResource(R.string.addon_meaning), stringResource(R.string.addon_unit))
    SheetDialog(
        title = stringResource(R.string.addon_symbols), onDismiss = onClose, typed = true, width = 560.dp,
        text = stringResource(if (rows.isEmpty()) R.string.addon_symbols_none else R.string.addon_symbols_text),
        foot = {
            if (row == null) DialogButtons { DialogButton(stringResource(R.string.done), ButtonKind.CONFIRM, onClick = onClose) }
            else ConfirmButtons(
                stringResource(R.string.save), onClose, cancel = stringResource(R.string.done),
                enabled = meaning.text.trim() != row.entry?.meaning.orEmpty() || unit.text.trim() != row.entry?.unit.orEmpty(),
            ) {
                editor.addonEdit { SymbolTable.define(it, row.name, meaning.text.trim(), unit.text.trim(), heads) }
                version++
            }
        },
    ) {
        if (row == null) return@SheetDialog
        FlowRow(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in rows) {
                val on = r.name == picked
                Box(
                    Modifier.heightIn(min = 48.dp).clip(controlShape(11))
                        .background((if (on) palette.materialColors.primaryContainer else palette.surfaceHi).toComposeColor())
                        .clickable(role = Role.RadioButton) { picked = r.name }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Formula(r.name) }
            }
        }
        DialogField(meaning, { meaning = it }, label = stringResource(R.string.addon_meaning))
        DialogField(unit, { unit = it }, label = stringResource(R.string.addon_unit))
        if (row.places.isNotEmpty()) {
            val names = row.places.map { if (it.kind == PartKind.EQUATION) "(${it.number})" else "${flow.paragraphs[it.para].runs.first().text.trim()} ${it.number}" }
            Hint(stringResource(R.string.addon_symbols_places, names.joinToString(", ")))
        }
    }
}

// --- steps ---

@Composable
private fun StepsDialog(editor: Editor, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val flow = remember { editor.addonFlow().deepCopy() }
    val steps by produceState<List<Steps.Step>?>(null) {
        value = withContext(Dispatchers.Default) {
            Steps.groups(flow).flatMap { Steps.check(it).flatten() }
        }
    }
    val list = steps
    val wrong = list?.count { it.state == Steps.State.WRONG } ?: 0
    val held = list?.count { it.state == Steps.State.HOLDS } ?: 0
    SheetDialog(
        title = stringResource(R.string.addon_steps), onDismiss = onClose, width = 600.dp,
        text = when {
            list == null -> stringResource(R.string.addon_steps_working)
            list.isEmpty() -> stringResource(R.string.addon_steps_none)
            wrong > 0 -> androidx.compose.ui.res.pluralStringResource(R.plurals.addon_steps_wrong, wrong, wrong)
            held > 0 -> stringResource(R.string.addon_steps_right)
            else -> stringResource(R.string.addon_steps_untried)
        },
        foot = { DialogButtons { DialogButton(stringResource(R.string.done), ButtonKind.CONFIRM, onClick = onClose) } },
    ) {
        if (!list.isNullOrEmpty()) MenuCard(
            list.map<_, MenuGroup> { step ->
                {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val (icon, said, tint) = when (step.state) {
                                Steps.State.HOLDS -> Triple(FocusIcons.check, R.string.addon_steps_ok, palette.accent)
                                Steps.State.WRONG -> Triple(FocusIcons.close, R.string.addon_steps_bad, palette.danger)
                                Steps.State.UNTRIED -> Triple(FocusIcons.minus, R.string.addon_steps_skip, palette.textDim)
                            }
                            Icon(icon, stringResource(said), Modifier.size(20.dp), tint.toComposeColor())
                            Formula(step.latex, Modifier.weight(1f, fill = false), points = 14.0, display = true)
                        }
                        step.clash?.let { c ->
                            val comma = decimalComma()
                            val side = { x: Double -> com.atlasnotes.core.paper.TableCalc.write(x, comma) }
                            val with = c.values.entries.joinToString(", ") { "${plainSymbol(it.key)} = ${side(it.value)}" }
                            Text(
                                if (with.isEmpty()) stringResource(R.string.addon_steps_clash_numbers, side(c.left), side(c.right))
                                else stringResource(R.string.addon_steps_clash, with, side(c.left), side(c.right)),
                                Modifier.padding(start = 32.dp), color = palette.text.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp,
                            )
                        }
                    }
                }
            },
        )
        if (held > 0) Hint(stringResource(R.string.addon_steps_limits))
    }
}

@Composable
private fun decimalComma(): Boolean =
    java.text.DecimalFormatSymbols.getInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).decimalSeparator == ','

private fun plainSymbol(name: String) = name.replace("\\", "").replace(Regex("""(mathrm|mathbf|vec|text)|[{}]"""), "")

// --- a table that works itself out ---

@Composable
private fun TableDialog(editor: Editor, onClose: () -> Unit) {
    val comma = decimalComma()
    val caption = stringResource(R.string.addon_table_word)
    val with = stringResource(R.string.addon_table_with)
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var rows by remember { mutableIntStateOf(4) }
    val fixed = remember { mutableStateMapOf<String, TextFieldValue>() }
    val source = field.text.replace(":=", "=").trim()
    val at = source.indexOf('=')
    val name = if (at > 0) Symbols.normal(source.substring(0, at)) else ""
    val formula = if (at > 0) source.substring(at + 1).trim() else ""
    val letters = Symbols.names(formula).toList() - name
    val constants = letters.filter { it in fixed }
    val columns = letters - constants.toSet()
    val works = name.isNotEmpty() && Symbols.names(source.substring(0, at.coerceAtLeast(0))).size == 1 && columns.isNotEmpty() &&
        Symbols.value(formula, letters.associateWith { 2.0 }) != null && constants.all { com.atlasnotes.core.calc.Calculator.value(fixed.getValue(it).text) != null }
    SheetDialog(
        title = stringResource(R.string.addon_table), onDismiss = onClose, typed = true, width = 560.dp, text = stringResource(R.string.addon_table_text),
        foot = {
            ConfirmButtons(stringResource(R.string.insert), onClose, enabled = works) {
                val flow = editor.addonFlow()
                val t = FlowTable(List(columns.size + 1) { 1.0 / (columns.size + 1) }, style = TableStyle(headerRow = true))
                fun cell(text: String) = Paragraph(if (text.isEmpty()) mutableListOf() else mutableListOf(Run(text, Paper.MATH)), table = t, cellStart = true)
                val head = Paper.named(caption, Numbering.of(flow).freeLabel(PartKind.TABLE), "")
                head.runs.removeAll { it.text.isEmpty() }
                constants.forEachIndexed { i, c ->
                    val number = fixed.getValue(c).text.trim().replace(',', '.').let { if (comma) it.replace(".", "{,}") else it }
                    head.runs += Run(if (i == 0) "$with " else ", ")
                    head.runs += Run("$c = $number", Paper.MATH)
                }
                editor.addonInsertTable(listOf(head) + (columns.map(::cell) + cell("$name := $formula")) + List(rows * (columns.size + 1)) { cell("") } + Paragraph(), t)
                onClose()
            }
        },
    ) {
        DialogField(field, { field = it }, label = stringResource(R.string.addon_table_field), placeholder = "v_c = \\frac{V_m S}{K_m + S}", autoFocus = true)
        if (formula.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(10.dp), Alignment.Center) { Formula(source, points = 15.0, display = true) }
        if (letters.isNotEmpty() && formula.isNotEmpty()) MenuCard(
            letters.map<_, MenuGroup> { letter ->
                {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(0.6f)) { Formula(letter) }
                        Box(Modifier.weight(1.6f)) {
                            PanelSegmented(
                                listOf(stringResource(R.string.addon_table_column), stringResource(R.string.addon_table_fixed)), if (letter in fixed) 1 else 0,
                                { if (it == 1) fixed.getOrPut(letter) { TextFieldValue("") } else fixed.remove(letter) }, height = 48.dp,
                            )
                        }
                        Box(Modifier.weight(1f)) { fixed[letter]?.let { v -> DialogField(v, { fixed[letter] = it }, numeric = true, placeholder = "0") } }
                    }
                }
            } + listOf<MenuGroup>({
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(androidx.compose.ui.res.pluralStringResource(R.plurals.addon_table_rows, rows, rows), Modifier.weight(1f), color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp)
                    IconAction(FocusIcons.minus, stringResource(R.string.addon_table_fewer), rows > 1) { rows-- }
                    IconAction(FocusIcons.plus, stringResource(R.string.addon_table_more), rows < 40) { rows++ }
                }
            }),
        )
    }
}

// --- code ---

@Composable
private fun CodeDialog(editor: Editor, onClose: () -> Unit) {
    var language by remember { mutableStateOf(editor.lastCodeLanguage()) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val plain = stringResource(R.string.addon_code_plain)
    val failed = stringResource(R.string.addon_code_failed)
    val scope = rememberCoroutineScope()
    SheetDialog(
        title = stringResource(R.string.addon_code), onDismiss = onClose, typed = true, width = 640.dp,
        foot = {
            ConfirmButtons(stringResource(R.string.insert), onClose, enabled = field.text.isNotBlank()) {
                scope.launch {
                    if (!editor.addonInsertCode(field.text, language)) editor.say(failed)
                    onClose()
                }
            }
        },
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // The one in hand first, so it is seen without scrolling.
            val choices = remember { editor.codeLanguageChoices().sortedBy { it != language } }
            for (l in choices) SheetButton(if (l == "plain") plain else l, kind = if (l == language) ButtonKind.CHOICE else ButtonKind.PLAIN) { language = l }
        }
        DialogField(field, { field = it }, placeholder = stringResource(R.string.addon_code_field), lines = 10, autoFocus = true)
    }
}

// --- to LaTeX and Word ---

@Composable
private fun ExportDialog(editor: Editor, onClose: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val flow = remember { editor.addonFlow().deepCopy() }
    val figures = remember { editor.addonFigures() }
    var kind by remember { mutableIntStateOf(0) }
    val spanish = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "es"
    val formulas = remember { flow.paragraphs.flatMap { it.runs }.filter { it.style.math && !Numbering.mentions(it.text.replace(Numbering.LABEL, "")) }.map { it.text.replace(Numbering.LABEL, "").trim() }.filter { it.isNotEmpty() }.distinct() }
    val names = figures.mapIndexed { i, (_, after) -> PaperFigure("figura${i + 1}.png", after) }
    fun document() = LatexExport(flow, PaperKind.entries[kind], names, if (spanish) "spanish" else "english").write()
    val copied = stringResource(R.string.addon_export_copied)
    val word = stringResource(R.string.addon_export_word_copied)
    val failed = stringResource(R.string.err_share_note)
    val stem = editor.addonFileStem()
    SheetDialog(
        title = stringResource(R.string.addon_export), onDismiss = onClose, width = 600.dp,
        text = stringResource(if (editor.canvasOpen) R.string.addon_export_text_board else R.string.addon_export_text),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.addon_export_copy)) { SystemClipboard.putText(context, document(), stem); editor.say(copied); onClose() }
                DialogButton(stringResource(R.string.share), ButtonKind.CONFIRM) {
                    val tex = document()
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { shareableTex(context, stem, tex, figures.map { it.first }) }.getOrNull() }
                        if (ok == null || runCatching { shareTex(context, ok) }.isFailure) editor.say(failed)
                        onClose()
                    }
                }
            }
        },
    ) {
        PanelSegmented(paperKinds(), kind, { kind = it }, height = 48.dp)
        if (formulas.isNotEmpty()) MenuCard(
            formulas.map<_, MenuGroup> { latex ->
                {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Formula(latex, points = 12.0) }
                        SheetButton("LaTeX") { SystemClipboard.putText(context, com.atlasnotes.core.paper.Shortcuts.expand(latex), stem); editor.say(copied); onClose() }
                        SheetButton("Word") {
                            val ml = mathMlOf(latex)
                            if (ml != null) SystemClipboard.putText(context, ml, stem)
                            editor.say(if (ml != null) word else failed)
                            onClose()
                        }
                    }
                }
            },
        ) else Text(stringResource(R.string.addon_export_no_formulas), Modifier.padding(horizontal = 10.dp), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
    }
}

@Composable
internal fun paperKinds() = listOf(stringResource(R.string.addon_layout_notes), stringResource(R.string.addon_layout_article), stringResource(R.string.addon_layout_poster))

/** The document as a file to share: alone, or in a zip with the pictures it names. */
private fun shareableTex(context: android.content.Context, stem: String, tex: String, figures: List<com.atlasnotes.core.model.ImageItem>): java.io.File {
    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    if (figures.isEmpty()) return java.io.File(dir, "$stem.tex").also { it.writeText(tex) }
    val file = java.io.File(dir, "$stem.zip")
    java.util.zip.ZipOutputStream(file.outputStream().buffered()).use { zip ->
        zip.putNextEntry(java.util.zip.ZipEntry("$stem.tex"))
        zip.write(tex.toByteArray())
        zip.closeEntry()
        figures.forEachIndexed { i, item ->
            // Drawn again as it lies on the page, so a crop or a turn is kept and any format becomes PNG.
            val b = item.bounds()
            val scale = (2000.0 / maxOf(b.w, b.h, 1.0)).coerceAtMost(3.0)
            val surface = com.atlasnotes.platform.AndroidRasterSurface.create((b.w * scale).toInt().coerceAtLeast(1), (b.h * scale).toInt().coerceAtLeast(1))
            surface.fill(Rgba(255, 255, 255))
            val r = surface.renderer()
            r.scale(scale, scale)
            r.translate(-b.left, -b.top)
            item.paint(r)
            zip.putNextEntry(java.util.zip.ZipEntry("figura${i + 1}.png"))
            surface.bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, zip)
            zip.closeEntry()
            surface.bitmap.recycle()
        }
    }
    return file
}

private fun shareTex(context: android.content.Context, file: java.io.File) {
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = if (file.extension == "zip") "application/zip" else "application/x-tex"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(android.content.Intent.createChooser(send, file.name))
}
