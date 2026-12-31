package com.atlasnotes.settings

/**
 * A function a theme brings with it. It is on with its [theme] and off with the others until the user says otherwise,
 * and off means only that its button is away: what it made stays in the notes as ordinary text, formulas and shapes.
 */
enum class Addon(val id: String, val theme: AppTheme) {
    LAYOUT("maquetar", AppTheme.MANUSCRITO),
    SYMBOLS("simbolos", AppTheme.MANUSCRITO),
    STEPS("pasos", AppTheme.MANUSCRITO),
    TABLE("tabla", AppTheme.MANUSCRITO),
    CHEMISTRY("quimica", AppTheme.MANUSCRITO),
    EXPORT("llevar", AppTheme.MANUSCRITO),
    SHORTCUTS("atajos", AppTheme.MANUSCRITO),
    FIND("buscar", AppTheme.MANUSCRITO),
    FROM_PDF("pdf", AppTheme.MANUSCRITO),
    BLOCK("bloque", AppTheme.TEOREMA),
    FORMULA("formula", AppTheme.TEOREMA),
    CODE("codigo", AppTheme.TERMINAL),
    CONNECTOR("conector", AppTheme.TERMINAL),
    SCALE("escala", AppTheme.PLANO),
    PROTOTYPE("probar", AppTheme.ESTUDIO);

    companion object {
        fun fromId(id: String): Addon? = entries.find { it.id == id }
    }
}

/** Whether [addon] is on under [theme]: what was chosen by hand, or else whether the theme brings it. */
fun Preferences.has(addon: Addon, theme: AppTheme = this.theme): Boolean = addons[addon] ?: (addon.theme == theme)

/** [addon] switched by hand under [theme]. Back at what the theme does by itself, it is no longer a choice to keep. */
fun Preferences.withAddon(addon: Addon, on: Boolean, theme: AppTheme = this.theme): Preferences =
    copy(addons = if (on == (addon.theme == theme)) addons - addon else addons + (addon to on))
