package com.atlasnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor

/** The pages typed as [from] to [to], counted from 1, as indices; null when a document of [count] pages has no such range. */
internal fun pageRangeOf(from: String, to: String, count: Int): IntRange? {
    val first = from.trim().toIntOrNull() ?: return null
    val last = to.trim().toIntOrNull() ?: return null
    return if (first in 1..last && last <= count) first - 1..last - 1 else null
}

/** Which of a stored document's [count] pages to export or share: all of them until a range is asked for. */
internal class PageChoice(val count: Int) {
    var ranged by mutableStateOf(false)
    var from by mutableStateOf("1")
    var to by mutableStateOf("$count")

    /** The range asked for, or null for every page; also null while what is typed is not a range, when [valid] is false. */
    val pages: IntRange? get() = if (ranged) pageRangeOf(from, to, count) else null
    val valid: Boolean get() = !ranged || pages != null
}

/** Every page or from one to another, over the forms an export offers. */
@Composable
internal fun PageChoiceRow(choice: PageChoice) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelSegmented(
            listOf(stringResource(R.string.pages_all), stringResource(R.string.pages_range)),
            if (choice.ranged) 1 else 0,
            { choice.ranged = it == 1 },
            height = 48.dp,
            sunken = false,
        )
        if (choice.ranged) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { DialogField(choice.from, { choice.from = it }, label = stringResource(R.string.pages_from), numeric = true) }
                Box(Modifier.weight(1f)) { DialogField(choice.to, { choice.to = it }, label = stringResource(R.string.pages_to), numeric = true) }
            }
            if (!choice.valid) {
                Text(
                    stringResource(R.string.pages_range_error, choice.count),
                    color = LocalPalette.current.danger.toComposeColor(),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}
