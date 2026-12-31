package com.atlasnotes.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atlasnotes.R
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.edge
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Los textos de licencia que van en el APK (assets/licenses y las fuentes), uno tras otro. */
@Composable
internal fun LicensesDialog(onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val ctx = LocalContext.current
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) { lines = withContext(Dispatchers.IO) { licenseLines(ctx) } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = MaterialTheme.shapes.large
        Box(
            Modifier
                .padding(24.dp)
                .widthIn(max = 720.dp)
                .heightIn(max = 760.dp)
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .edge(palette.border.toComposeColor(), shape),
        ) {
            // ~10.000 líneas: una lista perezosa, no un solo Text de medio mega.
            LazyColumn(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 52.dp, bottom = 20.dp)) {
                items(lines) { line ->
                    Text(line, color = palette.text.toComposeColor(), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
            Text(
                stringResource(R.string.third_party_licenses), color = palette.text.toComposeColor(), fontSize = 15.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 16.dp),
            )
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                ExplorerIcon(AtlasNotesIcons.close, stringResource(R.string.tab_close), palette.textDim.toComposeColor(), onClick = onDismiss)
            }
        }
    }
}

private fun licenseLines(ctx: Context): List<String> {
    val assets = ctx.assets
    val files = assets.list("licenses").orEmpty().sorted().map { "licenses/$it" } +
        assets.list("fonts").orEmpty().sorted().map { "fonts/$it/LICENSE.txt" }
    val out = ArrayList<String>()
    for (path in files) {
        val text = runCatching { assets.open(path).bufferedReader().use { it.readText() } }.getOrNull() ?: continue
        out.add("── $path ──")
        out.addAll(text.lines())
        out.add("")
    }
    return out
}
