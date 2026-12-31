package com.atlasnotes.ui.theme

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.settings.AppTheme

/** The colours of a theme in light or dark, by the part each paints. */
internal class ThemeColors(private val c: List<Rgba>) {
    val desk get() = c[0]
    val surface get() = c[1]
    val bar get() = c[2]
    val paper get() = c[3]
    val raised get() = c[4]
    val ink get() = c[5]
    val dim get() = c[6]
    val border get() = c[7]
    /** The ruling of a page that has no colour of its own for it. */
    val rule get() = c[8]
    val accent get() = c[9]
    val onAccent get() = c[10]
    val sel get() = c[11]
    val onSel get() = c[12]
}

/** Per theme but the default ([originalPalette]): light, dark; each in the order [ThemeColors] reads (owner, 27 dic 2026). */
private val TABLE: Map<AppTheme, List<String>> = mapOf(
    AppTheme.FOCUS to listOf(
        "edf0f4 ffffff ffffff ffffff f5f6f8 202733 5c6879 dfe4eb d5dae2 202733 ffffff e9ebee 202733",
        "181c24 232933 232933 232933 2b323e e7eaf0 a0a9ba 39414e 3a4352 e7eaf0 232933 3b414c e7eaf0",
    ),
    AppTheme.NORDICO to listOf(
        "e9eaea ffffff e9eaea ffffff f1f2f2 2b2f33 62676b dcdede e4e6e6 33454e ffffff dfe5e7 26363e",
        "1e2123 2a2e31 1e2123 25292c 363b3f eceeef a9afb3 3b4145 383d41 d5dfe3 1e2123 46525a f1f6f8",
    ),
    AppTheme.TERMINAL to listOf(
        "eeece7 fbfaf7 fbfaf7 fdfcfa efece5 24221d 66625a cfc9bc f6f4ef 8a5200 ffffff eadfc9 24221d",
        "0c0c0d 121214 121214 0e0e0f 1d1d20 dcdad5 98958d 3a3833 151517 e5a84b 191000 3a2f1d dcdad5",
    ),
    AppTheme.PLANO to listOf(
        "eaf0fc ffffff ffffff f8faff e6edfd 1a2030 525c70 a9bbec d3def8 1f45d6 ffffff dfe7fb 1a2030",
        "0d2a6b 12347f 12347f 0f2f76 1c4295 f0f5ff bccdf5 6c91e2 23499a ffffff 0d2a6b 2f57b3 ffffff",
    ),
    AppTheme.TEOREMA to listOf(
        "ffffff ffffff ffffff ffffff f1f1ef 111111 565656 8a8a8a dedede c8102e ffffff e6e6e4 111111",
        "121212 121212 121212 121212 232323 f4f4f2 b0b0ac 5a5a58 333333 ff6b6f 2a0305 3a3a3a f4f4f2",
    ),
    AppTheme.ESTUDIO to listOf(
        "d2d2d2 e8e8e8 e8e8e8 f2f2f2 dadada 1a1a1a 484848 bcbcbc d2d2d2 1a1a1a ffffff cfcfcf 1a1a1a",
        "3a3a3a 2a2a2a 2a2a2a 303030 454545 f0f0f0 bdbdbd 585858 4a4a4a f0f0f0 1a1a1a 555555 f0f0f0",
    ),
    AppTheme.MANUSCRITO to listOf(
        "e4e4e1 ffffff ffffff ffffff efefec 1b1c1b 5b5e5b d2d3cf ecece8 1d5f54 ffffff d9ebe6 1b1c1b",
        "121312 1c1d1c 1c1d1c 222322 2f312f e7e8e5 a5a9a5 3a3c3a 262826 86cbbb 0c201b 27443d e7e8e5",
    ),
)

internal fun themeColors(theme: AppTheme, dark: Boolean): ThemeColors =
    ThemeColors(TABLE.getValue(theme)[if (dark) 1 else 0].split(' ').map { Rgba.fromArgb(it.toInt(16) or (0xff shl 24)) })

