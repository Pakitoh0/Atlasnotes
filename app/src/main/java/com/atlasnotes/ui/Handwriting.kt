package com.atlasnotes.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.formula.FormulaRecognizer
import com.atlasnotes.handwriting.HandwritingModel
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.*

sealed interface HandwritingState {
    data object Reading : HandwritingState
    data class Ready(val candidates: List<String>, val replaceable: Boolean) : HandwritingState
    data class Failed(val message: Int) : HandwritingState
}

@Composable
internal fun HandwritingDialog(host: SelectionMenuHost) {
    val state = host.handwriting ?: return
    val ready = state as? HandwritingState.Ready
    val color = LocalPalette.current.text.toComposeColor()
    var text by remember(state) { mutableStateOf(ready?.candidates?.firstOrNull().orEmpty()) }
    var replace by remember(state) { mutableStateOf(false) }
    SheetDialog(title = stringResource(R.string.ink_title), onDismiss = host::closeHandwriting, width = 460.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel)) { host.closeHandwriting() }
                if (ready != null) {
                    DialogButton(stringResource(if (replace) R.string.ink_replace else R.string.ink_insert),
                        ButtonKind.CONFIRM, enabled = text.isNotBlank()) { host.applyHandwriting(text, replace) }
                }
            }
        },
    ) {
        when (state) {
            HandwritingState.Reading -> Text(stringResource(R.string.ink_reading), color = color)
            is HandwritingState.Failed -> Text(stringResource(state.message), color = color)
            is HandwritingState.Ready -> {
                DialogField(text, { text = it }, label = stringResource(R.string.ink_result), lines = 2)
                if (state.candidates.size > 1) {
                    state.candidates.filter { it != text }.forEach { candidate ->
                        TextButton(onClick = { text = candidate }) { Text(candidate) }
                    }
                }
                if (state.replaceable) {
                    Row(Modifier.toggleable(replace, role = Role.Checkbox) { replace = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = replace, onCheckedChange = null)
                        Text(stringResource(R.string.ink_replace_label), color = color)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HandwritingSettings() {
    if (!FormulaRecognizer.supported) return
    val context = LocalContext.current
    val model = remember { HandwritingModel(context) }
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(model.present) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        error = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val job = coroutineContext
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        model.install(input) { job.ensureActive() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                installed = model.present
                busy = false
            }
        }
    }
    Text(stringResource(R.string.ink_title), color = palette.text.toComposeColor(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(stringResource(when {
        busy -> R.string.formula_model_importing
        installed -> R.string.ink_ready
        else -> R.string.ink_help
    }), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    if (error) Text(stringResource(R.string.ink_invalid), color = palette.text.toComposeColor())
    Row(Modifier.fillMaxWidth()) {
        TextButton(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
            Text(stringResource(if (installed) R.string.formula_model_replace else R.string.formula_model_import))
        }
        if (installed) TextButton(enabled = !busy, onClick = {
            error = !model.file.delete()
            installed = model.present
        }) { Text(stringResource(R.string.formula_model_delete)) }
    }
}
