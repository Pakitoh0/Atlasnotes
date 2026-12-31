package com.atlasnotes.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.atlasnotes.core.model.PagePattern
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.atlasnotes.core.model.Rgba
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.atlasnotes.R
import com.atlasnotes.core.tags.Tag
import com.atlasnotes.core.util.DocumentKind
import com.atlasnotes.settings.ExplorerSortKey
import com.atlasnotes.ui.icons.FocusIcons
import com.atlasnotes.ui.icons.AtlasNotesIcons
import com.atlasnotes.ui.theme.titleWeight
import com.atlasnotes.ui.theme.LocalTitleFont
import com.atlasnotes.ui.theme.panelShape
import com.atlasnotes.ui.theme.controlShape
import com.atlasnotes.ui.theme.LocalPalette
import com.atlasnotes.ui.theme.edge
import com.atlasnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The Home library of the AtlasNotes Focus design (AtlasNotes-UI-Focus/index.html, `library()`): a top bar with
 * Settings and New board, a sidebar of views and folders, and the library itself — folders as cards, then the
 * boards of the view as cards. Every file kind the app keeps (notes, canvases, PDFs) shows as a board; what the
 * prototype lacks and the app has (subfolders, Trash, notes, PDF import, rename, share) sits in the same style.
 */

/** What the library lists: every file, those opened lately, the favourites (pinned notes), or one folder's. */
private sealed interface LibraryView {
    data object All : LibraryView
    data object Recent : LibraryView
    data object Favorites : LibraryView
    data class Folder(val entry: BrowseEntry, val docId: String) : LibraryView
}

/** The mark's tile: the accent of the theme in use. */
@Composable
internal fun markColor(): Color = LocalPalette.current.accent.toComposeColor()

@Composable
internal fun markInk(): Color = LocalPalette.current.onAccent.toComposeColor()

