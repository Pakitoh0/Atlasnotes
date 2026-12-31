package com.atlasnotes.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.atlasnotes.settings.AppTheme
import com.atlasnotes.settings.CornerStyle

/**
 * Material's shape roles, every radius scaled by [style], used by how deep a thing sits: a floating
 * surface (menu, panel, dialog, bar) is large, a block on one (card, tile) medium, a control in a
 * block small, a mark extraSmall. extraLarge is large too, so nothing of material's own is rounder
 * than the app's surfaces. Paper, hairlines and circles keep their own corners.
 */
fun uiShapes(style: CornerStyle, theme: AppTheme = AppTheme.PREDETERMINADO): Shapes {
    val k = style.scale
    if (!theme.plain) {
        // A pill's radius would eat the corners of anything taller than a button, so blocks stop at the panel's.
        val control = theme.controlCorner.coerceAtMost(14f) * k
        val panel = theme.panelCorner * k
        return Shapes(
            extraSmall = RoundedCornerShape(minOf(4 * k, control).dp),
            small = RoundedCornerShape(control.dp),
            medium = RoundedCornerShape(minOf(16 * k, panel).dp),
            large = RoundedCornerShape(panel.dp),
            extraLarge = RoundedCornerShape(panel.dp),
        )
    }
    return Shapes(
        extraSmall = RoundedCornerShape((4 * k).dp),
        small = RoundedCornerShape((8 * k).dp),
        medium = RoundedCornerShape((12 * k).dp),
        large = RoundedCornerShape((16 * k).dp),
        extraLarge = RoundedCornerShape((16 * k).dp),
    )
}

/** The shape that sits [gap] inside this one with its corners curving about the same centres. */
fun CornerBasedShape.nested(gap: Dp, density: Density): RoundedCornerShape {
    // The roles are fixed radii, so the size they are resolved against does not matter.
    val outer = topStart.toPx(Size.Unspecified, density)
    return RoundedCornerShape((outer - gap.value * density.density).coerceAtLeast(0f))
}
