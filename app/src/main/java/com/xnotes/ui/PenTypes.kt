package com.xnotes.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.core.tools.ToolConversions
import com.xnotes.core.tools.ToolDefaults
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlin.math.abs

/*
 * AtlasNotes (AN1-05): one pen button on the bar; the pens below are «stroke types» picked in its
 * panel. Each type is still its own Tool with its own stored config, so ids and settings are
 * untouched; Dotted is the dashed pen with a near-zero dash, which its round caps draw as dots.
 */

/** The tools the pen button stands for, in the order of the type picker. */
internal val PEN_TOOLS = listOf(Tool.PEN, Tool.DASHED, Tool.CALLIGRAPHY, Tool.SPEED, Tool.TAPER)

internal enum class PenType(val tool: Tool, @StringRes val label: Int, @DrawableRes val icon: Int, @DrawableRes val tip: Int) {
    SOLID(Tool.PEN, R.string.stroke_solid, R.drawable.ic_stroke_regular, R.drawable.ic_stroke_regular_tip),
    DASHED(Tool.DASHED, R.string.tool_dashed, R.drawable.ic_stroke_dashed, R.drawable.ic_stroke_dashed_tip),
    DOTTED(Tool.DASHED, R.string.tool_dotted, R.drawable.ic_stroke_dotted, R.drawable.ic_stroke_dotted_tip),
    CALLIGRAPHY(Tool.CALLIGRAPHY, R.string.tool_calligraphy, R.drawable.ic_stroke_calligraphy, R.drawable.ic_stroke_calligraphy_tip),
    SPEED(Tool.SPEED, R.string.tool_speed, R.drawable.ic_stroke_speed, R.drawable.ic_stroke_speed_tip),
    TAPER(Tool.TAPER, R.string.tool_taper, R.drawable.ic_stroke_taper, R.drawable.ic_stroke_taper_tip),
}

/** A dash this short is a dot; the dash slider never goes below 2, so a dashed pen never reads as dotted. */
private const val DOT_DASH = 0.5
private const val DOT_GAP = 7.0

internal fun penTypeOf(tool: Tool, config: ToolConfig): PenType? = when (tool) {
    Tool.PEN -> PenType.SOLID
    Tool.DASHED -> if (config.dashLength < 2.0) PenType.DOTTED else PenType.DASHED
    Tool.CALLIGRAPHY -> PenType.CALLIGRAPHY
    Tool.SPEED -> PenType.SPEED
    Tool.TAPER -> PenType.TAPER
    else -> null
}

/** Store the dash rhythm a dashed/dotted pick implies and return the tool to arm. */
internal fun ToolPopupHost.choosePenType(type: PenType): Tool {
    if (type.tool == Tool.DASHED) {
        val cfg = toolConfig(Tool.DASHED)
        val wasDotted = cfg.dashLength < 2.0
        when {
            type == PenType.DOTTED && !wasDotted -> updateToolConfig(Tool.DASHED, cfg.copy(dashLength = DOT_DASH, dashGap = DOT_GAP))
            type == PenType.DASHED && wasDotted -> ToolDefaults.configFor(Tool.DASHED).let {
                updateToolConfig(Tool.DASHED, cfg.copy(dashLength = it.dashLength, dashGap = it.dashGap))
            }
        }
    }
    return type.tool
}

/** AtlasNotes (owner, AN2-04): the lasso button selects both ways, freehand or by rectangle; its second bar switches. */
internal val SELECTION_TOOLS = setOf(Tool.LASSO, Tool.SELECT)

/** The selection the lasso button shows: the armed one, or the last one armed while another tool is in hand. */
@Composable
internal fun rememberSelectionTool(current: Tool): Tool {
    var last by remember { mutableStateOf(Tool.LASSO) }
    if (current in SELECTION_TOOLS && current != last) SideEffect { last = current }
    return if (current in SELECTION_TOOLS) current else last
}

/** The lasso button's face for a selection: the lasso, or a dashed rectangle (not the select arrow). */
internal fun selectionIcon(tool: Tool): ImageVector = if (tool == Tool.SELECT) XnotesIcons.selectRect else XnotesIcons.lasso

