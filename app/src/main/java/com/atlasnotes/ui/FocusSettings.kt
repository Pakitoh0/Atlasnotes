package com.atlasnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.titleWeight
import com.atlasnotes.ui.theme.LocalTitleFont
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor

/** What the Focus settings frame shows on its right. */
internal enum class FocusSettingsPage { SETTINGS, TRASH, ABOUT }

/** The icon of each of [PREF_GROUPS], in the same order. */
private val groupIcons = listOf(FocusIcons.moon, FocusIcons.addons, FocusIcons.ruler, FocusIcons.note, FocusIcons.folder, FocusIcons.sliders, FocusIcons.settings)

/**
 * The Settings screen: a bar with back and the brand, a sidebar with one row per preference group, and that
 * group's settings. The trash and About sit behind the sidebar's lower rows in the same frame.
 */
@Composable
internal fun FocusSettings(
    editor: Editor,
    page: FocusSettingsPage,
    onPage: (FocusSettingsPage) -> Unit,
    onBack: () -> Unit,
    onRestored: () -> Unit,
    onImportCodeTheme: () -> Unit,
    onImportFont: () -> Unit,
    onBackup: (export: Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    var section by rememberSaveable { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(SettingsJump.to) {
        SettingsJump.to?.let { section = PREF_GROUPS.indexOf(it).coerceAtLeast(0) }
        SettingsJump.to = null
    }
    Column(Modifier.fillMaxSize().background(palette.bg.toComposeColor())) {
        Row(
            Modifier.fillMaxWidth().height(68.dp)
                .background(palette.surface.toComposeColor())
                .bottomLine(palette.border.toComposeColor())
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(controlShape(12)).background(palette.surfaceHi.toComposeColor())
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.focus_back_library), onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Icon(FocusIcons.back, stringResource(R.string.focus_back_library), tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp)) }
            Box(Modifier.size(35.dp).clip(controlShape(11)).background(markColor()), contentAlignment = Alignment.Center) {
                Icon(FocusIcons.logo, null, tint = markInk(), modifier = Modifier.size(23.dp))
            }
            Text(stringResource(R.string.app_name), color = palette.text.toComposeColor(), fontSize = 20.sp, fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.ExtraBold), letterSpacing = (-0.035).em)
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.width(244.dp).fillMaxHeight()
                    .background(palette.surface.toComposeColor())
                    .endLine(palette.border.toComposeColor())
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 24.dp),
            ) {
                MiniLabel(stringResource(R.string.preferences), Modifier.padding(start = 10.dp, end = 10.dp, bottom = 9.dp))
                PREF_GROUPS.forEachIndexed { i, title ->
                    SideRow(groupIcons[i], stringResource(title), page == FocusSettingsPage.SETTINGS && section == i) {
                        section = i
                        onPage(FocusSettingsPage.SETTINGS)
                    }
                }
                MiniLabel(stringResource(R.string.more), Modifier.padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 9.dp))
                SideRow(FocusIcons.trash, stringResource(R.string.trash), page == FocusSettingsPage.TRASH) { onPage(FocusSettingsPage.TRASH) }
                SideRow(FocusIcons.logo, stringResource(R.string.about), page == FocusSettingsPage.ABOUT) { onPage(FocusSettingsPage.ABOUT) }
            }
            Box(Modifier.weight(1f).fillMaxHeight().focusReveal(page to section)) {
                when (page) {
                    // Keyed, so each section opens at its top.
                    FocusSettingsPage.SETTINGS -> Box(Modifier.padding(start = 40.dp, top = 32.dp, end = 40.dp)) {
                        key(section) {
                            PreferencesPane(editor, compact = false, sidebarOpen = true, onShowSidebar = {}, onBackToHome = onBack, onImportCodeTheme, onImportFont, onBackup, only = PREF_GROUPS[section])
                        }
                    }
                    FocusSettingsPage.TRASH -> Box(Modifier.padding(16.dp)) {
                        TrashPane(editor, sidebarOpen = true, onShowSidebar = {}, onOpenPreferences = { section = PREF_GROUPS.indexOf(R.string.pref_home_explorer); onPage(FocusSettingsPage.SETTINGS) }, onRestored = onRestored)
                    }
                    FocusSettingsPage.ABOUT -> AboutPane()
                }
            }
        }
    }
}