/** The whole chrome in [theme]'s colours; pure black keeps its black ground under the dark ones. */
internal fun themedPalette(theme: AppTheme, appearance: String): Palette {
    val dark = appearance != "light"
    if (theme == AppTheme.PREDETERMINADO) return originalPalette(appearance)
    val c = themeColors(theme, dark)
    val black = Rgba(0, 0, 0, 255).takeIf { appearance == "oled" }
    val desk = black ?: c.desk
    val surface = black ?: c.surface
    val paper = black ?: c.paper
    // Every accent role is the theme's own: a scheme seeded from amber would add greens the theme does not have.
    val m = MaterialColors.seeded(c.accent, dark).copy(
        primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.sel, onPrimaryContainer = c.onSel, inversePrimary = c.onAccent,
        secondary = c.accent, onSecondary = c.onAccent, secondaryContainer = c.sel, onSecondaryContainer = c.onSel,
        tertiary = c.accent, onTertiary = c.onAccent, tertiaryContainer = c.sel, onTertiaryContainer = c.onSel,
        background = desk, onBackground = c.ink, surface = desk, onSurface = c.ink, surfaceVariant = c.raised, onSurfaceVariant = c.dim,
        surfaceTint = c.accent, inverseSurface = c.ink, inverseOnSurface = c.surface, outline = c.dim, outlineVariant = c.border,
        surfaceBright = c.raised, surfaceDim = desk, surfaceContainerLowest = surface, surfaceContainerLow = surface,
        surfaceContainer = c.raised, surfaceContainerHigh = c.raised, surfaceContainerHighest = c.raised,
        primaryFixed = c.sel, primaryFixedDim = c.sel, onPrimaryFixed = c.onSel, onPrimaryFixedVariant = c.onSel,
        secondaryFixed = c.sel, secondaryFixedDim = c.sel, onSecondaryFixed = c.onSel, onSecondaryFixedVariant = c.onSel,
        tertiaryFixed = c.sel, tertiaryFixedDim = c.sel, onTertiaryFixed = c.onSel, onTertiaryFixedVariant = c.onSel,
    )
    return Palette(
        bg = desk, panel = black ?: c.bar, paper = paper,
        paperBorder = c.border, accent = c.accent, border = c.border, text = c.ink, textDim = c.dim,
        surface = surface, surfaceHi = c.raised, menuBg = surface,
        isDark = dark, materialColors = m, rule = c.rule,
    )
}

/** The app's colours from before it had themes: the house blue over its own greys, at normal contrast. */
private fun originalPalette(appearance: String): Palette {
    fun hex(rgb: Int) = Rgba.fromArgb(rgb or (0xff shl 24))
    val dark = appearance != "light"
    val m = MaterialColors.seeded(hex(0x3c69d8), dark, surfaceSeed = hex(0x181c24))
    if (appearance == "oled") {
        val black = hex(0x000000)
        return Palette(
            bg = black, panel = black, paper = black, paperBorder = m.outlineVariant, accent = m.primary,
            border = ColorMath.mix(m.outlineVariant, m.surfaceContainerLowest, 0.35), text = m.onSurface, textDim = m.onSurfaceVariant,
            surface = m.surfaceContainerLow, surfaceHi = m.surfaceContainer, menuBg = black, isDark = true, materialColors = m,
        )
    }
    val desk = hex(if (dark) 0x181c24 else 0xedf0f4)
    val surface = hex(if (dark) 0x232933 else 0xffffff)
    val raised = hex(if (dark) 0x2b323e else 0xf5f6f8)
    val ink = hex(if (dark) 0xe7eaf0 else 0x202733)
    val muted = hex(if (dark) 0xa0a9ba else 0x5c6879)
    val line = hex(if (dark) 0x39414e else 0xe4e8ee)
    val colors = m.copy(
        primary = hex(if (dark) 0x9bb6ff else 0x3c69d8), onPrimary = hex(if (dark) 0x17223c else 0xffffff),
        primaryContainer = hex(if (dark) 0x34466c else 0xe9efff), onPrimaryContainer = hex(if (dark) 0xd4e1ff else 0x204baf),
        background = desk, onBackground = ink, surface = desk, onSurface = ink, surfaceVariant = raised, onSurfaceVariant = muted,
        surfaceContainerLowest = surface, surfaceContainerLow = surface, surfaceContainer = raised,
        surfaceContainerHigh = raised, surfaceContainerHighest = raised, outlineVariant = line,
    )
    return Palette(
        bg = desk, panel = surface, paper = surface, paperBorder = if (dark) line else ColorMath.mix(line, surface, 0.2),
        accent = colors.primary, border = line, text = ink, textDim = muted,
        surface = surface, surfaceHi = raised, menuBg = surface, isDark = dark, materialColors = colors,
    )
}
