package com.atlasnotes.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor
import com.atlasnotes.formula.FormulaRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.atlasnotes.formula.FormulaModelInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * F19: the handwritten-formula model, imported from files on the device (never downloaded), its
 * state, and a way to take it off again. Hidden where the runtime is not packaged (not arm64).
 */
@Composable
internal fun FormulaModelSettings() {
    if (!FormulaRecognizer.supported) return
    val context = LocalContext.current
    val files = remember { FormulaRecognizer.ModelFiles(context) }
    var present by remember { mutableStateOf(files.present) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        error = null
        scope.launch {
            error = withContext(Dispatchers.IO) { importModel(context, uris, files) }
            present = files.present
            busy = false
        }
    }
    val palette = LocalPalette.current
    Text(stringResource(R.string.formula_model), color = palette.text.toComposeColor(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(
        when {
            busy -> stringResource(R.string.formula_model_importing)
            present -> stringResource(R.string.formula_model_ready, files.bytes / (1024 * 1024))
            else -> stringResource(R.string.formula_model_help)
        },
        color = palette.textDim.toComposeColor(), fontSize = 12.sp,
    )
    error?.let { Text(stringResource(it), color = palette.textDim.toComposeColor(), fontSize = 12.sp) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
            Text(stringResource(if (present) R.string.formula_model_replace else R.string.formula_model_import), fontSize = 13.sp)
        }
        if (present) TextButton(enabled = !busy, onClick = { files.delete(); com.atlasnotes.formula.FormulaRuntime.trim(); present = files.present }) {
            Text(stringResource(R.string.formula_model_delete), fontSize = 13.sp)
        }
    }
}

/**
 * Copies the encoder, decoder and tokenizer the owner picked, told apart by name, then checks the
 * runtime opens them. Returns an error message's id, or null when the model is in place. A failed
 * import leaves nothing half-copied behind.
 */
private suspend fun importModel(context: Context, uris: List<Uri>, files: FormulaRecognizer.ModelFiles): Int? {
    return try {
        val named = uris.map { displayName(context, it)?.lowercase().orEmpty() to it }
        fun pick(match: (String) -> Boolean) = named.singleOrNull { match(it.first) }?.second
        val encoder = pick { it.endsWith(".onnx") && "encoder" in it }
        val decoder = pick { it.endsWith(".onnx") && "decoder" in it }
        val tokenizer = pick { it == "tokenizer.json" }
        val selected = listOfNotNull(encoder, decoder, tokenizer)
        if (uris.size != 3 || selected.distinct().size != 3) return R.string.formula_model_missing
        val jobContext = coroutineContext
        FormulaModelInstaller.replace(
            files,
            selected.map { uri -> { checkNotNull(context.contentResolver.openInputStream(uri)) } },
            checkActive = { jobContext.ensureActive() },
        ) { staged -> com.atlasnotes.formula.FormulaRuntime.validate(staged) }
        com.atlasnotes.formula.FormulaRuntime.trim()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: OutOfMemoryError) {
        R.string.formula_model_no_memory
    } catch (_: Exception) {
        R.string.formula_model_invalid
    }
}

private fun displayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
