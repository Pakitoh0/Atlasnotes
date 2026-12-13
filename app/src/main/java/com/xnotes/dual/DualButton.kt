package com.xnotes.dual

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.xnotes.R
import com.xnotes.ui.InfiniteEditor

@Composable
internal fun DualButton(editor: InfiniteEditor) {
    val context = LocalContext.current
    if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
    val owner = context as? LifecycleOwner ?: return
    var show by remember(editor) { mutableStateOf(false) }
    var key by remember(editor) { mutableStateOf("") }
    var edit by remember(editor) { mutableStateOf(false) }
    var status by remember(editor) { mutableIntStateOf(R.string.dual_label) }
    var document by remember(editor) { mutableStateOf<com.xnotes.core.infinite.InfiniteDocument?>(null) }
    fun dismiss() {
        document = null
        key = ""
        edit = false
        show = false
    }
    DisposableEffect(owner, editor) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                dismiss()
                editor.dual?.close()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            editor.dual?.close()
        }
    }
    TextButton(onClick = {
        document = editor.document
        show = true
    }) { Text(stringResource(status)) }
    if (!show) return
    val sharedDocument = document ?: return
    val session = editor.dual
    AlertDialog(
        onDismissRequest = ::dismiss,
        title = { Text(stringResource(R.string.dual_title, sharedDocument.title)) },
        text = {
            Column {
                Text(stringResource(if (session == null) R.string.dual_info else R.string.dual_pending))
                if (session == null) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it.trim().take(77) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text(stringResource(R.string.dual_code)) },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = edit, onCheckedChange = { edit = it })
                        Text(stringResource(R.string.dual_edit))
                    }
                }
            }
        },
        confirmButton = {
            if (session != null) {
                TextButton(onClick = { session.close(); dismiss() }) {
                    Text(stringResource(R.string.dual_stop))
                }
            } else {
                TextButton(enabled = key.length == 76 && document === editor.document, onClick = {
                    if (document !== editor.document || editor.dual != null) return@TextButton
                    status = R.string.dual_wait
                    DualSession(editor, edit) { active ->
                        status = if (active) R.string.dual_active else R.string.dual_closed
                    }.start(key)
                    dismiss()
                }) { Text(stringResource(R.string.dual_connect)) }
            }
        },
        dismissButton = {
            TextButton(onClick = ::dismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
