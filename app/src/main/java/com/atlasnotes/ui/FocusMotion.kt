package com.atlasnotes.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor

/** Cambia solo el fondo. El icono y su zona táctil conservan posición y tamaño. */
@Composable
internal fun Modifier.focusSelection(active: Boolean): Modifier {
    val ink = LocalPalette.current.materialColors.primaryContainer.toComposeColor()
    val level = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(if (active) 125 else 95),
        label = "Selection",
    )
    return drawBehind { if (level.value > 0f) drawRect(ink, alpha = level.value) }
}

/** Transición del contenido nuevo, sin mantener montado el anterior ni animar el lienzo. */
@Composable
internal fun Modifier.focusReveal(destination: Any, distance: Int = 7): Modifier {
    val enabled = ValueAnimator.areAnimatorsEnabled()
    val position = remember(destination, enabled) { Animatable(if (enabled) 0f else 1f) }
    if (!enabled) return this
    LaunchedEffect(position) {
        position.animateTo(1f, tween(120, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer {
        val remaining = 1f - position.value
        alpha = 1f - 0.6f * remaining
        translationY = distance.dp.toPx() * remaining
    }
}
