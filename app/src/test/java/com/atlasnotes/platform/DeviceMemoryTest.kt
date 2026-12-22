package com.atlasnotes.platform

import android.content.ComponentCallbacks2
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMemoryTest {
    private val never: () -> Boolean = { throw AssertionError("not to be asked") }

    @Suppress("DEPRECATION")
    @Test fun upToAndroid13TheLevelDecides() {
        assertTrue(DeviceMemory.short(33, ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, never))
        assertTrue(DeviceMemory.short(33, ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL, never))
        assertTrue(DeviceMemory.short(33, ComponentCallbacks2.TRIM_MEMORY_COMPLETE, never))
        assertFalse(DeviceMemory.short(33, ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, never))
        assertFalse(DeviceMemory.short(33, null, never))
    }

    @Test fun fromAndroid14TheSystemIsAsked() {
        for (level in listOf(null, ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)) {
            assertTrue(DeviceMemory.short(34, level) { true })
            assertFalse(DeviceMemory.short(34, level) { false })
        }
    }
}