private val TOP_BAR_HEIGHT = 68.dp
private val SIDEBAR_WIDTH = 220.dp
private const val COMPACT_WIDTH_DP = 600

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FocusLibrary(
    editor: Editor,
    root: String,
    calls: ExplorerCalls,
    link: ExplorerLink,
    onOpenSettings: () -> Unit,
    onOpenTrash: () -> Unit,
    onExitApp: () -> Unit,
) {
    val palette = LocalPalette.current
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val compact = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } < COMPACT_WIDTH_DP.dp
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    val rootDocId = remember(root) { editor.browseRootDocId(root) }

    // The folders walked into, outermost first; empty outside a folder.
    var view by remember(root) { mutableStateOf<LibraryView>(LibraryView.All) }
    val folderStack = remember(root) { mutableStateListOf<LibraryView.Folder>() }
    var query by remember(root) { mutableStateOf("") }
    var refresh by remember(root) { mutableIntStateOf(0) }
    var expanded by remember(root) { mutableStateOf(emptySet<String>()) }
    val currentDocId = (view as? LibraryView.Folder)?.docId ?: rootDocId

    fun show(v: LibraryView) { view = v; query = ""; if (v !is LibraryView.Folder) folderStack.clear() }
    fun enter(folder: BrowseEntry, fromParent: Boolean) {
        val f = LibraryView.Folder(folder, editor.browseDocId(folder.documentUri))
        if (!fromParent) folderStack.clear()
        // The sidebar opens the parent's branch, so the folder walked into is highlighted there.
        (view as? LibraryView.Folder)?.takeIf { fromParent }?.let { expanded = expanded + it.entry.documentUri }
        folderStack.add(f)
        view = f; query = ""
    }

    // A pick from elsewhere (a tab's Show in folder, the explorer link) lands here.
    LaunchedEffect(link.nav) {
        val nav = link.nav ?: return@LaunchedEffect
        when {
            nav.recent -> show(LibraryView.Recent)
            nav.folderUri == null -> show(LibraryView.All)
            else -> {
                val chain = withContext(Dispatchers.IO) { editor.folderChain(root, nav.folderUri) }
                if (chain != null) {
                    folderStack.clear()
                    chain.forEach { (docId, name) ->
                        val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(android.net.Uri.parse(root), docId).toString()
                        folderStack.add(LibraryView.Folder(BrowseEntry(name, uri, isDir = true), docId))
                    }
                    view = folderStack.lastOrNull() ?: LibraryView.All
                }
            }
        }
        link.onNavHandled()
    }
    LaunchedEffect(refresh) { if (refresh > 0) link.onRefresh() }

    // Back peels one folder at a time, then returns to All, then leaves the app as Home always has.
    BackHandler {
        when {
            folderStack.size > 1 -> { folderStack.removeAt(folderStack.lastIndex); view = folderStack.last(); query = "" }
            view != LibraryView.All -> show(LibraryView.All)
            else -> onExitApp()
        }
    }

    val epoch = editor.tabs.homeEpoch
    val treeVersion = editor.treeVersion
    val topFolders by produceState(emptyList<BrowseEntry>(), root, refresh, epoch, treeVersion) {
        value = withContext(Dispatchers.IO) { editor.browseChildren(root, rootDocId).filter { it.isDir }.sortedBy { it.name.lowercase() } }
    }
    val folders by produceState(emptyList<BrowseEntry>(), root, currentDocId, refresh, epoch, treeVersion) {
        value = withContext(Dispatchers.IO) { editor.browseChildren(root, currentDocId).filter { it.isDir }.sortedBy { it.name.lowercase() } }
    }
    // Each view keeps its last list, so coming back to it shows its cards at once while the disk is read again;
    // dropping to "Loading" on every switch made the cards blink out and in (about 300 ms on the tablet).
    val listed = remember(root) { mutableStateMapOf<LibraryView, List<BrowseEntry>>() }
    LaunchedEffect(root, view, refresh, epoch, treeVersion, editor.notePins) {
        listed[view] = withContext(Dispatchers.IO) {
            when (val v = view) {
                LibraryView.All -> editor.filesUnder(root, rootDocId, recursive = true).files
                LibraryView.Recent -> editor.recentEntries(root).map { it.entry }
                LibraryView.Favorites -> editor.pinnedEntries(root)
                is LibraryView.Folder -> editor.browseChildren(root, v.docId).filter { !it.isDir }
            }
        }
    }
    val byName = editor.explorerView.sortKey == ExplorerSortKey.NAME
    val unsorted = listed[view]
    val boards = remember(unsorted, byName) { unsorted?.let { libraryOrder(it, byName, recent = view == LibraryView.Recent) } }
    // The tag the view is narrowed to; it stays while folders are walked, until taken off or deleted.
    var tagId by remember(root) { mutableStateOf<String?>(null) }
    val book = editor.tags.book
    val tag = book.tags.firstOrNull { it.id == tagId }
    val shown = boards?.let { list ->
        list.filter { (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)) && (tag == null || book.has(editor.libraryPath(it.documentUri), tag.id)) }
    }
    fun countIn(list: List<BrowseEntry>?): Map<String, Int> =
        list.orEmpty().flatMap { book.marks[editor.libraryPath(it.documentUri)].orEmpty() }.groupingBy { it }.eachCount()
    val tagCounts = remember(boards, book) { countIn(boards) }
    // The sidebar counts the whole library: its files once listed, until then what the tags say, Trash aside.
    val everything = listed[LibraryView.All]
    val allCounts = remember(everything, book) {
        if (everything != null) countIn(everything)
        else book.marks.filterKeys { !it.startsWith(".") }.values.flatten().groupingBy { it }.eachCount()
    }
    val searching = query.isNotBlank()
    val found = rememberLibrarySearch(editor, root, query, listOf(refresh, epoch, treeVersion))
    var searchKind by remember(root) { mutableStateOf<SearchKind?>(null) }
    LaunchedEffect(searching) { if (!searching) searchKind = null }
    // While searching the cards are the whole library's documents that match by name or tag; until it is listed, the view's own.
    val cards = when {
        !searching || found == null -> shown
        searchKind == null -> (found.names + found.tagged).distinctBy { it.documentUri }
        searchKind == SearchKind.NAMES -> found.names
        searchKind == SearchKind.TAGS -> found.tagged
        else -> emptyList()
    }?.let { list -> if (searching && tag != null) list.filter { book.has(editor.libraryPath(it.documentUri), tag.id) } else list }
    var editingTag by remember { mutableStateOf<TagEdit?>(null) }
    var deletingTag by remember { mutableStateOf<Tag?>(null) }

    // --- dialogs ---
    var creating by remember { mutableStateOf<CreateKind?>(null) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<BrowseEntry?>(null) }
    var deleting by remember { mutableStateOf<BrowseEntry?>(null) }
    val selection = remember(root) { mutableStateListOf<BrowseEntry>() }
    var moving by remember { mutableStateOf<List<BrowseEntry>?>(null) }
    var deletingMany by remember { mutableStateOf<List<BrowseEntry>?>(null) }
    // A change of view drops the picks, since they'd be out of sight.
    LaunchedEffect(view, query, tagId) { selection.clear() }
    if (selection.isNotEmpty()) BackHandler { selection.clear() }

    fun remove(e: BrowseEntry) {
        if (prefs.trashDays == 0) { deleting = e; return }
        scope.launch {
            val (trashed, failed) = withContext(Dispatchers.IO) { editor.trashEntries(root, listOf(e)) }
            refresh++
            if (trashed.isNotEmpty()) {
                editor.say(res.getString(R.string.moved_one_to_trash, label(e)), res.getString(R.string.undo) to { editor.undoTrash(root, trashed) })
            }
            if (failed.isNotEmpty()) deleting = e
        }
    }
    fun toggleFavorite(e: BrowseEntry) {
        val on = !editor.isNotePinned(e.documentUri)
        scope.launch {
            val ok = withContext(Dispatchers.IO) { editor.setNotePinned(e.documentUri, on) }
            if (!ok) editor.message = res.getString(R.string.err_pin_note)
        }
    }
    fun removeMany(items: List<BrowseEntry>) {
        if (prefs.trashDays == 0) { deletingMany = items; return }
        selection.clear()
        scope.launch {
            val (trashed, failed) = withContext(Dispatchers.IO) { editor.trashEntries(root, items) }
            refresh++
            if (trashed.isNotEmpty()) {
                val what = if (trashed.size == 1) res.getString(R.string.moved_one_to_trash, label(trashed.first().entry))
                else res.getQuantityString(R.plurals.moved_items_to_trash, trashed.size, trashed.size)
                editor.say(what, res.getString(R.string.undo) to { editor.undoTrash(root, trashed) })
            }
            if (failed.isNotEmpty()) deletingMany = failed
        }
    }
    val actions = BoardActions(
        selecting = selection.isNotEmpty(),
        isSelected = { e -> selection.any { it.documentUri == e.documentUri } },
        toggle = { e -> if (!selection.removeAll { it.documentUri == e.documentUri }) selection.add(e) },
        open = { calls.openFile(it.documentUri) },
        rename = { renaming = it },
        favorite = ::toggleFavorite,
        share = { calls.shareFile(it.documentUri) },
        saveCopy = { calls.saveCopyFile(it.documentUri) },
        exportPdf = { calls.exportFilePdf(it.documentUri) },
        remove = ::remove,
        color = { e, c -> scope.launch { withContext(Dispatchers.IO) { editor.setItemColor(root, e.parentDocId, e.name, c) }; refresh++ } },
        clearSelection = { selection.clear() },
    )

    Column(Modifier.fillMaxSize().background(palette.bg.toComposeColor())) {
        TopBar(
            onSettings = onOpenSettings,
            onNewBoard = { creating = CreateKind.BOARD },
            onNewNote = { creating = CreateKind.NOTE },
            onImportPdf = calls.importPdf,
            onRestore = calls.restoreBackup,
        )
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (!compact) {
                Sidebar(
                    editor = editor,
                    root = root,
                    view = view,
                    topFolders = topFolders,
                    expanded = expanded,
                    refresh = refresh,
                    trashCount = editor.trashCount,
                    onView = ::show,
                    onFolder = { enter(it, fromParent = false) },
                    onToggle = { uri -> expanded = if (uri in expanded) expanded - uri else expanded + uri },
                    onNewFolder = { creating = CreateKind.FOLDER },
                    onTrash = onOpenTrash,
                    folderActions = actions,
                    tags = {
                        book.tags.forEach { t ->
                            key(t.id) {
                                TagSideRow(t, allCounts[t.id] ?: 0, t.id == tagId, { editingTag = TagEdit(t) }, { deletingTag = t }) {
                                    if (t.id == tagId) tagId = null else { show(LibraryView.All); tagId = t.id }
                                }
                            }
                        }
                        SideRow(FocusIcons.plus, stringResource(R.string.tag_new), false) { editingTag = TagEdit(null) }
                    },
                )
            }
            LibraryBody(
                tag = tag,
                onTag = { tagId = it?.id },
                tagFilter = {
                    if (book.tags.isNotEmpty()) TagFilterRow(book.tags, tag, { tagCounts[it.id] ?: 0 }, boards.orEmpty().size) { tagId = it?.id }
                },
                emptyText = tag?.let { stringResource(R.string.tag_filter_none, it.name) } ?: stringResource(R.string.focus_no_boards),
                tagPicker = {
                    var picking by remember { mutableStateOf(false) }
                    val files = selection.filterNot { it.isDir }
                    val paths = files.mapNotNull { editor.libraryPath(it.documentUri) }
                    Box {
                        ExplorerIcon(FocusIcons.tag, stringResource(R.string.tags), palette.selectionForeground.toComposeColor(), enabled = files.isNotEmpty()) { picking = true }
                        TagPickMenu(
                            picking, { picking = false }, book.tags,
                            isOn = { t -> paths.isNotEmpty() && paths.all { book.has(it, t.id) } },
                            onToggle = { t, on -> scope.launch(Dispatchers.IO) { editor.editTags { it.mark(paths, t.id, on) } } },
                            onNew = { editingTag = TagEdit(null, paths) },
                        )
                    }
                },
                selection = selection,
                onMove = { moving = selection.toList() },
                onTrashSelected = { removeMany(selection.toList()) },
                onShareSelected = {
                    val uris = selection.filterNot { it.isDir }.map { it.documentUri }
                    selection.clear()
                    if (uris.size == 1) calls.shareFile(uris[0]) else calls.shareFiles(uris)
                },
                editor = editor,
                compact = compact,
                view = view,
                query = query,
                onQuery = { query = it },
                folders = if (searching) folders.filter { it.name.contains(query.trim(), ignoreCase = true) } else folders,
                boards = cards,
                found = found,
                searchKind = searchKind,
                onSearchKind = { searchKind = it },
                onPlace = { uri, target -> editor.links.showOnOpening(uri, target, calls.openFile) },
                root = root,
                onSelectAll = { selection.clear(); selection.addAll(folders); selection.addAll(cards.orEmpty()) },
                onView = ::show,
                onFolder = { enter(it, fromParent = view is LibraryView.Folder) },
                onNewFolder = { creating = CreateKind.FOLDER },
                onNewBoard = { creating = CreateKind.BOARD },
                onNewNote = { creating = CreateKind.NOTE },
                onImportPdf = calls.importPdf,
                onRestore = calls.restoreBackup,
                onBackupSelected = { calls.backup(selection.toList()) { selection.clear() } },
                actions = actions,
            )
        }
    }

    editingTag?.let { edit ->
        TagDialog(edit.tag, book, { editingTag = null }) { made ->
            editingTag = null
            scope.launch(Dispatchers.IO) { editor.editTags { it.put(made).mark(edit.paths, made.id, on = true) } }
        }
    }
    deletingTag?.let { t ->
        SheetDialog(
            title = stringResource(R.string.tag_delete_confirm),
            onDismiss = { deletingTag = null },
            text = stringResource(R.string.tag_delete_body, t.name),
            foot = {
                ConfirmButtons(stringResource(R.string.delete), { deletingTag = null }, ButtonKind.DESTROY) {
                    deletingTag = null
                    scope.launch(Dispatchers.IO) { editor.editTags { it.remove(t.id) } }
                }
            },
        )
    }

    LaunchedEffect(creating) { fieldError = null }
    when (creating) {
        CreateKind.BOARD, CreateKind.FOLDER -> {
            val isFolder = creating == CreateKind.FOLDER
            var paper by remember { mutableStateOf(editor.newCanvasBackground?.pattern ?: PagePattern.GRID) }
            NameDialog(
                title = stringResource(if (isFolder) R.string.new_folder else R.string.focus_new_board),
                initial = if (isFolder) "" else remember { nextUntitled(editor, editor.cachedChildren(root, currentDocId)) },
                confirmLabel = stringResource(R.string.create),
                placeholder = if (isFolder) stringResource(R.string.folder_name) else null,
                allowEmpty = !isFolder,
                error = fieldError,
                onConfirm = { n ->
                    scope.launch {
                        if (isFolder) {
                            val ok = withContext(Dispatchers.IO) { editor.createFolder(root, currentDocId, n) }
                            if (ok) { creating = null; refresh++ } else fieldError = res.getString(R.string.err_create_folder)
                        } else {
                            // As in the prototype, a new board opens straight away.
                            val uri = withContext(Dispatchers.IO) { editor.createBlankCanvasFile(root, currentDocId, n, paper) }
                            if (uri != null) { creating = null; refresh++; calls.openFile(uri) } else fieldError = res.getString(R.string.err_create_canvas)
                        }
                    }
                },
                onDismiss = { creating = null },
                extra = {
                    if (!isFolder) @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PagePattern.entries.forEach { p -> PanelChip(stringResource(patternLabel(p)), selected = p == paper) { paper = p } }
                    }
                },
            )
        }
        CreateKind.NOTE -> if (editor.pendingImport == null && !editor.importing) {
            var busy by remember { mutableStateOf(false) }
            NewNoteScreen(
                editor = editor,
                initialName = remember { nextUntitled(editor, editor.cachedChildren(root, currentDocId)) },
                error = fieldError,
                busy = busy,
                onImportTemplate = calls.importTemplate,
                onTemplateFromImage = calls.templateFromImage,
                onCreate = { n, setup ->
                    busy = true
                    scope.launch {
                        val uri = withContext(Dispatchers.IO) { editor.createNoteFile(root, currentDocId, n, setup) }
                        busy = false
                        if (uri != null) { creating = null; refresh++; calls.openFile(uri) } else fieldError = res.getString(R.string.err_create_note)
                    }
                },
                onClose = { creating = null },
            )
        }
        null -> Unit
    }

    ImportDialogs(editor, root, currentDocId, prefs.importPdfAs) { refresh++ }

    renaming?.let { entry ->
        NameDialog(
            title = stringResource(if (entry.isDir) R.string.rename_folder else R.string.rename_note),
            initial = label(entry),
            confirmLabel = stringResource(R.string.rename),
            allowEmpty = false,
            onConfirm = { raw ->
                val kind = DocumentKind.ofName(entry.name)
                val newName = if (entry.isDir || kind == null) raw else DocumentKind.withSuffix(DocumentKind.stripSuffix(raw), kind)
                renaming = null
                scope.launch {
                    // Off the main thread: a save of this very file may be going out, and the rename waits for it.
                    val ok = withContext(Dispatchers.IO) {
                        editor.renameDocument(entry.documentUri, newName).also { if (it && entry.color != null) editor.moveItemColor(root, entry.parentDocId, entry.name, newName) }
                    }
                    refresh++
                    if (ok && view.let { it is LibraryView.Folder && it.entry.documentUri == entry.documentUri }) show(LibraryView.All)
                }
            },
            onDismiss = { renaming = null },
        )
    }

    moving?.let { items ->
        val movingFolders = remember(items) { items.filter { it.isDir }.map { editor.browseDocId(it.documentUri) } }
        FolderPickerDialog(
            editor, root, remember(root) { editor.cachedRootName(root) } ?: stringResource(R.string.folder),
            title = if (items.size == 1) stringResource(R.string.move_one_to, label(items.first())) else pluralStringResource(R.plurals.move_items_to, items.size, items.size),
            confirmLabel = stringResource(R.string.move_here),
            start = folderStack.map { it.docId to it.entry.name },
            blocked = { id -> movingFolders.any { com.atlasnotes.core.util.DocKeys.within(id, it) } },
            onPick = { target ->
                moving = null
                scope.launch {
                    val moved = withContext(Dispatchers.IO) { editor.moveEntriesInto(root, items, target) }
                    selection.clear(); refresh++
                    if (moved < items.size) editor.say(res.getString(R.string.err_move_some))
                }
            },
            onDismiss = { moving = null },
        )
    }

    deletingMany?.let { items ->
        SheetDialog(
            title = stringResource(R.string.delete_confirm_title),
            onDismiss = { deletingMany = null },
            text = if (items.size == 1) stringResource(R.string.delete_one_confirm, label(items.first()))
            else pluralStringResource(R.plurals.delete_items_confirm, items.size, items.size),
            foot = {
                ConfirmButtons(stringResource(R.string.delete), { deletingMany = null }, ButtonKind.DESTROY) {
                    deletingMany = null; selection.clear()
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { items.map { editor.deleteDocument(it.documentUri) }.all { it } }
                        refresh++
                        if (!ok) editor.say(res.getString(R.string.err_delete_some))
                    }
                }
            },
        )
    }

    deleting?.let { entry ->
        SheetDialog(
            title = stringResource(R.string.delete_confirm_title),
            onDismiss = { deleting = null },
            text = stringResource(R.string.delete_one_confirm, label(entry)),
            foot = {
                ConfirmButtons(stringResource(R.string.delete), { deleting = null }, ButtonKind.DESTROY) {
                    deleting = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            editor.deleteDocument(entry.documentUri).also { if (it && entry.color != null) editor.setItemColor(root, entry.parentDocId, entry.name, null) }
                        }
                        refresh++
                        if (!ok) editor.say(res.getString(R.string.err_delete_some))
                    }
                }
            },
        )
    }
}

