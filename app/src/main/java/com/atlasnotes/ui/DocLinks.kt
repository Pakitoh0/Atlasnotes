package com.atlasnotes.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.atlasnotes.R
import com.atlasnotes.canvas.CanvasState
import com.atlasnotes.core.infinite.Waypoint
import com.atlasnotes.core.links.LinkBook
import com.atlasnotes.core.model.FixedId
import com.atlasnotes.core.model.ItemLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Links between documents: which document each leads to, following one and coming back. The targets' addresses live in the
 * top folder's sidecar as the tags do; [read] throws when they are there but cannot be read, and then a change is given up.
 */
internal class DocLinks(
    private val editor: Editor,
    private val scope: CoroutineScope,
    private val read: () -> JSONObject?,
    private val write: (JSONObject) -> Boolean,
) {
    var book by mutableStateOf(LinkBook.EMPTY)
        private set

    /** The selection being given a link, while the picker is open. */
    var picking by mutableStateOf<SelectionMenuHost?>(null)

    /** Whether the links that lead to the open document are on show. */
    var showingBacklinks by mutableStateOf(false)

    fun load() {
        synchronized(LOCK) { book = runCatching { LinkBook.fromJson(read()) }.getOrDefault(LinkBook.EMPTY) }
    }

    /** Makes [change] to the targets as they are on disk now; false when it was not kept. IO. */
    fun edit(change: (LinkBook) -> LinkBook): Boolean = synchronized(LOCK) {
        runCatching {
            val was = LinkBook.fromJson(read())
            val now = change(was)
            (now == was || write(now.toJson())).also { if (it) book = now }
        }.onFailure { android.util.Log.w("atlasnotes.save", "links not written", it) }.getOrDefault(false)
    }

    /** Links [host]'s selection to [target] in the document at [uri]. */
    fun link(host: SelectionMenuHost, uri: String, target: ItemLink) {
        picking = null
        if (editor.shownUri?.let { editor.isSameDocument(it, uri) } == true) return host.linkSelection(target.copy(id = FixedId.next(), doc = null))
        val path = editor.libraryPath(uri) ?: return
        scope.launch {
            val saved = withContext(Dispatchers.IO) { edit { it.naming(path, FixedId.write(FixedId.next())) } }
            val id = book.idOf(path)
            if (!saved || id == null) editor.message = editor.text(R.string.err_save_links)
            else host.linkSelection(target.copy(id = FixedId.next(), doc = id))
        }
    }

    /** Where [link] leads, in words: the document, then the page or point. Null when its document is gone. */
    fun nameOf(link: ItemLink): String? {
        val doc = link.doc?.let { id ->
            val path = book.pathOf(id)?.takeUnless { it.startsWith(".") } ?: return null
            path.split('/').takeLast(2).let { it.dropLast(1) + com.atlasnotes.core.util.DocumentKind.stripSuffix(it.last()) }.joinToString(" · ")
        }
        // shortcut: the page number is the one it had when linked, wrong once pages before it come or go; read it from the index if that ever confuses.
        val page = if (link.doc == null) link.pageIn(editor.pagesSnapshot()) else link.index.takeIf { it >= 0 }
        val spot = if (link.at != null) link.label.ifEmpty { null } else page?.let { editor.text(R.string.link_page, it + 1) }
        return listOfNotNull(doc, spot).joinToString(" · ").ifEmpty { link.label.ifEmpty { null } }
    }

    fun follow(link: ItemLink) {
        val id = link.doc ?: return go(editor.shownUri, link)
        scope.launch {
            withContext(Dispatchers.IO) { load() }
            val path = book.pathOf(id)
            when {
                path == null -> editor.message = editor.text(R.string.link_lost)
                path.startsWith(".") -> editor.message = editor.text(R.string.link_in_trash)
                else -> go(editor.libraryUri(path), link)
            }
        }
    }

    /** Shows [target] of the document at [uri], the one open when null, keeping the way back. */
    fun go(uri: String?, target: ItemLink) {
        val from = editor.shownUri
        val stay = uri == null || from != null && editor.isSameDocument(from, uri)
        if (from != null) trail += Stop(from, if (editor.canvasOpen) null else editor.state.snapshotView(), if (editor.canvasOpen) editor.infinite.viewport.toWaypoint() else null, uri ?: from)
        if (trail.size > MAX_TRAIL) trail.removeAt(0)
        if (stay) scope.launch { show(editor, target) } else open(uri!!, Arrival(uri) { show(it, target) })
    }

    /** Where Back leads from the document on screen, or null when no link led here. */
    val back: Stop? get() = trail.lastOrNull()?.takeIf { s -> editor.shownUri?.let { editor.isSameDocument(it, s.to) } == true }

    fun goBack() {
        val stop = back ?: return
        trail.removeAt(trail.lastIndex)
        val restore: suspend (Editor) -> Unit = { e ->
            if (stop.board != null) settled(e) { e.infinite.jumpTo(stop.board) }
            else if (stop.note != null) settled(e) { e.state.restoreView(stop.note); e.linkViewMoved() }
        }
        if (editor.isSameDocument(stop.uri, stop.to)) scope.launch { restore(editor) } else open(stop.uri, Arrival(stop.uri, restore))
    }

    /** Shows [target] once the document at [uri] is opened by [openFile], as from the library, which leaves no way back. */
    fun showOnOpening(uri: String, target: ItemLink, openFile: (String) -> Unit) {
        arrival = Arrival(uri) { show(it, target) }
        openFile(uri)
    }

    private fun open(uri: String, then: Arrival) {
        val shownBy = editor.paneShowing(uri)
        if (shownBy != null) {
            scope.launch { then.show(shownBy) }
            editor.openInPane?.invoke(uri)
            return
        }
        arrival = then
        editor.openInPane?.invoke(uri)
    }

    /** [editor] has just put a document on screen: the place a link asked for is shown once it is laid out. */
    fun onShown() {
        val due = arrival ?: return
        arrival = null
        if (editor.shownUri?.let { editor.isSameDocument(it, due.uri) } == true) scope.launch { due.show(editor) }
    }

    private suspend fun show(e: Editor, target: ItemLink) {
        if (e.canvasOpen) {
            val at = target.at ?: return
            settled(e) { e.infinite.jumpTo(Waypoint("", at.x, at.y, target.zoom ?: e.infinite.viewport.zoom)) }
            return
        }
        if (target.page == FixedId.NONE && target.index < 0) return
        val page = target.pageIn(e.pagesSnapshot())
        if (page == null) e.message = e.text(R.string.link_page_lost) else settled(e) { e.goToPage(page) }
    }

    /** Runs [move] once [e]'s view has its size and its own first view, which would otherwise replace it. */
    private suspend fun settled(e: Editor, move: () -> Unit) {
        repeat(SETTLE_TRIES) {
            val ready = if (e.canvasOpen) e.infinite.viewport.widthPx > 0 else e.state.viewportW > 0 && e.state.didInitialFit
            if (ready) return move()
            delay(16)
        }
    }

    /** A place a link was followed from: [note]'s view or [board]'s, and the document it led [to]. */
    class Stop(val uri: String, val note: CanvasState.ViewSnapshot?, val board: Waypoint?, val to: String)

    private class Arrival(val uri: String, val show: suspend (Editor) -> Unit)

    private companion object {
        const val MAX_TRAIL = 50
        const val SETTLE_TRIES = 200
        val LOCK = Any()

        // One for the window: a link can open its document in the other pane.
        val trail = mutableStateListOf<Stop>()
        var arrival: Arrival? = null
    }
}
