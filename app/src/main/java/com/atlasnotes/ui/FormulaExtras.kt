package com.atlasnotes.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.paper.Shortcut
import com.atlasnotes.core.paper.Shortcuts
import com.atlasnotes.formula.FormulaRecognizer
import com.atlasnotes.formula.FormulaRuntime
import com.atlasnotes.platform.MathRendering
import com.atlasnotes.platform.SystemClipboard
import com.atlasnotes.platform.knowsCommand
import com.atlasnotes.settings.Addon
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.edge
import com.atlasnotes.ui.theme.panelShape
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// --- the reader ---

/** What the formula model reads in [argb], dark on light; null when [cancelled]. Blocks: off the main thread only. */
internal fun readFormulaPicture(context: Context, argb: IntArray, w: Int, h: Int, cancelled: () -> Boolean): FormulaReading? {
    val started = android.os.SystemClock.elapsedRealtime()
    return try {
        FormulaRuntime.read(FormulaRecognizer.ModelFiles(context), argb, w, h, cancelled)?.let { latex ->
            if (latex.isBlank()) FormulaReading.Failed(R.string.formula_none)
            else FormulaReading.Read(latex, android.os.SystemClock.elapsedRealtime() - started)
                .also { android.util.Log.i("AtlasNotes", "formula read in ${it.millis} ms (${w}x$h)") }
        }
    } catch (e: OutOfMemoryError) {
        FormulaReading.Failed(R.string.formula_model_no_memory)
    } catch (e: Exception) {
        android.util.Log.w("AtlasNotes", "formula reading failed", e)
        FormulaReading.Failed(R.string.formula_failed)
    }
}

/** Reads [bitmap] and lets go of it; the reading stops with the coroutine. */
private suspend fun readFormulaIn(context: Context, bitmap: android.graphics.Bitmap): FormulaReading {
    val job = currentCoroutineContext()[Job]
    return withContext(Dispatchers.IO) {
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        bitmap.recycle()
        readFormulaPicture(context, argb, w, h) { job?.isActive == false } ?: FormulaReading.Failed(R.string.formula_failed)
    }
}

@Composable
private fun rememberModelReady(): Boolean {
    val context = LocalContext.current
    return remember { FormulaRecognizer.supported && FormulaRecognizer.ModelFiles(context).present }
}

/** Says that the formula model is missing, and the way to it. */
@Composable
private fun ModelMissing(editor: Editor, onClose: () -> Unit) {
    Hint(stringResource(R.string.addon_model_missing))
    Row(Modifier.padding(horizontal = 10.dp)) {
        SheetButton(stringResource(R.string.addon_model_settings)) {
            onClose()
            SettingsJump.to = R.string.focus_general
            editor.keyActions.preferences()
        }
    }
}

/** Where Settings opens next, one of [PREF_GROUPS]; null for where it was. */
internal object SettingsJump {
    var to by mutableStateOf<Int?>(null)
}

/** Whether [latex] sets, tried off the main thread; true meanwhile. */
@Composable
private fun sets(latex: String): Boolean {
    val works by produceState(true, latex) {
        value = true
        value = latex.isEmpty() || withContext(Dispatchers.Default) { MathRendering.Blocking.measure(latex, 12.0, true) != null }
    }
    return works
}

// --- find a formula ---

/** A pad to write a formula on, what was read there to put right, and the note's own search for it. */
@Composable
internal fun FindFormulaDialog(editor: Editor, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ready = rememberModelReady()
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var drawing by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var reading by remember { mutableStateOf<Job?>(null) }
    var failed by remember { mutableStateOf<Int?>(null) }
    val pen = with(LocalDensity.current) { 3.dp.toPx() }
    val latex = field.text.trim()
    SheetDialog(
        title = stringResource(R.string.addon_find), onDismiss = onClose, typed = true, width = 600.dp,
        text = if (ready) stringResource(R.string.addon_find_text) else null,
        foot = {
            ConfirmButtons(stringResource(R.string.search), onClose, enabled = com.atlasnotes.core.search.SearchText.bare(latex).isNotEmpty()) {
                onClose()
                editor.searchForFormula(latex)
            }
        },
    ) {
        if (!ready) ModelMissing(editor, onClose) else {
            val label = stringResource(R.string.addon_find_pad)
            val ink = palette.text.toComposeColor()
            Canvas(
                Modifier.fillMaxWidth().height(230.dp).clip(controlShape(12)).background(palette.surfaceHi.toComposeColor())
                    .semantics { contentDescription = label }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            drawing = listOf(down.position)
                            drag(down.id) { c -> c.consume(); drawing = drawing + c.position }
                            strokes += drawing
                            drawing = emptyList()
                        }
                    },
            ) {
                val style = Stroke(pen, cap = StrokeCap.Round, join = StrokeJoin.Round)
                for (s in strokes) drawPath(trail(s), ink, style = style)
                if (drawing.isNotEmpty()) drawPath(trail(drawing), ink, style = style)
            }
            Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Always there: one that came with the first stroke would move the pad under the pen.
                val written = strokes.isNotEmpty() && reading == null
                SheetButton(stringResource(R.string.addon_find_read), kind = ButtonKind.CONFIRM, enabled = written) {
                    failed = null
                    reading = scope.launch {
                        when (val r = readFormulaIn(context, padPicture(strokes.toList(), pen))) {
                            is FormulaReading.Read -> field = TextFieldValue(r.latex)
                            is FormulaReading.Failed -> failed = r.message
                            FormulaReading.Reading -> Unit
                        }
                        reading = null
                    }
                }
                SheetButton(stringResource(R.string.undo), enabled = written) { strokes.removeAt(strokes.lastIndex) }
                SheetButton(stringResource(R.string.addon_find_clear), enabled = written) { strokes.clear() }
                if (reading != null) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Hint(stringResource(R.string.formula_reading))
                }
            }
            failed?.let { Hint(stringResource(it)) }
        }
        DialogField(field, { field = it }, label = stringResource(R.string.formula_source), placeholder = "\\frac{V_m S}{K_m + S}", lines = 2)
        if (latex.isNotEmpty() && sets(latex)) Box(Modifier.fillMaxWidth().padding(10.dp), Alignment.Center) { Formula(latex, points = 16.0, display = true) }
    }
}

