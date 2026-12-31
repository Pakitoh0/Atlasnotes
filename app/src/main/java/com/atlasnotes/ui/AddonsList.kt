package com.atlasnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.settings.Addon
import com.atlasnotes.settings.AppTheme
import com.atlasnotes.settings.Preferences
import com.atlasnotes.settings.has
import com.atlasnotes.settings.withAddon
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.toComposeColor

internal val Addon.label: Int
    get() = when (this) {
        Addon.LAYOUT -> R.string.addon_layout
        Addon.SYMBOLS -> R.string.addon_symbols
        Addon.STEPS -> R.string.addon_steps
        Addon.TABLE -> R.string.addon_table
        Addon.CHEMISTRY -> R.string.addon_chemistry
        Addon.EXPORT -> R.string.addon_export
        Addon.SHORTCUTS -> R.string.addon_shortcuts
        Addon.FIND -> R.string.addon_find
        Addon.FROM_PDF -> R.string.addon_pdf
        Addon.BLOCK -> R.string.addon_block
        Addon.FORMULA -> R.string.theme_tool_formula
        Addon.CODE -> R.string.addon_code
        Addon.CONNECTOR -> R.string.theme_tool_connector
        Addon.SCALE -> R.string.addon_scale
        Addon.PROTOTYPE -> R.string.addon_prototype
    }

private val Addon.use: Int
    get() = when (this) {
        Addon.LAYOUT -> R.string.addon_layout_for
        Addon.SYMBOLS -> R.string.addon_symbols_for
        Addon.STEPS -> R.string.addon_steps_for
        Addon.TABLE -> R.string.addon_table_for
        Addon.CHEMISTRY -> R.string.addon_chemistry_for
        Addon.EXPORT -> R.string.addon_export_for
        Addon.SHORTCUTS -> R.string.addon_shortcuts_for
        Addon.FIND -> R.string.addon_find_for
        Addon.FROM_PDF -> R.string.addon_pdf_for
        Addon.BLOCK -> R.string.addon_block_for
        Addon.FORMULA -> R.string.addon_formula_for
        Addon.CODE -> R.string.addon_code_for
        Addon.CONNECTOR -> R.string.addon_connector_for
        Addon.SCALE -> R.string.addon_scale_for
        Addon.PROTOTYPE -> R.string.addon_prototype_for
    }

internal val Addon.icon: ImageVector
    get() = when (this) {
        Addon.LAYOUT -> FocusIcons.pdf
        Addon.SYMBOLS -> FocusIcons.language
        Addon.STEPS -> FocusIcons.check
        Addon.TABLE -> FocusIcons.table
        Addon.CHEMISTRY -> FocusIcons.flask
        Addon.EXPORT -> FocusIcons.download
        Addon.SHORTCUTS -> FocusIcons.braces
        Addon.FIND -> FocusIcons.search
        Addon.FROM_PDF -> FocusIcons.focus
        Addon.BLOCK -> FocusIcons.block
        Addon.FORMULA -> FocusIcons.sigma
        Addon.CODE -> FocusIcons.code
        Addon.CONNECTOR -> FocusIcons.arrow
        Addon.SCALE -> FocusIcons.ruler
        Addon.PROTOTYPE -> FocusIcons.phone
    }

/** Every theme function with its switch, those of [theme] first: a change is under that theme, picked yet or not. */
@Composable
internal fun AddonsList(prefs: Preferences, theme: AppTheme, onChange: (Preferences) -> Unit) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(stringResource(R.string.addons_text), color = palette.textDim.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp)
        for ((owner, addons) in Addon.entries.groupBy { it.theme }.toList().sortedBy { it.first != theme }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.addons_of, stringResource(owner.label)), Modifier.semantics { heading() },
                    color = palette.text.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
                for (addon in addons) AddonRow(addon, prefs.has(addon, theme)) { onChange(prefs.withAddon(addon, it, theme)) }
            }
        }
    }
}

@Composable
private fun AddonRow(addon: Addon, on: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(controlShape(12)).toggleable(on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(addon.icon, null, Modifier.size(22.dp), palette.textDim.toComposeColor())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(addon.label), Modifier.weight(1f, fill = false), color = palette.text.toComposeColor(), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    stringResource(R.string.addon_tag),
                    Modifier.clip(controlShape(6)).background(palette.surfaceHi.toComposeColor()).padding(horizontal = 7.dp, vertical = 2.dp),
                    color = palette.textDim.toComposeColor(), fontSize = 11.sp, maxLines = 1,
                )
            }
            Text(stringResource(addon.use), color = palette.textDim.toComposeColor(), fontSize = 13.sp, lineHeight = 18.sp)
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

/** [AddonsList] over the Themes screen, for the [theme] being looked at there. */
@Composable
internal fun AddonsDialog(editor: Editor, theme: AppTheme, onClose: () -> Unit) {
    var prefs by remember { mutableStateOf(editor.preferences) }
    SheetDialog(
        title = stringResource(R.string.addons), onDismiss = onClose, width = 560.dp,
        foot = { DialogButtons { DialogButton(stringResource(R.string.done), ButtonKind.CONFIRM, onClick = onClose) } },
    ) {
        AddonsList(prefs, theme) { prefs = it; editor.applyHomePreferences(it) }
    }
}
