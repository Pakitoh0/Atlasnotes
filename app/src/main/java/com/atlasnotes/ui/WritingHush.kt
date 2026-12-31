package com.atlasnotes.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.atlasnotes.core.tools.Tool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Hides the header and the bar while the pen writes and brings them back once it rests. Only the draw
 * phase reads [alpha], so a fade composes and lays out nothing, and the bars keep the room they had.
 */
internal class WritingHush(private val scope: CoroutineScope) {
    private val level = Animatable(1f)
    private var job: Job? = null

    /** The theme's bars leave while writing; off, they are left alone. */
    var on = false
        set(value) {
            field = value
            if (!value) wake()
        }

    /** A stroke is on the page right now. */
    var writing = false
        private set

    val alpha: Float get() = level.value

    /** The bars are faded, so a touch is meant to bring them back. */
    val hushed: Boolean get() = on && level.targetValue < 1f

    fun begin() {
        if (!on) return
        writing = true
        job?.cancel()
        // Compose runs these at once when Android has its animations off.
        job = scope.launch { level.animateTo(0f, tween(FADE_MS)) }
    }

    fun end() {
        if (!writing) return
        writing = false
        job?.cancel()
        job = scope.launch {
            // The fade goes on to its end if the stroke was shorter than it.
            launch { level.animateTo(0f, tween(FADE_MS)) }
            delay(REST_MS)
            level.animateTo(1f, tween(FADE_MS))
        }
    }

    fun wake() {
        if (level.value == 1f && job?.isActive != true) return
        job?.cancel()
        job = scope.launch { level.animateTo(1f, tween(WAKE_MS)) }
    }

    private companion object {
        const val FADE_MS = 500
        const val REST_MS = 1800L
        const val WAKE_MS = 120
    }
}

@Composable
internal fun rememberWritingHush(key: Any): WritingHush {
    val scope = rememberCoroutineScope()
    return remember(key) { WritingHush(scope) }
}

/** Tells [hush] when a stroke is on this canvas. It only watches: the canvas gets every touch as before. */
internal fun Modifier.watchesWriting(hush: WritingHush, tool: () -> Tool, fingerDraws: () -> Boolean): Modifier = pointerInput(hush) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Press) {
                if (tool().isStroke && e.changes.any { it.pressed && writesWith(it.type, fingerDraws()) }) hush.begin()
            } else if (hush.writing && e.changes.none { it.pressed }) {
                hush.end()
            }
        }
    }
}

internal fun writesWith(type: PointerType, fingerDraws: Boolean): Boolean =
    type == PointerType.Stylus || type == PointerType.Touch && fingerDraws

/**
 * Draws a bar as [hush] has it. A touch where one is out of sight brings it back and presses nothing under it;
 * while the pen is down (a resting palm) it does not even do that.
 */
internal fun Modifier.hushedBy(hush: WritingHush): Modifier = this
    .pointerInput(hush) {
        awaitPointerEventScope {
            var swallow = false
            while (true) {
                val e: PointerEvent = awaitPointerEvent(PointerEventPass.Initial)
                if (e.type == PointerEventType.Press && hush.hushed) {
                    swallow = true
                    if (!hush.writing) hush.wake()
                }
                if (swallow) {
                    e.changes.forEach { it.consume() }
                    if (e.changes.none { it.pressed }) swallow = false
                }
            }
        }
    }
    .graphicsLayer { alpha = hush.alpha }
