package com.atlasnotes.gl

import android.opengl.GLES30
import android.util.Log
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.infinite.InkPass
import com.atlasnotes.core.infinite.ItemMesher
import com.atlasnotes.core.infinite.GlowSpec
import com.atlasnotes.core.infinite.LiftTransform
import com.atlasnotes.core.infinite.MeshData
import com.atlasnotes.core.infinite.Minimap
import com.atlasnotes.core.infinite.MeshPart
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Rgba
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.floor

/** Which part of the item under the pen a batch of triangles is. */
enum class WetKind {
    /** Replaces the lot: a selection overlay, a shape being dragged out, or clearing everything. */
    WHOLE,

    /** Added to the run of the stroke that has stopped moving, and never rewritten. */
    SETTLED,

    /** Replaces the few points still moving under the nib. */
    TAIL,
}

/**
 * The GL-thread-owned mirror of the document: one record per committed item, holding where its
 * triangles live and what it takes to draw them. The model itself is never touched from here.
 * Edits arrive as messages, already tessellated on the thread that made them, so a frame never
 * races an edit and tessellation never blocks the render thread.
 */
class CanvasScene(private val store: GeometryStore = GeometryStore()) : GlScene {

    /** One run of triangles in one colour. An item is one or more, drawn in order. */
    private class Part(
        val slice: BufferSlice,
        val pass: InkPass,
        val coverColor: Rgba,
        val coverAlpha: Double,
        val glow: GlowSpec? = null,
        /** A covered tape's body, which the highlights beneath it are drawn round. */
        val covers: Boolean = false,
    )

    /** A highlight held back to composite last, and the bodies of the covered tape laid over it since. */
    private class Deferred(val record: Record, val part: Part) {
        var under: ArrayList<Part>? = null
    }

    private class Record(
        val item: CanvasItem,
        val parts: List<Part>,
        var bounds: Rect,
        /** Depth: only the order matters, so a new item can be slotted between two others. */
        var z: Double,
        /** Set for a placed image, which is drawn as a texture rather than as coloured triangles. */
        val image: ImageItem? = null,
    ) {
        /** Filed with a provisional depth that the next order message replaces. */
        var fresh = false

        /** Waiting to be laid onto the painted tiles as the topmost item. */
        var appendPending = false

        /** Gone from the scene; an old order may still point at it. */
        var removed = false
    }

    /** An edit handed over from the main thread. */
    private sealed class Edit {
        class Upsert(
            val item: CanvasItem,
            val parts: List<MeshPart>,
            val bounds: Rect,
            /** Non-null for an image, which draws from a texture rather than from the parts. */
            val image: ImageItem? = null,
            /**
             * Set on the message that commits the stroke under the pen. Clearing the wet buffer
             * and adding the committed stroke have to land in the same message: as two, a frame
             * can fall between them and show one blank frame where the stroke should be.
             */
            val clearsWet: Boolean = false,
        ) : Edit()

        /**
         * The item under the pen. [WetKind] says whether these triangles replace everything, add
         * to the run that has stopped moving, or replace the run that has not.
         */
        class Wet(val parts: List<MeshPart>, val bounds: Rect, val kind: WetKind) : Edit()

        /** Items being dragged, and how far from where their triangles sit. Empty ends the drag. */
        class Lift(val items: List<CanvasItem>, val at: LiftTransform) : Edit()

        class Remove(val item: CanvasItem) : Edit()
        class Order(val items: List<CanvasItem>) : Edit()

        /** Room for the batch queued right behind it, so the buffers grow once for all of it. */
        class Reserve(val vertices: Long, val indices: Long) : Edit()
        object Reset : Edit()
    }

    private val pending = ConcurrentLinkedQueue<Edit>()
    private val drained = ArrayList<Edit>()

    /** Edits held back by [batch], to be queued behind one reservation for the lot. */
    private var staged: ArrayList<Edit>? = null

    /**
     * The stroke under the pen lives in its own buffers, kept apart from the committed geometry so
     * growing it never disturbs that allocation. On pen up both are cleared and the finished stroke
     * arrives through the normal upsert path.
     *
     * There are two of them because the stroke has two halves. [wetStore] holds the runs that have
     * stopped moving: they are appended once each and never touched again, which is what keeps a
     * long stroke from re-uploading everything it has laid down on every sample. [tailStore] holds
     * the few points still in play, and is cleared and refilled each time — as its own buffer, so
     * that churn cannot leave a trail of dead allocations through the settled runs. Everything the
     * selection overlay and a dragged-out shape publish goes through the tail too: none of them can
     * be on screen while a stroke is being drawn.
     */
    private val wetStore = GeometryStore()
    private var wetParts: List<Part> = emptyList()
    private val tailStore = GeometryStore()
    private var tailParts: List<Part> = emptyList()
    private var wetBounds = Rect(0.0, 0.0, 0.0, 0.0)
    private val records = IdentityHashMap<CanvasItem, Record>()

    /**
     * The selection under a drag. Its triangles stay exactly where they were tessellated and the
     * drag reaches the shader as a turn and a shift, so moving or rotating a selection costs a
     * couple of uniforms rather than a re-tessellation and a re-upload of every selected item on
     * every touch sample.
     *
     * A lifted item draws above the rest for the length of the drag, which is what the paged canvas
     * does with its own lifted selection.
     */
    private val lifted = ArrayList<CanvasItem>()
    private var liftAt = LiftTransform.NONE

    /** Records bucketed by content chunk, so a frame only visits what the viewport overlaps. */
    private val buckets = HashMap<Long, MutableSet<Record>>()
    private val oversized = ArrayList<Record>()

    /** Next unseen depth, for an item that arrives before its order message. */
    private var nextZ = 0.0

    /** Bumped by any change to the records, so the cached halo layer knows it is stale. */
    private var revision = 0

    /** What the cached halo layer was built for; a mismatch means rebuild it. */
    private var haloKey: String? = null

    /** The same for the dragged selection's halos, plus the point in the drag they were built at. */
    private var liftHaloKey: String? = null
    private var liftHaloAt = LiftTransform.NONE

    private var ink: InkShader? = null
    private var cover: CoverShader? = null
    private var imageShader: ImageShader? = null
    private var minimapShader: MinimapShader? = null
    private var glowShader: GlowShader? = null
    private val glowTarget = GlowTarget()

    /** Textures for placed images, decoded at the size the current zoom needs. */
    val textures = TextureCache()

    /** Runs a decode off the render thread; installed by the host. */
    var decodeOn: (Runnable) -> Unit = { it.run() }

    /**
     * The ink a playback fades, set from the main thread and read each frame. A faded item draws
     * each of its runs stencilled and covered once at a quarter of its alpha, so it needs no new
     * triangles and never darkens where it crosses itself; its neon halo is left out.
     */
    @Volatile
    var fade: com.atlasnotes.core.audio.InkFade? = null

    /** Told on the render thread when committed items start or stop being left out for memory. */
    var onOutOfMemory: ((Boolean) -> Unit)? = null
    private var reportedOutOfMemory = false

    private var contextGen = -1

    /**
     * Committed ink pre-rendered into squares, used once a canvas is big enough that drawing every
     * stroke every frame is the cost. Highlights, halos, the stroke under the pen and a dragged
     * selection stay out of it and are drawn over it as before.
     */
    private val tiles = TileCache()
    private var tileMode = false

    /** Whether the last frame was drawn with its scroll rounded to whole pixels, for the ink the pad lays over it. */
    @Volatile
    var onWholePixels = false
        private set
    private var tileLevel = 1.0
    private var tileExact = false
    private var lastZoom = Double.NaN
    private var prepared = false

    /** Tiles of the current scale not painted yet this frame, and the scale drawn in their place. */
    private val fallbackFor = HashMap<Long, Double>()

    /** Records with a highlight, a neon halo or a tape cover: drawn or consulted outside the tiles. */
    private val specials: MutableSet<Record> = java.util.Collections.newSetFromMap(IdentityHashMap())
    private val imageRecords: MutableSet<Record> = java.util.Collections.newSetFromMap(IdentityHashMap())
    private val visibleSpecials = ArrayList<Record>()
    private val candidates = ArrayList<Record>()
    private val appendList = ArrayList<Record>(1)
    private val partialShare = ArrayList<Record>()

    /** The last order published, and what has left since: an item taken out and put back as new
     *  may still sit where it was in that order, which only a full walk sorts out. */
    private var lastOrder: List<CanvasItem> = emptyList()
    private val removedSinceOrder: MutableSet<CanvasItem> = java.util.Collections.newSetFromMap(IdentityHashMap())
    private var reAdded = false

    /** New items waiting to be laid onto the painted tiles, if they turn out to sit on top. */
    private val appends = ArrayList<Record>()

    /** Asks the host for another frame; set by the host. Safe to call from the GL thread. */
    var requestRender: (() -> Unit)? = null

    /** Reused per frame so drawing allocates nothing. */
    private val visible = ArrayList<Record>()
    private val visibleGlows = ArrayList<Record>()
    private var visibleFrame: FrameState? = null
    private var visibleRevision = -1
    private var uniformInk = false
    private val deferred = ArrayList<Deferred>()

    /** Committed items back to front, as the scene will draw them. For tests. */
    internal fun depthOrder(): List<CanvasItem> = records.values.sortedBy { it.z }.map { it.item }

    /** Items currently drawn, for the debug readout. */
    val itemCount: Int get() = records.size

    var lastDrawCalls: Int = 0
        private set

    var lastVisibleItems: Int = 0
        private set

    override fun describe(into: GlStats): GlStats = into.copy(
        items = records.size,
        visibleItems = lastVisibleItems,
        drawCalls = lastDrawCalls,
        geometryBytes = store.gpuBytes + wetStore.gpuBytes + tailStore.gpuBytes,
        liveGeometryBytes = store.liveBytes + wetStore.liveBytes + tailStore.liveBytes,
        textures = textures.textureCount + tiles.tileCount,
        textureBytes = textures.residentBytes + tiles.residentBytes,
    )

    // --- main-thread API ---

    fun upsert(item: CanvasItem, parts: List<MeshPart>, bounds: Rect, clearsWet: Boolean = false) {
        post(Edit.Upsert(item, parts, bounds, null, clearsWet))
    }

    /** File a placed image. It carries no geometry: the renderer draws it as a textured quad. */
    fun upsertImage(item: ImageItem, bounds: Rect) {
        post(Edit.Upsert(item, emptyList(), bounds, item, false))
    }

    fun remove(item: CanvasItem) {
        post(Edit.Remove(item))
    }

    /** Publish the document's z order; the scene draws back to front by it. */
    fun setOrder(items: List<CanvasItem>) {
        post(Edit.Order(ArrayList(items)))
    }

