package com.atlasnotes.core.model

import com.atlasnotes.core.pal.TextMeasurer

/**
 * A deep, independent copy of a canvas item. Mutable geometry (stroke samples) is duplicated so the
 * copy and original can be edited apart; image rasters are *shared* because their pixels are
 * immutable. [measurer] lays out a copied recording, which keeps its own when null. Used for copy/paste/duplicate of
 * both items and whole pages (see [Page.deepCopy]).
 */
fun CanvasItem.deepCopy(measurer: TextMeasurer?): CanvasItem = when (this) {
    is Stroke -> Stroke(this)
    is ImageItem -> ImageItem(image, rect, orientation, angle, flip, part).also { it.latex = latex }
    is AudioItem -> AudioItem(audio, rect, name, rid, measurer ?: this.measurer)
    // The shape is immutable, so the copy can share it; a copy starts covered.
    is TapeItem -> TapeItem(shape, rgba, pattern)
    is TextItem -> copy()
    is ShapeItem ->
        ShapeItem(
            shape, start, end, strokeRgba, strokeWidth, fillRgba, neon, neonStrength, path,
            dashed, dashLength, dashGap, rotation, adj.copyOf(), n, headStart, headEnd,
        ).also {
            it.flip = flip
            it.label = label
            it.labelAt = labelAt
        }
    is ConnectorItem ->
        ConnectorItem(routing, start, end, strokeRgba, strokeWidth, headStart, headEnd, dashed, dashLength, dashGap, neon, neonStrength).also {
            it.waypoints = waypoints
            it.elbow = elbow
            it.label = label
            it.labelAt = labelAt
        }
    else -> this
    // Carried, not reset: autosave snapshots the document through this, so dropping the lock here
    // would quietly unlock everything on the next save.
}.also {
    it.locked = locked
    it.sync = sync
    it.group = group
    it.link = link
}

/**
 * Deep copies of these items that keep their joins among themselves: a connector copied with what it
 * joins joins the copies, and an end glued to anything left behind goes loose where it was. A lone
 * [deepCopy] of a connector keeps its glue to the originals.
 */
fun List<CanvasItem>.deepCopyAll(measurer: TextMeasurer): List<CanvasItem> = copyAll { it.deepCopy(measurer) }

/**
 * These items as they stand, for a save to write while the originals are edited; joins as in [deepCopyAll]. Strokes share
 * their frozen samples. An item saved for the first time gets its [CanvasItem.fixedId] here, the original too.
 */
fun List<CanvasItem>.frozenCopies(): List<CanvasItem> = copyAll { item ->
    if (item.fixedId == FixedId.NONE) item.fixedId = FixedId.next()
    when (item) {
        is Stroke -> item.frozen().also { it.locked = item.locked; it.sync = item.sync; it.group = item.group; it.link = item.link }
        else -> item.deepCopy(null)
    }.also { it.fixedId = item.fixedId }
}

/** Gives these copies the ids of the [originals] they stand in for, in order, once those are gone: a cut put down again is the same thing moved. */
fun List<CanvasItem>.takeIdsOf(originals: List<CanvasItem>) = forEachIndexed { i, c -> originals.getOrNull(i)?.let { c.fixedId = it.fixedId } }

private fun List<CanvasItem>.copyAll(copy: (CanvasItem) -> CanvasItem): List<CanvasItem> {
    val copies = java.util.IdentityHashMap<CanvasItem, CanvasItem>(size * 2)
    val out = map { item -> copy(item).also { copies[item] = it } }
    fun regluedTo(e: ConnectorEnd): ConnectorEnd = e.target?.let { t -> copies[t]?.let { ConnectorEnd(e.at, it, e.point) } } ?: e.loose()
    for (c in out) {
        if (c !is ConnectorItem) continue
        c.start = regluedTo(c.start)
        c.end = regluedTo(c.end)
    }
    return out
}

/** A deep copy of a page — its items cloned ([deepCopyAll]) — keeping the size, PDF link, style, margins, markups and room. */
fun Page.deepCopy(measurer: TextMeasurer): Page =
    Page(width, height, items.deepCopyAll(measurer).toMutableList(), pdfPage, style, margins, markups, pdfTurn, rooms)

/** [takeIdsOf] for a page and all on it. */
fun Page.takeIdsOf(original: Page) {
    fixedId = original.fixedId
    items.takeIdsOf(original.items)
}

/**
 * A deep copy of a document: pages cloned, bookmarks copied, the source PDF file and styles shared
 * (immutable for the copy's lifetime). Cheap now that image bytes are shared, so it can snapshot the
 * live document on the main thread before an off-thread save, keeping the writer off the mutating
 * model (no [ConcurrentModificationException]).
 */
fun Document.deepCopy(measurer: TextMeasurer): Document = Document(
    pages = pages.mapTo(mutableListOf()) { p -> p.deepCopy(measurer).also { it.cover = p.cover; it.takeIdsOf(p) } },
    dpi = dpi,
    path = path,
    displayName = displayName,
    dirty = dirty,
    pdfFile = pdfFile,
    bookmarks = bookmarks.mapTo(mutableListOf()) { Bookmark(it.page, it.label) },
    style = style,
    margins = margins,
    // The flow must be cloned too or the autosave snapshot would race live edits.
    flow = flow.deepCopy(),
    created = created,
    templates = templates,
    templatePackages = templatePackages,
    newPageSize = newPageSize,
)

/**
 * The document as the writer should see it, sharing nothing the open one can change under it: fresh
 * pages over frozen items ([frozenCopies]) and a copy of the flow. O(items), not O(samples): strokes
 * share their immutable sample arrays, so an autosave needs no second copy of the note on the heap
 * (which is what used to run a big note out of it). An edit after it marks the document dirty again
 * and the next save carries it. Use [deepCopy] wherever the copy has to be independently editable.
 */
fun Document.snapshot(): Document = Document(
    pages = pages.mapTo(mutableListOf()) { p ->
        if (p.fixedId == FixedId.NONE) p.fixedId = FixedId.next()
        Page(p.width, p.height, p.items.frozenCopies().toMutableList(), p.pdfPage, p.style, p.margins, p.markups, p.pdfTurn, p.rooms).also { it.cover = p.cover; it.fixedId = p.fixedId }
    },
    dpi = dpi,
    path = path,
    displayName = displayName,
    dirty = dirty,
    pdfFile = pdfFile,
    bookmarks = bookmarks.mapTo(mutableListOf()) { Bookmark(it.page, it.label) },
    style = style,
    margins = margins,
    flow = flow.deepCopy(),
    created = created,
    templates = templates,
    templatePackages = templatePackages,
    newPageSize = newPageSize,
)
