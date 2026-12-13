package com.xnotes.performance

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** La calidad de la tinta y el guardado son independientes de los límites de trabajo secundario. */
internal enum class WorkBudget(val chunk: Int, val modelThreads: Int, val keepSeconds: Long) {
    INTERACTIVE(1200, 2, 20),
    BALANCED(5000, 4, 20),
    SAVING(900, 2, 3),
}

internal class BudgetPolicy {
    @Volatile private var recoverAfter = 0L
    @Volatile private var busyUntil = 0L

    @Synchronized fun pressure(now: Long) {
        recoverAfter = maxOf(recoverAfter, now + 30_000)
    }

    fun interaction(now: Long) { busyUntil = now + 750 }

    fun at(now: Long): WorkBudget = when {
        now < recoverAfter -> WorkBudget.SAVING
        now < busyUntil -> WorkBudget.INTERACTIVE
        else -> WorkBudget.BALANCED
    }
}

/** Sin sondeo en reposo. Las consultas a los servicios del sistema se hacen fuera de la UI. */
internal object Workload {
    private val policy = BudgetPolicy()
    private val worker = Executors.newSingleThreadExecutor()
    private val checking = AtomicBoolean()
    @Volatile private var nextCheck = 0L
    val current get() = policy.at(SystemClock.elapsedRealtime())

    fun pressure() = policy.pressure(SystemClock.elapsedRealtime())

    fun sample(context: Context, interacting: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (interacting) policy.interaction(now)
        if (now < nextCheck || !checking.compareAndSet(false, true)) return
        nextCheck = now + 5_000
        val app = context.applicationContext
        worker.execute {
            try {
                val pm = app.getSystemService(PowerManager::class.java)
                val memory = ActivityManager.MemoryInfo()
                app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
                val hot = Build.VERSION.SDK_INT >= 29 &&
                    (pm?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_MODERATE
                if (hot || memory.lowMemory || pm?.isPowerSaveMode == true) {
                    pressure()
                    com.xnotes.formula.FormulaRuntime.trim()
                }
            } catch (_: SecurityException) {
                // En dispositivos que restringen estas consultas quedan los avisos onTrimMemory.
            } finally { checking.set(false) }
        }
    }
}
