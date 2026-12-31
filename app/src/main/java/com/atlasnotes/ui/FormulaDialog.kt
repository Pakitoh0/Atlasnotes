package com.atlasnotes.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Image
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor

/** Where a «Formula to LaTeX» stands: reading, read, or failed with a message. */
sealed interface FormulaReading {
    data object Reading : FormulaReading
    data class Read(val latex: String, val millis: Long) : FormulaReading
    data class Failed(val message: Int) : FormulaReading
}

/**
 * F19's answer: the LaTeX read from the ink, set as maths above its editable source so a misread
 * shows at a glance and can be fixed before it is used. The ink itself is never touched.
 */
@Composable
internal fun FormulaDialog(host: SelectionMenuHost) {
    val state = host.formulaReading ?: return
    val palette = LocalPalette.current
    val context = LocalContext.current
    var latex by remember(state) { mutableStateOf((state as? FormulaReading.Read)?.latex.orEmpty()) }
    val darkPaper = host.formulaDarkPaper
    var editing by remember(state) { mutableStateOf(false) }
    var image by remember(latex, darkPaper) { mutableStateOf<FormulaImage?>(null) }
    var failed by remember(latex, darkPaper) { mutableStateOf(false) }
    var replace by remember(state) { mutableStateOf(false) }
    var saveFailed by remember(latex) { mutableStateOf(false) }
    LaunchedEffect(latex, darkPaper) {
        if (latex.isBlank()) return@LaunchedEffect
        if (editing) kotlinx.coroutines.delay(180)
        image = withContext(Dispatchers.Default) {
            runCatching { FormulaImage.render(latex.trim(), darkPaper) }.getOrNull()
        }
        failed = image == null
    }
    SheetDialog(
        title = stringResource(R.string.formula_read),
        onDismiss = { host.closeFormula() },
        width = 480.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel)) { host.closeFormula() }
                if (state is FormulaReading.Read) {
                    DialogButton(stringResource(R.string.formula_copy), enabled = latex.isNotBlank()) {
                        com.atlasnotes.platform.SystemClipboard.putText(context, latex, "LaTeX")
                        host.closeFormula()
                    }
                    DialogButton(stringResource(R.string.formula_insert), ButtonKind.CONFIRM, enabled = image != null) {
                        image?.let { saveFailed = !host.insertFormula(it.png, it.bitmap.width, it.bitmap.height, latex.trim(), replace) }
                    }
                }
            }
        },
    ) {
        when (state) {
            FormulaReading.Reading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.formula_reading), color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
            }
            is FormulaReading.Failed -> Text(stringResource(state.message), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
            is FormulaReading.Read -> {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val ready = image
                    when {
                        ready != null -> Image(
                            ready.bitmap.asImageBitmap(), contentDescription = latex,
                            modifier = Modifier.heightIn(max = 110.dp),
                            colorFilter = ColorFilter.tint(palette.text.toComposeColor()),
                        )
                        failed -> Text(stringResource(R.string.formula_render_error), color = palette.text.toComposeColor())
                        latex.isNotBlank() -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                }
                if (editing) TextButton(enabled = latex.isNotBlank(), onClick = {
                    com.atlasnotes.platform.SystemClipboard.putText(context, "$$\n${latex.trim()}\n$$", "Markdown")
                    host.closeFormula()
                }) { Text(stringResource(R.string.formula_markdown)) }
                if (saveFailed) Text(stringResource(R.string.err_save_image), color = palette.text.toComposeColor())
                if (editing) {
                    DialogField(latex, { if (it.length <= 2048) latex = it }, label = stringResource(R.string.formula_source), lines = 3)
                } else {
                    TextButton(onClick = { editing = true }) { Text(stringResource(R.string.formula_edit)) }
                }
                if (host.formulaReplaces) {
                    Row(Modifier.heightIn(min = 48.dp).toggleable(replace, role = Role.Checkbox) { replace = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = replace, onCheckedChange = null)
                        Text(stringResource(R.string.ink_replace_label), Modifier.padding(start = 8.dp), color = palette.text.toComposeColor())
                    }
                }
                Text(stringResource(R.string.formula_check), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            }
        }
    }
}
