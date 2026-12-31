package com.atlasnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.tags.Tag
import com.atlasnotes.core.tags.TagBook
import com.atlasnotes.core.tags.TagIcon
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor
import org.json.JSONObject

/**
 * The library's tags as the top folder's sidecar keeps them, so they travel with the notes. [read] throws when the
 * file is there but cannot be read, and then a change is given up rather than written over all it held.
 */
internal class LibraryTags(private val read: () -> JSONObject?, private val write: (JSONObject) -> Boolean) {
    var book by mutableStateOf(TagBook.EMPTY)
        private set

    /** Re-reads the tags, which another device may have changed. IO. */
    @Synchronized fun load() {
        book = runCatching { TagBook.fromJson(read()) }.getOrDefault(TagBook.EMPTY)
    }

    /** Makes [change] to the tags as they are on disk now; false when it was not kept. IO. */
    @Synchronized fun edit(change: (TagBook) -> TagBook): Boolean = runCatching {
        val was = TagBook.fromJson(read())
        val now = change(was)
        (now == was || write(now.toJson())).also { if (it) book = now }
    }.onFailure { android.util.Log.w("atlasnotes.save", "tags not written", it) }.getOrDefault(false)
}

internal fun tagIcon(icon: TagIcon): ImageVector = when (icon) {
    TagIcon.STAR -> FocusIcons.star
    TagIcon.TAG -> FocusIcons.tag
    TagIcon.PIN -> FocusIcons.pin
    TagIcon.SIGMA -> FocusIcons.sigma
    TagIcon.NOTE -> FocusIcons.note
    TagIcon.LINK -> FocusIcons.link
}

private fun tagIconLabel(icon: TagIcon): Int = when (icon) {
    TagIcon.STAR -> R.string.tag_icon_star
    TagIcon.TAG -> R.string.tag_icon_tag
    TagIcon.PIN -> R.string.tag_icon_pin
    TagIcon.SIGMA -> R.string.tag_icon_sigma
    TagIcon.NOTE -> R.string.tag_icon_note
    TagIcon.LINK -> R.string.tag_icon_link
}

/** What reads over [fill]: white, or black on the light ones such as the yellow. */
internal fun inkOver(fill: Color): Color = if (fill.luminance() > 0.35f) Color.Black else Color.White

/** The tag's square: its drawing on its colour. */
@Composable
internal fun TagBadge(tag: Tag, modifier: Modifier = Modifier) {
    val fill = tag.color.toComposeColor()
    Box(modifier.size(24.dp).clip(controlShape(8)).background(fill), contentAlignment = Alignment.Center) {
        Icon(tagIcon(tag.icon), null, tint = inkOver(fill), modifier = Modifier.size(15.dp))
    }
}

/** What a tag's long press offers. */
@Composable
internal fun TagMenu(expanded: Boolean, onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        MenuItem(stringResource(R.string.tag_edit), AtlasNotesIcons.edit, onClick = { onDismiss(); onEdit() })
        MenuItem(stringResource(R.string.delete), AtlasNotesIcons.trash, danger = true, onClick = { onDismiss(); onDelete() })
    }
}

/** A tag's row in the library's sidebar; a long press edits or deletes it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TagSideRow(tag: Tag, count: Int, active: Boolean, onEdit: () -> Unit, onDelete: () -> Unit, onClick: () -> Unit) {
    val palette = LocalPalette.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp).heightIn(min = 44.dp).clip(controlShape(12))
                .focusSelection(active)
                .combinedClickable(role = Role.Button, onLongClick = { menu = true }, onClick = onClick)
                .semantics { selected = active }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TagBadge(tag)
            Text(tag.name, color = (if (active) palette.accentText else palette.text).toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(count.toString(), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }
        TagMenu(menu, { menu = false }, onEdit, onDelete)
    }
}

/** The row of tags over the notes that shows only those carrying one: [counts] and [total] are of the view on screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagFilterRow(tags: List<Tag>, active: Tag?, counts: (Tag) -> Int, total: Int, onPick: (Tag?) -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.tag_show), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
            TagChip(stringResource(R.string.tag_filter_all, total), null, active == null) { onPick(null) }
            tags.forEach { t -> TagChip("${t.name} · ${counts(t)}", t.color.toComposeColor(), active?.id == t.id) { onPick(t.takeIf { it.id != active?.id }) } }
            if (active != null) FocusButton(FocusIcons.close, stringResource(R.string.tag_filter_clear), muted = true) { onPick(null) }
        }
        if (active != null) {
            val n = counts(active)
            Text(pluralStringResource(R.plurals.tag_showing, n, n, active.name, total), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
        }
    }
}

@Composable
private fun TagChip(text: String, dot: Color?, on: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = controlShape(12)
    val fill = if (on) dot ?: palette.accent.toComposeColor() else palette.surface.toComposeColor()
    val fg = when { !on -> palette.text.toComposeColor(); dot != null -> inkOver(dot); else -> palette.onAccent.toComposeColor() }
    Row(
        Modifier.heightIn(min = 44.dp).padding(vertical = 4.dp).clip(shape).background(fill)
            .border(1.dp, if (on) fill else palette.border.toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (on) Icon(FocusIcons.check, null, tint = fg, modifier = Modifier.size(15.dp))
        else if (dot != null) Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        Text(text, color = fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A note's tags in one line: each its dot and name on a wash of its colour, the ones that do not fit as a count. */
