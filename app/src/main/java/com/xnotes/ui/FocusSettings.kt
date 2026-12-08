package com.xnotes.ui

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.settings.Preferences
import com.xnotes.ui.icons.FocusIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.launch

/** What the Focus settings page shows on its right: the prototype's cards, or one of the app's fuller panes. */
internal enum class FocusSettingsPage { CARDS, ALL, TRASH, ABOUT }

/**
 * The prototype's Settings screen: a bar with back and the brand, a "Preferences" sidebar whose rows
 * scroll to their card, and a grid of setting cards. Every row is wired to a real preference; the rest
 * of the app's preferences, the trash and About sit behind the sidebar's lower rows in the same frame.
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
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    // Grid item of each card: 2 header items come first.
    // The row last tapped stays lit; the cards often all fit, so scroll position can't tell.
    var picked by remember { mutableStateOf(0) }
    fun on(card: Int) = page == FocusSettingsPage.CARDS && picked == card
    fun goTo(card: Int) {
        picked = card
        onPage(FocusSettingsPage.CARDS)
        scope.launch { grid.animateScrollToItem(2 + card) }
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
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(palette.surfaceHi.toComposeColor())
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.focus_back_library), onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Icon(FocusIcons.back, stringResource(R.string.focus_back_library), tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp)) }
            Box(Modifier.size(35.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF3C69D8)), contentAlignment = Alignment.Center) {
                Icon(FocusIcons.logo, null, tint = Color.White, modifier = Modifier.size(23.dp))
            }
            Text(stringResource(R.string.app_name), color = palette.text.toComposeColor(), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em)
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.width(220.dp).fillMaxHeight()
                    .background(palette.surface.toComposeColor())
                    .endLine(palette.border.toComposeColor())
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 24.dp),
            ) {
                MiniLabel(stringResource(R.string.preferences), Modifier.padding(start = 10.dp, end = 10.dp, bottom = 9.dp))
                // The prototype's six rows; Language and Appearance share the first card, as there.
                SideRow(FocusIcons.settings, stringResource(R.string.focus_general), on(0)) { goTo(0) }
                SideRow(FocusIcons.language, stringResource(R.string.pref_language), false) { goTo(0) }
                SideRow(FocusIcons.moon, stringResource(R.string.pref_appearance), false) { goTo(0) }
                SideRow(FocusIcons.ruler, stringResource(R.string.focus_writing), on(1)) { goTo(1) }
                SideRow(FocusIcons.shield, stringResource(R.string.focus_privacy), on(2)) { goTo(2) }
                SideRow(FocusIcons.chip, stringResource(R.string.focus_performance), on(3)) { goTo(3) }
                MiniLabel(stringResource(R.string.more), Modifier.padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 9.dp))
                SideRow(FocusIcons.sliders, stringResource(R.string.focus_all_settings), page == FocusSettingsPage.ALL) { onPage(FocusSettingsPage.ALL) }
                SideRow(FocusIcons.trash, stringResource(R.string.trash), page == FocusSettingsPage.TRASH) { onPage(FocusSettingsPage.TRASH) }
                SideRow(FocusIcons.logo, stringResource(R.string.about), page == FocusSettingsPage.ABOUT) { onPage(FocusSettingsPage.ABOUT) }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (page) {
                    FocusSettingsPage.CARDS -> SettingCards(editor, grid, onBackup)
                    FocusSettingsPage.ALL -> Box(Modifier.padding(16.dp)) {
                        PreferencesPane(editor, compact = false, sidebarOpen = true, onShowSidebar = {}, onBackToHome = onBack, onImportCodeTheme, onImportFont, onBackup)
                    }
                    FocusSettingsPage.TRASH -> Box(Modifier.padding(16.dp)) {
                        TrashPane(editor, sidebarOpen = true, onShowSidebar = {}, onOpenPreferences = { onPage(FocusSettingsPage.ALL) }, onRestored = onRestored)
                    }
                    FocusSettingsPage.ABOUT -> AboutPane()
                }
            }
        }
    }
}

@Composable
private fun SettingCards(editor: Editor, grid: androidx.compose.foundation.lazy.grid.LazyGridState, onBackup: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    var prefs by remember { mutableStateOf(editor.preferences) }
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }
    fun update(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
    }
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    LazyVerticalGrid(
        GridCells.Adaptive(270.dp), Modifier.fillMaxSize(), state = grid,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 40.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.settings), color = palette.text.toComposeColor(), fontSize = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.04).em)
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(6.dp)) }
        item {
            SettingCard(FocusIcons.language, stringResource(R.string.focus_lang_appearance)) {
                // Below Android 13 there is no per-app language; the app follows the system's there.
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    SettingRow(stringResource(R.string.focus_app_language), first = true) { LanguageSelect() }
                }
                val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
                val dark = when (prefs.uiAppearance) { "dark", "oled" -> true; "system" -> systemDark; else -> false }
                SettingRow(stringResource(R.string.focus_dark_theme)) {
                    FocusCheck(dark) { on ->
                        update(prefs.copy(uiAppearance = if (on) (if (systemDark) "system" else "dark") else (if (systemDark) "light" else "system")))
                    }
                }
                SettingRow(stringResource(R.string.pref_default_page_size)) {
                    SizeDropdown(prefs.defaultPageSize) { it?.let { size -> update(prefs.copy(defaultPageSize = size)) } }
                }
            }
        }
        item {
            SettingCard(FocusIcons.ruler, stringResource(R.string.focus_writing)) {
                SettingRow(stringResource(R.string.focus_palm_rejection), stringResource(R.string.focus_palm_rejection_sub), first = true) {
                    FocusCheck(!prefs.fingerDraws) { update(prefs.copy(fingerDraws = !it)) }
                }
                SettingRow(stringResource(R.string.focus_side_button), stringResource(R.string.focus_side_button_sub)) {
                    val options = listOf(
                        "eraser" to stringResource(R.string.tool_eraser), "pan" to stringResource(R.string.tool_pan),
                        "select" to stringResource(R.string.tool_select), "none" to stringResource(R.string.none),
                    )
                    FocusSelect(options, prefs.penButtonTool) { update(prefs.copy(penButtonTool = it)) }
                }
                SettingRow(stringResource(R.string.focus_shapes), stringResource(R.string.focus_shapes_sub)) {
                    FocusCheck(prefs.detectShapes) { update(prefs.copy(detectShapes = it)) }
                }
            }
        }
        item {
            SettingCard(FocusIcons.shield, stringResource(R.string.focus_privacy)) {
                SettingRow(stringResource(R.string.focus_local_storage), stringResource(R.string.focus_local_storage_sub), first = true) {
                    Icon(FocusIcons.check, null, tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp))
                }
                SettingRow(stringResource(R.string.focus_settings_backup)) {
                    FocusButton(FocusIcons.download, stringResource(R.string.save)) { onBackup(true) }
                }
                SettingRow(stringResource(R.string.focus_settings_restore)) {
                    FocusButton(FocusIcons.file, stringResource(R.string.open)) { onBackup(false) }
                }
            }
        }
        item {
            SettingCard(FocusIcons.chip, stringResource(R.string.focus_performance)) {
                SettingRow(stringResource(R.string.focus_keep_screen), stringResource(R.string.focus_keep_screen_sub), first = true) {
                    FocusCheck(prefs.keepScreenOn) { update(prefs.copy(keepScreenOn = it)) }
                }
                SettingRow(stringResource(R.string.focus_version)) {
                    Text(version, color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

/** The prototype's `.settingcard`: white, 19dp corners, an icon title and divided rows. */
@Composable
private fun SettingCard(icon: ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(19.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), shape).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            Icon(icon, null, tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp))
            Text(title, color = palette.text.toComposeColor(), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

/** The prototype's `.settingrow`: label (and small note) on the left, the control on the right, a hairline above. */
@Composable
private fun SettingRow(label: String, note: String? = null, first: Boolean = false, control: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, color = palette.text.toComposeColor(), fontSize = 14.sp)
                if (note != null) Text(note, color = palette.textDim.toComposeColor(), fontSize = 11.sp)
            }
            control()
        }
    }
}