private enum class CreateKind { BOARD, NOTE, FOLDER }

/** A tag being edited, or made when [tag] is null, to go on the notes at [paths] at once. */
private class TagEdit(val tag: Tag?, val paths: List<String> = emptyList())

/** What a board or folder card's long-press menu can do. */
private class BoardActions(
    val selecting: Boolean,
    val isSelected: (BrowseEntry) -> Boolean,
    val toggle: (BrowseEntry) -> Unit,
    val open: (BrowseEntry) -> Unit,
    val rename: (BrowseEntry) -> Unit,
    val favorite: (BrowseEntry) -> Unit,
    val share: (BrowseEntry) -> Unit,
    val saveCopy: (BrowseEntry) -> Unit,
    val exportPdf: (BrowseEntry) -> Unit,
    val remove: (BrowseEntry) -> Unit,
    val color: (BrowseEntry, Rgba?) -> Unit,
    val clearSelection: () -> Unit,
)

private fun label(e: BrowseEntry): String = if (e.isDir) e.name else DocumentKind.stripSuffix(e.name)

/** PDFs picked through Import: one asks for its name, several land straight in the folder on screen. */
@Composable
private fun ImportDialogs(editor: Editor, root: String, docId: String, importPdfAs: String, onLanded: () -> Unit) {
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val many = editor.pendingImports
    if (many.isNotEmpty() && !editor.importing) {
        fun land(asPdf: Boolean) {
            scope.launch {
                val n = editor.commitImportsAsync(root, docId, asPdf)
                onLanded()
                editor.importsSummary(n)?.let { editor.message = it }
            }
        }
        if (importPdfAs != "ask") {
            LaunchedEffect(many) { land(asPdf = importPdfAs == "pdf") }
        } else {
            SheetDialog(
                title = pluralStringResource(R.plurals.import_pdfs_title, many.size, many.size),
                onDismiss = { editor.requestImports(emptyList()) },
                foot = {
                    DialogButtons {
                        DialogButton(stringResource(R.string.keep_as_pdf), ButtonKind.CHOICE) { land(asPdf = true) }
                        DialogButton(stringResource(R.string.make_a_note), ButtonKind.CHOICE) { land(asPdf = false) }
                    }
                    SheetButton(stringResource(R.string.cancel), Modifier.fillMaxWidth()) { editor.requestImports(emptyList()) }
                },
            )
        }
    }
    val one = editor.pendingImport ?: return
    // Above the early return: the dialog leaves while the import runs, and the error it sets must outlive that.
    var error by remember(one) { mutableStateOf<String?>(null) }
    if (editor.importing) return
    val pdfIn = !one.markdown
    val keepPdf = pdfIn && importPdfAs == "pdf"
    fun commit(n: String, asPdf: Boolean) {
        scope.launch {
            val uri = editor.commitImportAsync(root, docId, n, asPdf = asPdf)
            when {
                uri != null -> onLanded()
                editor.pendingImport != null -> error = res.getString(
                    editor.pdfErrorRes(editor.lastImportError, R.string.err_save_that_note),
                )
            }
        }
    }
    NameDialog(
        title = stringResource(R.string.import_title),
        initial = one.defaultName,
        confirmLabel = when {
            one.markdown -> stringResource(R.string.save)
            keepPdf -> stringResource(R.string.keep_as_pdf)
            else -> stringResource(R.string.make_a_note)
        },
        secondLabel = if (pdfIn && importPdfAs == "ask") stringResource(R.string.keep_as_pdf) else null,
        onSecond = { commit(it, asPdf = true) },
        allowEmpty = true,
        error = error,
        onConfirm = { commit(it, asPdf = keepPdf) },
        onDismiss = { editor.cancelImport() },
    )
}