    /** Publish the in-progress stroke's triangles, or clear it when [mesh] is null. */
    fun setWet(mesh: MeshData?, color: Rgba, pass: InkPass, bounds: Rect) {
        post(
            Edit.Wet(
                if (mesh == null) emptyList() else listOf(MeshPart(mesh, color, pass)),
                bounds,
                WetKind.WHOLE,
            ),
        )
    }

    /** Publish an in-progress item made of several runs, which is what a filled shape is. An empty
     *  list clears the whole wet buffer, settled runs included. */
    fun setWetParts(parts: List<MeshPart>, bounds: Rect) {
        post(Edit.Wet(parts, bounds, WetKind.WHOLE))
    }

    /** Add a run of the stroke under the pen that has stopped moving; it is never rewritten. */
    fun appendWetRun(parts: List<MeshPart>, bounds: Rect) {
        post(Edit.Wet(parts, bounds, WetKind.SETTLED))
    }

    /** Replace the run still moving under the nib, leaving the settled ones where they are. */
    fun setWetTail(parts: List<MeshPart>, bounds: Rect) {
        post(Edit.Wet(parts, bounds, WetKind.TAIL))
    }

    /** Draw [items] displaced by [at] until this is called again with an empty list. */
    fun setLift(items: List<CanvasItem>, at: LiftTransform) {
        post(Edit.Lift(ArrayList(items), at))
    }

    fun reset() {
        post(Edit.Reset)
    }

    /** Queue what [block] publishes behind one reservation, so a whole load grows the buffers once. */
    fun batch(block: () -> Unit) {
        if (staged != null) return block()
        val edits = ArrayList<Edit>()
        staged = edits
        try {
            block()
        } finally {
            staged = null
            var vertices = 0L
            var indices = 0L
            // An erase step is a batch too, but its pieces mostly fill the holes the erased strokes
            // left. Reserving room for all of them past the end grew and re-uploaded the whole
            // buffer on an eraser's first touch; growing only when a put runs out costs nothing.
            val bulkLoad = edits.none { it is Edit.Remove }
            for (edit in edits) {
                if (!bulkLoad || edit !is Edit.Upsert) continue
                for (part in edit.parts) {
                    vertices += part.mesh.vertexCount
                    indices += part.mesh.indices.size
                }
            }
            if (bulkLoad) pending.add(Edit.Reserve(vertices, indices))
            pending.addAll(edits)
        }
    }

    private fun post(edit: Edit) {
        val batch = staged
        if (batch != null) batch.add(edit) else pending.add(edit)
    }

    // --- GL thread ---

    override fun onContextCreated(contextGen: Int) {
        visibleFrame = null
        this.contextGen = contextGen
        ink = null
        cover = null
        imageShader = null
        minimapShader = null
        glowShader = null
        glowTarget.onContextCreated(contextGen)
        try {
            ink = InkShader(contextGen)
            cover = CoverShader(contextGen)
            imageShader = ImageShader(contextGen)
            minimapShader = MinimapShader(contextGen)
            glowShader = GlowShader(contextGen)
        } catch (e: GlShaderException) {
            Log.e(TAG, "ink shaders unavailable", e)
        }
        textures.onContextCreated(contextGen)
        tiles.onContextCreated(contextGen)
        // The mirrors survived, so the whole document re-uploads without re-tessellating anything.
        store.onContextCreated(contextGen)
        wetStore.onContextCreated(contextGen)
        tailStore.onContextCreated(contextGen)
    }

    override fun prepare(frame: FrameState): FrameState {
        prepared = true
        lastDrawCalls = 0
        drainEdits()
        textures.beginFrame()
        tiles.beginFrame()
        if (textures.uploadPending()) for (record in imageRecords) tiles.invalidate(record.bounds)
        tileMode = useTiles(frame)
        if (!tileMode) {
            for (record in appends) if (record.appendPending) tiles.invalidate(record.bounds)
            for (record in appends) record.appendPending = false
            appends.clear()
            lastZoom = frame.zoom
            onWholePixels = false
            return frame
        }
        // A zoom that holds is drawn from tiles at exactly that scale, on whole pixels. One that is
        // still moving borrows the nearest scale already painted, and asks for a frame after it so
        // the sharp tiles follow as soon as the zoom settles.
        val stable = lastZoom.isNaN() || frame.zoom == lastZoom
        lastZoom = frame.zoom
        tileExact = stable
        val f = if (stable) {
            tileLevel = frame.zoom
            frame.copy(
                scrollX = kotlin.math.round(frame.scrollX * frame.zoom) / frame.zoom,
                scrollY = kotlin.math.round(frame.scrollY * frame.zoom) / frame.zoom,
            )
        } else {
            tileLevel = sharpLevel(frame.zoom) ?: quantizedLevel(frame.zoom)
            requestRender?.invoke()
            frame
        }
        appendFresh(f)
        if (!renderTiles(f)) tileMode = false
        onWholePixels = stable
        return f
    }

    private fun useTiles(frame: FrameState): Boolean {
        val program = ink ?: return false
        return program.contextGen == contextGen && fade == null && tiles.usable &&
            records.size >= TILE_MIN_ITEMS && frame.widthPx > 0 && frame.heightPx > 0
    }

    /**
     * The painted scale closest to [zoom] that still looks sharp at it: one at or a little above
     * the zoom, so its tiles are shrunk on screen rather than stretched into a blur.
     */
    private fun sharpLevel(zoom: Double): Double? {
        var best: Double? = null
        var bestDistance = Double.MAX_VALUE
        for (level in tiles.levelScales) {
            val ratio = zoom / level
            if (ratio < SHARP_MIN || ratio > SHARP_MAX) continue
            val distance = kotlin.math.abs(kotlin.math.ln(ratio))
            if (distance < bestDistance) {
                bestDistance = distance
                best = level
            }
        }
        return best
    }

    /**
     * Quarter-octave steps rounded up, so a pinch paints a new scale every ~19 % of zoom and each
     * one is at least as fine as the screen: drawn a little smaller, never stretched.
     */
    private fun quantizedLevel(zoom: Double): Double =
        Math.pow(2.0, kotlin.math.ceil(kotlin.math.log2(zoom) * 4.0 - 1e-9) / 4.0)

    /** Other painted scales, sharpest for [zoom] first: what may stand in for a tile not painted yet. */
    private fun fallbackOrder(level: Double, zoom: Double): List<Double> =
        tiles.levelScales.filter { it != level }.sortedBy { kotlin.math.abs(kotlin.math.ln(zoom / it)) }