/** The pen the button shows: the armed one, or the last one armed while another tool is in hand. */
@Composable
internal fun rememberPenTool(current: Tool): Tool {
    var last by remember { mutableStateOf(Tool.PEN) }
    if (current in PEN_TOOLS && current != last) SideEffect { last = current }
    return if (current in PEN_TOOLS) current else last
}

/** The ink a tool draws in: its own pinned colour, or the bar's active swatch. */
internal fun ToolPopupHost.inkOf(tool: Tool): Color =
    (toolConfig(tool).colorOverride ?: hostToolbarColors.getOrNull(hostActiveColorIndex))?.toComposeColor() ?: Color.Unspecified

/** Line icon and tinted-tip icon for a bar button, or null for tools without a designed pen icon. */
@Composable
internal fun penIcons(host: ToolPopupHost, tool: Tool): Triple<ImageVector, ImageVector, Color>? {
    val type = penTypeOf(tool, host.toolConfig(tool))
    val (icon, tip) = when {
        type != null -> type.icon to type.tip
        tool == Tool.HIGHLIGHTER -> R.drawable.ic_stroke_highlighter to R.drawable.ic_stroke_highlighter_tip
        else -> return null
    }
    return Triple(ImageVector.vectorResource(icon), ImageVector.vectorResource(tip), host.inkOf(tool))
}

/** The «Tipo de trazo» picker at the top of the pen panel: icon and name, so no type hides behind a glyph. */
@Composable
internal fun PenTypePicker(host: ToolPopupHost, tool: Tool, onPick: (Tool) -> Unit) {
    val palette = LocalPalette.current
    val current = penTypeOf(tool, host.toolConfig(tool))
    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.stroke_type), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        // Two per row: the names must read whole, three columns truncate them in the pen panel.
        // Fountain pen and pencil are their own buttons on the Focus bar, so they are not offered as types.
        PenType.entries.filter { it != PenType.CALLIGRAPHY && it != PenType.TAPER }.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { type ->
                    val on = type == current
                    val fg = (if (on) palette.selectionForeground else palette.text).toComposeColor()
                    Row(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background((if (on) palette.selectionBackground else palette.surface).toComposeColor())
                            .clickable(role = Role.RadioButton) { onPick(host.choosePenType(type)) }
                            .semantics { selected = on }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            Icon(ImageVector.vectorResource(type.tip), null, tint = host.inkOf(type.tool), modifier = Modifier.size(22.dp))
                            Icon(ImageVector.vectorResource(type.icon), null, tint = fg, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(type.label), color = fg, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/** Fine, medium and thick for the armed tool, around its shipped width; disabled for tools without one. */
@Composable
internal fun WidthPresets(host: ToolPopupHost, tool: Tool) {
    val palette = LocalPalette.current
    val bar = LocalBar.current
    val sized = tool in PEN_TOOLS || tool == Tool.HIGHLIGHTER || tool == Tool.ERASER
    val base = ToolDefaults.configFor(tool).baseWidth
    val current = host.toolConfig(tool).baseWidth
    // (label, factor over the shipped width, drawn line thickness in dp)
    listOf(Triple(R.string.width_thin, 0.6, 2), Triple(R.string.width_medium, 1.0, 4), Triple(R.string.width_thick, 2.0, 7)).forEach { (label, factor, line) ->
        val width = ToolConversions.snapWidth(tool, base * factor)
        val on = sized && abs(current - width) < ToolConversions.WIDTH_STEP / 2
        val name = stringResource(label)
        val ink = (if (sized) palette.textDim else palette.disabled).toComposeColor()
        Box(
            Modifier
                .size(bar.button)
                .clickable(enabled = sized, role = Role.RadioButton) { host.updateToolConfig(tool, host.toolConfig(tool).copy(baseWidth = width)) }
                .semantics { contentDescription = name; selected = on },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(bar.circle).then(if (on) Modifier.background(palette.surfaceHi.toComposeColor(), CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                Box(Modifier.width(bar.icon).height(line.dp).clip(RoundedCornerShape(50)).background(ink))
            }
        }
    }
}
