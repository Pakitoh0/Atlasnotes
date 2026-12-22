package com.atlasnotes.dual

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.FileObserver
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * El PC autorizado responde por ADB en la caché externa de esta aplicación: el usuario `shell` la
 * alcanza sin `run-as`, que solo sirve en versiones depurables, y desde Android 11 ninguna otra app
 * puede leerla. En Android 8 a 10 sí podría, con el permiso de almacenamiento, así que el código de
 * conexión no pasa por ahí: llega en una difusión que solo puede mandar quien tiene
 * [android.Manifest.permission.DUMP], es decir, el usuario `shell` y el sistema.
 */
internal object DualUsb {
    /** La misma acción que usa `dual/auto.py`. */
    private const val REPLY = "com.atlasnotes.dual.REPLY"

    private fun directory(context: Context) =
        File(context.externalCacheDir ?: context.cacheDir, "atlas-dual").apply { mkdirs() }

    /** El agente del PC anuncia una nueva conexión sin consultar la pizarra en reposo. */
    @Suppress("DEPRECATION")
    fun observe(context: Context, refresh: () -> Unit): FileObserver =
        object : FileObserver(directory(context).path, FileObserver.CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (path == "attached") refresh()
            }
        }.apply { startWatching() }

    /** Una petición caduca y se destruye incluso si se desconecta el cable durante la espera. */
    fun request(context: Context, connect: Boolean, cancelled: () -> Boolean = { false }): String? {
        val root = directory(context)
        val name = (if (connect) "open-" else "ping-") + UUID.randomUUID()
        val request = File(root, name)
        val broadcast = connect && Build.VERSION.SDK_INT < Build.VERSION_CODES.R
        val code = AtomicReference<String?>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getStringExtra("id") == name) code.set(intent.getStringExtra("code"))
            }
        }
        if (broadcast) {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(REPLY), android.Manifest.permission.DUMP, null, ContextCompat.RECEIVER_EXPORTED,
            )
        }
        try {
            if (!request.mkdir()) return null
            val reply = File(request, "reply")
            val deadline = SystemClock.elapsedRealtime() + if (connect) 15000L else 1500L
            while (!cancelled() && SystemClock.elapsedRealtime() < deadline) {
                if (broadcast) code.get()?.let { return it.trim() }
                else if (reply.isFile && reply.length() in 1L..128L) return reply.readText().trim()
                Thread.sleep(60)
            }
            return null
        } finally {
            if (broadcast) context.unregisterReceiver(receiver)
            request.deleteRecursively()
        }
    }
}