private fun trail(points: List<Offset>): Path = Path().apply {
    points.firstOrNull()?.let { moveTo(it.x, it.y); lineTo(it.x + 0.1f, it.y) }
    for (p in points.drop(1)) lineTo(p.x, p.y)
}

/** [strokes] in black on white with a rim round them, as the model knows formulas. */
private fun padPicture(strokes: List<List<Offset>>, pen: Float): android.graphics.Bitmap {
    val all = strokes.flatten()
    val rim = pen * 4
    val left = all.minOf { it.x } - rim
    val top = all.minOf { it.y } - rim
    val bitmap = android.graphics.Bitmap.createBitmap(
        (all.maxOf { it.x } + rim - left).toInt().coerceAtLeast(1), (all.maxOf { it.y } + rim - top).toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888,
    )
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    canvas.translate(-left, -top)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = pen
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    for (s in strokes) canvas.drawPath(android.graphics.Path().apply {
        moveTo(s[0].x, s[0].y)
        lineTo(s[0].x + 0.1f, s[0].y)
        for (p in s.drop(1)) lineTo(p.x, p.y)
    }, paint)
    return bitmap
}

// --- a formula off a PDF ---

/** The long side of a piece of PDF handed to the formula model, which itself looks at 448 px. */
internal const val PDF_READ_PX = 1400.0

/** Over a note with a PDF: what is circled on its page is read as a formula, to put right and leave in the note. */
@Composable
internal fun BoxScope.PdfFormulaOverlay(editor: Editor) {
    if (editor.addonOpen != Addon.FROM_PDF) return
    val close = { editor.addonOpen = null }
    val title = stringResource(R.string.addon_pdf)
    if (!rememberModelReady()) {
        SheetDialog(title = title, onDismiss = close, foot = { DialogButtons { DialogButton(stringResource(R.string.cancel), onClick = close) } }) { ModelMissing(editor, close) }
        return
    }
    BackHandler(onBack = close)
    val palette = LocalPalette.current
    val context = LocalContext.current
    var loop by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var zone by remember { mutableStateOf<Rect?>(null) }
    var state by remember { mutableStateOf<FormulaReading>(FormulaReading.Reading) }
    val ink = palette.accent.toComposeColor()
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = title }.pointerInput(editor) {
            val least = 16.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                loop = listOf(down.position)
                val ended = drag(down.id) { c -> c.consume(); loop = loop + c.position }
                val x = loop.map { it.x }
                val y = loop.map { it.y }
                if (ended && x.max() - x.min() > least && y.max() - y.min() > least) {
                    fun at(px: Float, py: Float) = editor.viewportToContent(Pt(px.toDouble(), py.toDouble()))
                    state = FormulaReading.Reading
                    zone = Rect.fromPoints(at(x.min(), y.min()), at(x.max(), y.max()))
                } else loop = emptyList()
            }
        },
    ) {
        if (loop.isEmpty()) return@Canvas
        drawPath(trail(loop), ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val a = Offset(loop.minOf { it.x }, loop.minOf { it.y })
        val b = Offset(loop.maxOf { it.x }, loop.maxOf { it.y })
        drawRect(ink.copy(alpha = 0.12f), a, androidx.compose.ui.geometry.Size(b.x - a.x, b.y - a.y))
    }
    Row(
        Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(panelShape(18)).background(palette.surface.toComposeColor()).edge(palette.border.toComposeColor(), panelShape(18)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.addon_pdf_text), Modifier.padding(horizontal = 8.dp).widthIn(max = 280.dp), color = palette.textDim.toComposeColor(), fontSize = 13.sp, lineHeight = 17.sp)
        SheetButton(stringResource(R.string.done), kind = ButtonKind.CONFIRM, onClick = close)
    }
    val area = zone ?: return
    LaunchedEffect(area) {
        val picture = editor.pdfPicture(area)
        state = if (picture == null) FormulaReading.Failed(R.string.addon_pdf_outside) else readFormulaIn(context, picture)
    }
    val again = { zone = null; loop = emptyList() }
    val read = state as? FormulaReading.Read
    var field by remember(read) { mutableStateOf(TextFieldValue(read?.latex.orEmpty())) }
    val latex = field.text.replace('\n', ' ').trim()
    val works = sets(latex)
    val copied = stringResource(R.string.addon_export_copied)
    SheetDialog(
        title = title, onDismiss = again, typed = true, width = 560.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = again)
                if (read != null) DialogButton(stringResource(R.string.formula_copy), enabled = latex.isNotEmpty()) {
                    SystemClipboard.putText(context, latex, "LaTeX")
                    editor.say(copied)
                    close()
                }
                if (read != null && !editor.readOnly) DialogButton(stringResource(R.string.insert), ButtonKind.CONFIRM, enabled = latex.isNotEmpty() && works) {
                    editor.addonInsertRead(latex, area)
                    close()
                }
            }
        },
    ) {
        when (val s = state) {
            FormulaReading.Reading -> Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Hint(stringResource(R.string.formula_reading))
            }
            is FormulaReading.Failed -> Hint(stringResource(s.message))
            is FormulaReading.Read -> {
                Box(Modifier.fillMaxWidth().padding(10.dp).heightIn(min = 60.dp), Alignment.Center) { if (works) Formula(latex, points = 17.0, display = true) }
                DialogField(
                    field, { field = it }, label = stringResource(R.string.formula_source), lines = 3,
                    error = if (works) null else stringResource(R.string.formula_render_error),
                )
                Hint(stringResource(R.string.addon_pdf_check))
            }
        }
    }
}

