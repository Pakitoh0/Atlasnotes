package com.atlasnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.FixedId
import com.atlasnotes.core.model.ItemLink
import com.atlasnotes.core.search.SearchQuery
import com.atlasnotes.core.search.SearchText
import com.atlasnotes.settings.ThumbShape
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.theme.panelShape
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Links on screen: each one's ink underlined, with a chip saying where it leads that follows it. Under the bars. */
@Composable
internal fun LinkOverlay(editor: Editor) {
    LaunchedEffect(editor, editor.shownUri) { withContext(Dispatchers.IO) { editor.links.load() } }
    val spots = linkSpots(editor)
    if (spots.isEmpty()) return
    val palette = LocalPalette.current
    val ink = palette.accent.toComposeColor()
    val dim = palette.textDim.toComposeColor()
    val density = LocalDensity.current
    // Read here so a renamed target renames its chips.
    val names = remember(spots.map { it.link }, editor.links.book, editor.contentVersion) { spots.associate { it.link to editor.links.nameOf(it.link) } }
    // Kept while only the place changes: panning asks nothing about what is around a chip.
    val sides = remember(editor.shownUri, names, spots[0].scale, if (editor.canvasOpen) editor.infinite.itemsTick else editor.contentVersion) { HashMap<ItemLink, ChipSide>() }
    Box(
        Modifier.fillMaxSize().drawBehind {
            val w = 2.dp.toPx()
            for ((link, r) in spots) {
                val y = r.bottom.toFloat() + 3.dp.toPx()
                drawLine(if (names[link] != null) ink else dim, Offset(r.left.toFloat(), y), Offset(r.right.toFloat(), y), w, StrokeCap.Round)
            }
        },
    ) {
        for (spot in spots) {
            val (link, r) = spot
            // Zoomed far out the chips would hide what they belong to: the underline alone marks it.
            if (r.w < with(density) { 28.dp.toPx() }) continue
            val name = names[link]
            val label = name ?: stringResource(R.string.link_broken)
            val at = with(density) {
                fun placed(side: ChipSide) = side.of(r, minOf(240f, 46f + 7.5f * label.length).dp.toPx().toDouble(), 28.dp.toPx().toDouble(), 6.dp.toPx().toDouble())
                placed(sides.getOrPut(link) { ChipSide.entries.firstOrNull { !spot.taken(placed(it)) } ?: ChipSide.RIGHT })
            }
            Box(
                Modifier
                    .offset { IntOffset(at.left.roundToInt(), (at.centerY - 22.dp.toPx()).roundToInt()) }
                    .height(44.dp)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.link_follow)) { editor.links.follow(link) },
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    Modifier.widthIn(max = 240.dp).heightIn(min = 28.dp).clip(CircleShape)
                        .background(palette.surface.toComposeColor()).border(1.dp, (if (name != null) palette.accent else palette.border).toComposeColor(), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(if (name != null) FocusIcons.link else AtlasNotesIcons.unlink, null, tint = if (name != null) ink else dim, modifier = Modifier.size(14.dp))
                    Text(label, color = if (name != null) palette.accentText.toComposeColor() else dim, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Where a link's chip goes: the first of these that covers nothing else. */
internal enum class ChipSide {
    RIGHT, BELOW, ABOVE;

    /** The place of a [w] by [h] chip at this side of [box], [gap] from it. */
    fun of(box: Rect, w: Double, h: Double, gap: Double): Rect = when (this) {
        RIGHT -> Rect(box.right + gap, box.centerY - h / 2, w, h)
        BELOW -> Rect(box.left, box.bottom + 2 * gap, w, h) // clear of the underline
        ABOVE -> Rect(box.left, box.top - gap - h, w, h)
    }
}

/** A link in view: the [box] its items fill in view pixels, at [scale], and whether something else is in a part of the view. */
private data class LinkSpot(val link: ItemLink, val box: Rect, val scale: Double, val taken: (Rect) -> Boolean)

/**
 * The links in view and the box their items fill, in view pixels; one whose items are selected waits until they are let go.
 * A document without links never looks at the view, so panning it costs nothing here.
 */
@Composable
private fun linkSpots(editor: Editor): List<LinkSpot> {
    if (editor.canvasOpen) {
        val canvas = editor.infinite
        val linked = remember(canvas.document, canvas.itemsTick) { canvas.document.items.filter { it.link != null } }
        if (linked.isEmpty()) return emptyList()
        canvas.overlayTick
        canvas.selectionMenuRect
        val v = canvas.viewport
        val view = v.visibleContentRect()
        val held = canvas.selectedNow()
        return ItemLink.groups(linked.filter { it !in held }).map { (l, items) -> l to boxOf(items) }.filter { it.second.intersects(view) }.map { (l, box) ->
            LinkSpot(l, v.contentToViewport(box), v.zoom) { r ->
                val part = v.viewportToContent(r)
                canvas.document.index.query(part).any { it.link != l && it.bounds().intersects(part) }
            }
        }
    }
    val state = editor.state
    val linked = remember(state.document, editor.contentVersion) {
        state.document.pages.mapIndexedNotNull { i, p -> p.items.filter { it.link != null }.takeIf { it.isNotEmpty() }?.let { i to it } }
    }
    if (linked.isEmpty()) return emptyList()
    editor.overlayTick
    // Letting the selection go moves nothing, but its links come back.
    editor.selectionMenuRect
    val view = state.visibleContentRect()
    val held = editor.controller.selectedItems().toSet()
    return linked.filter { (i, _) -> state.pageRects.getOrNull(i)?.intersects(view) == true }.flatMap { (i, all) ->
        ItemLink.groups(all.filter { it !in held }).map { (l, items) ->
            val c = state.fromPageSpaceRect(i, boxOf(items))
            LinkSpot(l, Rect.fromPoints(state.contentToViewport(c.topLeft), state.contentToViewport(Pt(c.right, c.bottom))), state.zoom) { r ->
                val part = state.toPageSpaceRect(i, Rect.fromPoints(state.viewportToContent(r.topLeft), state.viewportToContent(Pt(r.right, r.bottom))))
                state.document.pages[i].items.any { it.link != l && it.bounds().intersects(part) }
            }
        }
    }
}

private fun boxOf(items: List<CanvasItem>): Rect = items.map { it.bounds() }.reduce { a, b -> a.union(b) }

/** What floats at the foot of the pane, one over the other. */
@Composable
internal fun BottomPills(editor: Editor, host: ToolPopupHost, modifier: Modifier) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TapeReviewPill(host, Modifier)
        LinkBackPill(editor, Modifier)
    }

/** The pill that goes back to where a link was followed from, for as long as the document it led to is on screen. */
@Composable
internal fun LinkBackPill(editor: Editor, modifier: Modifier) {
    if (editor.links.back == null) return
    val palette = LocalPalette.current
    Row(
        modifier.padding(LocalToolbarCover.current).padding(bottom = 20.dp)
            .heightIn(min = 48.dp).clip(CircleShape).background(palette.text.toComposeColor())
            .clickable(role = Role.Button) { editor.links.goBack() }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(FocusIcons.back, null, tint = palette.bg.toComposeColor(), modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.link_back), color = palette.bg.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The dialogs links have, over the pane. */
@Composable
internal fun LinkDialogs(editor: Editor) {
    editor.links.picking?.let { host -> LinkPicker(editor, { editor.links.picking = null }) { t -> editor.links.link(host, t.doc.entry.documentUri, t.link) } }
    if (editor.links.showingBacklinks) Backlinks(editor) { editor.links.showingBacklinks = false }
}

/** A place a link can lead to: [title] is what is there, when that is known. */
private class LinkTarget(val doc: Indexed, val link: ItemLink, val place: String, val title: String?)

private enum class LinkTab(val label: Int, val empty: Int) {
    NOTE(R.string.link_tab_note, R.string.link_none_found),
    PAGE(R.string.link_tab_page, R.string.link_none_found),
    POINT(R.string.link_tab_point, R.string.link_no_points),
    PDF(R.string.link_tab_pdf, R.string.link_none_found),
}

@Composable
private fun rememberScan(editor: Editor): LibraryScan? {
    val scan by produceState<LibraryScan?>(null, editor) {
        val root = editor.browseRoot
        if (root == null) value = LibraryScan(emptyList(), 0) else editor.index.scan(root).collect { value = it }
    }
    return scan
}

@Composable
private fun LinkPicker(editor: Editor, onDismiss: () -> Unit, onLink: (LinkTarget) -> Unit) {
    val palette = LocalPalette.current
    val scan = rememberScan(editor)
    var tab by remember { mutableStateOf(LinkTab.NOTE) }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<LinkTarget?>(null) }
    val pageWord = stringResource(R.string.link_page)
    val found by produceState<List<LinkTarget>?>(null, scan, tab, query) {
        value = scan?.let { s -> withContext(Dispatchers.Default) { targets(s.docs, tab, query, editor.shownUri) { pageWord.format(it) } } }
    }
    LaunchedEffect(tab, query) { picked = null }
    SheetDialog(
        title = stringResource(R.string.link_create),
        onDismiss = onDismiss,
        width = 420.dp,
        text = stringResource(R.string.link_create_body),
        foot = { ConfirmButtons(stringResource(R.string.link_do), onDismiss, enabled = picked != null) { picked?.let(onLink) } },
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LinkTab.entries.forEach { t -> PanelChip(stringResource(t.label), selected = t == tab) { tab = t } }
        }
        DialogField(query, { query = it }, placeholder = stringResource(R.string.link_search))
        val list = found
        when {
            list == null -> Text(stringResource(R.string.loading), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
            list.isEmpty() && scan?.left == 0 -> Text(stringResource(tab.empty), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(list) { t ->
                    PlaceRow(editor, t.doc, t.place, t.title?.let(::AnnotatedString), selected = t === picked) { picked = t }
                }
            }
        }
        if (scan != null && scan.left > 0) Text(stringResource(R.string.library_reading, scan.left), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    }
}

private const val MAX_TARGETS = 300

/** What [tab] offers of [docs] for [query], the documents last changed first. */
private fun targets(docs: List<Indexed>, tab: LinkTab, query: String, open: String?, pageName: (Int) -> String): List<LinkTarget> {
    val q = SearchQuery(query)
    fun keeps(vararg s: String?) = q.isEmpty || SearchText.of(s.filterNotNull().joinToString(" ")).find(q).isNotEmpty()
    val order = docs.sortedByDescending { it.entry.modified }.asSequence()
    val none = ItemLink(FixedId.NONE, null)
    return when (tab) {
        // The open note as a whole leads nowhere from inside itself; its pages do.
        LinkTab.NOTE -> order.filter { it.entry.documentUri != open && keeps(it.place) }.map { LinkTarget(it, none, it.place, null) }
        LinkTab.POINT -> order.flatMap { d ->
            d.contents?.points.orEmpty().asSequence().filter { keeps(d.place, it.name) }
                .map { LinkTarget(d, none.copy(at = Pt(it.cx, it.cy), zoom = it.zoom, label = it.name), d.place, it.name) }
        }
        LinkTab.PAGE, LinkTab.PDF -> order.flatMap { d ->
            val c = d.contents
            if (c == null || c.board) emptySequence()
            else c.pageIds.indices.asSequence().filter { (c.pdfPages[it] >= 0) == (tab == LinkTab.PDF) }.mapNotNull { i ->
                val title = c.titleOf(i)
                val place = "${d.place} · ${pageName(i + 1)}"
                if (keeps(place, title)) LinkTarget(d, none.copy(page = c.pageIds[i], index = i, label = title.orEmpty()), place, title) else null
            }
        }
    }.take(MAX_TARGETS).toList()
}

/** A place in the library: its document's picture, where it is and [title], what is there. */
@Composable
internal fun PlaceRow(editor: Editor, doc: Indexed, place: String, title: AnnotatedString?, selected: Boolean = false, note: String? = null, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = panelShape(12)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .background((if (selected) palette.selectionBackground else palette.surface).toComposeColor())
            .border(if (selected) 2.dp else 1.dp, (if (selected) palette.accent else palette.border).toComposeColor(), shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val ink = (if (selected) palette.selectionForeground else palette.text).toComposeColor()
        val dim = if (selected) ink else palette.textDim.toComposeColor()
        EntryThumb(editor, doc.entry, ThumbShape.TOP, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(place, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!title.isNullOrBlank()) Text(title, color = dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (note != null) Text(note, color = dim, fontSize = 12.sp, maxLines = 1)
    }
}

internal fun ago(modified: Long): String? = modified.takeIf { it > 0 }?.let {
    android.text.format.DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
}

/** The places in the library whose links lead to the open document. */
@Composable
private fun Backlinks(editor: Editor, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val scan = rememberScan(editor)
    val id = remember(editor.links.book, editor.shownUri) { editor.shownUri?.let(editor::libraryPath)?.let(editor.links.book::idOf) }
    val found = remember(scan, id) { scan?.docs?.flatMap { d -> d.contents?.links.orEmpty().filter { id != null && it.link.doc == id }.map { d to it } } }
    SheetDialog(
        title = if (found.isNullOrEmpty()) stringResource(R.string.link_backlinks) else stringResource(R.string.link_backlinks_count, found.size),
        onDismiss = onDismiss,
        foot = { DialogButtons { DialogButton(stringResource(R.string.tab_close), onClick = onDismiss) } },
    ) {
        when {
            found == null -> Text(stringResource(R.string.loading), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
            found.isEmpty() && scan?.left == 0 -> Text(stringResource(R.string.link_no_backlinks), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(found) { (d, s) ->
                    val board = d.contents?.board == true
                    PlaceRow(editor, d, if (board) d.place else "${d.place} · ${stringResource(R.string.link_page, s.page + 1)}", if (board) null else d.contents?.titleOf(s.page)?.let(::AnnotatedString), note = ago(d.entry.modified)) {
                        onDismiss()
                        editor.links.go(d.entry.documentUri, ItemLink(FixedId.NONE, null, d.contents?.pageIds?.getOrNull(s.page) ?: FixedId.NONE, if (board) -1 else s.page, if (board) s.at else null))
                    }
                }
            }
        }
        if (scan != null && scan.left > 0) Text(stringResource(R.string.library_reading, scan.left), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    }
}

@Composable
internal fun BacklinksRow(onClick: () -> Unit) =
    NavRow(stringResource(R.string.link_backlinks), stringResource(R.string.link_backlinks_sub), onClick) {
        Icon(FocusIcons.link, null, tint = LocalPalette.current.accent.toComposeColor(), modifier = Modifier.size(22.dp))
    }