@Composable
private fun FocusCheck(checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    Checkbox(
        checked, onChange,
        colors = CheckboxDefaults.colors(
            checkedColor = palette.accent.toComposeColor(),
            checkmarkColor = palette.onAccent.toComposeColor(),
            uncheckedColor = palette.textDim.toComposeColor(),
        ),
    )
}

/** The prototype's language `<select>`, over the per-app locale. */
@androidx.annotation.RequiresApi(33)
@Composable
private fun LanguageSelect() {
    val locales = LocalContext.current.getSystemService(LocaleManager::class.java)
    // Each language in its own name, so it can be found whatever language is showing.
    val options = listOf("" to stringResource(R.string.focus_system_language), "en" to "English", "es" to "Español", "zh-Hans" to "简体中文")
    val current = remember { locales.applicationLocales.toLanguageTags() }
    val selected = options.firstOrNull { it.first.isNotEmpty() && current.startsWith(it.first) }?.first ?: ""
    FocusSelect(options, selected) { tag -> if (tag != selected) locales.applicationLocales = LocaleList.forLanguageTags(tag) }
}

/** The prototype's `<select>`: the current choice and a down chevron, opening the list of [options] (id to label). */
@Composable
private fun FocusSelect(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box {
        Row(
            Modifier.heightIn(min = 44.dp).clip(shape).background(palette.surfaceHi.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .clickable(role = Role.DropdownList) { open = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(options.firstOrNull { it.first == selected }?.second ?: options.first().second, color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(FocusIcons.chevron, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp).rotate(90f))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, label) -> MenuItem(label) { open = false; onPick(id) } }
        }
    }
}
