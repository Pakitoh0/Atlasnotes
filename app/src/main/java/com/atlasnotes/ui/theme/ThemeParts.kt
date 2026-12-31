package com.atlasnotes.ui.theme

import android.content.res.AssetManager
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atlasnotes.settings.AppTheme

/** The theme the interface is drawn in, provided once by [AtlasNotesTheme]. */
val LocalAppTheme = staticCompositionLocalOf { AppTheme.PREDETERMINADO }

/** The lettering of the big titles; the rest takes the theme's from Material's styles. */
internal val LocalTitleFont = staticCompositionLocalOf<FontFamily?> { null }

/** A panel or card's shape: Focus's own [focus] dp corner, or the theme's. */
@Composable
internal fun panelShape(focus: Int): RoundedCornerShape = RoundedCornerShape(LocalAppTheme.current.panel(focus.toFloat()).dp)

/** The same for a button, a field or a row. */
@Composable
internal fun controlShape(focus: Int): RoundedCornerShape = RoundedCornerShape(LocalAppTheme.current.control(focus.toFloat()).dp)

/** The theme's edge round [shape]: its width, twice it for a [chosen] thing, and nothing in a theme without edges. */
@Composable
internal fun Modifier.edge(color: Color, shape: Shape, chosen: Boolean = false): Modifier {
    val width = LocalAppTheme.current.edge
    return when {
        chosen -> border(2.dp, color, shape)
        width == 0f -> this
        else -> border(width.dp, color, shape)
    }
}

/** [normal], or the black weight the theme sets its titles in. */
@Composable
internal fun titleWeight(normal: FontWeight): FontWeight = if (LocalAppTheme.current == AppTheme.TEOREMA) FontWeight.Black else normal

/** The bundled fonts the themes are set in (all under the OFL, each with its licence beside it in assets/fonts). */
internal class ThemeFonts(private val assets: AssetManager) {
    private val families = HashMap<String, FontFamily>()

    private fun variable(slug: String): FontFamily = families.getOrPut(slug) {
        FontFamily(WEIGHTS.map { variation(slug, it) })
    }

    @OptIn(ExperimentalTextApi::class)
    private fun variation(slug: String, weight: FontWeight) = Font(
        "fonts/$slug/regular.ttf", assets, weight, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(weight.weight)),
    )

    private val plex by lazy {
        FontFamily(
            Font("fonts/ibm-plex-mono/regular.ttf", assets, FontWeight.Normal),
            Font("fonts/ibm-plex-mono/bold.ttf", assets, FontWeight.Bold),
        )
    }

    /** Upright files only, so the weights between are the nearer of the two. */
    private val fira by lazy {
        FontFamily(
            Font("fonts/fira-sans/regular.ttf", assets, FontWeight.Normal),
            Font("fonts/fira-sans/bold.ttf", assets, FontWeight.Bold),
        )
    }

    /** The font of everything but the titles; null is the system's. */
    fun body(theme: AppTheme): FontFamily? = when (theme) {
        AppTheme.PREDETERMINADO, AppTheme.FOCUS -> null
        AppTheme.TERMINAL -> plex
        AppTheme.TEOREMA -> variable("source-sans-3")
        AppTheme.MANUSCRITO -> fira
        AppTheme.NORDICO, AppTheme.PLANO, AppTheme.ESTUDIO -> variable("inter")
    }

    fun title(theme: AppTheme): FontFamily? = when (theme) {
        AppTheme.PLANO -> variable("jetbrains-mono")
        AppTheme.TEOREMA -> variable("playfair-display")
        AppTheme.MANUSCRITO -> variable("lora")
        else -> body(theme)
    }

    private companion object {
        val WEIGHTS = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black)
    }
}

/** Material's text styles set in [family]. */
internal fun typographyIn(family: FontFamily?): Typography {
    val t = Typography()
    if (family == null) return t
    fun TextStyle.set() = copy(fontFamily = family)
    return Typography(
        t.displayLarge.set(), t.displayMedium.set(), t.displaySmall.set(),
        t.headlineLarge.set(), t.headlineMedium.set(), t.headlineSmall.set(),
        t.titleLarge.set(), t.titleMedium.set(), t.titleSmall.set(),
        t.bodyLarge.set(), t.bodyMedium.set(), t.bodySmall.set(),
        t.labelLarge.set(), t.labelMedium.set(), t.labelSmall.set(),
    )
}
