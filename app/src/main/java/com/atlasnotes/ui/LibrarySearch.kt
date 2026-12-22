package com.atlasnotes.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atlasnotes.R
import com.atlasnotes.core.model.FixedId
import com.atlasnotes.core.model.ItemLink
import com.atlasnotes.core.search.LibraryHit
import com.atlasnotes.core.search.LibrarySearch
import com.atlasnotes.core.search.PieceKind
import com.atlasnotes.core.search.SearchQuery
import com.atlasnotes.core.search.SearchText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What a library search can be narrowed to. */
internal enum class SearchKind(val label: Int, val heading: Int) {
    NAMES(R.string.search_names, R.string.search_names),
    TEXT(R.string.search_text, R.string.search_in_notes),
    PDF(R.string.kind_pdf_note, R.string.kind_pdf_note),
    FORMULAS(R.string.search_formulas, R.string.search_in_formulas),
    TAGS(R.string.tags, R.string.tags),
}

/** A place in [doc] that matches. */
internal class PlaceHit(val doc: Indexed, val hit: LibraryHit)

/** All that matches a search: documents by their name and by their tags, and places in them by kind. */
internal class Found(val names: List<BrowseEntry>, val tagged: List<BrowseEntry>, val places: Map<SearchKind, List<PlaceHit>>, val left: Int) {
    fun count(kind: SearchKind): Int = when (kind) {
        SearchKind.NAMES -> names.size
        SearchKind.TAGS -> tagged.size
        else -> places[kind].orEmpty().size
    }

    val total: Int get() = SearchKind.entries.sumOf { count(it) }
}

/** Looks [query] up in the whole library, reading what is new in it first; null until there is something to show. [stamp] changes as the library does. */
@Composable
internal fun rememberLibrarySearch(editor: Editor, root: String, query: String, stamp: Any): Found? {
    val on = query.isNotBlank()
    val scan by produceState<LibraryScan?>(null, root, on, stamp) {
        if (on) editor.index.scan(root).collect { value = it } else value = null
    }
    val tags by rememberUpdatedState(editor.tags.book)
    val found by produceState<Found?>(null, scan, query, tags) {
        val s = scan
        if (s == null || !on) { value = null; return@produceState }
        // Typing goes on: wait for a pause before going through every note.
        delay(TYPING_PAUSE_MS)
        value = withContext(Dispatchers.Default) { find(editor, s, SearchQuery(query.trim()), tags) }
    }
    return found
}

private const val TYPING_PAUSE_MS = 150L

private fun find(editor: Editor, scan: LibraryScan, query: SearchQuery, tags: com.atlasnotes.core.tags.TagBook): Found {
    fun matches(s: String) = SearchText.of(s).find(query).isNotEmpty()
    val docs = scan.docs.sortedByDescending { it.entry.modified }
    val tagIds = tags.tags.filter { matches(it.name) }.map { it.id }
    val places = docs.flatMap { d -> d.contents?.let { c -> LibrarySearch.find(c, query).map { PlaceHit(d, it) } }.orEmpty() }.groupBy {
        when (it.hit.piece.kind) {
            PieceKind.TITLE, PieceKind.TEXT -> SearchKind.TEXT
            PieceKind.PDF -> SearchKind.PDF
            PieceKind.FORMULA -> SearchKind.FORMULAS
        }
    }
    return Found(
        docs.filter { matches(it.name) }.map { it.entry },
        docs.filter { d -> tagIds.any { tags.has(editor.libraryPath(d.entry.documentUri), it) } }.map { it.entry },
        places, scan.left,
    )
}

/** The kinds a search found something of, with how many. */
@Composable
internal fun SearchKinds(found: Found, picked: SearchKind?, onPick: (SearchKind?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FocusButton(null, "${stringResource(R.string.search_everything)} · ${found.total}", outlined = true, active = picked == null) { onPick(null) }
        for (k in SearchKind.entries) {
            FocusButton(null, "${stringResource(k.label)} · ${found.count(k)}", outlined = true, active = picked == k) { onPick(if (picked == k) null else k) }
        }
    }
}

@Composable
internal fun PlaceHitRow(editor: Editor, h: PlaceHit, onOpen: (String, ItemLink) -> Unit) {
    val piece = h.hit.piece
    val board = h.doc.contents?.board == true
    val place = if (board) h.doc.place else "${h.doc.place} · ${stringResource(R.string.link_page, piece.page + 1)}"
    val line = remember(h) { marked(h.hit) }
    PlaceRow(editor, h.doc, place, line, note = ago(h.doc.entry.modified)) {
        val pageId = h.doc.contents?.pageIds?.getOrNull(piece.page) ?: FixedId.NONE
        onOpen(h.doc.entry.documentUri, ItemLink(FixedId.NONE, null, pageId, if (board) -1 else piece.page, piece.at))
    }
}

/** The match in bold on yellow, dark on it in either theme. */
private fun marked(hit: LibraryHit): AnnotatedString = buildAnnotatedString {
    val s = hit.snippet
    append(s.text)
    if (s.matchEnd > s.matchStart) addStyle(SpanStyle(color = Color(0xFF1C1C1E), background = Color(0xFFFFE58A), fontWeight = FontWeight.Bold), s.matchStart, s.matchEnd)
}

/** How many places of a kind are listed among the others, and on their own. */
internal const val SHOWN_TOGETHER = 5
internal const val SHOWN_ALONE = 200
