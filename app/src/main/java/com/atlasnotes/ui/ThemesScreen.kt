package com.atlasnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.settings.AppTheme
import com.atlasnotes.settings.Preferences
import com.atlasnotes.settings.ToolbarPosition
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.AtlasNotesTheme
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.LocalAppTheme
import com.atlasnotes.ui.theme.LocalTitleFont
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.edge
import com.atlasnotes.ui.theme.panelShape
import com.atlasnotes.ui.theme.themedPalette
import com.atlasnotes.ui.theme.titleWeight
import com.atlasnotes.ui.theme.toComposeColor

internal val AppTheme.label: Int
    get() = when (this) {
        AppTheme.PREDETERMINADO -> R.string.app_theme_default
        AppTheme.FOCUS -> R.string.app_theme_focus
        AppTheme.NORDICO -> R.string.app_theme_nordico
        AppTheme.TERMINAL -> R.string.app_theme_terminal
        AppTheme.PLANO -> R.string.app_theme_plano
        AppTheme.TEOREMA -> R.string.app_theme_teorema
        AppTheme.ESTUDIO -> R.string.app_theme_estudio
        AppTheme.MANUSCRITO -> R.string.app_theme_manuscrito
    }

private val AppTheme.audience: Int
    get() = when (this) {
        AppTheme.PREDETERMINADO -> R.string.app_theme_default_for
        AppTheme.FOCUS -> R.string.app_theme_focus_for
        AppTheme.NORDICO -> R.string.app_theme_nordico_for
        AppTheme.TERMINAL -> R.string.app_theme_terminal_for
        AppTheme.PLANO -> R.string.app_theme_plano_for
        AppTheme.TEOREMA -> R.string.app_theme_teorema_for
        AppTheme.ESTUDIO -> R.string.app_theme_estudio_for
        AppTheme.MANUSCRITO -> R.string.app_theme_manuscrito_for
    }

/** The preferences once [theme] is picked; light or dark only changes when it was changed there. */
internal fun Preferences.withTheme(theme: AppTheme, dark: Boolean, wasDark: Boolean): Preferences = copy(
    theme = theme, themesSeen = true,
    uiAppearance = if (dark == wasDark) uiAppearance else if (dark) "dark" else "light",
)

/**
 * Picks the theme, over everything else and in the colours of the theme being looked at. It
 * shows once by itself ([firstTime]) and from Settings after that; nothing changes until it is accepted.
 */
@Composable
internal fun ThemesScreen(editor: Editor, firstTime: Boolean, onClose: () -> Unit) {
    val prefs = editor.preferences
    val wasDark = remember { editor.palette.isDark }
    var theme by rememberSaveable { mutableStateOf(prefs.theme) }
    var dark by rememberSaveable { mutableStateOf(wasDark) }
    val appearance = if (!dark) "light" else if (prefs.uiAppearance == "oled") "oled" else "dark"
    fun leave() {
        if (firstTime) editor.applyHomePreferences(editor.preferences.copy(themesSeen = true))
        onClose()
    }
    var showingAddons by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = ::leave)
    InTheme(theme, appearance, prefs) {
        val palette = LocalPalette.current
        // A Surface keeps the touches from the screen underneath.
        Surface(Modifier.fillMaxSize(), color = palette.desk.toComposeColor()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    // With height for all of it the sample takes what is left; in a low window the screen scrolls.
                    val fits = maxHeight >= 640.dp
                    val room = if (fits) Modifier.fillMaxHeight() else Modifier.verticalScroll(rememberScrollState())
                    Column(room.padding(24.dp).widthIn(max = 1080.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(if (firstTime) R.string.themes_first_title else R.string.themes),
                                Modifier.semantics { heading() },
                                color = palette.text.toComposeColor(), fontSize = 28.sp, lineHeight = 34.sp,
                                fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.Bold),
                            )
                            Text(stringResource(R.string.themes_text), color = palette.textDim.toComposeColor(), fontSize = 15.sp)
                        }
                        ThemeRow(theme, appearance, prefs) { theme = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Choice(stringResource(R.string.theme_light), !dark) { dark = false }
                            Choice(stringResource(R.string.theme_dark), dark) { dark = true }
                            Spacer(Modifier.weight(1f))
                            SheetButton(stringResource(R.string.addons)) { showingAddons = true }
                        }
                        SampleNote(Modifier.fillMaxWidth().then(if (fits) Modifier.weight(1f) else Modifier.aspectRatio(1.4f)), small = false)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().background(palette.surface.toComposeColor()).padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    SheetButton(stringResource(if (firstTime) R.string.themes_not_now else R.string.cancel), Modifier.widthIn(min = 120.dp), onClick = ::leave)
                    SheetButton(stringResource(R.string.themes_use), Modifier.widthIn(min = 160.dp), ButtonKind.CONFIRM) {
                        editor.applyPreferences(editor.preferences.withTheme(theme, dark, wasDark))
                        onClose()
                    }
                }
            }
        }
        if (showingAddons) AddonsDialog(editor, theme) { showingAddons = false }
    }
}

