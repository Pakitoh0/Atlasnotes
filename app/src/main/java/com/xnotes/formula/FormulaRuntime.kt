package com.xnotes.formula

import android.os.SystemClock
import android.util.Log
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Una sesión por proceso. El cierre y el cambio de modelo esperan a la lectura en curso. */
internal object FormulaRuntime {
    private val worker = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    @Volatile private var session: FormulaRecognizer? = null
    internal val loaded: Boolean get() = session != null
    private var path: String? = null
    private var expiry: java.util.concurrent.ScheduledFuture<*>? = null

    private fun release() {
        expiry?.cancel(false)
        expiry = null
        val old = session
        session = null
        path = null
        old?.close()
    }

    fun trim() {
        worker.execute { release() }
    }

    fun validate(files: FormulaRecognizer.ModelFiles) {
        try {
            worker.submit {
                release()
                FormulaRecognizer.open(files).close()
            }.get()
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e
        }
    }

    /** Solo se llama desde un hilo de trabajo. Nunca se registran los trazos ni el texto. */
    fun read(files: FormulaRecognizer.ModelFiles, pixels: IntArray, w: Int, h: Int, cancelled: () -> Boolean): String? {
        val task = worker.submit<String?> {
            if (cancelled() || !files.present) return@submit null
            expiry?.cancel(false)
            val start = SystemClock.elapsedRealtime()
            try {
                if (path != files.dir.path) release()
                val model = session ?: FormulaRecognizer.open(files).also {
                    session = it
                    path = files.dir.path
                }
                val loaded = SystemClock.elapsedRealtime()
                val result = model.recognize(pixels, w, h, cancelled)
                Log.i("AtlasNotes", "F19 loadMs=${loaded - start} inferenceMs=${SystemClock.elapsedRealtime() - loaded}")
                expiry = worker.schedule({ release() }, com.xnotes.performance.Workload.current.keepSeconds, TimeUnit.SECONDS)
                result
            } catch (e: Throwable) {
                release()
                throw e
            }
        }
        return try {
            task.get()
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e
        }
    }
}
