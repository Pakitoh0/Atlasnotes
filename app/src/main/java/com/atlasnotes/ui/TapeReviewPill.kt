package com.atlasnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor

/** A review with tape: how many are uncovered, the next to uncover, and out. A tap on a tape still peels it as ever. */
@Composable
internal fun TapeReviewPill(host: ToolPopupHost, modifier: Modifier) {
    if (!host.reviewingTape) return
    host.tapeTick
    val tapes = host.tapes()
    val next = tapes.firstOrNull { !it.peeled }
    val palette = LocalPalette.current
    val fg = palette.bg.toComposeColor()
    Row(
        modifier.padding(LocalToolbarCover.current).padding(bottom = 20.dp).clip(CircleShape).background(palette.text.toComposeColor()).padding(start = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.tape_review_count, tapes.count { it.peeled }, tapes.size), color = fg, fontSize = 13.sp)
        Box(
            Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { if (next != null) host.revealTape(next) else host.setAllTapePeeled(false) }.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(if (next != null) R.string.tape_review_next else R.string.tape_review_again), color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.size(48.dp).clickable(role = Role.Button) { host.reviewingTape = false }, contentAlignment = Alignment.Center) {
            Icon(FocusIcons.close, stringResource(R.string.tape_review_end), tint = fg, modifier = Modifier.size(18.dp))
        }
    }
}
