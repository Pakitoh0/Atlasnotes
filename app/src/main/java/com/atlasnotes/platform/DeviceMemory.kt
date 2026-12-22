package com.atlasnotes.platform

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build

/** How much memory this device has, for sizing what the app keeps cached. */
object DeviceMemory {
    @Volatile private var total = -1L

    /** The device's memory in bytes, 0 when the system will not say. */
    fun total(context: Context): Long {
        if (total >= 0) return total
        val info = ActivityManager.MemoryInfo()
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.getMemoryInfo(info)
        return info.totalMem.coerceAtLeast(0).also { total = it }
    }

    /**
     * Whether the tabs off screen must go, as the system reports [level] or, with none, whenever it is
     * asked. Up to Android 13 the level itself says memory is short. Android 14 and later only ever
     * send the two that mean the app left the screen, so there the system is asked instead.
     */
    fun short(context: Context, level: Int? = null): Boolean = short(Build.VERSION.SDK_INT, level) {
        val info = ActivityManager.MemoryInfo()
        (context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(info)
        info.lowMemory
    }

    @Suppress("DEPRECATION") // RUNNING_* and MODERATE still arrive below Android 14
    internal fun short(sdk: Int, level: Int?, systemLow: () -> Boolean): Boolean = when {
        sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> systemLow()
        level == null -> false
        else -> level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
    }
}