@Composable
private fun ThemeRow(theme: AppTheme, appearance: String, prefs: Preferences, onPick: (AppTheme) -> Unit) {
    val palette = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 10.dp
        // A dp short, so rounding never pushes the last card's edge out of the row.
        val each = ((maxWidth - gap * (AppTheme.entries.size - 1)) / AppTheme.entries.size - 1.dp).coerceAtLeast(124.dp)
        // The one in use is in sight from the start.
        val shown = with(androidx.compose.ui.platform.LocalDensity.current) { ((each + gap) * (theme.ordinal - 2).coerceAtLeast(0)).roundToPx() }
        Row(Modifier.horizontalScroll(rememberScrollState(shown)), horizontalArrangement = Arrangement.spacedBy(gap)) {
            AppTheme.entries.forEach { option ->
                val chosen = option == theme
                val shape = panelShape(18)
                Column(
                    Modifier.width(each).clip(shape).background(palette.surface.toComposeColor())
                        .edge((if (chosen) palette.accent else palette.border).toComposeColor(), shape, chosen)
                        .clickable(role = Role.RadioButton) { onPick(option) }.semantics { selected = chosen }.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    InTheme(option, appearance, prefs) {
                        SampleNote(Modifier.fillMaxWidth().aspectRatio(1.25f), small = true)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(option.label), color = palette.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(option.audience), color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun InTheme(theme: AppTheme, appearance: String, prefs: Preferences, content: @Composable () -> Unit) =
    AtlasNotesTheme(remember(theme, appearance) { themedPalette(theme, appearance) }, prefs.cornerStyle, theme, content)

@Composable
private fun Choice(label: String, chosen: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = controlShape(12)
    Box(
        Modifier.height(44.dp).widthIn(min = 96.dp).clip(shape)
            .background((if (chosen) palette.selectionBackground else palette.surface).toComposeColor())
            .border(1.dp, (if (chosen) palette.accent else palette.border).toComposeColor(), shape)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = chosen }.padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = (if (chosen) palette.selectionForeground else palette.text).toComposeColor(), fontSize = 14.sp) }
}

// --- the sample note ---

private val SAMPLE_INK = listOf(0x202733, 0x315fc0, 0xc8443c, 0x2f8f5b, 0xe7b73c, 0x8a55b5).map { Rgba.fromArgb(it or (0xff shl 24)) }

/** One same note in the editor of the theme around it: the bar where the theme has it. */
@Composable
private fun SampleNote(modifier: Modifier, small: Boolean) {
    val palette = LocalPalette.current
    val look = LocalAppTheme.current
    val edge = look.bar
    val shape = if (small) controlShapeOf(look, 10f) else controlShapeOf(look, 14f)
    BoxWithConstraints(modifier.clip(shape).background(palette.desk.toComposeColor()).border(1.dp, palette.border.toComposeColor(), shape).clearAndSetSemantics {}) {
        // A full bar has 17 things on it; a short one is drawn at the same size.
        val head = if (small) 0.dp else 26.dp
        val slot = if (small) 9.dp else ((if (edge.vertical) maxHeight - head else maxWidth) / 17.6f).coerceAtMost(20.dp)
        val band = if (small) 11.dp else slot + 6.dp
        Column(Modifier.fillMaxSize()) {
            if (!small) SampleHeader(head)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val inset = if (look.pill) 0.dp else band
                val margin = if (small) 5.dp else 12.dp
                Box(
                    Modifier.fillMaxSize()
                        .padding(
                            start = if (edge == ToolbarPosition.LEFT) inset else 0.dp, end = if (edge == ToolbarPosition.RIGHT) inset else 0.dp,
                            top = if (edge == ToolbarPosition.TOP) inset else 0.dp,
                        )
                        .padding(start = margin, end = margin, top = margin)
                        .background(palette.paper.toComposeColor()),
                ) { SamplePage(small) }
                Box(
                    Modifier.align(edgeOf(edge)).then(
                        when {
                            look.pill -> Modifier.padding(bottom = if (small) 5.dp else 10.dp).clip(CircleShape).background(palette.panel.toComposeColor())
                            edge.vertical -> Modifier.width(band).fillMaxHeight().background(palette.panel.toComposeColor())
                            else -> Modifier.height(band).fillMaxWidth().background(palette.panel.toComposeColor())
                        },
                    ).then(if (look.pill) Modifier else Modifier.edge(palette.border.toComposeColor(), RectangleShape)),
                    contentAlignment = Alignment.Center,
                ) { if (small) SmallBar(edge.vertical) else SampleBar(edge.vertical, slot) }
            }
        }
    }
}

@Composable
private fun controlShapeOf(look: AppTheme, focus: Float) = RoundedCornerShape(look.panel(focus).coerceAtMost(focus).dp)

@Composable
private fun SampleHeader(height: Dp) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(height).background(palette.surface.toComposeColor()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(FocusIcons.back, null, Modifier.size(11.dp), palette.text.toComposeColor())
        Text(
            stringResource(R.string.themes_sample), Modifier.weight(1f), color = palette.text.toComposeColor(), fontSize = 11.sp, lineHeight = 14.sp,
            fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Icon(FocusIcons.more, null, Modifier.size(11.dp), palette.text.toComposeColor())
    }
}

@Composable
private fun SmallBar(vertical: Boolean) {
    val palette = LocalPalette.current
    val look = LocalAppTheme.current
    val dots = @Composable {
        repeat(if (look.pill) 4 else 7) { i ->
            Box(Modifier.size(4.dp).clip(if (look.control(9f) == 0f) RectangleShape else CircleShape).background((if (i == 0) palette.accent else palette.textDim).toComposeColor()))
        }
    }
    if (vertical) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { dots() }
    else Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { dots() }
}

@Composable
private fun SampleBar(vertical: Boolean, slot: Dp) {
    val palette = LocalPalette.current
    val look = LocalAppTheme.current
    val glyph = slot * 0.72f
    @Composable fun cell(content: @Composable () -> Unit) = Box(Modifier.size(slot), contentAlignment = Alignment.Center) { content() }
    @Composable fun icon(v: ImageVector) = cell { Icon(v, null, Modifier.size(glyph), palette.textDim.toComposeColor()) }
    @Composable fun dot(c: Rgba) = cell { Box(Modifier.size(glyph * 0.8f).clip(CircleShape).background(c.toComposeColor()).border(0.5.dp, palette.border.toComposeColor(), CircleShape)) }
    val items = @Composable {
        for ((tool, ink) in listOf(Tool.PEN to palette.text.toComposeColor(), Tool.HIGHLIGHTER to Color(0xFFE7B73C), Tool.ERASER to Color(0xFFE58AA8))) {
            val (fill, nib, outline) = instrumentLayers(tool)
            cell { LayeredIcon(fill, nib, outline, ink, slot * 0.86f) }
        }
        if (look.pill) {
            dot(SAMPLE_INK[1])
        } else {
            icon(FocusIcons.lasso)
            dot(palette.text)
            SAMPLE_INK.drop(1).forEach { dot(it) }
            listOf(1.dp, 2.dp, 3.5.dp).forEach { w -> cell { Box(Modifier.width(glyph * 0.8f).height(w).clip(CircleShape).background(palette.textDim.toComposeColor())) } }
            icon(FocusIcons.note)
            icon(FocusIcons.shape)
        }
        icon(FocusIcons.more)
    }
    if (vertical) Column(horizontalAlignment = Alignment.CenterHorizontally) { items() }
    else Row(Modifier.padding(horizontal = if (look.pill) 8.dp else 0.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) { items() }
}

/** The ruling and the ink: a heading, three lines of writing, a marked word and a sketch, the same in every theme. */
@Composable
private fun SamplePage(small: Boolean) {
    val palette = LocalPalette.current
    val rule = (palette.rule ?: palette.border).toComposeColor()
    val ink = palette.text.toComposeColor()
    val blue = (if (palette.isDark) Rgba(0x8f, 0xb1, 0xf5) else SAMPLE_INK[1]).toComposeColor()
    Canvas(Modifier.fillMaxSize()) {
        val gap = size.height / if (small) 8f else 12f
        var y = gap * 1.5f
        while (y < size.height) {
            drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            y += gap
        }
        val pen = (if (small) 1.2.dp else 1.6.dp).toPx()
        val left = size.width * 0.1f
        fun line(n: Int, width: Float, color: Color, weight: Float = 1f) = scribble(left, gap * (n + 1.5f) - gap * 0.12f, size.width * width, gap, color, pen * weight)
        drawRect(Color(0x66E7B73C), Offset(left + size.width * 0.3f, gap * 2.62f), Size(size.width * 0.2f, gap * 0.75f))
        line(0, 0.42f, ink, 1.6f)
        line(2, 0.74f, ink)
        line(3, 0.62f, ink)
        if (!small) line(4, 0.7f, blue)
        val top = gap * if (small) 5f else 6.6f
        val box = Size(size.width * 0.2f, gap * 1.5f)
        drawRect(blue, Offset(left, top), box, style = Stroke(pen))
        drawRect(blue, Offset(left + box.width * 2f, top), box, style = Stroke(pen))
        drawLine(ink, Offset(left + box.width * 1.1f, top + box.height / 2), Offset(left + box.width * 1.9f, top + box.height / 2), pen, StrokeCap.Round)
    }
}

/** A line of handwriting too small to read: words of loops with their gaps, always the same ones. */
private fun DrawScope.scribble(x: Float, base: Float, width: Float, gap: Float, color: Color, pen: Float) {
    val step = gap * 0.24f
    val path = Path()
    var at = x
    var i = 0
    while (at < x + width) {
        val letters = 3 + (i * 5) % 4
        path.moveTo(at, base)
        repeat(letters) { n ->
            val tall = if ((i + n) % 4 == 1) 0.62f else 0.34f
            path.cubicTo(at + step * 0.1f, base - gap * tall, at + step * 0.9f, base - gap * tall, at + step * 0.7f, base - gap * 0.04f)
            path.quadraticTo(at + step * 0.8f, base + gap * 0.03f, at + step, base - gap * 0.06f)
            at += step
        }
        at += step * 1.3f
        i++
    }
    drawPath(path, color, style = Stroke(pen, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
