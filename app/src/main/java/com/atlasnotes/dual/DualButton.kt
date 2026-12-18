package com.atlasnotes.dual

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.atlasnotes.ui.focusReveal
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.atlasnotes.R
import com.atlasnotes.ui.InfiniteEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DualButton(editor: InfiniteEditor, hidden: Boolean = false) {
    DualButton(remember(editor, editor.document) { DualTarget(editor) }, hidden)
}

@Composable
internal fun DualButton(editor: com.atlasnotes.ui.Editor, hidden: Boolean = false) {
    // Toda la nota: pasar de página no cierra Dual; cambiar de nota, sí.
    editor.pageAt(editor.pageIndex) ?: return
    DualButton(remember(editor, editor.state.document, editor.readOnly) { DualTarget(editor) }, hidden)
}

/** [hidden] keeps a session alive without its button, as in focus mode. */
@Composable
private fun DualButton(editor: DualTarget, hidden: Boolean) {
    val context = LocalContext.current
    if (!DualRequest.available(context)) return
    // Dual sleeps (no button, no watcher, no probes) until a USB cable to a computer is in.
    // A live session stays through a pulled cable: leaving composition would close it before it can resume.
    if (!usbPlugged(context) && editor.dual == null) return
    val owner = context as? LifecycleOwner ?: return
    var show by remember(editor) { mutableStateOf(false) }
    var automatic by remember(editor) { mutableStateOf(true) }
    var key by remember(editor) { mutableStateOf("") }
    var edit by remember(editor) { mutableStateOf(false) }
    var status by remember(editor) { mutableIntStateOf(R.string.dual_label) }
    var failure by remember(editor) { mutableStateOf<Int?>(null) }
    var reachable by remember(editor) { mutableStateOf(false) }
    var probe by remember(editor) { mutableIntStateOf(0) }
    // Dual travels over ADB, so without USB debugging the dialog offers the way to turn it on.
    var debugging by remember(editor) { mutableStateOf(usbDebugging(context)) }
    DisposableEffect(editor) {
        val observer = DualUsb.observe(context) { editor.view.post { probe++ } }
        onDispose { observer.stopWatching() }
    }
    LaunchedEffect(editor, probe) {
        if (editor.dual != null) return@LaunchedEffect
        debugging = usbDebugging(context)
        if (!debugging) {
            reachable = false
            failure = null
            return@LaunchedEffect
        }
        val ready = withContext(Dispatchers.IO) {
            runCatching { DualUsb.request(context, false) == "ready" }.getOrDefault(false)
        }
        reachable = ready || withContext(Dispatchers.IO) { DualChannel.probe() }
        automatic = ready || !reachable
        if (show) failure = if (reachable) null else R.string.dual_error_connect
    }
    fun dismiss() {
        key = ""
        edit = false
        failure = null
        show = false
    }
    DisposableEffect(owner, editor) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    dismiss()
                    editor.dual?.close()
                }
                Lifecycle.Event.ON_RESUME -> probe++
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            editor.dual?.close()
        }
    }
    if (editor.valid && !hidden) {
        TextButton(onClick = {
            debugging = usbDebugging(context)
            failure = if (reachable || !debugging) null else R.string.dual_error_connect
            probe++
            show = true
        }) { Text(stringResource(status), modifier = Modifier.focusReveal(status, distance = 3)) }
    }
    if (!show) return
    if (!editor.valid) return
    val session = editor.dual
    if (session == null && !debugging) {
        val developer = developerOptions(context)
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(stringResource(R.string.dual_title, editor.title)) },
            text = { Text(stringResource(if (developer) R.string.dual_adb_off else R.string.dual_developer_off)) },
            confirmButton = {
                TextButton(onClick = {
                    openDebuggingSettings(context, developer)
                    dismiss()
                }) { Text(stringResource(R.string.dual_enable)) }
            },
            dismissButton = {
                TextButton(onClick = ::dismiss) { Text(stringResource(android.R.string.cancel)) }
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = ::dismiss,
        title = { Text(stringResource(R.string.dual_title, editor.title)) },
        text = {
            Column {
                failure?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                Text(stringResource(if (session != null) R.string.dual_pending else if (automatic) R.string.dual_auto_info else R.string.dual_info))
                if (session == null) {
                    if (!automatic) OutlinedTextField(
                        value = key,
                        onValueChange = { key = it.trim().take(77) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text(stringResource(R.string.dual_code)) },
                    )
                    if (editor.editable) Row(verticalAlignment = Alignment.CenterVertically) {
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
                TextButton(enabled = reachable && (automatic || key.length == 76) && editor.valid, onClick = {
                    if (!editor.valid || editor.dual != null) return@TextButton
                    status = R.string.dual_wait
                    DualSession(editor, edit) { active, problem ->
                        status = if (active) problem ?: R.string.dual_active else R.string.dual_label
                        if (!active) {
                            probe++
                            if (problem != null && editor.valid) {
                                failure = problem
                                show = true
                            }
                        }
                    }.start(if (automatic) null else key)
                    dismiss()
                }) { Text(stringResource(R.string.dual_connect)) }
            }
        },
        dismissButton = {
            TextButton(onClick = ::dismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

/** Whether a computer is on the USB port; follows the cable while composed. */
@Composable
private fun usbPlugged(context: android.content.Context): Boolean {
    var plugged by remember(context) { mutableStateOf(false) }
    DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: android.content.Intent) {
                plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) == android.os.BatteryManager.BATTERY_PLUGGED_USB
            }
        }
        // The battery broadcast is sticky: registering hands over the current state at once.
        context.registerReceiver(receiver, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            ?.let { receiver.onReceive(context, it) }
        onDispose { context.unregisterReceiver(receiver) }
    }
    return plugged
}

/** USB debugging is what lets the computer reach the tablet; file transfer mode is not needed. */
private fun usbDebugging(context: android.content.Context): Boolean =
    android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.ADB_ENABLED, 0) == 1

private fun developerOptions(context: android.content.Context): Boolean =
    android.provider.Settings.Global.getInt(
        context.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0,
    ) == 1

/** Developer options when they are shown; otherwise the device info screen, where Build number unlocks them. */
private fun openDebuggingSettings(context: android.content.Context, developer: Boolean) {
    val screens = listOf(
        if (developer) android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
        else android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS,
        android.provider.Settings.ACTION_SETTINGS,
    )
    for (action in screens) {
        val opened = runCatching {
            context.startActivity(android.content.Intent(action).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (opened) return
    }
}
