package com.atlasnotes.dual

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.atlasnotes.platform.PdfExports
import com.atlasnotes.ui.InfiniteEditor

/**
 * The library's Dual action, waiting for its board to open (S8).
 *
 * A session needs a live [InfiniteEditor], so the library cannot start one: it opens the board
 * through its usual open path and leaves this request behind. When that board's editor is up,
 * [DualRequestHost] hands the request to it, and its [DualButton] opens the dialog. Nothing is
 * started: the owner confirms the selected board in the dialog. In memory only, and it goes stale quickly.
 */
internal object DualRequest {
    private const val STALE_MS = 30_000L

    private var key: String? = null
    private var at = 0L

    /** Bumped on each [ask], so a board that is already open still picks the request up. */
    var asked by mutableIntStateOf(0)
        private set

    /** The board editor the dialog should open on; read by [DualButton]. */
    var armed by mutableStateOf<InfiniteEditor?>(null)
        private set

    /** Dual is a trial of the debug package: the debuggable build and the fast one share it, and so does the lab copy; release has none. */
    fun available(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 || context.packageName.endsWith(".debug") || context.packageName.endsWith(".lab")

    /** The library is about to open the board at [uri] for Dual. */
    fun ask(uri: String) {
        key = PdfExports.keyOf(uri)
        at = System.currentTimeMillis()
        armed = null
        asked++
    }

    fun offer(editor: InfiniteEditor, uri: String?) {
        val wanted = key ?: return
        if (System.currentTimeMillis() - at > STALE_MS) { key = null; return }
        if (uri == null || PdfExports.keyOf(uri) != wanted) return
        key = null
        armed = editor
    }

    /** True once, for the editor the request was handed to. */
    fun take(editor: InfiniteEditor): Boolean {
        if (armed !== editor) return false
        armed = null
        return true
    }
}

/** Placed beside an open board: gives it a pending library Dual request for its [uri]. */
@Composable
internal fun DualRequestHost(editor: InfiniteEditor, uri: String?) {
    LaunchedEffect(editor, uri, DualRequest.asked) { DualRequest.offer(editor, uri) }
}
