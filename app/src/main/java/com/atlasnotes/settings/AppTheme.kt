package com.atlasnotes.settings

/**
 * One of the looks the app comes in: where its editor bar sits, how round and how edged its surfaces are.
 * Its colours are in [com.atlasnotes.ui.theme.themeColors]. Lengths are in dp.
 */
enum class AppTheme(
    val id: String,
    val bar: ToolbarPosition,
    /** Corner of a panel or a card, and of a button or a field. */
    val panelCorner: Float,
    val controlCorner: Float,
    /** Width of the edges round cards and bars; 0 draws none. */
    val edge: Float,
) {
    /** The app's own colours from before it had themes; what shows until one is picked. */
    PREDETERMINADO("predeterminado", ToolbarPosition.TOP, 18f, 12f, 1f),
    FOCUS("focus", ToolbarPosition.TOP, 18f, 12f, 1f),
    NORDICO("nordico", ToolbarPosition.BOTTOM, 22f, 999f, 0f),
    TERMINAL("terminal", ToolbarPosition.LEFT, 0f, 0f, 1f),
    PLANO("plano", ToolbarPosition.RIGHT, 2f, 2f, 1.5f),
    TEOREMA("teorema", ToolbarPosition.TOP, 0f, 0f, 1f),
    ESTUDIO("estudio", ToolbarPosition.LEFT, 10f, 8f, 1f),
    MANUSCRITO("manuscrito", ToolbarPosition.TOP, 10f, 7f, 1f);

    /**
     * The bar is a short pill over the page instead of a full band along its edge: the writing tools, one
     * colour and More, with everything else behind More. It leaves the page to the pen while it writes.
     */
    val pill: Boolean get() = this == NORDICO

    /** The two that keep every shape the app already had. */
    val plain: Boolean get() = this == PREDETERMINADO || this == FOCUS

    /** The corner of a panel Focus draws at [focus]. */
    fun panel(focus: Float): Float = if (plain) focus else panelCorner

    /** The same for a button, a field or a row. */
    fun control(focus: Float): Float = if (plain) focus else controlCorner

    companion object {
        fun fromId(id: String): AppTheme = entries.find { it.id == id } ?: PREDETERMINADO
    }
}