// --- shortcuts ---

/** The user's own commands: the ones there are, and one to write or put right. */
@Composable
internal fun ShortcutsDialog(editor: Editor, onClose: () -> Unit) {
    val palette = LocalPalette.current
    var list by remember { mutableStateOf(editor.preferences.shortcuts) }
    var editing by remember { mutableStateOf<Shortcut?>(null) }
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var body by remember { mutableStateOf(TextFieldValue("")) }
    fun open(one: Shortcut?) {
        editing = one
        name = TextFieldValue(one?.name.orEmpty())
        body = TextFieldValue(one?.body.orEmpty())
    }
    fun keep(next: List<Shortcut>) {
        list = next
        editor.saveShortcuts(next)
        open(null)
    }
    val typed = name.text.trim().let { if (it.isEmpty() || it.startsWith("\\")) it else "\\$it" }
    val one = Shortcut(typed, body.text.replace('\n', ' ').trim())
    val others = list.filter { it != editing }
    val nameError = when {
        typed.isEmpty() -> null
        !Shortcut.NAME.matches(typed) -> R.string.addon_shortcuts_bad_name
        others.any { it.name == typed } -> R.string.addon_shortcuts_taken
        remember(typed) { knowsCommand(typed) } -> R.string.addon_shortcuts_known
        else -> null
    }
    val whole = typed.isNotEmpty() && nameError == null && one.body.isNotEmpty()
    val sample = if (!whole) "" else Shortcuts.expand(one.name + listOf("{x}", "{y}", "{z}", "{a}", "{b}", "{c}", "{d}", "{e}", "{f}").take(one.args).joinToString(""), others + one)
    val works = !whole || (Shortcuts.ends(one, others) && sets(sample))
    SheetDialog(
        title = stringResource(R.string.addon_shortcuts), onDismiss = onClose, typed = true, width = 560.dp, text = stringResource(R.string.addon_shortcuts_text),
        foot = {
            ConfirmButtons(stringResource(R.string.save), onClose, cancel = stringResource(R.string.done), enabled = whole && works && one != editing) {
                keep(if (editing == null) list + one else list.map { if (it == editing) one else it })
            }
        },
    ) {
        if (list.isNotEmpty()) MenuCard(
            list.map<_, MenuGroup> { s ->
                {
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { open(s) }.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(s.name, color = palette.text.toComposeColor(), fontSize = 15.sp)
                            Text(s.body, color = palette.textDim.toComposeColor(), fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        IconAction(FocusIcons.trash, stringResource(R.string.addon_shortcuts_delete, s.name)) { keep(list - s) }
                    }
                }
            },
        )
        DialogField(name, { name = it }, label = stringResource(R.string.addon_shortcuts_name), placeholder = "\\norm", error = nameError?.let { stringResource(it) })
        DialogField(
            body, { body = it }, label = stringResource(R.string.addon_shortcuts_body), placeholder = "\\left\\| #1 \\right\\|", lines = 2,
            error = if (works) null else stringResource(R.string.formula_render_error),
        )
        if (whole && works) Box(Modifier.fillMaxWidth().padding(10.dp).heightIn(min = 48.dp), Alignment.Center) { Formula(sample, points = 16.0, display = true) }
        Hint(stringResource(R.string.addon_shortcuts_limits))
    }
}