// --- top bar ---

@Composable
private fun TopBar(onSettings: () -> Unit, onNewBoard: () -> Unit, onNewNote: () -> Unit, onImportPdf: () -> Unit, onRestore: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR_HEIGHT)
            .background(palette.surface.toComposeColor())
            .bottomLine(palette.border.toComposeColor())
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(35.dp).clip(controlShape(11)).background(markColor()), contentAlignment = Alignment.Center) {
            Icon(FocusIcons.logo, null, tint = markInk(), modifier = Modifier.size(23.dp))
        }
        Text(stringResource(R.string.app_name), color = palette.text.toComposeColor(), fontSize = 20.sp, fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.ExtraBold), letterSpacing = (-0.035).em)
        Spacer(Modifier.weight(1f))
        FocusButton(FocusIcons.settings, stringResource(R.string.settings), outlined = true, onClick = onSettings)
        var menu by remember { mutableStateOf(false) }
        Box {
            FocusButton(FocusIcons.plus, stringResource(R.string.focus_new), primary = true) { menu = true }
            NewMenu(menu, { menu = false }, onNewNote, onNewBoard, onImportPdf, onRestore)
        }
    }
}

/** What "New" makes: a note or a board, or a PDF brought in. */
@Composable
private fun NewMenu(expanded: Boolean, onDismiss: () -> Unit, onNote: () -> Unit, onBoard: () -> Unit, onImportPdf: () -> Unit, onRestore: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        MenuItem(stringResource(R.string.focus_new_kind_note), AtlasNotesIcons.note, onClick = { onDismiss(); onNote() })
        MenuItem(stringResource(R.string.focus_new_kind_board), AtlasNotesIcons.canvas, onClick = { onDismiss(); onBoard() })
        MenuDivider()
        MenuItem(stringResource(R.string.import_pdf), AtlasNotesIcons.importDoc, onClick = { onDismiss(); onImportPdf() })
        MenuItem(stringResource(R.string.restore_backup_ellipsis), AtlasNotesIcons.restore, onClick = { onDismiss(); onRestore() })
    }
}

