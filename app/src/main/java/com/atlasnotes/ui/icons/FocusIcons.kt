package com.atlasnotes.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The AtlasNotes Focus line icons, copied path for path from `AtlasNotes-UI-Focus/index.html`: 24x24, 1.75 stroke, round caps. Generated; tinted by `Icon`. */
object FocusIcons {
    private fun icon(d: String): ImageVector = ImageVector.Builder("focus", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(d).toNodes(),
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.75f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

    val logo: ImageVector by lazy { icon("M3 19 10 5l4 9 3-5 5 10H3M8 16h9") }
    val back: ImageVector by lazy { icon("m12 5-7 7 7 7M5 12h15") }
    val folder: ImageVector by lazy { icon("M3 6h7l2 3h9v11H3z") }
    val grid: ImageVector by lazy { icon("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z") }
    val clock: ImageVector by lazy { icon("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 7v5l3 2") }
    val star: ImageVector by lazy { icon("m12 3 2.8 5.8 6.4.9-4.6 4.5 1.1 6.3-5.7-3-5.7 3 1.1-6.3L2.8 9.7l6.4-.9z") }
    val settings: ImageVector by lazy { icon("M10 3h4l.6 2.5 2 .9 2.4-1 2 3.5-1.8 1.8v2.6l1.8 1.8-2 3.5-2.4-1-2 .9L14 21h-4l-.6-2.5-2-.9-2.4 1-2-3.5 1.8-1.8v-2.6L3 8.9l2-3.5 2.4 1 2-.9zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6") }
    val sliders: ImageVector by lazy { icon("M4 6h5m5 0h6M4 12h10m5 0h1M4 18h2m5 0h9M9 3v6m5 0v6M6 15v6") }
    val plus: ImageVector by lazy { icon("M12 5v14M5 12h14") }
    val search: ImageVector by lazy { icon("M10 3a7 7 0 1 0 0 14 7 7 0 0 0 0-14M15 15l6 6") }
    val undo: ImageVector by lazy { icon("M9 5 3 11l6 6M3 11h11a6 6 0 0 1 6 6") }
    val redo: ImageVector by lazy { icon("m15 5 6 6-6 6M21 11H10a6 6 0 0 0-6 6") }
    val hand: ImageVector by lazy { icon("M7 13V6a2 2 0 0 1 4 0v5-7a2 2 0 0 1 4 0v7-4a2 2 0 0 1 4 0v8c0 4-2 7-6 7h-1c-3 0-4-1-6-4l-3-5a2 2 0 0 1 3-2z") }
    val lasso: ImageVector by lazy { icon("M6 17c-8-4-3-13 6-13s13 9 6 13c-4 3-10 2-12 0l-2 3c-2 2-4-1-1-3") }
    val note: ImageVector by lazy { icon("M4 3h16v13l-5 5H4zM15 21v-5h5M8 8h8M8 12h6") }
    val text: ImageVector by lazy { icon("M4 5h16M12 5v15M8 20h8") }
    val shape: ImageVector by lazy { icon("M3 4h9v9H3zM15 11a5 5 0 1 0 0 10 5 5 0 0 0 0-10") }
    val arrow: ImageVector by lazy { icon("M3 20 20 3M10 3h10v10") }
    val image: ImageVector by lazy { icon("M3 4h18v16H3zM7 8h.1M3 17l6-6 4 4 3-3 5 5") }
    val ruler: ImageVector by lazy { icon("m3 16 13-13 5 5L8 21zM12 7l3 3M8 11l3 3M4 15l3 3") }
    val table: ImageVector by lazy { icon("M3 4h18v16H3zM3 10h18M3 15h18M9 4v16M15 4v16") }
    val laser: ImageVector by lazy { icon("m4 20 11-11 5 5L9 25M17 5l2-3M21 8l3-1M15 3V0") }
    val tape: ImageVector by lazy { icon("M4 6h16v12H4zM7 6v12M17 6v12") }
    val pdf: ImageVector by lazy { icon("M5 3h9l5 5v13H5zM14 3v6h5M8 13h8M8 17h6") }
    val spark: ImageVector by lazy { icon("M12 2l2.5 7.5L22 12l-7.5 2.5L12 22l-2.5-7.5L2 12l7.5-2.5z") }
    val cards: ImageVector by lazy { icon("M4 7h15v13H4zM8 4h13v13M8 12h7M8 15h5") }
    val map: ImageVector by lazy { icon("m3 5 6-2 6 2 6-2v16l-6 2-6-2-6 2zM9 3v16M15 5v16") }
    val bookmark: ImageVector by lazy { icon("M6 3h12v18l-6-4-6 4z") }
    val index: ImageVector by lazy { icon("M4 6h16M4 12h10M4 18h16") }
    val focus: ImageVector by lazy { icon("M3 9V3h6M15 3h6v6M21 15v6h-6M9 21H3v-6") }
    val more: ImageVector by lazy { icon("M5 12h.1M12 12h.1M19 12h.1") }
    val download: ImageVector by lazy { icon("M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5") }
    val check: ImageVector by lazy { icon("m5 12 4 4 10-10") }
    val close: ImageVector by lazy { icon("m6 6 12 12M18 6 6 18") }
    val shield: ImageVector by lazy { icon("m12 2 9 4v6c0 5-9 10-9 10S3 17 3 12V6zM8 12l3 3 5-6") }
    val language: ImageVector by lazy { icon("M3 5h12M9 3v2M5 5c1 6 4 9 10 12M13 5c-1 6-4 9-10 12M15 21l4-10 4 10M16.5 17h5") }
    val moon: ImageVector by lazy { icon("M20 15A9 9 0 0 1 9 4a9 9 0 1 0 11 11") }
    val chip: ImageVector by lazy { icon("M6 6h12v12H6zM9 9h6v6H9zM9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4") }
    val file: ImageVector by lazy { icon("M5 3h9l5 5v13H5zM14 3v6h5") }
    val minus: ImageVector by lazy { icon("M5 12h14") }
    // The theme functions' own, from the approved preview (docs/previas-anadidos).
    val addons: ImageVector by lazy { icon("M4 4h6v6H4zM4 14h6v6H4zM14 14h6v6h-6zM17 3v8M13 7h8") }
    val block: ImageVector by lazy { icon("M4 4h16v16H4zM8 8h5M8 12h8M8 16h8") }
    val code: ImageVector by lazy { icon("m8 7-5 5 5 5M16 7l5 5-5 5") }
    val braces: ImageVector by lazy { icon("M8 3H7a2 2 0 0 0-2 2v5l-2 2 2 2v5a2 2 0 0 0 2 2h1M16 3h1a2 2 0 0 1 2 2v5l2 2-2 2v5a2 2 0 0 1-2 2h-1M10 8l4 8") }
    val flask: ImageVector by lazy { icon("M9 3h6M10 3v6L4 19a1.5 1.5 0 0 0 1.500 2h13a1.500 1.500 0 0 0 1.500-2L14 9V3M7 15h10") }
    val phone: ImageVector by lazy { icon("M7 2h10v20H7zM11 18h2") }
    val up: ImageVector by lazy { icon("M12 20V5M6 11l6-6 6 6") }
    val down: ImageVector by lazy { icon("M12 4v15M6 13l6 6 6-6") }
    val chevron: ImageVector by lazy { icon("m9 6 6 6-6 6") }
    val trash: ImageVector by lazy { icon("M4 6h16M9 6V3h6v3M6 6l1 15h10l1-15") }
    val copy: ImageVector by lazy { icon("M8 8h13v13H8zM16 8V3H3v13h5") }
    val layout: ImageVector by lazy { icon("M3 4h18v16H3zM3 9h18M8 9v11") }
    val eye: ImageVector by lazy { icon("M2 12s4-7 10-7 10 7 10 7-4 7-10 7-10-7-10-7zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6") }
    val tag: ImageVector by lazy { icon("M4 4h8l9 9-8 8-9-9zM8 8h.1") }
    val pin: ImageVector by lazy { icon("M9 3h6l-1 7 4 4H6l4-4zM12 14v7") }
    val sigma: ImageVector by lazy { icon("M18 7V4H6l7 8-7 8h12v-3") }
    val link: ImageVector by lazy { icon("M10 14a4 4 0 0 0 6 0l4-4a4 4 0 0 0-6-6l-1.5 1.5M14 10a4 4 0 0 0-6 0l-4 4a4 4 0 0 0 6 6l1.5-1.5") }
}
