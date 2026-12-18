package com.atlasnotes.dual

import android.content.Context
import android.os.FileObserver
import android.os.SystemClock
import java.io.File
import java.util.UUID

/**
 * El PC autorizado responde por ADB en la caché externa de esta aplicación: el usuario `shell` la
 * alcanza sin `run-as`, que solo sirve en versiones depurables, y ninguna otra app puede leerla.
 */
internal object DualUsb {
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
        if (!request.mkdir()) return null
        try {
            val reply = File(request, "reply")
            val deadline = SystemClock.elapsedRealtime() + if (connect) 15000L else 1500L
            while (!cancelled() && SystemClock.elapsedRealtime() < deadline) {
                if (reply.isFile && reply.length() in 1L..128L) return reply.readText().trim()
                Thread.sleep(60)
            }
            return null
        } finally {
            request.deleteRecursively()
        }
    }
}