    /**
     * A scale in [order] whose painted, up-to-date tiles cover all of [tile], or null. Those tiles
     * are marked used, so they are not evicted while they still stand in.
     */
    private fun coveringLevel(tile: TileCache.Tile, order: List<Double>): Double? {
        val right = tile.left + tile.span
        val bottom = tile.top + tile.span
        for (level in order) {
            val span = TileCache.SIZE / level
            val x0 = TileCache.index(tile.left, span)
            val y0 = TileCache.index(tile.top, span)
            val x1 = TileCache.index(right - span * 1e-6, span)
            val y1 = TileCache.index(bottom - span * 1e-6, span)
            if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong() > MAX_FALLBACK_TILES) continue
            var covered = true
            loop@ for (iy in y0..y1) for (ix in x0..x1) {
                val t = tiles.get(level, ix, iy)
                if (t == null || t.texture == 0 || t.dirty) {
                    covered = false
                    break@loop
                }
            }
            if (!covered) continue
            for (iy in y0..y1) for (ix in x0..x1) tiles.get(level, ix, iy)?.let { tiles.touch(it) }
            return level
        }
        return null
    }

    /** Paint whatever tile of the current scale the view needs and does not have. False on failure. */
    private fun renderTiles(frame: FrameState): Boolean {
        val program = ink ?: return false
        val level = tileLevel
        val span = TileCache.SIZE / level
        val view = viewRect(frame)
        val x0 = TileCache.index(view.left, span)
        val y0 = TileCache.index(view.top, span)
        val x1 = TileCache.index(view.right, span)
        val y1 = TileCache.index(view.bottom, span)
        // A tile already painted but changed since is repainted now, or the change would show late.
        // A tile never painted at this scale (a pinch reaching a new scale) is painted a few per
        // frame, nearest the middle first, while an older scale stands in for the rest: the whole
        // screen at a new scale in one frame is what made the zoom jump.
        val needed = ArrayList<TileCache.Tile>()
        val fresh = ArrayList<TileCache.Tile>()
        fallbackFor.clear()
        for (iy in y0..y1) {
            for (ix in x0..x1) {
                val tile = tiles.obtain(level, ix, iy)
                if (tile.texture == 0) fresh.add(tile) else if (tile.dirty) needed.add(tile)
            }
        }
        if (fresh.size > FRESH_TILES_PER_FRAME) {
            val cx = view.centerX
            val cy = view.centerY
            fresh.sortBy {
                val dx = it.left + span / 2 - cx
                val dy = it.top + span / 2 - cy
                dx * dx + dy * dy
            }
            val order = fallbackOrder(level, frame.zoom)
            for ((i, tile) in fresh.withIndex()) {
                val stand = if (i < FRESH_TILES_PER_FRAME) null else coveringLevel(tile, order)
                if (stand == null) needed.add(tile) else fallbackFor[TileCache.key(tile.ix, tile.iy)] = stand
            }
            if (fallbackFor.isNotEmpty()) requestRender?.invoke()
        } else {
            needed.addAll(fresh)
        }
        // Lo que ya tiene textura puede esperar un fotograma enseñando la vieja: un borrado grande
        // con toda la pizarra a la vista ensuciaba casi todas las teselas a la vez y las repintaba
        // en un solo fotograma. Las nuevas sí se pintan siempre (o las tapa otra escala).
        var deferred = false
        var stalePainted = 0
        needed.removeAll { tile ->
            if (tile.texture == 0) return@removeAll false
            if (++stalePainted <= STALE_TILES_PER_FRAME) false else {
                deferred = true
                true
            }
        }
        // Las que solo cambiaron en un trozo pequeño se repintan solo ahí, con los trazos que lo cruzan.
        val partial = ArrayList<TileCache.Tile>()
        for (iy in y0..y1) {
            for (ix in x0..x1) {
                val tile = tiles.get(level, ix, iy) ?: continue
                if (!tile.dirty && tile.texture != 0 && tile.damage != null) partial.add(tile)
            }
        }
        if (needed.isEmpty() && partial.isEmpty()) {
            if (deferred) requestRender?.invoke()
            return true
        }
        if (!tiles.beginTile()) return false
        if (needed.isNotEmpty()) paintWholeTiles(program, needed, level, span, frame)
        if (paintPartialTiles(program, partial, needed.isNotEmpty(), frame)) deferred = true
        tiles.endTiles(frame.widthPx, frame.heightPx)
        tiles.evict()
        if (deferred) requestRender?.invoke()
        return true
    }

    /** Paint [needed] whole, the scratch buffer already cleared for the first of them. */
    private fun paintWholeTiles(
        program: InkShader,
        needed: List<TileCache.Tile>,
        level: Double,
        span: Double,
        frame: FrameState,
    ) {
        // One query for every tile about to be painted, then one pass that hands each record to the
        // tiles it reaches. Walking the sorted list keeps each tile's share in depth order.
        val pad = TileCache.PAD_PX / level
        var union: Rect? = null
        for (tile in needed) {
            val r = Rect(tile.left - pad, tile.top - pad, span + 2 * pad, span + 2 * pad)
            union = union?.union(r) ?: r
        }
        collectInto(candidates, union!!)
        val shares = HashMap<Long, ArrayList<Record>>(needed.size * 2)
        for (tile in needed) shares[TileCache.key(tile.ix, tile.iy)] = ArrayList()
        for (record in candidates) {
            val b = record.bounds
            val rx0 = TileCache.index(b.left - pad, span)
            val ry0 = TileCache.index(b.top - pad, span)
            val rx1 = TileCache.index(b.right + pad, span)
            val ry1 = TileCache.index(b.bottom + pad, span)
            if ((rx1 - rx0 + 1).toLong() * (ry1 - ry0 + 1).toLong() > shares.size) {
                for (tile in needed) {
                    if (tile.ix in rx0..rx1 && tile.iy in ry0..ry1) shares[TileCache.key(tile.ix, tile.iy)]?.add(record)
                }
            } else {
                for (iy in ry0..ry1) for (ix in rx0..rx1) shares[TileCache.key(ix, iy)]?.add(record)
            }
        }
        for ((i, tile) in needed.withIndex()) {
            if (i > 0) tiles.beginTile()
            val share = shares[TileCache.key(tile.ix, tile.iy)].orEmpty()
            if (share.isNotEmpty()) drawTile(program, share, tileFrame(tile, frame))
            tiles.finishTile(tile)
        }
        candidates.clear()
    }

    /**
     * Repaint only the damaged patch of each of [partial]: the scissor keeps the draw to it, only the
     * records that reach it are drawn, and only it is resolved into the texture. Each pixel of a
     * multisampled buffer resolves from its own samples, so the patch comes out exactly as a whole
     * repaint would have drawn it, and the rest of the texture is left as it was. True when some
     * were left for the next frame to stay within [PARTIAL_RECORDS_PER_FRAME].
     */
    private fun paintPartialTiles(
        program: InkShader,
        partial: List<TileCache.Tile>,
        began: Boolean,
        frame: FrameState,
    ): Boolean {
        var drawn = 0
        for ((i, tile) in partial.withIndex()) {
            if (i > 0 && drawn >= PARTIAL_RECORDS_PER_FRAME) return true
            val damage = tile.damage ?: continue
            val px = tiles.damagePixels(tile)
            if (px == null) {
                tile.damage = null
                continue
            }
            if (began || i > 0) tiles.beginTile()
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            GLES30.glScissor(px[0], px[1], px[2], px[3])
            collectInto(partialShare, damage.outset(TileCache.PAD_PX / tile.level))
            if (partialShare.isNotEmpty()) drawTile(program, partialShare, tileFrame(tile, frame))
            drawn += partialShare.size
            partialShare.clear()
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            tiles.finishTile(tile, px)
        }
        return false
    }

    private fun tileFrame(tile: TileCache.Tile, frame: FrameState) = FrameState(
        zoom = tile.level, scrollX = tile.left, scrollY = tile.top,
        widthPx = TileCache.SIZE, heightPx = TileCache.SIZE,
        background = frame.background, paper = frame.paper,
    )

    /**
     * Lay each new item that went on top straight onto the painted tiles it touches, rather than
     * repaint those tiles from every stroke beneath. Zoomed out over a dense canvas a tile holds
     * thousands of strokes, and repainting a few of them per stroke written is what made writing
     * there stutter. The tile's pixels go back into the multisampled buffer, the item is drawn over
     * them, and the result is resolved again.
     */
    private fun appendFresh(frame: FrameState) {
        if (appends.isEmpty()) return
        val program = ink
        val shader = imageShader
        if (program == null || shader == null || !tiles.usable) {
            for (record in appends) if (record.appendPending) tiles.invalidate(record.bounds)
            for (record in appends) record.appendPending = false
            appends.clear()
            return
        }
        var began = false
        for (record in appends) {
            if (!record.appendPending || record.removed || isLifted(record.item)) continue
            record.appendPending = false
            for (tile in tiles.touching(record.bounds)) {
                if (tile.dirty || tile.texture == 0) continue
                if (!tiles.beginTile()) {
                    tile.dirty = true
                    continue
                }
                began = true
                // A one-to-one copy: transparent cleared buffer, premultiplied source, nearest texels.
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tile.texture)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
                shader.draw(TILE_COPY, tile.texture, 0, premultiplied = true)
                appendList.clear()
                appendList.add(record)
                drawTile(program, appendList, tileFrame(tile, frame))
                // Un trozo pendiente de repintar (lo que quitó la goma) sigue pendiente: este pintado solo añade el trazo nuevo encima.
                val pending = tile.damage
                tiles.finishTile(tile)
                tile.damage = pending
            }
        }
        appends.clear()
        appendList.clear()
        if (began) tiles.endTiles(frame.widthPx, frame.heightPx)
    }

    /** Draw [list] into the bound tile buffer, without the highlights that go over the tiles. */
    private fun drawTile(program: InkShader, list: List<Record>, tf: FrameState) {
        val camChunkX = floor(tf.scrollX / GeometryStore.CHUNK_SIZE)
        val camChunkY = floor(tf.scrollY / GeometryStore.CHUNK_SIZE)
        applyView(program, tf, camChunkX, camChunkY)
        if (!store.bindForDraw(contextGen)) return
        store.bindAttributes(program)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        blendOver()
        uniformInk = isUniformInk(list, tf.zoom)
        deferred.clear()
        drawRecords(program, list, tf, camChunkX, camChunkY, highlights = false)
        program.disableAttributes()
        // The screen pass recomputes this for its own list.
        visibleFrame = null
    }

    override fun drawContent(frame: FrameState) {
        if (!prepared) prepare(frame)
        prepared = false
        glowTarget.resize(frame.widthPx, frame.heightPx, contextGen)
        val program = ink ?: return
        if (program.contextGen != contextGen) return
        if (records.isEmpty() && wetParts.isEmpty() && tailParts.isEmpty()) {
            lastVisibleItems = 0
            return
        }

        val camChunkX = floor(frame.scrollX / GeometryStore.CHUNK_SIZE)
        val camChunkY = floor(frame.scrollY / GeometryStore.CHUNK_SIZE)
        program.begin(
            camChunkX, camChunkY,
            frame.scrollX - camChunkX * GeometryStore.CHUNK_SIZE,
            frame.scrollY - camChunkY * GeometryStore.CHUNK_SIZE,
            frame.zoom, frame.widthPx.toDouble(), frame.heightPx.toDouble(),
        )
        if (!store.bindForDraw(contextGen)) return
        store.bindAttributes(program)


        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)
        blendOver()

        if (tileMode) {
            drawFromTiles(program, frame, camChunkX, camChunkY)
        } else {
            drawDirect(program, frame, camChunkX, camChunkY)
        }

        drawLifted(program, frame, camChunkX, camChunkY)
        drawWet(program, frame, camChunkX, camChunkY)
        if (frame.minimapVisible) drawMinimap(frame)

        blendOver()
        program.disableAttributes()
    }

    /**
     * The tiles, with what stays out of them laid where it always went: the halos under all the ink,
     * and the highlights over it, each still masked round any tape laid on top of it.
     */
    private fun drawFromTiles(program: InkShader, frame: FrameState, camChunkX: Double, camChunkY: Double) {
        val view = viewRect(frame)
        visibleSpecials.clear()
        for (record in specials) if (record.bounds.intersects(view) && !isLifted(record.item)) visibleSpecials.add(record)
        visibleSpecials.sortBy { it.z }
        visibleGlows.clear()
        for (record in visibleSpecials) if (record.parts.any { it.pass == InkPass.GLOW }) visibleGlows.add(record)
        lastVisibleItems = tiles.tileCount
        drawCommittedHalos(program, frame, camChunkX, camChunkY)
        compositeTiles(frame)
        rebind(program, frame, camChunkX, camChunkY)
        if (!store.bindForDraw(contextGen)) return
        store.bindAttributes(program)
        for ((i, record) in visibleSpecials.withIndex()) {
            for (part in record.parts) {
                if (part.pass != InkPass.MULTIPLY && part.pass != InkPass.SCREEN) continue
                var under: ArrayList<Part>? = null
                for (j in i + 1 until visibleSpecials.size) {
                    val over = visibleSpecials[j]
                    if (!over.bounds.intersects(record.bounds)) continue
                    for (p in over.parts) if (p.covers) (under ?: ArrayList<Part>().also { under = it }).add(p)
                }
                drawMasked(store, part.slice, record.bounds, part.coverColor, part.coverAlpha, frame, part.pass, under)
                rebind(program, frame, camChunkX, camChunkY)
            }
        }
        // The visible-list cache describes the direct path's list, which this frame did not build.
        visibleFrame = null
    }

    private fun compositeTiles(frame: FrameState) {
        val shader = imageShader ?: return
        val level = tileLevel
        val span = TileCache.SIZE / level
        val view = viewRect(frame)
        val x0 = TileCache.index(view.left, span)
        val y0 = TileCache.index(view.top, span)
        val x1 = TileCache.index(view.right, span)
        val y1 = TileCache.index(view.bottom, span)
        val filter = if (tileExact) GLES30.GL_NEAREST else GLES30.GL_LINEAR
        val corners = FloatArray(8)
        val w = frame.widthPx.toDouble()
        val h = frame.heightPx.toDouble()
        for (iy in y0..y1) {
            for (ix in x0..x1) {
                val tile = tiles.get(level, ix, iy)
                if (tile == null || tile.texture == 0) {
                    fallbackFor[TileCache.key(ix, iy)]?.let { drawStandIn(shader, ix, iy, span, it, frame, corners) }
                    continue
                }
                tiles.touch(tile)
                var left = (tile.left - frame.scrollX) * frame.zoom
                var top = (tile.top - frame.scrollY) * frame.zoom
                var right = (tile.left + span - frame.scrollX) * frame.zoom
                var bottom = (tile.top + span - frame.scrollY) * frame.zoom
                if (tileExact) {
                    left = kotlin.math.round(left)
                    top = kotlin.math.round(top)
                    right = left + TileCache.SIZE
                    bottom = top + TileCache.SIZE
                }
                val l = (left / w * 2.0 - 1.0).toFloat()
                val r = (right / w * 2.0 - 1.0).toFloat()
                val t = (1.0 - top / h * 2.0).toFloat()
                val b = (1.0 - bottom / h * 2.0).toFloat()
                // The buffer's first row is the tile's bottom edge, so its first texels go at the bottom.
                corners[0] = l; corners[1] = b
                corners[2] = r; corners[3] = b
                corners[4] = l; corners[5] = t
                corners[6] = r; corners[7] = t
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tile.texture)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
                shader.draw(corners, tile.texture, 0, premultiplied = true)
                lastDrawCalls++
            }
        }
        blendOver()
    }

    /**
     * The square of tile ([ix], [iy]) of the current scale, cut out of the tiles of [level] that
     * cover it, until its own tile is painted.
     */
    private fun drawStandIn(
        shader: ImageShader, ix: Int, iy: Int, span: Double, level: Double, frame: FrameState, corners: FloatArray,
    ) {
        val left = ix * span
        val top = iy * span
        val right = left + span
        val bottom = top + span
        val standSpan = TileCache.SIZE / level
        val w = frame.widthPx.toDouble()
        val h = frame.heightPx.toDouble()
        for (fy in TileCache.index(top, standSpan)..TileCache.index(bottom - standSpan * 1e-6, standSpan)) {
            for (fx in TileCache.index(left, standSpan)..TileCache.index(right - standSpan * 1e-6, standSpan)) {
                val stand = tiles.get(level, fx, fy) ?: continue
                if (stand.texture == 0) continue
                val cl = maxOf(left, stand.left)
                val ct = maxOf(top, stand.top)
                val cr = minOf(right, stand.left + standSpan)
                val cb = minOf(bottom, stand.top + standSpan)
                if (cr <= cl || cb <= ct) continue
                val l = ((cl - frame.scrollX) * frame.zoom / w * 2.0 - 1.0).toFloat()
                val r = ((cr - frame.scrollX) * frame.zoom / w * 2.0 - 1.0).toFloat()
                val t = (1.0 - (ct - frame.scrollY) * frame.zoom / h * 2.0).toFloat()
                val b = (1.0 - (cb - frame.scrollY) * frame.zoom / h * 2.0).toFloat()
                corners[0] = l; corners[1] = b
                corners[2] = r; corners[3] = b
                corners[4] = l; corners[5] = t
                corners[6] = r; corners[7] = t
                // The texture's first row is the tile's bottom edge, so v runs up from the bottom.
                val part = Rect(
                    (cl - stand.left) / standSpan, 1.0 - (cb - stand.top) / standSpan,
                    (cr - cl) / standSpan, (cb - ct) / standSpan,
                )
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, stand.texture)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                shader.draw(corners, stand.texture, 0, part = part, premultiplied = true)
                lastDrawCalls++
            }
        }
    }

    /** Every visible item drawn straight from the geometry, which is how a small canvas is drawn. */
    private fun drawDirect(program: InkShader, frame: FrameState, camChunkX: Double, camChunkY: Double) {
        updateVisible(frame)
        lastVisibleItems = visible.size

        // Halos of everything already committed go into a layer that is rebuilt only when the view
        // or the content moves. Re-blurring each of them every frame made the cost of neon scale
        // with how much of it was on screen: nine strokes took the canvas to a fifth of the
        // refresh rate, while none of them had actually changed.
        drawCommittedHalos(program, frame, camChunkX, camChunkY)

        deferred.clear()
        drawRecords(program, visible, frame, camChunkX, camChunkY, highlights = true)

        for (d in deferred) {
            drawMasked(store, d.part.slice, d.record.bounds, d.part.coverColor, d.part.coverAlpha, frame, d.part.pass, d.under)
            rebind(program, frame, camChunkX, camChunkY)
        }
    }

    /**
     * Draw [list] back to front. With [highlights] false the highlighter runs are left out, for a
     * tile, which has them laid over it afterwards rather than baked in.
     */
    private fun drawRecords(
        program: InkShader,
        list: List<Record>,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
        highlights: Boolean,
    ) {
        // Back to front, batching every run of opaque items that happens to be contiguous in the
        // buffer into one call. Freshly loaded content is laid down in z order, so a screenful of
        // it is usually a single draw.
        var runStart = -1
        var runCount = 0
        val fade = fade
        // Con una única tinta opaca cada muestra MSAA cubierta tiene el mismo color.
        // A igual profundidad, LESS conserva la primera sin romper los lotes de índices.
        val depth = uniformInk && fade == null
        if (depth) {
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDepthMask(true)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }
        for (record in list) {
            val faded = fade != null && fade.fades(record.item)
            if (record.image != null) {
                flushRun(runStart, runCount)
                runStart = -1
                runCount = 0
                drawImage(record, record.image, frame, alpha = if (faded) com.atlasnotes.core.audio.InkFade.ALPHA else 1.0)
                rebind(program, frame, camChunkX, camChunkY)
                store.bindForDraw(contextGen)
                store.bindAttributes(program)
                continue
            }
            if (faded) {
                flushRun(runStart, runCount)
                runStart = -1
                runCount = 0
                for (part in record.parts) {
                    val pass = when (part.pass) {
                        InkPass.MULTIPLY, InkPass.SCREEN, InkPass.GRAPHITE, InkPass.EVEN_ODD -> part.pass
                        else -> InkPass.TRANSLUCENT
                    }
                    drawMasked(store, part.slice, record.bounds, part.coverColor, part.coverAlpha * com.atlasnotes.core.audio.InkFade.ALPHA, frame, pass)
                }
                rebind(program, frame, camChunkX, camChunkY)
                continue
            }
            for (part in record.parts) {
                // Tape laid over a held-back highlight hides it, so the highlight will be drawn round it.
                if (part.covers && deferred.isNotEmpty()) {
                    for (d in deferred) {
                        if (d.record !== record && d.record.bounds.intersects(record.bounds)) {
                            (d.under ?: ArrayList<Part>().also { d.under = it }).add(part)
                        }
                    }
                }
                @Suppress("UNUSED_EXPRESSION")
                when (part.pass) {
                    InkPass.MULTIPLY, InkPass.SCREEN -> {
                        // Highlighters composite over the finished picture, matching the paged
                        // canvas, so their blend acts on what is beneath instead of washing it out.
                        if (highlights) deferred.add(Deferred(record, part))
                    }
                    InkPass.OPAQUE -> {
                        if (runStart >= 0 && part.slice.indexOffset == runStart + runCount) {
                            runCount += part.slice.indexCount
                        } else {
                            flushRun(runStart, runCount)
                            runStart = part.slice.indexOffset
                            runCount = part.slice.indexCount
                        }
                    }
                    InkPass.TRANSLUCENT, InkPass.GRAPHITE, InkPass.EVEN_ODD -> {
                        flushRun(runStart, runCount)
                        runStart = -1
                        runCount = 0
                        drawMasked(record, part, frame, part.pass)
                        rebind(program, frame, camChunkX, camChunkY)
                    }
                    InkPass.GLOW -> {
                        // The halo is already on screen from the cached layer; this draws the lit
                        // body and the white core over it, from the very same triangles.
                        flushRun(runStart, runCount)
                        runStart = -1
                        runCount = 0
                        drawGlowBody(program, store, part)
                    }
                }
            }
        }
        flushRun(runStart, runCount)
        if (depth) {
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(false)
            GLES30.glEnable(GLES30.GL_BLEND)
        }
    }

    /**
     * The minimap: a panel, a dot per item, and the viewport's own outline.
     *
     * It is drawn from item bounds rather than by running the scene through a second transform,
     * which would cost a second full pass of everything visible. At this scale a stroke is a dot
     * either way, so the cheap version conveys exactly as much.
     */
    private fun drawMinimap(frame: FrameState) {
        val shader = minimapShader ?: return
        val panel = Minimap.panel(frame.widthPx, frame.heightPx, frame.insetRight, frame.insetBottom)
        val visible = Rect(frame.scrollX, frame.scrollY, frame.widthPx / frame.zoom, frame.heightPx / frame.zoom)
        val extent = Minimap.mappedExtent(frame.contentBounds, visible)
        val paperDim = Rgba(frame.paper.r, frame.paper.g, frame.paper.b, 210)
        shader.fill(panel, paperDim, frame.widthPx, frame.heightPx)
        shader.outline(panel, 1.0, frame.accent.withAlpha(90), frame.widthPx, frame.heightPx)

        val dot = frame.accent.withAlpha(150)
        for (record in records.values) {
            val mapped = Minimap.toPanel(record.bounds, extent, panel)
            // Everything reads as at least a dot, so a single thin stroke is not invisible.
            val w = mapped.w.coerceAtLeast(MINIMAP_DOT_PX)
            val h = mapped.h.coerceAtLeast(MINIMAP_DOT_PX)
            shader.fill(Rect(mapped.x, mapped.y, w, h), dot, frame.widthPx, frame.heightPx)
        }
        shader.outline(
            Minimap.toPanel(visible, extent, panel), 1.5, frame.accent,
            frame.widthPx, frame.heightPx,
        )
        lastDrawCalls += 9
    }

    /**
     * The selection under a drag, drawn above the rest with the drag pushed in as a uniform.
     *
     * Nothing is re-tessellated and nothing is re-uploaded, which is the whole point: the cost of
     * dragging is the same for one stroke and for a hundred. The opaque batching the main loop does
     * is skipped, since a selection is a handful of items rather than a screenful.
     */
    private fun drawLifted(program: InkShader, frame: FrameState, camChunkX: Double, camChunkY: Double) {
        if (lifted.isEmpty()) return
        val view = viewRect(frame)
        drawLiftedHalos(program, frame, camChunkX, camChunkY)
        applyView(program, frame, camChunkX, camChunkY, liftAt)
        if (!store.bindForDraw(contextGen)) return
        store.bindAttributes(program)
        for (item in lifted) {
            val record = records[item] ?: continue
            val bounds = liftAt.bounds(record.bounds)
            if (!bounds.intersects(view)) continue
            if (record.image != null) {
                drawImage(record, record.image, frame, liftAt)
                applyView(program, frame, camChunkX, camChunkY, liftAt)
                store.bindForDraw(contextGen)
                store.bindAttributes(program)
                continue
            }
            for (part in record.parts) {
                when (part.pass) {
                    InkPass.OPAQUE -> {
                        store.drawRange(part.slice.indexOffset, part.slice.indexCount)
                        lastDrawCalls++
                    }
                    InkPass.TRANSLUCENT, InkPass.GRAPHITE, InkPass.EVEN_ODD, InkPass.MULTIPLY, InkPass.SCREEN -> {
                        drawMasked(
                            store, part.slice, bounds, part.coverColor, part.coverAlpha,
                            frame, part.pass,
                        )
                        applyView(program, frame, camChunkX, camChunkY, liftAt)
                        store.bindForDraw(contextGen)
                        store.bindAttributes(program)
                    }
                    // The halo is already down from the layer above; this is the lit body and core.
                    InkPass.GLOW -> drawGlowBody(program, store, part)
                }
            }
        }
        rebind(program, frame, camChunkX, camChunkY)
    }

    /**
     * The dragged selection's halos, blurred once and then slid and turned to follow the finger.
     *
     * A blur commutes with a translation, and an isotropic Gaussian commutes with a rotation too, so
     * a drag never needs a second one: the layer is built with the selection where it was when the
     * drag began, and every frame after that is one textured quad read at an offset and an angle.
     * Re-blurring per frame is what made dragging neon crawl, the same way it once made inking with
     * it crawl.
     *
     * It is rebuilt when the drag has travelled or turned far enough that content could have entered
     * from off screen, which a screen-sized buffer cannot have captured.
     */
    private fun drawLiftedHalos(
        program: InkShader,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
    ) {
        val shader = glowShader ?: return
        if (!glowTarget.ready) return
        val glowing = lifted.mapNotNull { records[it] }
            .filter { record -> record.parts.any { it.pass == InkPass.GLOW } }
        if (glowing.isEmpty()) {
            liftHaloKey = null
            return
        }
        val key = "$revision|${frame.zoom}|${frame.scrollX}|${frame.scrollY}|${frame.widthPx}x${frame.heightPx}"
        val since = liftAt.since(liftHaloAt)
        val driftPx = kotlin.math.hypot(since.dx, since.dy) * frame.zoom
        val turned = kotlin.math.abs(kotlin.math.atan2(since.b, since.a))
        // A scale is only exactly a read of the blurred picture while it stays uniform, so a
        // stretched halo is re-blurred once it has strayed far enough to show.
        val stretched = since.linearScale !in LIFT_HALO_KEEP_SCALE..(1.0 / LIFT_HALO_KEEP_SCALE)
        if (key != liftHaloKey || driftPx > LIFT_HALO_REBUILD_PX ||
            turned > LIFT_HALO_REBUILD_RAD || stretched
        ) {
            liftHaloAt = liftAt
            glowTarget.bind(glowTarget.liftLayerIndex)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            for (record in glowing) {
                for (part in record.parts) {
                    if (part.pass != InkPass.GLOW) continue
                    drawGlow(
                        program, store, record, part, frame, camChunkX, camChunkY,
                        targetLayer = glowTarget.liftLayerIndex, lift = liftHaloAt,
                    )
                }
            }
            glowTarget.unbind(frame.widthPx, frame.heightPx)
            liftHaloKey = key
        }
        // What is left of the drag since the layer was built, as a slide and a turn of the finished
        // picture. Device y runs down and the buffer's runs up, so the vertical term changes sign.
        // The turn needs no sign flip: reading the source at the inverse angle and the axis flip
        // cancel, leaving the drag's own angle.
        val rest = liftAt.since(liftHaloAt)
        val slideX = (rest.dx * frame.zoom / frame.widthPx).toFloat()
        val slideY = (rest.dy * frame.zoom / frame.heightPx).toFloat()
        val pivotDeviceX = (rest.pivot.x - frame.scrollX) * frame.zoom
        val pivotDeviceY = (rest.pivot.y - frame.scrollY) * frame.zoom
        // A texture read runs destination to source, so the map goes in inverted. The buffer's v
        // axis runs up while the device's y runs down, which flips the two off-diagonal terms.
        val inv = rest.inverseLinear()
        shader.compositeOver(
            glowTarget.texture(glowTarget.liftLayerIndex), 1.0,
            uvOffsetX = -slideX, uvOffsetY = slideY,
            uvMapA = inv[0].toFloat(), uvMapB = (-inv[1]).toFloat(),
            uvMapC = (-inv[2]).toFloat(), uvMapD = inv[3].toFloat(),
            uvPivotX = (pivotDeviceX / frame.widthPx).toFloat(),
            uvPivotY = (1.0 - pivotDeviceY / frame.heightPx).toFloat(),
            uvSizeX = frame.widthPx.toFloat(), uvSizeY = frame.heightPx.toFloat(),
        )
        lastDrawCalls++
    }

    private fun viewRect(frame: FrameState) = Rect(
        frame.scrollX, frame.scrollY, frame.widthPx / frame.zoom, frame.heightPx / frame.zoom,
    )

    /**
     * The stroke under the pen, drawn last because it is the newest thing on the canvas. It lives
     * in its own buffer, so it is bound over the committed one for these few triangles and the
     * committed geometry's allocation is never disturbed while a stroke grows.
     */
    private fun drawWet(program: InkShader, frame: FrameState, camChunkX: Double, camChunkY: Double) {
        // Settled runs first, then the one still under the nib over it, so the two overlap the way
        // they were meshed to.
        drawWetBuffer(wetStore, wetParts, program, frame, camChunkX, camChunkY)
        drawWetBuffer(tailStore, tailParts, program, frame, camChunkX, camChunkY)
        if (wetParts.isEmpty() && tailParts.isEmpty()) return
        // Leave the committed buffers bound for the next frame's first draw.
        store.bindForDraw(contextGen)
        store.bindAttributes(program)
    }

    private fun drawWetBuffer(
        buffer: GeometryStore,
        parts: List<Part>,
        program: InkShader,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
    ) {
        if (parts.isEmpty()) return
        if (!buffer.bindForDraw(contextGen)) return
        buffer.bindAttributes(program)
        // The settled runs are put into a fresh buffer in order, so they land back to back and a
        // whole stroke's worth of them collapses into one call rather than one per run.
        var runStart = -1
        var runCount = 0
        fun flush() {
            if (runStart >= 0 && runCount > 0) {
                buffer.drawRange(runStart, runCount)
                lastDrawCalls++
            }
            runStart = -1
            runCount = 0
        }
        for (part in parts) {
            if (part.pass == InkPass.OPAQUE) {
                if (runStart >= 0 && part.slice.indexOffset == runStart + runCount) {
                    runCount += part.slice.indexCount
                } else {
                    flush()
                    runStart = part.slice.indexOffset
                    runCount = part.slice.indexCount
                }
                continue
            }
            flush()
            if (part.pass == InkPass.GLOW) {
                drawGlow(program, buffer, wetRecord(), part, frame, camChunkX, camChunkY)
            } else {
                drawMasked(
                    buffer, part.slice, wetBounds, part.coverColor, part.coverAlpha,
                    frame, part.pass,
                )
            }
            rebind(program, frame, camChunkX, camChunkY)
            buffer.bindForDraw(contextGen)
            buffer.bindAttributes(program)
        }
        flush()
    }

    /**
     * A placed image as one textured quad. The corners are worked out in double precision here and
     * handed over in clip space, so an image a long way from the origin is placed exactly.
     *
     * Only the drag's shift is honoured, never its turn: an image's angle lives in the model, so a
     * selection holding one is turned by the model rather than lifted. The stored angle is folded
     * into the corners here, which is all a rotation costs on a quad.
     */
    private fun drawImage(
        record: Record,
        image: ImageItem,
        frame: FrameState,
        lift: LiftTransform = LiftTransform.NONE,
        alpha: Double = 1.0,
    ) {
        val shader = imageShader ?: return
        val rect = image.rect.translate(lift.dx, lift.dy)
        // Decode for the size the image actually occupies on screen right now; a slice of it, that much larger.
        val share = image.part?.let { minOf(it.w, it.h) }?.takeIf { it > 0.0 } ?: 1.0
        val onScreenEdge = (maxOf(rect.w, rect.h) / share * frame.zoom).toInt().coerceAtLeast(1)
        val texture = textures.textureFor(image.image, onScreenEdge, decodeOn)
        if (texture == 0) return
        val corners = FloatArray(8)
        // A mirrored picture lays each corner's texels on the opposite corner.
        val (l, r) = if (image.flip.x) rect.right to rect.left else rect.left to rect.right
        val (t, b) = if (image.flip.y) rect.bottom to rect.top else rect.top to rect.bottom
        val xs = doubleArrayOf(l, r, l, r)
        val ys = doubleArrayOf(t, t, b, b)
        val turn = image.angle
        val co = kotlin.math.cos(turn)
        val sn = kotlin.math.sin(turn)
        for (i in 0 until 4) {
            var wx = xs[i]
            var wy = ys[i]
            if (turn != 0.0) {
                val ox = wx - rect.centerX
                val oy = wy - rect.centerY
                wx = rect.centerX + ox * co - oy * sn
                wy = rect.centerY + ox * sn + oy * co
            }
            val dx = (wx - frame.scrollX) * frame.zoom
            val dy = (wy - frame.scrollY) * frame.zoom
            corners[2 * i] = (dx / frame.widthPx * 2.0 - 1.0).toFloat()
            corners[2 * i + 1] = (1.0 - dy / frame.heightPx * 2.0).toFloat()
        }
        shader.draw(corners, texture, image.orientation / 90, alpha, image.part)
        lastDrawCalls++
    }

    /**
     * Neon's two halos: the geometry into an offscreen buffer, blurred across and back, then
     * composited under the item at the halo's own brightness. Twice, wide and faint under tight and
     * bright, which is the layering the paged renderer paints.
     *
     * The buffers are a fraction of the viewport, since a blur hides the resolution it was computed
     * at, and each halo composites once rather than per overlap, so a self-crossing scribble cannot
     * pile up into a brighter blob.
     */
    /**
     * Composite every committed item's halo, rebuilding the layer they share only when the view or
     * the content has actually moved. While a stroke is being drawn neither has, so this is one
     * textured quad however much neon is on screen.
     *
     * The halos land under all the ink rather than each under its own item. They are soft and
     * diffuse, so the difference shows only where a neon stroke sits beneath other content, which
     * is a small price for not paying a blur per item per frame.
     */
    private fun drawCommittedHalos(
        program: InkShader,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
    ) {
        val shader = glowShader ?: return
        if (!glowTarget.ready) return
        val glowing = visibleGlows
        if (glowing.isEmpty()) {
            haloKey = null
            return
        }
        val key = "$revision|${frame.zoom}|${frame.scrollX}|${frame.scrollY}|${frame.widthPx}x${frame.heightPx}"
        if (key != haloKey) {
            buildHaloLayer(program, glowing, frame, camChunkX, camChunkY)
            haloKey = key
            rebind(program, frame, camChunkX, camChunkY)
            store.bindForDraw(contextGen)
            store.bindAttributes(program)
        }
        shader.compositeOver(glowTarget.texture(glowTarget.layerIndex), 1.0)
        lastDrawCalls++
        rebind(program, frame, camChunkX, camChunkY)
        store.bindForDraw(contextGen)
        store.bindAttributes(program)
    }

    /** Blur every committed halo into the shared layer, once, for this view. */
    private fun buildHaloLayer(
        program: InkShader,
        glowing: List<Record>,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
    ) {
        glowTarget.bind(glowTarget.layerIndex)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        for (record in glowing) {
            for (part in record.parts) {
                if (part.pass != InkPass.GLOW) continue
                drawGlow(
                    program, store, record, part, frame, camChunkX, camChunkY,
                    targetLayer = glowTarget.layerIndex,
                )
            }
        }
        glowTarget.unbind(frame.widthPx, frame.heightPx)
    }

    /** Neon's lit body and white core, both from the same triangles the halo came from. */
    private fun drawGlowBody(program: InkShader, from: GeometryStore, part: Part) {
        val spec = part.glow ?: return
        GLES30.glEnable(GLES30.GL_BLEND)
        blendOver()
        program.setOverride(spec.bodyColor)
        from.drawRange(part.slice.indexOffset, part.slice.indexCount)
        program.setOverride(spec.coreColor)
        program.setWidthScale(spec.coreScale)
        from.drawRange(part.slice.indexOffset, part.slice.indexCount)
        program.setWidthScale(1.0)
        program.clearOverride()
        lastDrawCalls += 2
    }

    private fun drawGlow(
        program: InkShader,
        from: GeometryStore,
        record: Record,
        part: Part,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
        /** Glow buffer to accumulate into, or -1 to composite straight onto the screen. */
        targetLayer: Int = -1,
        lift: LiftTransform = LiftTransform.NONE,
    ) {
        val shader = glowShader ?: return
        val spec = part.glow ?: return
        if (!glowTarget.ready) return
        val bounds = lift.bounds(record.bounds)

        for (halo in 0 until 2) {
            val radius = if (halo == 0) spec.wideRadius else spec.tightRadius
            val alpha = if (halo == 0) spec.wideAlpha else spec.tightAlpha
            if (alpha <= 0.0 || radius <= 0.0) continue
            // The blur works in the buffer's own pixels, so the content radius comes through the
            // zoom and then the buffer's own ratio to the screen.
            val radiusPx = (radius * frame.zoom * bufferRatioX(frame))
                .coerceAtMost(GlowShader.MAX_TAPS.toDouble() * 2.0)
            if (radiusPx < 0.4) continue

            // Only the stroke's own patch of screen is touched, grown by the blur's reach. A halo
            // is a small thing on a large display, and clearing and blurring the whole buffer for
            // each one is what made inking with neon crawl.
            val patch = glowPatch(bounds, radiusPx / bufferRatioX(frame), frame) ?: continue
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)

            scissorInBuffer(patch, frame)
            glowTarget.bind(0)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            // Exactly the projection the screen pass uses, with nothing divided by anything. The
            // downscale is already done: glViewport maps clip space onto the smaller buffer, so
            // rendering the same picture into it renders it smaller. Shrinking the zoom as well
            // applied the downscale twice and put the halo down at half size in the corner, which
            // is what a halo sitting away from its stroke looks like. It also means the whole
            // buffer is exactly the whole screen, so nothing has to be cropped on the way back.
            applyView(program, frame, camChunkX, camChunkY, lift)
            from.bindForDraw(contextGen)
            from.bindAttributes(program)
            GLES30.glDisable(GLES30.GL_BLEND)
            from.drawRange(part.slice.indexOffset, part.slice.indexCount)
            program.disableAttributes()

            glowTarget.bind(1)
            shader.blur(glowTarget.texture(0), radiusPx, true, glowTarget.bufferWidth, glowTarget.bufferHeight)
            glowTarget.bind(0)
            shader.blur(glowTarget.texture(1), radiusPx, false, glowTarget.bufferWidth, glowTarget.bufferHeight)

            // The buffer is the screen, so every hop samples it one to one.
            if (targetLayer >= 0) {
                glowTarget.bind(targetLayer)
                scissorInBuffer(patch, frame)
            } else {
                glowTarget.unbind(frame.widthPx, frame.heightPx)
                GLES30.glScissor(patch[0], frame.heightPx - patch[1] - patch[3], patch[2], patch[3])
            }
            shader.compositeOver(glowTarget.texture(0), alpha)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            lastDrawCalls += 4
        }
        if (targetLayer >= 0) return

        // The lit body and the white core, both from the very same triangles: the shader overrides
        // the colour and scales the stored spine offset, so neon costs one tessellation and one
        // copy in the buffer rather than three of each.
        applyView(program, frame, camChunkX, camChunkY, lift)
        from.bindForDraw(contextGen)
        from.bindAttributes(program)
        drawGlowBody(program, from, part)
    }

    /**
     * The item's patch of screen, in device pixels with y down, grown by the blur's reach and
     * clipped to the viewport. Null when it falls entirely off screen.
     */
    private fun glowPatch(bounds: Rect, reachPx: Double, frame: FrameState): IntArray? {
        val pad = reachPx * 2.0 + 4.0
        val x0 = ((bounds.left - frame.scrollX) * frame.zoom - pad).toInt().coerceIn(0, frame.widthPx)
        val y0 = ((bounds.top - frame.scrollY) * frame.zoom - pad).toInt().coerceIn(0, frame.heightPx)
        val x1 = ((bounds.right - frame.scrollX) * frame.zoom + pad).toInt().coerceIn(0, frame.widthPx)
        val y1 = ((bounds.bottom - frame.scrollY) * frame.zoom + pad).toInt().coerceIn(0, frame.heightPx)
        if (x1 <= x0 || y1 <= y0) return null
        return intArrayOf(x0, y0, x1 - x0, y1 - y0)
    }

    /** Buffer pixels per screen pixel. The buffer covers the whole screen, so this is its ratio. */
    private fun bufferRatioX(frame: FrameState): Double =
        if (frame.widthPx <= 0) 1.0 else glowTarget.bufferWidth.toDouble() / frame.widthPx

    private fun bufferRatioY(frame: FrameState): Double =
        if (frame.heightPx <= 0) 1.0 else glowTarget.bufferHeight.toDouble() / frame.heightPx

    /** Set the scissor for a glow-buffer pass, converting the device patch into buffer pixels. */
    private fun scissorInBuffer(patch: IntArray, frame: FrameState) {
        val rx = bufferRatioX(frame)
        val ry = bufferRatioY(frame)
        val x = kotlin.math.floor(patch[0] * rx).toInt().coerceIn(0, glowTarget.bufferWidth)
        val yTop = kotlin.math.floor(patch[1] * ry).toInt().coerceIn(0, glowTarget.bufferHeight)
        val w = (kotlin.math.ceil(patch[2] * rx).toInt() + 1).coerceAtMost(glowTarget.bufferWidth - x)
        val h = (kotlin.math.ceil(patch[3] * ry).toInt() + 1).coerceAtMost(glowTarget.bufferHeight - yTop)
        // The buffer shares the framebuffer's y-up convention, so the patch flips into it.
        val y = (glowTarget.bufferHeight - yTop - h).coerceAtLeast(0)
        if (w <= 0 || h <= 0) return
        GLES30.glScissor(x, y, w, h)
    }

    private fun flushRun(start: Int, count: Int) {
        if (start < 0 || count <= 0) return
        store.drawRange(start, count)
        lastDrawCalls++
    }

    /**
     * Stencil the stroke, then paint its colour through the mask exactly once. The cover zeroes the
     * stencil as it draws, so consecutive strokes need no clear between them.
     */
    /** Re-point the ink program after a cover draw took the program and buffer bindings away. */
    private fun rebind(program: InkShader, frame: FrameState, camChunkX: Double, camChunkY: Double) =
        applyView(program, frame, camChunkX, camChunkY)

    /** Bind the ink program for this frame's view, optionally displaced for a dragged selection. */
    private fun applyView(
        program: InkShader,
        frame: FrameState,
        camChunkX: Double,
        camChunkY: Double,
        lift: LiftTransform = LiftTransform.NONE,
    ) {
        program.begin(
            camChunkX, camChunkY,
            frame.scrollX - camChunkX * GeometryStore.CHUNK_SIZE,
            frame.scrollY - camChunkY * GeometryStore.CHUNK_SIZE,
            frame.zoom, frame.widthPx.toDouble(), frame.heightPx.toDouble(),
        )
        if (lift.isIdentity) return
        // The pivot goes in the camera's own chunk frame, the frame the vertices rebuild themselves
        // in, so nothing large is ever subtracted from anything large.
        program.setLift(
            lift.pivot.x - camChunkX * GeometryStore.CHUNK_SIZE,
            lift.pivot.y - camChunkY * GeometryStore.CHUNK_SIZE,
            lift.a, lift.b, lift.c, lift.d, lift.linearScale, lift.dx, lift.dy,
        )
    }

    private fun drawMasked(record: Record, part: Part, frame: FrameState, pass: InkPass) =
        drawMasked(store, part.slice, record.bounds, part.coverColor, part.coverAlpha, frame, pass)

    private fun drawMasked(
        from: GeometryStore,
        slice: BufferSlice,
        bounds: Rect,
        coverColor: Rgba,
        coverAlpha: Double,
        frame: FrameState,
        pass: InkPass,
        under: List<Part>? = null,
    ) {
        val quad = cover ?: return
        // An even-odd fill inverts instead of replacing, so the parity of how many times a pixel
        // was covered is the fill rule itself: a hole cancels, a self-crossing cancels, and the
        // cover then paints exactly what the outline encloses without a single triangle of setup.
        val invert = pass == InkPass.EVEN_ODD
        GLES30.glEnable(GLES30.GL_STENCIL_TEST)
        GLES30.glStencilFunc(GLES30.GL_ALWAYS, if (invert) 0 else 1, 0xFF)
        GLES30.glStencilOp(
            GLES30.GL_KEEP, GLES30.GL_KEEP,
            if (invert) GLES30.GL_INVERT else GLES30.GL_REPLACE,
        )
        GLES30.glStencilMask(0xFF)
        GLES30.glColorMask(false, false, false, false)
        from.drawRange(slice.indexOffset, slice.indexCount)
        lastDrawCalls++
        // Covered tape over the highlight takes its body back out of the mask, so the cover skips it.
        if (under != null) {
            GLES30.glStencilFunc(GLES30.GL_ALWAYS, 0, 0xFF)
            GLES30.glStencilOp(GLES30.GL_KEEP, GLES30.GL_KEEP, GLES30.GL_REPLACE)
            for (p in under) {
                from.drawRange(p.slice.indexOffset, p.slice.indexCount)
                lastDrawCalls++
            }
        }

        GLES30.glColorMask(true, true, true, true)
        GLES30.glStencilFunc(if (invert) GLES30.GL_NOTEQUAL else GLES30.GL_EQUAL, if (invert) 0 else 1, 0xFF)
        GLES30.glStencilOp(GLES30.GL_KEEP, GLES30.GL_KEEP, GLES30.GL_ZERO)
        when (pass) {
            // Exact multiply: the destination is scaled by the source and nothing is added.
            InkPass.MULTIPLY -> GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ZERO)
            // Exact screen: src + dst - src*dst, the multiply reflected about white.
            InkPass.SCREEN -> GLES30.glBlendFunc(GLES30.GL_ONE_MINUS_DST_COLOR, GLES30.GL_ONE)
            else -> blendOver()
        }
        val r = clipRect(bounds, frame)
        // A multiply/screen cover must present the ink already faded by its own alpha (toward white
        // and toward black respectively), since the blend function cannot apply an alpha of its own.
        val color = when (pass) {
            InkPass.MULTIPLY -> ItemMesher.multiplyColor(coverColor, coverAlpha)
            InkPass.SCREEN -> ItemMesher.screenColor(coverColor, coverAlpha)
            else -> coverColor
        }
        val alpha = if (pass == InkPass.MULTIPLY || pass == InkPass.SCREEN) 1.0 else coverAlpha
        quad.draw(r[0], r[1], r[2], r[3], color, alpha, if (pass == InkPass.GRAPHITE) frame else null)
        lastDrawCalls++

        GLES30.glDisable(GLES30.GL_STENCIL_TEST)
        blendOver()
    }

    /** Content bounds to clip space, grown a couple of pixels so the mask is never clipped short. */
    private fun clipRect(bounds: Rect, frame: FrameState): FloatArray {
        val pad = 2.0
        val x0 = (bounds.left - frame.scrollX) * frame.zoom - pad
        val y0 = (bounds.top - frame.scrollY) * frame.zoom - pad
        val x1 = (bounds.right - frame.scrollX) * frame.zoom + pad
        val y1 = (bounds.bottom - frame.scrollY) * frame.zoom + pad
        val w = frame.widthPx.toDouble()
        val h = frame.heightPx.toDouble()
        return floatArrayOf(
            (x0 / w * 2.0 - 1.0).coerceIn(-1.0, 1.0).toFloat(),
            (1.0 - y0 / h * 2.0).coerceIn(-1.0, 1.0).toFloat(),
            (x1 / w * 2.0 - 1.0).coerceIn(-1.0, 1.0).toFloat(),
            (1.0 - y1 / h * 2.0).coerceIn(-1.0, 1.0).toFloat(),
        )
    }

    // --- record bookkeeping ---

    private fun drainEdits() {
        while (true) drained.add(pending.poll() ?: break)
        // Only the newest order matters by the time the frame is drawn. An eraser publishes one per
        // step, and applying each of a backlog in turn is what turned one slow frame into seconds.
        var newest = -1
        for (i in drained.indices) if (drained[i] is Edit.Order) newest = i
        for (i in drained.indices) {
            when (val edit = drained[i]) {
                is Edit.Upsert -> applyUpsert(edit)
                is Edit.Wet -> applyWet(edit)
                is Edit.Lift -> applyLift(edit)
                is Edit.Remove -> applyRemove(edit.item)
                is Edit.Order -> if (i == newest) applyOrder(edit.items)
                is Edit.Reserve -> store.reserve(edit.vertices, edit.indices)
                Edit.Reset -> applyReset()
            }
        }
        drained.clear()
        reportMemory()
    }

    private fun reportMemory() {
        val short = store.outOfMemory
        if (short == reportedOutOfMemory) return
        reportedOutOfMemory = short
        if (short) Log.w(TAG, "geometry buffers could not grow; some items are not drawn")
        onOutOfMemory?.invoke(short)
    }

    private fun applyUpsert(edit: Edit.Upsert) {
        revision++
        // Committing the wet stroke is one step, not two: the buffer is released and the finished
        // stroke takes its place within a single frame's drain, so nothing can be drawn between.
        if (edit.clearsWet) clearWetBuffer()
        // An item edited in place keeps its depth: only a structural change reorders, and that
        // arrives as its own message.
        val previousZ = records[edit.item]?.z
        applyRemove(edit.item)
        val parts = ArrayList<Part>(edit.parts.size)
        for (part in edit.parts) {
            // A translucent run accumulates at full alpha and gets its alpha back at cover time,
            // which is what stops its own overlaps from compounding.
            val baked = if (part.pass == InkPass.OPAQUE) part.color else part.color.withAlpha(255)
            val slice = store.put(part.mesh, baked) ?: continue
            parts.add(Part(slice, part.pass, part.color.withAlpha(255), part.color.a / 255.0, part.glow, part.covers))
        }
        if (parts.isEmpty() && edit.image == null) return
        val record = Record(edit.item, parts, edit.bounds, previousZ ?: nextZ++, edit.image)
        record.fresh = previousZ == null
        if (record.fresh && edit.item in removedSinceOrder) reAdded = true
        records[edit.item] = record
        fileRecord(record)
        if (record.image != null) imageRecords.add(record)
        if (parts.any { it.covers || it.pass == InkPass.MULTIPLY || it.pass == InkPass.SCREEN || it.pass == InkPass.GLOW }) {
            specials.add(record)
        }
        // A new item normally goes on top and is laid onto the tiles as it is; the order message
        // that may follow says otherwise if it went in underneath something.
        if (record.fresh && edit.image == null) {
            record.appendPending = true
            appends.add(record)
        } else {
            tiles.invalidate(record.bounds)
        }
    }

    private fun applyWet(edit: Edit.Wet) {
        when (edit.kind) {
            WetKind.WHOLE -> {
                clearWetBuffer()
                if (edit.parts.isEmpty()) return
                wetBounds = edit.bounds
                tailParts = build(edit.parts, tailStore)
            }
            WetKind.SETTLED -> {
                // Appended, never rewritten: this run is ink that can no longer change.
                wetBounds = edit.bounds
                if (edit.parts.isEmpty()) return
                wetParts = wetParts + build(edit.parts, wetStore)
            }
            WetKind.TAIL -> {
                // Its own buffer, cleared whole, so the churn under the nib cannot fragment the
                // settled runs sitting next to it.
                wetBounds = edit.bounds
                tailStore.clear()
                tailParts = if (edit.parts.isEmpty()) emptyList() else build(edit.parts, tailStore)
            }
        }
    }

    private fun build(parts: List<MeshPart>, into: GeometryStore): List<Part> {
        val built = ArrayList<Part>(parts.size)
        for (part in parts) {
            // A translucent run accumulates at full alpha and gets its alpha back at cover time,
            // which is what stops its own overlaps from compounding.
            val baked = if (part.pass == InkPass.OPAQUE) part.color else part.color.withAlpha(255)
            val slice = into.put(part.mesh, baked) ?: continue
            built.add(Part(slice, part.pass, part.color.withAlpha(255), part.color.a / 255.0, part.glow))
        }
        return built
    }

    private fun applyLift(edit: Edit.Lift) {
        // Only which items are lifted can stale the shared halo layer, since a lifted item is left
        // out of it. How far the drag has got cannot: that is drawn separately. Bumping the
        // revision for the offset too rebuilt every committed halo on screen on every touch
        // sample, which is the cost the layer exists to avoid.
        if (!sameItems(lifted, edit.items)) {
            revision++
            // A lifted item leaves the tiles for its own pass, and goes back into them when dropped.
            for (item in lifted) records[item]?.let { tiles.invalidate(it.bounds) }
            for (item in edit.items) records[item]?.let { tiles.invalidate(it.bounds) }
            lifted.clear()
            lifted.addAll(edit.items)
        }
        liftAt = edit.at
    }

    private fun sameItems(a: List<CanvasItem>, b: List<CanvasItem>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) if (a[i] !== b[i]) return false
        return true
    }

    /** A stand-in record for the wet item, so the glow pass can read its bounds like any other. */
    private fun wetRecord(): Record = Record(WET_KEY, emptyList(), wetBounds, 0.0)

    private fun clearWetBuffer() {
        wetStore.clear()
        wetParts = emptyList()
        tailStore.clear()
        tailParts = emptyList()
    }

    private fun applyRemove(item: CanvasItem) {
        revision++
        val record = records.remove(item) ?: return
        record.removed = true
        if (lastOrder.isNotEmpty()) removedSinceOrder.add(item)
        unfileRecord(record)
        specials.remove(record)
        imageRecords.remove(record)
        tiles.invalidate(record.bounds)
        for (part in record.parts) store.free(part.slice)
    }

    private fun applyOrder(items: List<CanvasItem>) {
        revision++
        if (!orderByDiff(items)) orderByWalk(items)
        lastOrder = items
        reAdded = false
        removedSinceOrder.clear()
    }

    /**
     * The common case: the last order with items taken out and new ones put in, nothing moved. An
     * eraser publishes the whole order on every step, and touching 50.000 records each time cost
     * more than drawing the frame, so the two lists are compared by reference and only where they
     * differ is a record touched. Settled items keep their depth; each new one is slotted between
     * its neighbours. False, having changed nothing, when something moved or no room is left.
     */
    private fun orderByDiff(items: List<CanvasItem>): Boolean {
        val old = lastOrder
        if (old.isEmpty() || reAdded) return false
        // Read only: is everything the two lists do not share either gone or new?
        var i = 0
        var j = 0
        while (i < items.size) {
            if (j < old.size && old[j] === items[i]) {
                i++
                j++
            } else if (j < old.size && records[old[j]] == null) {
                j++
            } else {
                val record = records[items[i]]
                if (record != null && !record.fresh) return false
                i++
            }
        }
        // Depths for each run of new items, between the settled ones on either side of it.
        val run = ArrayList<Record>()
        var below: CanvasItem? = null
        i = 0
        j = 0
        while (true) {
            if (i < items.size && j < old.size && old[j] === items[i]) {
                if (run.isNotEmpty() && !slot(run, below, items[i])) return false
                below = items[i]
                i++
                j++
            } else if (i < items.size && j < old.size && records[old[j]] == null) {
                j++
            } else if (i < items.size) {
                records[items[i]]?.let { if (it.fresh) run.add(it) }
                i++
            } else {
                return run.isEmpty() || slot(run, below, null)
            }
        }
    }

    /** Give [run] depths between [below] and [above]; false when there is no room left between. */
    private fun slot(run: ArrayList<Record>, below: CanvasItem?, above: CanvasItem?): Boolean {
        val top = above?.let { records[it]?.z } ?: Double.POSITIVE_INFINITY
        val bottom = below?.let { records[it]?.z } ?: (if (top.isInfinite()) nextZ else top - run.size - 1)
        val step = if (top.isInfinite()) 1.0 else (top - bottom) / (run.size + 1)
        if (!(step > 1e-6)) return false
        for ((k, record) in run.withIndex()) {
            record.fresh = false
            record.z = bottom + step * (k + 1)
            if (record.z >= nextZ) nextZ = kotlin.math.floor(record.z) + 1.0
            // Under something already painted: it cannot simply be laid over the tiles.
            if (above != null && record.appendPending) {
                record.appendPending = false
                tiles.invalidate(record.bounds)
            }
        }
        run.clear()
        return true
    }

    /** Every item walked and renumbered; what changed place among them has its patch repainted. */
    private fun orderByWalk(items: List<CanvasItem>) {
        // A tile only cares about the order of what overlaps. Walking the new order, an item whose
        // old depth is below one already passed has changed place; only its patch is repainted.
        // Items filed since the last order have no settled depth yet, and their patch is already
        // marked by their arrival, unless they went in under something painted.
        var lastSettled = -1
        for (i in items.indices) if (records[items[i]]?.fresh == false) lastSettled = i
        var highest = Double.NEGATIVE_INFINITY
        var moved = 0
        for (i in items.indices) {
            val record = records[items[i]] ?: continue
            if (record.fresh) {
                record.fresh = false
                if (i < lastSettled && record.appendPending) {
                    record.appendPending = false
                    tiles.invalidate(record.bounds)
                }
            } else if (record.z < highest) {
                if (++moved <= MAX_ORDER_PATCHES) tiles.invalidate(record.bounds)
            } else {
                highest = record.z
            }
            record.z = i.toDouble()
        }
        if (moved > MAX_ORDER_PATCHES) tiles.invalidateAll()
        nextZ = maxOf(nextZ, items.size.toDouble())
    }

    private fun applyReset() {
        revision++
        nextZ = 0.0
        lifted.clear()
        visible.clear()
        visibleGlows.clear()
        visibleFrame = null
        records.clear()
        buckets.clear()
        oversized.clear()
        specials.clear()
        imageRecords.clear()
        appends.clear()
        lastOrder = emptyList()
        removedSinceOrder.clear()
        reAdded = false
        tiles.clear()
        store.clear()
    }

    // --- culling ---

    /**
     * Source over, with the destination's alpha composited too. On screen that changes nothing, and
     * in a tile it is what leaves the colour premultiplied, so the tile can be laid down later.
     */
    private fun blendOver() {
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
        )
    }

    private fun isUniformInk(list: List<Record>, zoom: Double): Boolean {
        val color = list.firstOrNull()?.parts?.firstOrNull()?.coverColor ?: return false
        if (list.size < 64) return false
        for (record in list) {
            if (record.image != null) return false
            for (part in record.parts) {
                if (part.pass != InkPass.OPAQUE || part.coverColor != color || !part.slice.opaqueAt(zoom)) return false
            }
        }
        return true
    }

    private fun updateVisible(frame: FrameState) {
        if (visibleRevision == revision && frame.sameViewport(visibleFrame)) return
        collectVisible(frame)
        visibleGlows.clear()
        val color = visible.firstOrNull()?.parts?.firstOrNull()?.coverColor
        uniformInk = visible.size >= 64 && color != null
        for (record in visible) {
            if (record.image != null) uniformInk = false
            if (record.parts.any { it.pass == InkPass.GLOW }) visibleGlows.add(record)
            if (uniformInk && record.parts.any {
                    it.pass != InkPass.OPAQUE || it.coverColor != color ||
                        !it.slice.opaqueAt(frame.zoom)
                }) uniformInk = false
        }
        visibleFrame = frame
        visibleRevision = revision
    }

    private fun collectVisible(frame: FrameState) = collectInto(visible, viewRect(frame))

    /** Everything filed over [view], once each, in depth order, leaving out what a drag has lifted. */
    private fun collectInto(into: ArrayList<Record>, view: Rect) {
        into.clear()
        for (record in oversized) if (record.bounds.intersects(view)) into.add(record)
        val x0 = chunkOf(view.left)
        val y0 = chunkOf(view.top)
        val x1 = chunkOf(view.right)
        val y1 = chunkOf(view.bottom)
        if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong() > MAX_QUERY_CELLS) {
            // Zoomed so far out that walking cells costs more than testing everything.
            for (record in records.values) if (record.bounds.intersects(view)) into.add(record)
        } else {
            for (cy in y0..y1) {
                for (cx in x0..x1) {
                    val bucket = buckets[key(cx, cy)] ?: continue
                    for (record in bucket) if (record.bounds.intersects(view)) into.add(record)
                }
            }
        }
        into.sortBy { it.z }
        dedupeSorted(into)
    }

    /**
     * Drop the repeats a record filed in several chunks produced, and anything a drag has lifted;
     * the list is already z sorted. A lifted record draws in its own pass, from where it is being
     * dragged to rather than from where its triangles sit.
     */
    private fun dedupeSorted(list: ArrayList<Record>) {
        if (list.isEmpty()) return
        var write = 0
        for (read in list.indices) {
            val record = list[read]
            if (write > 0 && record === list[write - 1]) continue
            if (isLifted(record.item)) continue
            list[write] = record
            write++
        }
        while (list.size > write) list.removeAt(list.size - 1)
    }

    private fun isLifted(item: CanvasItem): Boolean {
        for (i in lifted.indices) if (lifted[i] === item) return true
        return false
    }

    private fun fileRecord(record: Record) {
        val x0 = chunkOf(record.bounds.left)
        val y0 = chunkOf(record.bounds.top)
        val x1 = chunkOf(record.bounds.right)
        val y1 = chunkOf(record.bounds.bottom)
        if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong() > MAX_FILE_CELLS) {
            oversized.add(record)
            return
        }
        for (cy in y0..y1) {
            for (cx in x0..x1) {
                // A set, so taking one out of a crowded chunk is not a walk of the whole chunk.
                buckets.getOrPut(key(cx, cy)) { java.util.Collections.newSetFromMap(IdentityHashMap()) }.add(record)
            }
        }
    }

    private fun unfileRecord(record: Record) {
        val x0 = chunkOf(record.bounds.left)
        val y0 = chunkOf(record.bounds.top)
        val x1 = chunkOf(record.bounds.right)
        val y1 = chunkOf(record.bounds.bottom)
        if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong() > MAX_FILE_CELLS) {
            oversized.removeAll { it === record }
            return
        }
        for (cy in y0..y1) {
            for (cx in x0..x1) {
                val k = key(cx, cy)
                val bucket = buckets[k] ?: continue
                bucket.remove(record)
                if (bucket.isEmpty()) buckets.remove(k)
            }
        }
    }

    private fun chunkOf(v: Double): Int {
        if (!v.isFinite()) return 0
        return floor(v / GeometryStore.CHUNK_SIZE).coerceIn(-32768.0, 32767.0).toInt()
    }

    private fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) or (cy.toLong() and 0xffffffffL)

    companion object {
        private const val TAG = "atlasnotes.gl"

        /** Widest cell span a record is binned across before it is just tested on every frame. */
        private const val MAX_FILE_CELLS = 256L

        /** The whole of a tile buffer, upside down, for copying a tile's pixels back into it. */
        private val TILE_COPY = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

        /** Items from which committed ink is drawn from tiles rather than straight from geometry. */
        private const val TILE_MIN_ITEMS = 4000

        /** Painted tiles that changed whole, repainted per frame; the rest show their old picture one more frame. */
        private const val STALE_TILES_PER_FRAME = 6

        /** Records drawn per frame into damaged patches before the remaining patches wait a frame. */
        private const val PARTIAL_RECORDS_PER_FRAME = 6000

        /**
         * Zoom over a painted scale for that scale to be used as it is during a pinch: from a fifth
         * smaller (tiles shrunk, still sharp) to barely larger (stretched too little to see).
         */
        private const val SHARP_MIN = 0.8
        private const val SHARP_MAX = 1.05

        /** Tiles never painted at a scale that one frame paints; older scales stand in for the rest. */
        private const val FRESH_TILES_PER_FRAME = 8

        /** Tiles of an older scale one stand-in may be cut from; past that it is painted instead. */
        private const val MAX_FALLBACK_TILES = 16L

        /** Reordered items repainted one by one before repainting everything is cheaper. */
        private const val MAX_ORDER_PATCHES = 2000

        /** Cells a cull will walk before it gives up and scans every record instead. */
        private const val MAX_QUERY_CELLS = 4096L

        /** Smallest a minimap marker is drawn, so one thin stroke is still visible. */
        private const val MINIMAP_DOT_PX = 1.5

        /**
         * Device pixels a drag may slide its halo layer before it is blurred again. The layer only
         * holds what was on screen when it was built, so a long drag has to refresh it to pick up
         * anything that has since come into view.
         */
        private const val LIFT_HALO_REBUILD_PX = 96.0

        /** And how far it can turn, for the same reason: about a sixth of a full turn. */
        private const val LIFT_HALO_REBUILD_RAD = 1.0

        /** Smallest residual scale a stretched halo is still read rather than blurred again. */
        private const val LIFT_HALO_KEEP_SCALE = 0.85

        /** Identity for the wet item's stand-in record; never filed or drawn as itself. */
        private val WET_KEY: CanvasItem = object : CanvasItem {
            override val kind = "wet"
            override val resizable = false
            override var locked = false
            override fun paint(r: com.atlasnotes.core.pal.Renderer) = Unit
            override fun bounds() = Rect(0.0, 0.0, 0.0, 0.0)
            override fun translate(dx: Double, dy: Double) = Unit
            override fun contains(p: com.atlasnotes.core.geometry.Pt) = false
            override fun centroid() = com.atlasnotes.core.geometry.Pt.ZERO
            override fun intersectsCircle(cx: Double, cy: Double, radius: Double) = false
            override fun snapshotGeometry(): com.atlasnotes.core.model.GeometrySnapshot =
                throw UnsupportedOperationException()
            override fun restoreGeometry(snap: com.atlasnotes.core.model.GeometrySnapshot) = Unit
            override fun applyTransform(t: com.atlasnotes.core.geometry.Affine) = Unit
        }
    }
}

internal fun FrameState.sameViewport(other: FrameState?): Boolean =
    other != null && zoom == other.zoom && scrollX == other.scrollX && scrollY == other.scrollY &&
        widthPx == other.widthPx && heightPx == other.heightPx

// Margen para la conversión a float del zoom y el cálculo de longitud en la GPU.
internal fun BufferSlice.opaqueAt(zoom: Double): Boolean =
    minReach * zoom > com.atlasnotes.core.infinite.CanvasProjection.MIN_HALF_WIDTH_PX + 0.001