@Composable
internal fun TagPills(tags: List<Tag>, modifier: Modifier = Modifier, max: Int = 2) {
    if (tags.isEmpty()) return
    val palette = LocalPalette.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        tags.take(max).forEach { t ->
            val c = t.color.toComposeColor()
            Row(
                Modifier.weight(1f, fill = false).clip(RoundedCornerShape(7.dp)).background(c.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(c))
                Text(t.name, color = palette.text.toComposeColor(), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (tags.size > max) Text("+${tags.size - max}", color = palette.textDim.toComposeColor(), fontSize = 11.sp)
    }
}

/** The tags as a menu's rows, those on every picked note ticked; [onNew] makes one more. */
@Composable
internal fun TagPickMenu(expanded: Boolean, onDismiss: () -> Unit, tags: List<Tag>, isOn: (Tag) -> Boolean, onToggle: (Tag, Boolean) -> Unit, onNew: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        tags.forEach { t ->
            val on = isOn(t)
            ChoiceMenuItem(on, onClick = { onToggle(t, !on) }, trailingIcon = if (on) ({ Icon(FocusIcons.check, null, tint = it, modifier = Modifier.size(18.dp)) }) else null) { fg ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TagBadge(t)
                    Text(t.name, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (tags.isNotEmpty()) MenuDivider()
        MenuItem(stringResource(R.string.tag_new), FocusIcons.plus, onClick = { onDismiss(); onNew() })
    }
}

/** Makes a tag, or edits [initial]: its name, one of seven colours and one of six drawings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagDialog(initial: Tag?, book: TagBook, onDismiss: () -> Unit, onConfirm: (Tag) -> Unit) {
    val palette = LocalPalette.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var color by remember { mutableStateOf(initial?.color ?: TagBook.COLORS[book.tags.size % TagBook.COLORS.size]) }
    var icon by remember { mutableStateOf(initial?.icon ?: TagIcon.TAG) }
    val taken = book.isTaken(name, exceptId = initial?.id)
    val ready = name.isNotBlank() && !taken
    fun confirm() { if (ready) onConfirm(Tag(initial?.id ?: java.util.UUID.randomUUID().toString(), name.trim(), color, icon)) }
    SheetDialog(
        title = stringResource(if (initial == null) R.string.tag_new else R.string.tag_edit),
        onDismiss = onDismiss,
        foot = { ConfirmButtons(stringResource(if (initial == null) R.string.create else R.string.save), onDismiss, enabled = ready, onConfirm = ::confirm) },
    ) {
        DialogField(
            name, { name = it.take(MAX_NAME) }, label = stringResource(R.string.tag_name), error = if (taken) stringResource(R.string.tag_taken) else null,
            autoFocus = initial == null, onDone = ::confirm, onEscape = onDismiss,
        )
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(stringResource(R.string.tag_color), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
            FlowRow {
                TagBook.COLORS.forEachIndexed { i, c ->
                    val fill = c.toComposeColor()
                    val label = stringResource(R.string.tag_color_n, i + 1, TagBook.COLORS.size)
                    TagChoice(label, c == color, { color = c }) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                            if (c == color) Icon(FocusIcons.check, null, tint = inkOver(fill), modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
            Text(stringResource(R.string.tag_icon), color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            FlowRow {
                TagIcon.entries.forEach { i ->
                    TagChoice(stringResource(tagIconLabel(i)), i == icon, { icon = i }) {
                        val on = i == icon
                        Icon(tagIcon(i), null, tint = (if (on) palette.accent else palette.text).toComposeColor(), modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        if (name.isNotBlank()) {
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagBadge(Tag("", name, color, icon))
                Text(name.trim(), color = palette.text.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private const val MAX_NAME = 40

/** One of a set to pick from: a 48dp target round [content], outlined when it is the one. */
@Composable
private fun TagChoice(label: String, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    val shape = controlShape(12)
    Box(
        Modifier.size(48.dp).clip(shape)
            .then(if (on) Modifier.border(2.dp, palette.accent.toComposeColor(), shape) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on; contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}