/** The prototype's `.btn`: icon and label, 12dp corners; [primary] fills it with the accent, [outlined] edges it. */
@Composable
internal fun FocusButton(
    icon: ImageVector?,
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    outlined: Boolean = false,
    active: Boolean = false,
    labelled: Boolean = true,
    muted: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = controlShape(12)
    val fg = when {
        primary -> palette.onAccent
        active -> palette.accent
        muted -> palette.textDim
        else -> palette.text
    }.toComposeColor()
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(
                when {
                    primary -> Modifier.background(palette.accent.toComposeColor())
                    active -> Modifier.background(palette.materialColors.primaryContainer.toComposeColor())
                    outlined -> Modifier.background(palette.surface.toComposeColor()).edge(palette.border.toComposeColor(), shape)
                    else -> Modifier
                },
            )
            .clickable(role = Role.Button, onClickLabel = if (labelled) null else text, onClick = onClick)
            .semantics { if (active) selected = true }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, if (labelled) null else text, tint = fg, modifier = Modifier.size(20.dp))
        if (labelled) Text(text, color = fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --- sidebar ---

@Composable
private fun Sidebar(
    editor: Editor,
    root: String,
    view: LibraryView,
    topFolders: List<BrowseEntry>,
    expanded: Set<String>,
    refresh: Int,
    trashCount: Int,
    onView: (LibraryView) -> Unit,
    onFolder: (BrowseEntry) -> Unit,
    onToggle: (String) -> Unit,
    onNewFolder: () -> Unit,
    onTrash: () -> Unit,
    folderActions: BoardActions,
    tags: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        Modifier.width(SIDEBAR_WIDTH).fillMaxHeight()
            .background(palette.surface.toComposeColor())
            .endLine(palette.border.toComposeColor())
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 24.dp),
    ) {
        MiniLabel(stringResource(R.string.focus_personal_space), Modifier.padding(start = 10.dp, end = 10.dp, bottom = 9.dp))
        SideRow(FocusIcons.grid, stringResource(R.string.focus_all_items), view == LibraryView.All) { onView(LibraryView.All) }
        SideRow(FocusIcons.clock, stringResource(R.string.recent), view == LibraryView.Recent) { onView(LibraryView.Recent) }
        SideRow(FocusIcons.star, stringResource(R.string.focus_favorites), view == LibraryView.Favorites) { onView(LibraryView.Favorites) }
        MiniLabel(stringResource(R.string.folders), Modifier.padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 9.dp))
        val activeUri = (view as? LibraryView.Folder)?.entry?.documentUri
        topFolders.forEach { f ->
            key(f.documentUri) { SideFolder(editor, root, f, activeUri, expanded, refresh, 0, onFolder, onToggle, folderActions) }
        }
        SideRow(FocusIcons.plus, stringResource(R.string.new_folder), false, onClick = onNewFolder)
        MiniLabel(stringResource(R.string.tags), Modifier.padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 9.dp))
        tags()
        Spacer(Modifier.height(24.dp))
        // Not in the prototype: Trash, so a deleted board can come back.
        SideRow(FocusIcons.trash, stringResource(R.string.trash), false, count = trashCount.takeIf { it > 0 }, onClick = onTrash)
        Column(
            Modifier.padding(vertical = 25.dp).fillMaxWidth()
                .clip(panelShape(14)).background(palette.surfaceHi.toComposeColor()).padding(13.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(FocusIcons.shield, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.focus_device_only), color = palette.textDim.toComposeColor(), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.focus_no_cloud), color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideFolder(
    editor: Editor,
    root: String,
    folder: BrowseEntry,
    activeUri: String?,
    expanded: Set<String>,
    refresh: Int,
    depth: Int,
    onFolder: (BrowseEntry) -> Unit,
    onToggle: (String) -> Unit,
    actions: BoardActions,
) {
    val palette = LocalPalette.current
    val uri = folder.documentUri
    val open = uri in expanded
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.padding(start = (depth.coerceAtMost(5) * 12).dp), verticalAlignment = Alignment.CenterVertically) {
            SideRow(FocusIcons.folder, folder.name, uri == activeUri, Modifier.weight(1f), onLongClick = { menu = true }, iconTint = folder.color?.let { codeTint(it, palette) }) { onFolder(folder) }
            Box(
                Modifier.size(44.dp).clip(controlShape(12)).clickable(role = Role.Button) { onToggle(uri) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (open) AtlasNotesIcons.chevronDown else AtlasNotesIcons.chevronRight,
                    stringResource(if (open) R.string.collapse_folder else R.string.expand_folder, folder.name),
                    tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp),
                )
            }
        }
        FolderMenu(menu, { menu = false }, folder, actions)
    }
    if (open) {
        val docId = remember(uri) { editor.browseDocId(uri) }
        val children by produceState<List<BrowseEntry>?>(null, root, docId, refresh, editor.treeVersion, editor.tabs.homeEpoch) {
            value = withContext(Dispatchers.IO) { editor.browseChildren(root, docId).filter { it.isDir }.sortedBy { it.name.lowercase() } }
        }
        children?.let { list ->
            if (list.isEmpty()) {
                Text(
                    stringResource(R.string.no_subfolders), color = palette.textDim.toComposeColor(), fontSize = 12.sp,
                    modifier = Modifier.padding(start = ((depth + 1) * 12 + 12).dp, top = 2.dp, bottom = 6.dp),
                )
            }
            list.forEach { c -> key(c.documentUri) { SideFolder(editor, root, c, activeUri, expanded, refresh, depth + 1, onFolder, onToggle, actions) } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SideRow(
    icon: ImageVector,
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onLongClick: (() -> Unit)? = null,
    iconTint: Color? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val fg = (if (active) palette.accent else palette.text).toComposeColor()
    Row(
        modifier.fillMaxWidth().padding(vertical = 2.dp).heightIn(min = 44.dp)
            .clip(controlShape(12))
            .focusSelection(active)
            .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = iconTint ?: fg, modifier = Modifier.size(20.dp))
        Text(text, color = palette.accentText.toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (count != null) Text(count.toString(), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    }
}

@Composable
internal fun MiniLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 11.sp, letterSpacing = 0.08.em, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

// --- library ---

@Composable
private fun LibraryBody(
    tag: Tag?,
    onTag: (Tag?) -> Unit,
    tagFilter: @Composable () -> Unit,
    emptyText: String,
    tagPicker: @Composable () -> Unit,
    selection: List<BrowseEntry>,
    onMove: () -> Unit,
    onTrashSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onSelectAll: () -> Unit,
    editor: Editor,
    compact: Boolean,
    view: LibraryView,
    query: String,
    onQuery: (String) -> Unit,
    folders: List<BrowseEntry>,
    boards: List<BrowseEntry>?,
    found: Found?,
    searchKind: SearchKind?,
    onSearchKind: (SearchKind?) -> Unit,
    onPlace: (String, com.atlasnotes.core.model.ItemLink) -> Unit,
    root: String,
    onView: (LibraryView) -> Unit,
    onFolder: (BrowseEntry) -> Unit,
    onNewFolder: () -> Unit,
    onNewBoard: () -> Unit,
    onNewNote: () -> Unit,
    onImportPdf: () -> Unit,
    onRestore: () -> Unit,
    onBackupSelected: () -> Unit,
    actions: BoardActions,
) {
    val palette = LocalPalette.current
    val pad = if (compact) 20.dp else 40.dp
    val searching = query.isNotBlank()
    val places = remember(found, searchKind, tag, editor.tags.book) {
        found?.places.orEmpty().filterKeys { searchKind == null || it == searchKind }.mapValues { (_, hits) ->
            if (tag == null) hits else hits.filter { editor.tags.book.has(editor.libraryPath(it.doc.entry.documentUri), tag.id) }
        }.filterValues { it.isNotEmpty() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(220.dp),
        modifier = Modifier.fillMaxSize().focusReveal(view),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = pad, end = pad, top = 35.dp, bottom = 35.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
            Column {
                if (selection.isNotEmpty()) {
                    val fg = palette.selectionForeground.toComposeColor()
                    SelectionBar(selection.size, onClear = { actions.clearSelection() }, onSelectAll = onSelectAll) {
                        ExplorerIcon(AtlasNotesIcons.moveToFolder, stringResource(R.string.move_to_folder), fg, onClick = onMove)
                        ExplorerIcon(AtlasNotesIcons.share, stringResource(R.string.share), fg, enabled = selection.none { it.isDir }, onClick = onShareSelected)
                        ExplorerIcon(AtlasNotesIcons.database, stringResource(R.string.backup_ellipsis), fg, onClick = onBackupSelected)
                        tagPicker()
                        SelectionDivider()
                        ExplorerIcon(AtlasNotesIcons.trash, stringResource(R.string.move_to_trash), fg, onClick = onTrashSelected)
                        // What the card's old long-press menu offered, for one item at a time.
                        selection.singleOrNull()?.let { one ->
                            var more by remember { mutableStateOf(false) }
                            Box {
                                ExplorerIcon(AtlasNotesIcons.more, stringResource(R.string.more), fg) { more = true }
                                var colours by remember(more) { mutableStateOf(false) }
                                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                    fun done(f: () -> Unit) { more = false; actions.clearSelection(); f() }
                                    if (colours) { ColorCodeMenuContent({ colours = false }) { c -> done { actions.color(one, c) } }; return@DropdownMenu }
                                    if (one.isDir) MenuItem(stringResource(R.string.colour_code), AtlasNotesIcons.palette, onClick = { colours = true })
                                    if (!one.isDir) MenuItem(stringResource(R.string.open), AtlasNotesIcons.bookOpen, onClick = { done { actions.open(one) } })
                                    MenuItem(stringResource(R.string.rename), AtlasNotesIcons.edit, onClick = { done { actions.rename(one) } })
                                    if (!one.isDir) {
                                        val fav = editor.isNotePinned(one.documentUri)
                                        MenuItem(stringResource(if (fav) R.string.focus_unfavorite else R.string.focus_favorite), AtlasNotesIcons.pin, onClick = { done { actions.favorite(one) } })
                                        MenuDivider()
                                        MenuItem(stringResource(R.string.save_copy_ellipsis), AtlasNotesIcons.save, onClick = { done { actions.saveCopy(one) } })
                                        MenuItem(stringResource(R.string.export_ellipsis), AtlasNotesIcons.pdfFile, onClick = { done { actions.exportPdf(one) } })
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MiniLabel(stringResource(R.string.focus_study_space))
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.focus_library), color = palette.text.toComposeColor(), fontSize = 33.sp, fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.Bold), letterSpacing = (-0.04).em)
                    }
                    if (!compact) SearchField(query, onQuery, Modifier.width(264.dp))
                }
                if (compact) {
                    Spacer(Modifier.height(14.dp))
                    SearchField(query, onQuery, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    // Without the sidebar the three views sit in a row under the search.
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FocusButton(FocusIcons.grid, stringResource(R.string.focus_all_items), active = view == LibraryView.All) { onView(LibraryView.All) }
                        FocusButton(FocusIcons.clock, stringResource(R.string.recent), active = view == LibraryView.Recent) { onView(LibraryView.Recent) }
                        FocusButton(FocusIcons.star, stringResource(R.string.focus_favorites), active = view == LibraryView.Favorites) { onView(LibraryView.Favorites) }
                    }
                }
                if (searching) {
                    if (found != null) SearchKinds(found, searchKind, onSearchKind)
                    Text(
                        if (found != null && found.left > 0) stringResource(R.string.library_reading, found.left) else stringResource(R.string.search_ink_hint),
                        color = palette.textDim.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp),
                    )
                }
                // A search shows only the folders it finds.
                if (!searching || folders.isNotEmpty()) {
                    SectionHead(stringResource(R.string.focus_folders_section), FocusIcons.plus, stringResource(R.string.focus_folder), onAction = onNewFolder)
                    FolderGrid(editor, root, folders, onFolder, actions)
                }
                Row(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle((view as? LibraryView.Folder)?.entry?.name ?: stringResource(R.string.focus_notes_boards), Modifier.weight(1f))
                    LibraryFilter(editor, all = view == LibraryView.All && tag == null, tag, onTag) { onTag(null); onView(LibraryView.All) }
                }
                tagFilter()
            }
        }
        when {
            boards == null -> item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                Text(stringResource(R.string.loading), color = palette.textDim.toComposeColor())
            }
            boards.isEmpty() && places.isNotEmpty() -> Unit
            boards.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                Text(emptyText, color = palette.textDim.toComposeColor())
            }
            else -> items(boards, key = { it.documentUri }) { e -> Box(Modifier.animateItem(CARD_FADE_IN, CARD_SLIDE, CARD_FADE_OUT)) { BoardCard(editor, e, actions) } }
        }
        for (kind in SearchKind.entries) {
            val hits = places[kind].orEmpty()
            if (hits.isEmpty()) continue
            val most = if (searchKind == null) SHOWN_TOGETHER else SHOWN_ALONE
            item(span = { GridItemSpan(maxLineSpan) }, key = "head-$kind") { SectionTitle("${stringResource(kind.heading)} · ${hits.size}", Modifier.padding(top = 16.dp)) }
            items(hits.take(most), span = { GridItemSpan(maxLineSpan) }) { PlaceHitRow(editor, it, onPlace) }
            if (hits.size > most) item(span = { GridItemSpan(maxLineSpan) }, key = "more-$kind") {
                val left = hits.size - most
                if (searchKind == null) FocusButton(null, stringResource(R.string.search_show_all, hits.size)) { onSearchKind(kind) }
                else Text(stringResource(R.string.search_more_left, left), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            }
        }
        if (!searching) item(key = "create") {
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.animateItem(CARD_FADE_IN, CARD_SLIDE, CARD_FADE_OUT)) {
                CreateCard { menu = true }
                NewMenu(menu, { menu = false }, onNewNote, onNewBoard, onImportPdf, onRestore)
            }
        }
    }
}

// Cards that stay slide to their new place instead of jumping; cards that come or go do so at once, since a
// fade on every card of a new view held the whole grid back (measured on the tablet).
private val CARD_FADE_IN: androidx.compose.animation.core.FiniteAnimationSpec<Float>? = null
private val CARD_SLIDE = tween<androidx.compose.ui.unit.IntOffset>(150, easing = androidx.compose.animation.core.FastOutSlowInEasing)
private val CARD_FADE_OUT: androidx.compose.animation.core.FiniteAnimationSpec<Float>? = null

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = controlShape(13)
    Row(
        modifier.widthIn(min = 180.dp).heightIn(min = 44.dp).clip(shape)
            .background(palette.surface.toComposeColor()).edge(palette.border.toComposeColor(), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(FocusIcons.search, null, tint = palette.text.toComposeColor(), modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            val style = TextStyle(color = palette.text.toComposeColor(), fontSize = 14.sp)
            if (query.isEmpty()) Text(stringResource(R.string.focus_search_all), style = style.copy(color = palette.textDim.toComposeColor()), maxLines = 1)
            BasicTextField(query, onQuery, singleLine = true, textStyle = style, cursorBrush = SolidColor(palette.accent.toComposeColor()), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SectionHead(title: String, icon: ImageVector, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(title, Modifier.weight(1f))
        FocusButton(icon, action, onClick = onAction)
    }
}

@Composable
private fun SectionTitle(title: String, modifier: Modifier) {
    Text(
        title, modifier, color = LocalPalette.current.text.toComposeColor(),
        fontSize = 19.sp, fontFamily = LocalTitleFont.current, fontWeight = titleWeight(FontWeight.Bold), letterSpacing = (-0.02).em, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** The notes' filter: every note from every folder, and the order they come in. The button names the order in use. */
@Composable
private fun LibraryFilter(editor: Editor, all: Boolean, tag: Tag?, onTag: (Tag?) -> Unit, onAll: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val byName = editor.explorerView.sortKey == ExplorerSortKey.NAME
    fun order(name: Boolean) {
        open = false
        val key = if (name) ExplorerSortKey.NAME else ExplorerSortKey.MODIFIED
        editor.setView(null, editor.explorerView.copy(sortKey = key, descending = !name))
    }
    Box {
        FocusButton(AtlasNotesIcons.sort, stringResource(if (byName) R.string.focus_by_name else R.string.focus_by_date)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ChoiceMenuItem(all, onClick = { open = false; onAll() }) { Text(stringResource(R.string.focus_show_all), color = it) }
            editor.tags.book.tags.forEach { t ->
                ChoiceMenuItem(t.id == tag?.id, onClick = { open = false; onTag(t) }) { fg ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TagBadge(t)
                        Text(t.name, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            MenuDivider()
            ChoiceMenuItem(!byName, onClick = { order(false) }) { Text(stringResource(R.string.focus_by_date), color = it) }
            ChoiceMenuItem(byName, onClick = { order(true) }) { Text(stringResource(R.string.focus_by_name), color = it) }
        }
    }
}

/** The prototype's `.folders`: cards at least 150dp wide, 13dp apart, filling the row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGrid(editor: Editor, root: String, folders: List<BrowseEntry>, onFolder: (BrowseEntry) -> Unit, actions: BoardActions) {
    if (folders.isEmpty()) return
    val palette = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 13.dp
        val cols = ((maxWidth + gap) / (150.dp + gap)).toInt().coerceIn(1, 4)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            folders.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { f ->
                        key(f.documentUri) {
                            val count by produceState<Int?>(null, f.documentUri, f.modified) {
                                value = withContext(Dispatchers.IO) { editor.folderItemCount(root, f) }
                            }
                            val picked = actions.isSelected(f)
                            val shape = panelShape(17)
                            Box(Modifier.weight(1f)) {
                                Column(
                                    Modifier.fillMaxWidth().clip(shape)
                                        .background(f.color?.let { codeTint(it, palette).copy(alpha = 0.14f).compositeOver(palette.surface.toComposeColor()) } ?: palette.surface.toComposeColor())
                                        .edge((if (picked) palette.accent.toComposeColor() else f.color?.let { codeTint(it, palette) } ?: palette.border.toComposeColor()), shape, picked)
                                        .combinedClickable(role = Role.Button, onLongClick = { actions.toggle(f) }) { if (actions.selecting) actions.toggle(f) else onFolder(f) }
                                        .semantics { selected = picked }
                                        .padding(17.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(FocusIcons.folder, null, tint = f.color?.let { codeTint(it, palette) } ?: palette.accent.toComposeColor(), modifier = Modifier.size(29.dp))
                                    Text(f.name, color = palette.text.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        count?.let { pluralStringResource(R.plurals.items_count, it, it) } ?: " ",
                                        color = palette.textDim.toComposeColor(), fontSize = 11.sp,
                                    )
                                }
                                if (picked) PickMark(Modifier.align(Alignment.TopEnd).padding(8.dp))
                            }
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun FolderMenu(expanded: Boolean, onDismiss: () -> Unit, f: BrowseEntry, actions: BoardActions) {
    var colours by remember(expanded) { mutableStateOf(false) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (colours) ColorCodeMenuContent({ colours = false }) { c -> onDismiss(); actions.color(f, c) }
        else {
            MenuItem(stringResource(R.string.rename), AtlasNotesIcons.edit, onClick = { onDismiss(); actions.rename(f) })
            MenuItem(stringResource(R.string.colour_code), AtlasNotesIcons.palette, onClick = { colours = true })
            MenuItem(stringResource(R.string.delete), AtlasNotesIcons.trash, danger = true, onClick = { onDismiss(); actions.remove(f) })
        }
    }
}

/** The prototype's `.boardcard`: a dotted preview with the file's first page, its name and kind, and the star. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardCard(editor: Editor, e: BrowseEntry, actions: BoardActions) {
    val palette = LocalPalette.current
    val shape = panelShape(18)
    val favorite = editor.notePins.let { editor.isNotePinned(e.documentUri) }
    val kind = entryKind(e)
    val picked = actions.isSelected(e)
    Box {
        Column(
            Modifier.fillMaxWidth().clip(shape)
                .background(palette.surface.toComposeColor()).edge((if (picked) palette.accent else palette.border).toComposeColor(), shape, picked)
                .combinedClickable(role = Role.Button, onLongClick = { actions.toggle(e) }) { if (actions.selecting) actions.toggle(e) else actions.open(e) }
                .semantics { selected = picked }
                .padding(10.dp),
        ) {
            BoardPreview(editor, e)
            Row(Modifier.fillMaxWidth().padding(start = 5.dp, end = 0.dp, top = 10.dp, bottom = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label(e), color = palette.text.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    val date = if (e.modified > 0) android.text.format.DateUtils.getRelativeTimeSpanString(
                        e.modified, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS,
                    ).toString() else ""
                    Text(
                        listOf(kindLabel(kind), date).filter { it.isNotEmpty() }.joinToString(" · "),
                        color = palette.textDim.toComposeColor(), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    TagPills(editor.tags.book.of(editor.libraryPath(e.documentUri)), Modifier.padding(top = 6.dp))
                }
                val starLabel = stringResource(if (favorite) R.string.focus_unfavorite else R.string.focus_favorite)
                Box(
                    Modifier.size(44.dp).clip(controlShape(12))
                        .then(if (favorite) Modifier.background(palette.materialColors.primaryContainer.toComposeColor()) else Modifier)
                        .clickable(role = Role.Button, onClickLabel = starLabel) { actions.favorite(e) }
                        .semantics { selected = favorite },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(FocusIcons.star, starLabel, tint = (if (favorite) palette.accent else palette.text).toComposeColor(), modifier = Modifier.size(20.dp))
                }
            }
        }
        if (picked) PickMark(Modifier.align(Alignment.TopEnd).padding(18.dp))
    }
}

/** A tick on a picked card, so the pick reads without relying on the outline's colour alone. */
@Composable
private fun PickMark(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier.size(24.dp).clip(CircleShape).background(palette.accent.toComposeColor()), contentAlignment = Alignment.Center) {
        Icon(FocusIcons.check, null, tint = palette.onAccent.toComposeColor(), modifier = Modifier.size(16.dp))
    }
}

/** The prototype's `.preview`: 145dp tall on a dotted ground, the file's first page laid over it once rendered. */
@Composable
private fun BoardPreview(editor: Editor, e: BrowseEntry) {
    val palette = LocalPalette.current
    val img = rememberThumb(editor, e, whole = false)
    val ground = if (palette.isDark) palette.surfaceHi.toComposeColor() else Color(0xFFF9FAFB)
    val dot = if (palette.isDark) palette.border.toComposeColor() else Color(0xFFD5DCE5)
    Box(
        Modifier.fillMaxWidth().height(145.dp).clip(panelShape(12)).background(ground).dotted(dot),
        contentAlignment = Alignment.Center,
    ) {
        if (img != null) {
            Image(img, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
        } else {
            Icon(FocusIcons.file, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(28.dp))
        }
    }
}

/** The dashed "Create board" card that closes the grid. */
@Composable
private fun CreateCard(onClick: () -> Unit) {
    val palette = LocalPalette.current
    val line = palette.border.toComposeColor()
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).clip(panelShape(18))
            .background(palette.surface.toComposeColor())
            .drawBehind {
                val r = 18.dp.toPx()
                drawRoundRect(
                    line, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(FocusIcons.plus, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.focus_create), color = palette.textDim.toComposeColor(), fontSize = 14.sp)
    }
}

// --- drawing helpers ---

private fun Modifier.dotted(color: Color, step: Dp = 12.dp): Modifier = drawBehind {
    val s = step.toPx()
    val r = 1.dp.toPx() / 2f + 0.5f
    var y = s / 2
    while (y < size.height) {
        var x = s / 2
        while (x < size.width) { drawCircle(color, r, Offset(x, y)); x += s }
        y += s
    }
}

internal fun Modifier.bottomLine(color: Color): Modifier = drawBehind {
    drawLine(color, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
}

internal fun Modifier.endLine(color: Color): Modifier = drawBehind {
    drawLine(color, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1.dp.toPx())
}

