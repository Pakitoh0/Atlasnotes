package com.atlasnotes.ui

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.atlasnotes.R
import com.atlasnotes.canvas.InteractionController
import com.atlasnotes.canvas.ItemClipboard
import com.atlasnotes.core.fill.ColorDrop
import com.atlasnotes.core.fill.DropAction
import com.atlasnotes.core.fill.FillGrid
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.history.Command
import com.atlasnotes.core.history.TransformItems
import com.atlasnotes.core.history.CompositeCommand
import com.atlasnotes.core.history.EditLabel
import com.atlasnotes.core.history.History
import com.atlasnotes.core.history.LockItems
import com.atlasnotes.core.history.RefillShapes
import com.atlasnotes.core.history.RestyleItems
import com.atlasnotes.core.infinite.AddCanvasItem
import com.atlasnotes.core.infinite.AddCanvasItems
import com.atlasnotes.core.infinite.CanvasBackground
import com.atlasnotes.core.infinite.CanvasSelection
import com.atlasnotes.core.infinite.CanvasViewport
import com.atlasnotes.core.infinite.EraseCanvasItems
import com.atlasnotes.core.infinite.InsertCanvasItem
import com.atlasnotes.core.infinite.MeshPart
import com.atlasnotes.core.infinite.MeshedItem
import com.atlasnotes.core.infinite.Minimap
import com.atlasnotes.core.infinite.OnCanvas
import com.atlasnotes.core.infinite.OverlayTessellator
import com.atlasnotes.core.infinite.ReplaceCanvasItems
import com.atlasnotes.core.infinite.StrokeTessellator
import com.atlasnotes.core.infinite.EraseSession
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.infinite.GlowSpec
import com.atlasnotes.core.infinite.InkPass
import com.atlasnotes.core.infinite.ItemMesher
import com.atlasnotes.core.infinite.Waypoint
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.DrawStyle
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageCrop
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.PageLayers
import com.atlasnotes.core.model.forExport
import com.atlasnotes.core.model.deepCopyAll
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.Labelled
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.ShapeLabel
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.model.TapeItem
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.model.TextStyle
import com.atlasnotes.core.pal.FontFace
import com.atlasnotes.core.pal.Renderer
import com.atlasnotes.core.pal.TextMeasurer
import com.atlasnotes.core.tools.InkPalette
import com.atlasnotes.core.tools.ShapeConfig
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import com.atlasnotes.core.tools.ToolDefaults
import com.atlasnotes.core.vector.VectorMesher
import com.atlasnotes.gl.CanvasScene
import com.atlasnotes.gl.InfiniteCanvasView
import com.atlasnotes.ui.theme.Palette

internal fun InfiniteDocument.cropImage(item: ImageItem, part: Rect): Command? {
    if (!holds(item) || ImageCrop.isWhole(part) || part.w <= 0.0 || part.h <= 0.0) return null
    val before = item.snapshotGeometry()
    item.part = ImageCrop.partOf(item, part)
    item.rect = ImageCrop.croppedRect(item, part)
    itemChanged(item)
    val items = listOf(item)
    val edit = TransformItems(items, listOf(before), listOf(item.snapshotGeometry()))
    return OnCanvas(this, edit, items)
}

/**
 * The infinite canvas's orchestrator, mirroring [Editor]'s role for the paged notebook: it owns the
 * document, the view, the history stack and the gesture layer, and exposes the Compose-observable
 * state the chrome reads.
 *
 * It is a sibling of [Editor], not a mode inside it. [Editor] is already the largest file in the
 * project and every file operation would have grown a document-type branch. It also deliberately
 * creates no temp directories of its own at construction: [Editor]'s constructor purges the shared
 * ones, so a second object doing the same would delete the open note's live files.
 */
@Stable
/** How near ink a finger tap during playback may land to play from it, in dp. */
private const val INK_TAP_DP = 8.0

class InfiniteEditor(context: Context) : ToolPopupHost, SelectionMenuHost, LongPressMenuHost, TextEditHost, ColorDropHost, AudioHost, CropHost, ZoomPillHost {

    private val appContext = context.applicationContext

    var document: InfiniteDocument = InfiniteDocument()
        private set

    val history = History()

    val view = InfiniteCanvasView(appContext)

    /** The front buffer wet ink goes into, above [view] and transparent whenever no pen is down. */
    val pad = com.atlasnotes.gl.GlWetPad(appContext)

    /**
     * The two surfaces, in order. They are siblings rather than one view because the canvas needs a
     * multisampled config and the front buffer cannot have one.
     */
    val surfaces = android.widget.FrameLayout(appContext).apply {
        addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
        addView(pad, android.widget.FrameLayout.LayoutParams(-1, -1))
    }

    val viewport: CanvasViewport get() = view.viewport

    val interaction = InfiniteInteraction(
        viewport = view.viewport,
        requestRender = { view.publish() },
        onViewChanged = { onViewChanged() },
        onPinchEngaged = { zoomPillShown++ },
        setInteractive = { active, linger -> view.setInteractive(active, linger) },
        configFor = { configFor(it) },
        onWetStroke = { publishWetStroke(it) },
        wetOnFront = { frontInk },
        onCommitStroke = { commitStroke(it) },
        onScribbleErase = { stroke, taken -> commitScribbleErase(stroke, taken) },
        publishTogether = ::publishErase,
        onEraseBegin = {
            EraseSession(document).apply {
                onMeshPrepared = { stroke, mesh -> eraseMeshes[stroke] = mesh }
            }
        },
        onEraseEnd = { commitErase(it) },
        onEraseLifted = { maybeSwitchBackAfterErase() },
        onEraserCursor = { at, radius -> view.setEraserCursor(at, radius) },
        onPendingShape = { publishPendingShape(it) },
        onCommitShape = { commitItem(it) },
        shapeConfig = { shapeConfig },
        inkColor = { inkColor },
        detectShapes = { detectShapes },
        selection = { selection },
        itemsIn = { rect -> document.itemsIn(rect) },
        onSelectionChanged = { publishOverlay() },
        onCommitSelection = { commitSelection(it) },
        onLiftSelection = { items, at -> scene.setLift(items, at) },
        devicePxPerDp = { devicePxPerDp },
        onMinimapPress = { vx, vy -> minimapTap(vx, vy) },
        onContextMenu = { vp, content, locked -> contextMenu = ContextMenuTarget(vp.x, vp.y, content, locked) },
        hasPasteContent = { hasClipboardItems || clipboardHasImage || clipboardHasText },
        onToolChanged = { adoptTool(it) },
        onDoubleTap = { vp, toolType, selectedBefore -> onDoubleTap(vp, toolType, selectedBefore) },
        isEditingText = { editingLabel != null },
        onCommitText = { commitText() },
        onAudioTap = { tapAudio(it) },
        onPeelTape = { peelTape(it) },
        onUserMovedView = { AudioPlayback.userMoved(this) },
    )

    private val devicePxPerDp = appContext.resources.displayMetrics.density.toDouble()
    private val imageCodec = com.atlasnotes.platform.AndroidImageCodec()

    /** Per-tool style, with the toolbar's active ink colour folded in at draw time. */
    private val toolConfigs = HashMap<Tool, ToolConfig>()
    // Read by toolConfig() so the bar repaints when a config changes; declared early as constructors call the setters.
    private var configRev by mutableStateOf(0)

    /** The armed tool, mirrored into Compose so the toolbar can show which one it is. */
    var tool by mutableStateOf(Tool.PEN)
        private set

    /** The active ink colour, used by any tool without a colour override of its own. */
    var inkColor by mutableStateOf(InkPalette.DEFAULT)
        private set

    /** The shape tool's style. */
    var shapeConfig by mutableStateOf(ShapeConfig())
        private set

    /** Whether a held freehand stroke may snap to the shape it looks like. */
    private var detectShapes = false

    /** Live zoom, mirrored into Compose so a readout can follow a pinch frame by frame. */
    override var zoomPercent by mutableStateOf(100)
        private set

    /** Zoom lock: pinch and the zoom buttons stop changing the zoom, as in the paged editor. */
    override var zoomLocked by mutableStateOf(false)
        private set

    override var zoomPillShown by mutableStateOf(0)
        private set

    /** A canvas has no fit magnets, so the pill always reads a percentage. */
    override val zoomFit: Int? get() = null

    var title by mutableStateOf("Untitled")
        private set

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    /** Set when the GL surface refuses to come up, so the host can say so instead of showing black. */
    var renderFailure by mutableStateOf<String?>(null)
        private set

    /** Set while some items are left undrawn because the device could not spare the memory. */
    var outOfMemory by mutableStateOf(false)
        private set

    /** Fired after any edit that makes the document dirty, so the host can schedule an autosave. */
    var onContentChanged: (() -> Unit)? = null

    /** Whether the minimap is shown (kept disabled: F22 removed from product scope). */
    var minimapVisible by mutableStateOf(false)
        private set

    /** Fired when the user turned the minimap on or off, so the host can remember it for every canvas. */
    var onMinimapToggled: ((Boolean) -> Unit)? = null

    fun toggleMinimap() {
        showMinimap(false)
        onMinimapToggled?.invoke(false)
    }

    /** Show or hide the minimap without reporting it back; kept disabled per product scope. */
    fun showMinimap(@Suppress("UNUSED_PARAMETER") visible: Boolean) {
        minimapVisible = false
        view.minimapVisible = false
    }

    /**
     * Disappearing ink: strokes are held on screen and melt away instead of joining the document.
     * The same hold and fade the paged canvas uses, so the wand behaves alike on either surface.
     */
    var wandEnabled by mutableStateOf(false)
        private set

    fun toggleWand() {
        wandEnabled = !wandEnabled
        interaction.wandEnabled = wandEnabled
        if (!wandEnabled) clearFading()
    }

    /** Saved views, mirrored into Compose so the chrome can list them. */
    var waypoints by mutableStateOf<List<Waypoint>>(emptyList())
        private set

    /** Whether the debug HUD is up; the Show debug menu gesture toggles it, as on the paged canvas. */
    var debugVisible by mutableStateOf(false)
        private set

    fun toggleDebug() {
        debugVisible = !debugVisible
        view.publish()
    }

    /** What is selected, and the arithmetic of moving, scaling and rotating it. */
    var selection = CanvasSelection(document)
        private set

    /** True while anything is selected, so the chrome can offer the actions that need one. */
    var hasSelection by mutableStateOf(false)
        private set

    /** The GL-side mirror of the document. Fed by [modelListener]; never reads the model itself. */
    private val scene = CanvasScene()

    /** One low-priority thread decoding images, so a big photo never stalls a frame. */
    private val decodeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "atlasnotes-canvas-decode").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** Where inserted images are written; supplied by the host so both editors share one dir. */
    var imageDir: java.io.File? = null

    /**
     * Keeps the renderer in step with the model. Every mutation goes through [InfiniteDocument],
     * including the ones history performs, so undo and redo repaint through exactly this path with
     * nothing extra to remember.
     */
    private val modelListener = object : InfiniteDocument.Listener {
        override fun onItemAdded(item: CanvasItem) {
            itemsRevision++
            pushItem(item)
        }

        override fun onItemRemoved(item: CanvasItem) {
            itemsRevision++
            // Drop any mesh job still running for it, so its result cannot file the record again.
            if (item is ImageItem) vectorMeshGen.remove(item)
            // El historial conserva las muestras. La cinta se puede reconstruir al deshacer.
            if (item is Stroke && item.finished) item.releaseGeometry()
            scene.remove(item)
            if (item === AudioPlayback.session?.item) AudioPlayback.closeIfGone(this@InfiniteEditor)
        }

        override fun onOrderChanged() {
            // Once per structural edit rather than once per item, so an eraser drag that cuts a
            // dozen strokes publishes one ordering instead of a dozen.
            scene.setOrder(document.items)
            view.publish()
        }

        override fun onItemChanged(item: CanvasItem) {
            pushItem(item)
            view.publish()
        }

        override fun onReset() {
            itemsRevision++
            rebuildScene()
            view.publish()
            AudioPlayback.closeIfGone(this@InfiniteEditor)
        }
    }

    init {
        view.input = {
            dual?.touch(it.actionMasked)
            interaction.onTouch(it)
        }
        view.genericMotion = { interaction.onGenericMotion(it) }
        view.hover = { interaction.onHover(it) }
        view.afterLayout = { applyInitialView() }
        view.onContextReady = { renderFailure = view.failure }
        pad.onSurfaceLost = { endFrontInk(); settleHeld() }
        view.minimapVisible = minimapVisible
        view.scene = scene
        // Decoding reads a file and can take tens of milliseconds, so it never runs on the render
        // thread; the finished bitmap is uploaded at the start of the next frame, which the decode
        // asks for itself, since nothing else may be drawing.
        scene.decodeOn = { work -> decodeExecutor.execute { work.run(); view.requestRender() } }
        scene.onOutOfMemory = { short -> view.post { outOfMemory = short } }
        scene.requestRender = { view.requestRender() }
        document.listener = modelListener
        // Whatever is added while this canvas records takes the recording's moment.
        history.onPush = { command -> AudioRecording.stamp(this, command.added()) }
    }

    /**
     * Set only while the stroke under the pen is being committed, so the message that adds it also
     * releases the wet buffer. Two messages would let a frame fall between them and blink.
     */
    private var committingWetStroke = false

    /** Tessellate [item] and hand the triangles to the renderer, or drop it if it draws nothing. */
    private fun pushItem(item: CanvasItem) {
        // Held back while the front buffer is still the only thing showing this stroke. The
        // document and the history already have it; only its triangles wait.
        for (h in heldItems) if (h === item) return
        if (item is ImageItem) {
            if (!pushVectorImage(item)) scene.upsertImage(item, item.paintBounds())
            return
        }
        val meshed = (if (item is Stroke) eraseMeshes.remove(item) else null) ?: ItemMesher.mesh(item)
        if (meshed == null || meshed.isEmpty) {
            scene.remove(item)
            return
        }
        scene.upsert(item, meshed.parts, meshed.bounds, committingWetStroke)
    }

    /**
     * A placed SVG becomes triangles like everything else, so it stays sharp at any zoom instead of
     * magnifying a texture. Nothing about it is cached as pixels, which is why a pinch costs it
     * nothing.
     *
     * The meshing runs on the decode thread. A thousand-path drawing takes long enough that doing
     * it inline would stall the edit that triggered it, and a placeholder box holds the space
     * meanwhile since there is no texture to stand in. The box also stays put when a document uses
     * only constructs this pipeline does not draw: the gap should be visible, not silent.
     *
     * Returns false for a raster image, which takes the texture path as before.
     */
    private fun pushVectorImage(item: ImageItem): Boolean {
        // La malla SVG ignora el recorte. La textura admite el área visible y conserva el original.
        if (item.part != null) {
            vectorMeshGen.remove(item)
            return false
        }
        if (!com.atlasnotes.platform.ImageDecoder.isVector(item.image.file.path)) return false
        val bounds = item.paintBounds()
        scene.upsert(item, vectorPlaceholder(bounds), bounds)
        val token = vectorMeshSeq.incrementAndGet()
        vectorMeshGen[item] = token
        val rect = item.rect
        val orientation = item.orientation
        val angle = item.angle
        val flip = item.flip
        decodeExecutor.execute {
            val parsed = com.atlasnotes.platform.VectorScenes.sceneFor(item.image.file)
            val parts = if (parsed == null) {
                emptyList()
            } else {
                VectorMesher.mesh(parsed, rect, orientation, angle, StrokeTessellator.DEFAULT_TOLERANCE, flip)
            }
            // The mesher stops at a vertex ceiling; say so rather than silently drawing part of it.
            if (parts.sumOf { it.mesh.vertexCount } >= VectorMesher.MAX_VERTICES) {
                android.util.Log.w(
                    "InfiniteEditor",
                    "svg drawn only as far as the ${VectorMesher.MAX_VERTICES} vertex ceiling: " +
                        item.image.file.path,
                )
            }
            // Claimed and filed on the main thread, so this cannot land after a removal that was
            // decided while it ran and put the item back on the canvas.
            view.post {
                if (!vectorMeshGen.remove(item, token) || parts.isEmpty()) return@post
                scene.upsert(item, parts, bounds)
                view.publish()
            }
        }
        return true
    }

    /** The faint box that holds a vector image's place until its triangles land. */
    private fun vectorPlaceholder(bounds: Rect): List<MeshPart> {
        val b = com.atlasnotes.core.infinite.MeshBuilder(4, 6)
        b.rect(bounds.left, bounds.top, bounds.w, bounds.h)
        return listOf(MeshPart(b.build(), VECTOR_PLACEHOLDER, InkPass.OPAQUE))
    }

    /** Which mesh job owns each vector image's record, so a stale one cannot overwrite a newer. */
    private val vectorMeshGen = java.util.concurrent.ConcurrentHashMap<ImageItem, Long>()
    private val vectorMeshSeq = java.util.concurrent.atomic.AtomicLong()

    /** Re-tessellate the whole document, after a load or a wholesale list replacement. */
    private fun rebuildScene() {
        scene.reset()
        vectorMeshGen.clear()
        pushChunk(document.items.toList(), 0, ++sceneBuild)
    }

    /** Which [rebuildScene] is current, so a chunk left over from an older one stops. */
    private var sceneBuild = 0

    /**
     * Mesh [items] from [from] on, [SCENE_CHUNK] at a time, each chunk only once a frame has taken the
     * one before: every mesh of a huge canvas held at once runs the heap out before the GL thread sees one.
     */
    private fun pushChunk(items: List<CanvasItem>, from: Int, build: Int) {
        if (build != sceneBuild) return
        val to = minOf(from + SCENE_CHUNK, items.size)
        // A later chunk runs after edits may have landed, so what was erased meanwhile stays out.
        scene.batch { for (i in from until to) if (from == 0 || document.holds(items[i])) pushItem(items[i]) }
        scene.setOrder(document.items)
        if (to < items.size) view.publishThen { mainHandler.post { pushChunk(items, to, build) } }
    }

    /** Repaint the canvas with whatever the model currently says. */
    fun requestRender() = view.publish()

    // --- tools ---

    /** The single tool armed before this one, for the tap-gesture toggles; null until a switch. */
    private var previousTool: Tool? = null

    /** The tools the eraser and the select tool replaced, for their "switch back" options. */
    private var toolBeforeEraser: Tool? = null
    private var toolBeforeSelect: Tool? = null

    fun armTool(next: Tool) {
        commitText()
        // Leaving the selection tools drops the selection, so its chrome cannot linger over ink.
        if (tool != next && (tool == Tool.SELECT || tool == Tool.LASSO)) interaction.clearSelection()
        // After the clear, so a long-press grab's borrowed selection tool is never remembered.
        if (tool != next) {
            previousTool = tool
            if (next == Tool.ERASER) toolBeforeEraser = tool
            if (next == Tool.SELECT) toolBeforeSelect = tool
        }
        adoptTool(next)
    }

    /**
     * "Switch back after erasing", as on a note: a lifted drag of the armed eraser re-arms the pen
     * it replaced. A stylus-tip or side-button erase never armed the eraser, so it is left alone.
     */
    private fun maybeSwitchBackAfterErase() {
        if (tool != Tool.ERASER || !toolConfig(Tool.ERASER).switchBackAfterErase) return
        toolBeforeEraser?.takeIf { it.isStroke }?.let { armTool(it) }
    }

    /**
     * "Switch back after a selection action", as on a note: a move, resize, turn or menu action of
     * the select tool re-arms the pen it replaced. A long-press grab gives its tool back by itself.
     */
    private fun maybeSwitchBackAfterSelect() {
        if (interaction.grabbing) return
        if (tool != Tool.SELECT || !toolConfig(Tool.SELECT).switchBackAfterSelect) return
        toolBeforeSelect?.takeIf { it.isStroke }?.let { armTool(it) }
    }

    /** Run the action a finger or stylus tap is mapped to, as the paged editor does. */
    fun dispatchTapGesture(action: String) {
        when (action) {
            "undo" -> undo()
            "redo" -> redo()
            "toggle_pan" -> toggleTool(Tool.PAN)
            "toggle_eraser" -> toggleTool(Tool.ERASER)
            "toggle_lasso" -> toggleTool(Tool.LASSO)
            "toggle_previous" -> previousTool?.let { armTool(it) }
        }
    }

    /** Arm [target], or if it is already armed, return to the previous tool. */
    private fun toggleTool(target: Tool) {
        if (tool == target) previousTool?.let { armTool(it) } else armTool(target)
    }

    /** Show a tool the gesture layer armed by itself: a long-press grab, and its release. */
    private fun adoptTool(next: Tool) {
        val marked = interaction.connecting
        tool = next
        interaction.tool = next
        if (marked != interaction.connecting) publishOverlay()
    }

    // --- selection actions ---

    /**
     * The selection's own clipboard, and the actions the floating menu offers.
     *
     * These are the canvas's siblings of the paged controller's, not a reuse of them: the paged ones
     * are written against pages, and every one of them would need a page index that does not exist
     * here. The behaviour they present is the same, which is what the shared [SelectionMenu] holds
     * them to.
     */
    /** Only text needs a measurer to clone, and the canvas has none; this satisfies the signature. */
    private val textMeasurer = com.atlasnotes.platform.AndroidTextMeasurer()

    /** Where the floating menu sits, or null while a gesture is running or nothing is selected. */
    override var selectionMenuRect: Rect? by mutableStateOf(null)
        private set

    /** Re-anchor the floating menu over the settled selection, or take it away. */
    private fun refreshSelectionMenu() {
        val box = selection.box
        if (box == null || interaction.mode != CanvasPointerMode.IDLE) {
            selectionMenuRect = null
            return
        }
        val bounds = Rect.bounding(box.corners().map { viewport.contentToViewport(it) })
        // Lift the anchor's top clear of the rotate grip, which is drawn its arm plus its own
        // radius above the box. Without this the bar lands on the grip and buries it. The bottom
        // stays put, so the fallback placement below the selection is unchanged.
        val clearance = OverlayTessellator.GRIP_ARM_PX + OverlayTessellator.GRIP_PX / 2.0
        selectionMenuRect = Rect(bounds.x, bounds.y - clearance, bounds.w, bounds.h + clearance)
    }

    override fun dismissSelectionMenu() {
        selectionMenuRect = null
    }

    /** Delete whatever is selected, as one undoable edit. */
    override fun deleteSelection() {
        val items = selection.items
        if (items.isEmpty()) return
        val command = EraseCanvasItems.capture(document, items)
        document.removeAll(items)
        history.push(command)
        interaction.clearSelection()
        markDirty()
        refresh()
        maybeSwitchBackAfterSelect()
    }

    override fun copySelection() {
        if (selection.isEmpty) return
        copyToClipboard(cut = false)
        maybeSwitchBackAfterSelect()
    }

    /** Put copies of the selection on the item clipboard both panes share; a [cut]'s are spent by the paste that lands them. */
    private fun copyToClipboard(cut: Boolean) {
        ItemClipboard.clip = ItemClipboard.Clip(selection.items.deepCopyAll(textMeasurer), document.dpi, document, cut, selection.items)
    }

    override fun cutSelection() {
        if (selection.isEmpty) return
        copyToClipboard(cut = true)
        deleteSelection() // also runs the select tool's switch-back, once
    }

    /** Clone the selection a nudge down and right, and leave the copies selected. */
    override fun duplicateSelection() {
        if (selection.isEmpty) return
        val clones = selection.items.deepCopyAll(textMeasurer)
        com.atlasnotes.core.model.Groups.refresh(clones, document.items)
        for (clone in clones) clone.translate(DUPLICATE_NUDGE, DUPLICATE_NUDGE)
        com.atlasnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = false)
        document.addAll(clones)
        history.push(AddCanvasItems(document, clones))
        selection.select(clones)
        markDirty()
        refresh()
        publishOverlay()
        maybeSwitchBackAfterSelect()
    }

    /**
     * Pin the selection where it is, then put the selection away, since a locked item cannot stay
     * selected. A held finger over it is the only way back, and it offers exactly that.
     */
    override fun lockSelection() {
        if (selection.isEmpty) return
        val items = selection.items.toList()
        for (item in items) item.locked = true
        history.push(LockItems(items, true))
        interaction.clearSelection()
        markDirty()
        refresh()
        publishOverlay()
        maybeSwitchBackAfterSelect()
    }

    override fun unlockItem(item: CanvasItem) {
        if (!item.locked) return
        item.locked = false
        history.push(LockItems(listOf(item), false))
        markDirty()
        refresh()
    }

    /**
     * Paste the clipboard with its top-left at [atContent]; without one, a nudge from where it was
     * copied on this canvas, or centred in the view when it came from elsewhere.
     */
    fun pasteClipboard(atContent: Pt? = null) {
        val clip = ItemClipboard.clip ?: return
        val home = clip.isFrom(document)
        val clones = ItemClipboard.copiesFor(clip, document.dpi, home, textMeasurer).filter(::canvasKeeps)
        val leftOut = clones.size < clip.items.size
        if (leftOut) onMessage?.invoke(appContext.getString(R.string.paste_text_left_out), null)
        var box: Rect? = null
        for (clone in clones) box = box?.union(clone.bounds()) ?: clone.bounds()
        val bounds = box ?: return
        val (dx, dy) = when {
            atContent != null -> atContent.x - bounds.left to atContent.y - bounds.top
            home -> DUPLICATE_NUDGE to DUPLICATE_NUDGE
            else -> viewport.centerContent.let { c -> c.x - bounds.center.x to c.y - bounds.center.y }
        }
        for (clone in clones) clone.translate(dx, dy)
        com.atlasnotes.core.model.Groups.refresh(clones, document.items)
        com.atlasnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = clip.cut)
        document.addAll(clones)
        history.push(AddCanvasItems(document, clones))
        // A cut that did not land whole stays on the clipboard: it is the only copy left.
        if (clip.cut && !leftOut && ItemClipboard.clip === clip) ItemClipboard.clip = null
        selection.select(clones)
        armTool(Tool.SELECT)
        markDirty()
        refresh()
        publishOverlay()
    }

    override val hasClipboardItems: Boolean get() = ItemClipboard.clip != null

    // --- long-press paste menu ---

    /** Where a held finger opened the paste menu, or null when no menu is open. */
    override var contextMenu: ContextMenuTarget? by mutableStateOf(null)

    override val clipboardHasImage: Boolean
        get() = com.atlasnotes.platform.SystemClipboard.hasImage(appContext)

    override val clipboardHasText: Boolean
        get() = com.atlasnotes.platform.SystemClipboard.hasText(appContext)

    /** The clipboard's text becomes a sticky note centred on the press: the canvas has no text box, and a note's words are saved and undone like any item. */
    override fun pasteClipboardTextAt(content: Pt) {
        val text = com.atlasnotes.platform.SystemClipboard.text(appContext)?.trim()?.take(PASTE_TEXT_MAX) ?: return
        commitText()
        interaction.clearSelection()
        selection.select(listOf(addTextNote(content, text)))
        publishOverlay()
    }

    /** A sticky with [text] centred on [content], one undo step. */
    private fun addTextNote(content: Pt, text: String): CanvasItem {
        // Longer text gets a bigger note so it is not left spilling over the edge.
        val side = STICKY_DP * kotlin.math.sqrt(text.length / 60.0).coerceIn(1.0, 3.0) * devicePxPerDp / viewport.zoom
        val card = CanvasCards.sticky(content, side)
        card.label = ShapeLabel(text, ShapeLabel.styleFor(card, textPointSize, textFace), textMeasurer)
        commitItem(card)
        return card
    }

    /** Dual's text from the PC: a board keeps no loose text boxes, so it goes on a sticky like «Pegar como nota». */
    internal fun addDualText(content: Pt, text: String) {
        addTextNote(content, text)
    }

    /** Una fórmula del PC: la imagen con su LaTeX dentro, como las demás de una pizarra; la que no se puede componer se queda como texto. */
    internal fun addDualFormula(content: Pt, latex: String) {
        val board = document
        val dark = view.paperColor.luminance() < 0.5
        kotlin.concurrent.thread(name = "atlasnotes-formula") {
            val image = runCatching { FormulaImage.render(latex, dark) }.getOrNull()
            mainHandler.post {
                if (document !== board) return@post
                val file = imageDir?.let { image?.toFile(it) }
                if (image == null || file == null) {
                    addTextNote(content, latex)
                    return@post
                }
                val scale = FORMULA_EM_DP * devicePxPerDp / viewport.zoom / image.emPx
                val rect = Rect(content.x, content.y, image.bitmap.width * scale, image.bitmap.height * scale)
                commitItem(ImageItem(ImageData(file, image.bitmap.width, image.bitmap.height), rect).also { it.latex = latex })
            }
        }
    }

    /** Una fórmula corregida desde el PC, en un solo paso de deshacer. */
    internal fun fixDualFormula(item: ImageItem, edit: Command) {
        edit.redo()
        document.itemChanged(item)
        history.push(OnCanvas(document, edit, listOf(item)))
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun dismissContextMenu() {
        contextMenu = null
    }

    override fun pasteItemsAt(content: Pt) {
        pasteClipboard(content)
    }

    override fun pasteClipboardImageAt(content: Pt) {
        kotlin.concurrent.thread(name = "atlasnotes-clip-read", isDaemon = true) {
            val bytes = com.atlasnotes.platform.SystemClipboard.imageBytes(appContext)
            mainHandler.post {
                if (bytes != null) insertImage(content) { bytes }
                else onMessage?.invoke(appContext.getString(R.string.err_clipboard_no_image), null)
            }
        }
    }

    // --- Recorte reversible de una imagen ---

    override fun canCropSelection(): Boolean = selection.items.singleOrNull() is ImageItem

    override var cropFrame by mutableStateOf<CropFrame?>(null)
        private set

    /** The picture in crop mode, or null outside it. */
    private var cropping: ImageItem? = null

    override fun startCrop() {
        val item = selection.items.singleOrNull() as? ImageItem ?: return
        interaction.clearSelection()
        publishOverlay()
        cropping = item
        val c = viewport.contentToViewport(item.rect.center)
        cropFrame = CropFrame(
            c.x.toFloat(), c.y.toFloat(), (item.rect.w * viewport.zoom).toFloat(), (item.rect.h * viewport.zoom).toFloat(),
            Math.toDegrees(item.angle).toFloat(),
        )
    }

    override fun finishCrop(part: Rect?) {
        val item = cropping ?: return
        cropping = null
        cropFrame = null
        if (part == null) return
        val command = document.cropImage(item, part) ?: return
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun copySelectionAsImage() {
        val bmp = renderSelectionBitmap()
        val ok = bmp != null && com.atlasnotes.platform.SystemClipboard.putImage(appContext, bmp, "AtlasNotes selection")
        onMessage?.invoke(appContext.getString(if (ok) R.string.image_copied else R.string.err_copy_image), null)
    }

    override fun selectionImageForShare(): java.io.File? {
        val file = renderSelectionBitmap()?.let { com.atlasnotes.platform.ShareFiles.png(appContext, it, document.title) }
        if (file == null) onMessage?.invoke(appContext.getString(R.string.err_share_image), null)
        return file
    }

    /**
     * The selected items alone over the canvas's paper and ruling, cut to their bounds, at twice
     * content size with the longest side capped, like the paged Screenshot tool's capture.
     */
    private fun renderSelectionBitmap(formula: Boolean = false): android.graphics.Bitmap? {
        if (selection.isEmpty) return null
        val picked = HashSet(selection.items)
        // A formula is read from its ink alone: ruling and other items only confuse the model.
        val items = document.items.filter { it in picked && (!formula || it is Stroke) }.forExport()
        val bounds = items.map { it.paintBounds() }.reduceOrNull { a, b -> a.union(b) } ?: return null
        if (bounds.w <= 0.0 || bounds.h <= 0.0) return null
        val maxDim = if (formula) 1536.0 else 4096.0
        val res = minOf(2.0, maxDim / bounds.w, maxDim / bounds.h).coerceAtLeast(if (formula) 0.0 else 0.05)
        val surface = com.atlasnotes.platform.AndroidRasterSurface.create(
            kotlin.math.ceil(bounds.w * res).toInt().coerceIn(1, maxDim.toInt()),
            kotlin.math.ceil(bounds.h * res).toInt().coerceIn(1, maxDim.toInt()),
        )
        surface.fill(view.paperColor)
        val r = surface.renderer()
        r.scale(res, res)
        r.translate(-bounds.left, -bounds.top)
        val bg = document.background
        if (!formula && bg.pattern != com.atlasnotes.core.model.PagePattern.NONE) {
            val spacing = bg.clampedSpacing
            val period = spacing * com.atlasnotes.core.infinite.BackgroundPattern.levelMultiplier(spacing, res)
            com.atlasnotes.core.model.paintPagePattern(r, bg.pattern, bg.patternColor, period, bounds, bounds)
        }
        for (item in items) item.paint(r)
        return surface.bitmap
    }

    // --- groups ---

    override fun canGroupSelection(): Boolean = com.atlasnotes.core.model.Groups.canGroup(selection.items)

    override fun canUngroupSelection(): Boolean = com.atlasnotes.core.model.Groups.hasGroup(selection.items)

    override fun groupSelection() {
        if (!canGroupSelection()) return
        history.push(com.atlasnotes.core.history.Regroup(selection.items, com.atlasnotes.core.model.Groups.nextId(document.items)).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun ungroupSelection() {
        val grouped = selection.items.filter { it.group != null }
        if (grouped.isEmpty()) return
        history.push(com.atlasnotes.core.history.Regroup(grouped, null).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun selectionLinked(): Boolean = selection.items.any { it.link != null }

    override fun linkSelection(link: com.atlasnotes.core.model.ItemLink?) {
        val items = selection.items.filter { it.link != link }
        if (items.isEmpty()) return
        history.push(com.atlasnotes.core.history.Relink(items, link).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    internal fun selectedNow(): Set<CanvasItem> = selection.items.toSet()

    /** Bumped as the items change, not as the view moves. */
    var itemsTick by mutableIntStateOf(0)
        private set

    /** Bumped as the view moves or the items change, for what is laid over them to follow. */
    var overlayTick by mutableIntStateOf(0)
        private set

    /** Restack the selection. On a flat canvas that is purely a reorder of the item list. */
    override fun arrange(how: com.atlasnotes.core.model.Arrange) {
        if (selection.isEmpty) return
        val before = document.items.toList()
        val picked = HashSet(selection.items)
        val after = com.atlasnotes.core.model.arrangeOrder(before, { it in picked }, how) { it.paintBounds() }
        if (!com.atlasnotes.core.infinite.sameOrder(before, after)) {
            document.replaceAll(after)
            history.push(ReplaceCanvasItems(document, before, after))
            markDirty()
            refresh()
            publishOverlay()
        }
        maybeSwitchBackAfterSelect()
    }

    override fun selectionStyles(): List<DrawStyle> = selection.items.mapNotNull { DrawStyle.of(it) }

    override fun selectionFills(): List<Rgba> = selection.items.mapNotNull { (it as? ShapeItem)?.fillRgba }

    override fun refillSelection(color: Rgba?, preview: Boolean) {
        val shapes = selection.items.mapNotNull { (it as? ShapeItem)?.takeIf { s -> s.fillRgba != null } }
        if (shapes.isEmpty()) return
        val baseline = refillBaseline ?: shapes.associateWith { it.fillRgba }
        refillBaseline = if (preview) baseline else null
        com.atlasnotes.core.history.RefillShapes(com.atlasnotes.core.history.RefillShapes.of(shapes, color)).redo()
        document.itemsChanged(shapes)
        if (!preview) {
            val entries = baseline.mapNotNull { (s, before) ->
                s.fillRgba.takeIf { it != before }?.let { com.atlasnotes.core.history.RefillShapes.Entry(s, before, it) }
            }
            if (entries.isNotEmpty()) history.push(OnCanvas(document, com.atlasnotes.core.history.RefillShapes(entries), entries.map { it.shape }))
            color?.let { onColorRemembered?.invoke(it) }
        }
        markDirty()
        refresh()
        publishOverlay()
    }

    /** The fills as a refill preview found them, so its settling call records them as one step. */
    private var refillBaseline: Map<ShapeItem, Rgba?>? = null

    override fun selectionTapePattern(): com.atlasnotes.core.model.TapePattern? =
        selection.items.firstNotNullOfOrNull { (it as? TapeItem)?.pattern }

    override fun setSelectionTapePattern(pattern: com.atlasnotes.core.model.TapePattern) {
        val tapes = selection.items.filterIsInstance<TapeItem>()
        val entries = com.atlasnotes.core.history.RepatternTape.of(tapes, pattern)
        if (entries.isEmpty()) return
        val command = com.atlasnotes.core.history.RepatternTape(entries)
        command.redo()
        document.itemsChanged(entries.map { it.tape })
        history.push(OnCanvas(document, command, entries.map { it.tape }))
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun selectionCount(): ShapeCount? = ShapeCount.of(selection.items.singleOrNull() as? ShapeItem)

    override fun canLabelSelection(): Boolean = (selection.items.singleOrNull() as? Labelled)?.let { it.takesLabel && !it.locked } == true

    override fun canRerouteSelection(): Boolean =
        selection.loneConnector?.let { !it.locked && (it.routing.orthogonal || it.waypoints.isNotEmpty()) } == true

    override fun rerouteSelection() {
        val c = selection.loneConnector ?: return
        val follow = selection.followOf(listOf(c), rigid = false, pin = false)
        val before = c.snapshotGeometry()
        val margin = InfiniteInteraction.ROUTE_MARGIN_DP * devicePxPerDp / viewport.zoom
        com.atlasnotes.core.model.Glue.reroute(c, document.itemsIn(com.atlasnotes.core.model.Glue.routeArea(c.start.at, c.end.at, margin)), margin)
        follow.follow(com.atlasnotes.core.geometry.Affine.IDENTITY)
        val changed = listOf<CanvasItem>(c) + follow.items
        document.itemsChanged(changed)
        history.push(selection.commandFor(changed, listOf(before) + follow.startSnapshots))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun canMirrorSelection(): Boolean = !selection.isEmpty && selection.items.all { it.mirrorable }

    override fun mirrorSelection(upsideDown: Boolean) {
        if (!canMirrorSelection()) return
        selection.mirror(upsideDown)?.let { history.push(it) }
        markDirty()
        refresh()
        publishOverlay()
    }

    // --- shape correction: proposed over the strokes, applied only when the user says so ---

    override var handwriting by mutableStateOf<HandwritingState?>(null)
        private set
    private var lineCancel: java.util.concurrent.atomic.AtomicBoolean? = null
    private var lineSelection = emptyList<CanvasItem>()
    private var lineBounds = emptyList<Rect>()

    override fun canReadHandwriting() = handwriting == null && selection.items.any { it is Stroke } &&
        com.atlasnotes.formula.FormulaRecognizer.supported && com.atlasnotes.handwriting.HandwritingModel(appContext).present

    override fun readHandwriting() {
        val picked = selection.items.toList()
        if (picked.isEmpty() || picked.any { it !is Stroke }) {
            handwriting = HandwritingState.Failed(R.string.ink_mixed)
            return
        }
        val bitmap = renderSelectionBitmap(formula = true) ?: return
        lineSelection = picked
        lineBounds = picked.map { it.paintBounds() }
        val replaceable = picked.none { it.locked || it.group != null }
        val cancel = java.util.concurrent.atomic.AtomicBoolean()
        lineCancel = cancel
        handwriting = HandwritingState.Reading
        val dark = formulaDarkPaper
        kotlin.concurrent.thread(name = "atlasnotes-handwriting") {
            val result = try {
                val candidates = com.atlasnotes.handwriting.LineRecognizer.read(
                    com.atlasnotes.handwriting.HandwritingModel(appContext), bitmap, dark, cancel::get,
                )
                if (candidates.isEmpty()) HandwritingState.Failed(R.string.ink_failed)
                else HandwritingState.Ready(candidates, replaceable)
            } catch (_: Exception) {
                HandwritingState.Failed(R.string.ink_failed)
            } catch (_: OutOfMemoryError) {
                HandwritingState.Failed(R.string.formula_model_no_memory)
            } finally {
                bitmap.recycle()
            }
            mainHandler.post { if (lineCancel === cancel && !cancel.get()) handwriting = result }
        }
    }

    override fun closeHandwriting() {
        lineCancel?.set(true)
        lineCancel = null
        handwriting = null
        lineSelection = emptyList()
        lineBounds = emptyList()
    }

    override fun applyHandwriting(text: String, replace: Boolean) {
        val ready = handwriting as? HandwritingState.Ready ?: return
        if (text.isBlank()) return
        if (selection.items.toList() != lineSelection || lineSelection.map { it.paintBounds() } != lineBounds ||
            !document.items.containsAll(lineSelection) ||
            (replace && (!ready.replaceable || lineSelection.any { it.locked || it.group != null }))) {
            handwriting = HandwritingState.Failed(R.string.ink_changed)
            return
        }
        val ink = lineBounds.reduce { a, b -> a.union(b) }
        val side = STICKY_DP * devicePxPerDp / viewport.zoom
        val center = if (replace) ink.center else formulaRect(ink, viewport.visibleContentRect(), 1.0, side / 3).center
        val card = CanvasCards.sticky(center, side)
        card.label = ShapeLabel(text.trim(), ShapeLabel.styleFor(card, textPointSize, textFace), textMeasurer)
        commitText()
        interaction.clearSelection()
        if (replace) {
            val before = document.items.toList()
            val selected = lineSelection.toHashSet()
            val after = before.filterNot { it in selected } + card
            document.replaceAll(after)
            history.push(ReplaceCanvasItems(document, before, after))
            markDirty()
            refresh()
        } else commitItem(card)
        closeHandwriting()
        selection.select(listOf(card))
        publishOverlay()
    }

    // --- F19: handwritten formula to LaTeX ---

    override var formulaReading by mutableStateOf<FormulaReading?>(null)
        private set

    /** The reading under way; closing the dialog flips it so the decoder stops at its next token. */
    private var formulaCancel: java.util.concurrent.atomic.AtomicBoolean? = null

    override val formulaDarkPaper: Boolean get() = view.paperColor.luminance() < 0.5
    private var formulaBounds: Rect? = null

    override fun canReadFormula(): Boolean =
        formulaReading == null && com.atlasnotes.formula.FormulaRecognizer.supported &&
            selection.items.any { it is Stroke } && com.atlasnotes.formula.FormulaRecognizer.ModelFiles(appContext).present

    override fun readFormula() {
        val strokes = selection.items.filterIsInstance<Stroke>()
        val bmp = renderSelectionBitmap(formula = true) ?: return
        formulaBounds = strokes.map { it.paintBounds() }.reduce { a, b -> a.union(b) }
        val w = bmp.width
        val h = bmp.height
        val argb = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        bmp.recycle()
        // The model knows dark ink on light paper: light ink on a dark canvas is turned over.
        val paper = view.paperColor
        if (paper.r * 299 + paper.g * 587 + paper.b * 114 < 128_000) for (i in argb.indices) argb[i] = argb[i] xor 0x00FFFFFF
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        formulaCancel = cancel
        formulaReading = FormulaReading.Reading
        Thread({
            val result = readFormulaPicture(appContext, argb, w, h) { cancel.get() }
            mainHandler.post { if (formulaCancel === cancel && !cancel.get()) formulaReading = result ?: FormulaReading.Failed(R.string.formula_failed) }
        }, "atlasnotes-formula").start()
    }

    override fun closeFormula() {
        formulaCancel?.set(true)
        formulaCancel = null
        formulaReading = null
    }

    override fun insertFormula(png: ByteArray, width: Int, height: Int, latex: String?, replace: Boolean): Boolean {
        val ink = formulaBounds ?: return false
        val dir = imageDir ?: return false
        val rect = formulaRect(ink, viewport.visibleContentRect(), width.toDouble() / height, 12.0 * devicePxPerDp / viewport.zoom)
        val file = runCatching { java.io.File.createTempFile("formula", ".png", dir) }.getOrNull() ?: return false
        if (runCatching { file.writeBytes(png) }.isFailure) {
            file.delete()
            return false
        }
        val item = ImageItem(ImageData(file, width, height), rect).also { it.latex = latex }
        closeFormula()
        commitText()
        interaction.clearSelection()
        commitItem(item)
        selection.select(listOf(item))
        publishOverlay()
        return true
    }

    private val calc = SelectionCalc(appContext) { text, action -> onMessage?.invoke(text, action) }

    override fun canCalculate(): Boolean = calc.can(selection.items.toList())

    override fun calculateSelection() {
        val picked = selection.items.toList()
        val board = document
        calc.run(picked, view.paperColor, viewport.visibleContentRect()) { image, latex, rect ->
            val dir = imageDir
            if (dir == null || document !== board || picked.none { it in board.items }) return@run null
            val file = image.toFile(dir) ?: return@run null
            val item = ImageItem(ImageData(file, image.bitmap.width, image.bitmap.height), rect).also { it.latex = latex }
            commitText()
            interaction.clearSelection()
            commitItem(item)
            publishOverlay();
            {
                if (document === board && item in board.items) {
                    selection.select(listOf(item))
                    deleteSelection()
                }
            }
        }
    }

    private var shapeFix by mutableStateOf<ShapeFixProposal?>(null)

    override val fixingShapes: Boolean get() = shapeFix != null

    override fun canFixShapes(): Boolean = shapeFix == null && selection.items.any { it is Stroke && !it.locked }

    override fun proposeShapeFix() {
        val proposal = ShapeFixProposal.of(selection.items, shapeConfig)
        if (proposal == null) {
            onMessage?.invoke(appContext.getString(R.string.shape_fix_none), null)
            return
        }
        shapeFix = proposal
        publishOverlay()
    }

    override fun settleShapeFix(apply: Boolean) {
        val proposal = shapeFix ?: return
        shapeFix = null
        if (apply && proposal.stillFits(selection.items)) {
            val before = document.items.toList()
            val after = proposal.applyTo(before)
            document.replaceAll(after)
            history.push(ReplaceCanvasItems(document, before, after))
            selection.select(proposal.strokes.map { proposal.fixes[it] ?: it })
            markDirty()
            refresh()
        }
        publishOverlay()
    }

    override fun labelSelection() {
        val shape = selection.items.singleOrNull() as? Labelled ?: return
        if (shape.takesLabel && !shape.locked) startLabelEdit(shape)
    }

    // --- shape labels, typed in the overlay a note's text boxes use ---

    /** The shape or connector whose label is open in the overlay, and that label as it was before. */
    private var editingLabel: Labelled? = null
    private var labelBefore: ShapeLabel? = null

    /** Where the overlay sits while a label is open, or null. */
    var editingField by mutableStateOf<com.atlasnotes.canvas.EditingField?>(null)
        private set

    override var textBar by mutableStateOf<com.atlasnotes.canvas.TextBar?>(null)
        private set

    /** The type a new label starts in, following the last one styled. */
    private var textFace: FontFace = TextItem.DEFAULT_FACE
    private var textPointSize: Double = TextItem.DEFAULT_POINT_SIZE

    /** A double tap on an unselected shape that takes a label types it, with the tools a note allows. */
    private fun onDoubleTap(vp: com.atlasnotes.core.geometry.Pt, toolType: Int, selectedBefore: Set<CanvasItem>) {
        if (editingLabel != null) return
        interaction.labelTargetAt(vp, toolType, selectedBefore)?.let { startLabelEdit(it) }
    }

    /**
     * Open the overlay on [shape]'s label, giving it one in the text box defaults if it has none.
     * The shape is meshed without its words while the field shows them.
     */
    private fun startLabelEdit(shape: Labelled) {
        commitText()
        interaction.clearSelection()
        editingLabel = shape
        labelBefore = shape.label
        val l = shape.label ?: ShapeLabel("", ShapeLabel.styleFor(shape, textPointSize, textFace), textMeasurer).also { shape.label = it }
        textFace = l.style.face
        textPointSize = l.style.pointSize
        shape.labelHidden = true
        document.itemChanged(shape)
        refreshField()
        view.publish()
    }

    override fun updateEditingText(text: String) {
        val shape = editingLabel ?: return
        shape.label = shape.label?.withText(text)
        document.itemChanged(shape)
        refreshField()
    }

    override fun panWhileEditing(dxFinger: Float, dyFinger: Float) {
        if (editingLabel == null) return
        viewport.panByViewport(dxFinger.toDouble(), dyFinger.toDouble())
        onViewChanged()
        view.publish()
    }

    override fun setTextFace(face: FontFace) {
        textFace = face
        restyleLabel { it.copy(face = face) }
    }

    override fun setTextPointSize(size: Double) {
        val s = size.coerceIn(InteractionController.TEXT_MIN_PT, InteractionController.TEXT_MAX_PT)
        textPointSize = s
        restyleLabel { it.copy(pointSize = s) }
    }

    /** Restyle the open label; the whole edit is one undo step, taken when it ends. */
    private fun restyleLabel(change: (TextStyle) -> TextStyle) {
        val shape = editingLabel ?: return
        val l = shape.label ?: return
        shape.label = l.withStyle(change(l.style))
        document.itemChanged(shape)
        refreshField()
    }

    /** End the label edit with its current (or [text]) words: blank clears the label; any change is one undo step. */
    override fun commitText(text: String?) {
        val shape = editingLabel ?: return
        text?.let { t -> shape.label = shape.label?.withText(t) }
        val before = labelBefore
        val after = shape.label?.takeIf { it.text.isNotBlank() }
        shape.label = after
        shape.labelHidden = false
        editingLabel = null
        labelBefore = null
        editingField = null
        textBar = null
        document.itemChanged(shape)
        val changed = if (after == null) before != null else !after.sameAs(before)
        if (changed) {
            history.push(OnCanvas(document, EditLabel(shape, before, after), listOf(shape)))
            markDirty()
            refresh()
        }
        view.publish()
    }

    /** Put the overlay back over the open label after its text, its style or the view moved. */
    private fun refreshField() {
        val shape = editingLabel
        val l = shape?.label
        val r = shape?.labelFrame()
        if (shape == null || l == null || r == null) {
            editingField = null
            textBar = null
            return
        }
        val topLeft = viewport.contentToViewport(shape.labelToPage(r.topLeft))
        val f = com.atlasnotes.canvas.EditingField(
            x = topLeft.x,
            y = topLeft.y,
            width = r.w,
            height = r.h,
            fontPx = l.style.pointSize * com.atlasnotes.platform.AndroidText.POINTS_TO_PX,
            zoom = viewport.zoom,
            face = l.style.face,
            rgba = l.style.rgba,
            text = l.text,
            rotation = Math.toDegrees(shape.labelTurn),
            centred = true,
        )
        editingField = f
        textBar = com.atlasnotes.canvas.TextBar(f.screenBounds(), l.style.face, l.style.pointSize, editing = true)
    }

    override fun setSelectionCount(n: Int) {
        val shape = (selection.items.singleOrNull() as? ShapeItem) ?: return
        val range = shape.shape.nRange ?: return
        val next = n.coerceIn(range.first, range.last)
        if (next == shape.n) return
        // What is glued to it follows the points that moved.
        val follow = selection.followOf(listOf(shape), rigid = false, pin = false)
        val before = shape.snapshotGeometry()
        shape.n = next
        follow.follow(com.atlasnotes.core.geometry.Affine.IDENTITY)
        val changed = listOf<CanvasItem>(shape) + follow.items
        document.itemsChanged(changed)
        history.push(selection.commandFor(changed, listOf(before) + follow.startSnapshots))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Styles held from the first restyle preview, so a slider drag undoes in one step. */
    private var restyleBaseline: MutableMap<CanvasItem, DrawStyle>? = null

    /**
     * Recolour and/or re-thicken the selected strokes and shapes, with the same preview/commit
     * contract the paged editor uses. The command is wrapped in [OnCanvas] so undo and redo re-file
     * the index and re-mesh through exactly the path the edit did.
     */
    override fun restyleSelection(color: Rgba?, width: Double?, preview: Boolean) {
        if (selection.isEmpty) return
        val baseline = restyleBaseline ?: HashMap<CanvasItem, DrawStyle>().also { map ->
            for (item in selection.items) DrawStyle.of(item)?.let { map[item] = it }
        }
        restyleBaseline = if (preview) baseline else null
        if (color != null || width != null) {
            for (item in selection.items) {
                val current = DrawStyle.of(item) ?: continue
                DrawStyle(color ?: current.color, width ?: current.width).applyTo(item)
            }
            document.itemsChanged(selection.items)
        }
        if (!preview) {
            val entries = baseline.mapNotNull { (item, before) ->
                DrawStyle.of(item)?.takeIf { it != before }?.let { RestyleItems.Entry(item, before, it) }
            }
            if (entries.isNotEmpty()) {
                history.push(OnCanvas(document, RestyleItems(entries), entries.map { it.item }))
            }
            color?.let { onColorRemembered?.invoke(it) }
        }
        markDirty()
        refresh()
        publishOverlay()
    }

    fun armInkColor(color: Rgba) {
        inkColor = color
        restyleLabel { it.copy(rgba = color) }
    }

    /** Arm swatch [index], the same way the paged toolbar picks its ink; an open label takes it too. */
    fun pickColor(index: Int) {
        if (index !in toolbarColors.indices) return
        activeColorIndex = index
        inkColor = toolbarColors[index]
        restyleLabel { it.copy(rgba = toolbarColors[index]) }
        onToolStyleChanged?.invoke()
    }

    /** The host turned light or dark: its other swatches, the same slot armed, so the ink becomes that slot's colour. */
    fun adoptSwatches(colors: List<Rgba>) {
        toolbarColors = colors
        colors.getOrNull(activeColorIndex)?.let { inkColor = it }
    }

    fun setToolConfig(forTool: Tool, config: ToolConfig) {
        toolConfigs[forTool] = config
        configRev++
    }

    fun armShapeConfig(config: ShapeConfig) {
        shapeConfig = config
    }

    fun configFor(forTool: Tool): ToolConfig {
        val base = toolConfigs.getOrPut(forTool) { ToolDefaults.configFor(forTool) }
        // A tool with a colour override always draws in its own colour; the rest follow the
        // toolbar's active ink.
        return base.copy(rgba = base.colorOverride ?: inkColor)
    }

    /**
     * The stored style for [tool], without the ink colour folded in. The popups edit this, and it
     * is what gets persisted, so a pen tuned here is the same pen on a note.
     */
    override fun toolConfig(tool: Tool): ToolConfig =
        toolConfigs.getOrPut(tool) { ToolDefaults.configFor(tool) }.also { configRev }

    override fun updateToolConfig(tool: Tool, config: ToolConfig) {
        toolConfigs[tool] = config
        // The bar reads configs through configRev: without the bump its size marks stay stale and a second tap never opens the slider.
        configRev++
        onToolStyleChanged?.invoke()
    }

    override val hostShapeConfig: ShapeConfig get() = shapeConfig

    /** Peel [tape] back, or cover it again: the mesh changes, the history and the file do not. */
    private fun peelTape(tape: TapeItem) {
        tape.peeled = !tape.peeled
        document.itemsChanged(listOf(tape))
        overlayTick++
        requestRender()
    }

    override var reviewingTape by mutableStateOf(false)
    override val tapeTick: Int get() = overlayTick
    override fun tapes(): List<TapeItem> = com.atlasnotes.core.tape.TapeReview.order(document.items)

    override fun revealTape(tape: TapeItem) {
        if (!tape.peeled) peelTape(tape)
        val b = tape.bounds()
        if (viewport.visibleContentRect().let { b.left >= it.left && b.top >= it.top && b.right <= it.right && b.bottom <= it.bottom }) return
        jumpTo(Waypoint("", b.centerX, b.centerY, viewport.zoom))
    }

    override fun setAllTapePeeled(peeled: Boolean) {
        val turned = document.items.filter { it is TapeItem && it.peeled != peeled }
        if (turned.isEmpty()) return
        for (t in turned) (t as TapeItem).peeled = peeled
        // Peeling is a look, not an edit: the meshes change, the history and the file do not.
        document.itemsChanged(turned)
        overlayTick++
        requestRender()
    }

    override fun updateShapeConfig(config: ShapeConfig) {
        val marked = interaction.connecting
        shapeConfig = config
        onToolStyleChanged?.invoke()
        if (marked != interaction.connecting) publishOverlay()
    }

    override val hostToolbarColors: List<Rgba> get() = toolbarColors
    override val hostActiveColorIndex: Int get() = activeColorIndex
    override val hostRecentColors: List<Rgba> get() = recentsWith(recentColors, toolbarColors)
    override val hostPaperColor: Rgba get() = view.paperColor
    override val hostZoom: Double get() = viewport.zoom

    /**
     * Recolour a swatch from the picker. The swatches belong to the host, which owns the settings
     * file, so the change is reported rather than only kept here: a colour mixed on the canvas is
     * the same colour on a note, and it is still there next launch.
     */
    override fun setSwatchColor(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        pickColor(index)
        onSwatchColorChanged?.invoke(index, color)
    }

    override fun rememberSwatchColor(index: Int) {
        toolbarColors.getOrNull(index)?.let { onColorRemembered?.invoke(it) }
    }

    // --- colour drop ---

    /** Where a colour drag looks for areas, fixed for the drag: the screen and a margin round it, and what lies there. */
    private var dropWindow: Rect? = null
    private var dropItems: List<CanvasItem> = emptyList()

    private val colorDropper = ColorDropper(object : DropSurface {
        override fun beginDrop() {
            if (editingLabel != null) commitText()
            interaction.clearSelection()
            val seen = viewport.visibleContentRect()
            val window = seen.outset(maxOf(seen.w, seen.h) * DROP_MARGIN)
            dropWindow = window
            dropItems = document.itemsIn(window)
        }

        override fun spotAt(view: Pt): DropSpot? {
            val window = dropWindow ?: return null
            if (view.x < 0.0 || view.y < 0.0 || view.x >= this@InfiniteEditor.view.width || view.y >= this@InfiniteEditor.view.height) return null
            val zoom = viewport.zoom
            val grid = FillGrid.fitting(window, zoom, DROP_CELL_BUDGET)
            return DropSpot(
                frame = 0,
                key = window,
                at = viewport.viewportToContent(view),
                items = dropItems,
                grid = grid,
                reach = DROP_REACH_DP * devicePxPerDp / zoom,
                smallHole = (DROP_SMALL_HOLE_MM / 25.4 * appContext.resources.displayMetrics.xdpi / zoom * grid.scale).toInt(),
            )
        }

        override fun applyDrop(spot: DropSpot, action: DropAction, color: Rgba) = applyColorDrop(action, color)

        override fun viewInWindow(): Offset {
            val at = IntArray(2).also { view.getLocationInWindow(it) }
            return Offset(at[0].toFloat(), at[1].toFloat())
        }

        override val measurer: TextMeasurer get() = textMeasurer
    })

    override val colorDrag: ColorDrag? get() = colorDropper.drag

    override fun beginColorDrag(color: Rgba, window: Offset) = colorDropper.begin(color, window)

    override fun moveColorDrag(window: Offset) = colorDropper.move(window)

    override fun endColorDrag(window: Offset) = colorDropper.end(window)

    override fun cancelColorDrag() = colorDropper.cancel()

    override fun canvasInWindow(): androidx.compose.ui.geometry.Rect {
        val at = IntArray(2).also { view.getLocationInWindow(it) }
        return androidx.compose.ui.geometry.Rect(at[0].toFloat(), at[1].toFloat(), (at[0] + view.width).toFloat(), (at[1] + view.height).toFloat())
    }

    override fun enterDropFrame(r: Renderer, frame: Int) {
        r.scale(viewport.zoom, viewport.zoom)
        r.translate(-viewport.scrollX, -viewport.scrollY)
    }

    /** Fired with a short message for the user, such as why a drop did nothing. */
    var onSay: ((String) -> Unit)? = null

    /** Carry out a colour drop as one undo step, or say why nothing happened. */
    private fun applyColorDrop(action: DropAction, color: Rgba) {
        val command: Command = when (action) {
            is DropAction.Recolour -> {
                val item = action.item.takeIf { document.containsRef(it) } ?: return
                val before = DrawStyle.of(item) ?: return
                OnCanvas(document, RestyleItems(listOf(RestyleItems.Entry(item, before, before.copy(color = color)))), listOf(item))
            }
            is DropAction.FillShape -> refillCommand(action.shape, color) ?: return
            is DropAction.Refill -> refillCommand(action.fill, color) ?: return
            is DropAction.AddFill -> {
                val gone = action.replaced.filter { document.containsRef(it) }
                val after = document.items.filter { item -> gone.none { it === item } }
                // A canvas has no typed text, but its fills keep to the bottom just as a page's do.
                val at = action.above?.let { a -> after.indexOfFirst { it === a } + 1 }?.takeIf { it > 0 }
                    ?: PageLayers.underText(after)
                val insert = InsertCanvasItem(document, action.fill, at)
                if (gone.isEmpty()) insert else CompositeCommand(listOf(EraseCanvasItems.capture(document, gone), insert))
            }
            DropAction.NotClosed -> {
                onSay?.invoke(appContext.getString(R.string.colour_drop_not_closed))
                return
            }
            DropAction.None -> return
        }
        command.redo()
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
    }

    /** The edit that gives [shape] the dropped [color] as its fill, or null when it is no longer on the canvas. */
    private fun refillCommand(shape: ShapeItem, color: Rgba): Command? {
        if (!document.containsRef(shape)) return null
        val refill = RefillShapes(listOf(ColorDrop.refill(shape, color)))
        return OnCanvas(document, refill, listOf(shape))
    }

    override val hostToolbarColorCount: Int get() = toolbarColorCount

    /** Recolour a swatch from a fill row's picker without arming it, reported like any recolour. */
    override fun recolorSwatch(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        if (index == activeColorIndex) inkColor = color
        onSwatchRecolored?.invoke(index, color)
    }

    /** Fired when a fill row recoloured a swatch without arming it, so the host keeps the same set. */
    var onSwatchRecolored: ((Int, Rgba) -> Unit)? = null

    /** Fired when a swatch was recoloured here, so the host can adopt it and persist it. */
    var onSwatchColorChanged: ((Int, Rgba) -> Unit)? = null

    /** Fired when the picker closed on a colour, so the host can keep it among its recents. */
    var onColorRemembered: ((Rgba) -> Unit)? = null

    /** The toolbar's swatches and recents, handed over by the host so both surfaces share them. */
    var toolbarColors by mutableStateOf(InkPalette.dark)
    var activeColorIndex by mutableStateOf(0)
    var recentColors by mutableStateOf<List<Rgba>>(emptyList())
    var toolbarColorCount by mutableStateOf(5)

    /** How this bar is arranged, handed over by the host, which owns the settings file. */
    var toolbarLayout by mutableStateOf(com.atlasnotes.core.tools.ToolbarLayout.CANVAS_DEFAULT)

    /** Fired when a tool's style changed here, so the host can persist it. */
    var onToolStyleChanged: (() -> Unit)? = null

    /** The saved background new canvases start with (null ⇒ app built-ins), fed by the host. */
    var newCanvasBackground by mutableStateOf<CanvasBackground?>(null)

    /** Fired when the styles popup saved (or cleared) that background, so the host can persist it. */
    var onSaveNewCanvasBackground: ((CanvasBackground?) -> Unit)? = null

    /** The colour circles the styles popup offers, kept in the host's settings. */
    lateinit var swatchStore: SwatchStore

    /** Save (or, passing null, forget) the background new canvases start with. */
    fun saveNewCanvasBackground(background: CanvasBackground?) {
        if (newCanvasBackground == background) return
        newCanvasBackground = background
        onSaveNewCanvasBackground?.invoke(background)
    }

    /** Latch a stylus side button that arrived as a key event, so the pen behaves as on a note. */
    fun onStylusButtonKey(keyCode: Int, down: Boolean): Boolean =
        interaction.onStylusButtonKey(keyCode, down)

    // --- drawing ---

    /** The stroke whose settled runs are already in the scene's wet buffer, by identity. */
    private var wetOwner: Stroke? = null

    /** Ribbon points of [wetOwner] already meshed into it, and the arc those points spent. */
    private var wetMeshed = 0
    private var wetArc = 0.0

    /** Whether this stroke is being painted into the front buffer rather than into the scene. */
    private var frontInk = false

    /** Points a run holds, which differs between the two paths. */
    private var runPoints = WET_RUN_POINTS

    /** Whether this stroke's route has been chosen; it needs one meshed tail to look at. */
    private var frontDecided = false

    /**
     * Committed strokes whose triangles are waiting for the front buffer to go opaque.
     *
     * More than one when strokes joined each other on the pad, which is what a hand quicker than
     * the handover produces.
     */
    private var heldItems: List<CanvasItem> = emptyList()

    /** Bumped by anything that outdates a handover in flight, so a stale capture cannot land. */
    @Volatile
    private var handoffGen = 0

    /**
     * Whether ink given back to the scene is still only in its buffers and not yet on the glass.
     *
     * Being handed over is not the same as being shown, and a wipe inside that window is a blink.
     */
    private var awaitingPublish = false

    /** The tail as it was last meshed, which a stroke joining this one has to settle first. */
    private var wetTail: List<MeshPart> = emptyList()

    /** [wetTail] of the stroke just committed, waiting for a joiner or for the handover. */
    private var handoverTail: List<MeshPart> = emptyList()

    private val mainHandler = android.os.Handler(appContext.mainLooper)

    /**
     * Hand the stroke under the pen to the scene, in two pieces where the pen allows it.
     *
     * Re-meshing and re-uploading the whole ribbon on every sample makes a frame cost what the
     * stroke has already laid down, so a long one falls behind the hand. Instead the run that has
     * stopped moving is uploaded once, [WET_RUN_POINTS] at a time and never again, and only the
     * few points still in play are rebuilt each frame. The two runs overlap by a point so the quad
     * bridging them belongs to the later one and no gap can open on the join.
     *
     * Ink the runs cannot simply be laid over each other — neon, whose halos would compound where
     * they meet, and the highlighter, which is composited at its own alpha — is meshed whole, as
     * are the taper pen and the straight-line tools, which have no settled run to speak of.
     */
    private fun publishWetStroke(stroke: Stroke?) {
        dual?.preview(stroke)
        // Pen back down under the wand: the held batch goes solid again, so a long stroke cannot
        // outlive a fade that had already started.
        if (wandEnabled && stroke != null && stroke !== wandLive) {
            wandLive = stroke
            solidifyFading()
        }
        if (stroke == null) {
            endFrontInk()
            forgetWetStroke()
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            return
        }
        val ribbon = stroke.wetRibbon
        if (ribbon == null || !stroke.wetCacheable) {
            endFrontInk()
            forgetWetStroke()
            val meshed = ItemMesher.mesh(stroke) ?: return
            // Every run, not just the first: a neon stroke is a halo, a lit body and a white core,
            // and keeping only one of them left the wet stroke invisible until the pen lifted.
            scene.setWetParts(meshed.parts, meshed.bounds)
            return
        }
        if (wetOwner !== stroke) {
            endFrontInk()
            forgetWetStroke()
            wetOwner = stroke
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            frontDecided = false
            runPoints = WET_RUN_POINTS
        }
        val bounds = stroke.paintBounds()
        val settled = ribbon.settledCount
        if (settled - wetMeshed >= runPoints) {
            val from = (wetMeshed - 1).coerceAtLeast(0)
            ItemMesher.meshRun(stroke, ribbon, from, settled - from, wetArc)?.let {
                if (frontInk) pad.appendRun(listOf(it)) else scene.appendWetRun(listOf(it), bounds)
            }
            for (k in from + 1 until settled) {
                wetArc += kotlin.math.hypot(ribbon.cx(k) - ribbon.cx(k - 1), ribbon.cy(k) - ribbon.cy(k - 1))
            }
            wetMeshed = settled
        }
        val tailFrom = (wetMeshed - 1).coerceAtLeast(0)
        val tail = ItemMesher.meshRun(stroke, ribbon, tailFrom, ribbon.pointCount - tailFrom, wetArc)
        val parts = if (tail == null) emptyList() else listOf(tail)
        if (!frontDecided) decideFrontInk(stroke, parts)
        wetTail = parts
        if (frontInk) pad.setTail(parts) else scene.setWetTail(parts, bounds)
    }

    /**
     * Whether this stroke can go on the front buffer, decided from what it meshes to rather than
     * from the tool.
     *
     * The pad has no copy of what is under it, so anything that composites against the page cannot
     * live there: a stencilled translucent pass, or a halo. Plain triangles can, and that is what
     * a pen and a pencil are.
     */
    private fun decideFrontInk(stroke: Stroke, parts: List<MeshPart>) {
        frontDecided = true
        // Turned off for this device, so there is no pad to consult and nothing to time against it.
        if (!pad.frontBuffering) return
        if (parts.isEmpty() || parts.any { it.pass != InkPass.OPAQUE }) return
        if (joinFrontInk()) return
        // Nothing joined, so the pad has to be wiped for this stroke, and whatever it was showing
        // has to be on the glass first. Being handed over is not that: the scene has the triangles,
        // but the frame carrying them may still be out, and a handover a moment ago is exactly the
        // case where it is.
        if (heldItems.isNotEmpty() || awaitingPublish) return waitToStartFrontInk(stroke)
        takePad(stroke)
    }

    /**
     * Lay this stroke over the ones the pad is still holding, on the same view.
     *
     * A hand that comes back down inside the handover is quicker than the handover is, and wiping
     * the pad for it would take ink off the glass that the canvas has not drawn yet. The pad keeps
     * every pixel instead; only the tail changes hands, and it is settled into a run first because
     * this stroke's own tail replaces it. One handover at the end covers every stroke in the run.
     */
    private fun joinFrontInk(): Boolean {
        if (heldItems.isEmpty() || !roomToJoin()) return false
        if (!pad.extendStroke(inkScroll(viewport.scrollX), inkScroll(viewport.scrollY), viewport.zoom)) return false
        // The capture the last stroke started is of a box this one is about to grow past.
        handoffGen++
        if (handoverTail.isNotEmpty()) pad.appendRun(handoverTail)
        handoverTail = emptyList()
        pad.setTail(emptyList())
        frontInk = true
        runPoints = FRONT_RUN_POINTS
        view.setUnbufferedStylus(true)
        return true
    }

    /**
     * Whether the pad may grow any further.
     *
     * The handover ends with an opaque copy of the canvas under the whole run, and the canvas is
     * frozen behind it for a few refreshes. A sliver of it is invisible; most of the screen is not.
     */
    private fun roomToJoin(): Boolean {
        val box = pad.strokeBox() ?: return true
        val seen = view.width.toLong() * view.height
        return seen <= 0L || box.width().toLong() * box.height() * 2 <= seen
    }

    /**
     * Take the pad once the canvas has published the ink it was showing.
     *
     * The canvas has to have published the last stroke, and then the pad has to come *down*: a
     * committed frame is only queued, and a wipe of a front buffer is on the glass at the next
     * scanout whatever the canvas has queued, so wiping on the commit still drops the stroke for the
     * refresh in between. Hiding is a transaction, latched like a buffer, so both layers change in
     * one composite. The stroke goes into the scene's wet buffer until then, as every stroke does
     * before it is decided, and is taken back out when the pad takes over.
     */
    private fun waitToStartFrontInk(stroke: Stroke) {
        settleHeld()
        val gen = handoffGen
        view.publishThen {
            mainHandler.post {
                // A moved generation means another stroke has taken the pad and is answerable for it.
                if (gen == handoffGen) takePad(stroke)
            }
        }
    }

    /**
     * Take the pad, once it is down.
     *
     * Never by clearing it where it stands. A wipe of a front buffer is on the glass at the next
     * scanout whatever the canvas has queued, and a frame the canvas has *committed* is only queued:
     * it is latched a vsync later. So a wipe timed against a commit still drops whatever the pad was
     * showing for the refresh in between, which is the blink. Hiding is a transaction, latched like
     * a buffer, so both layers change in one composite; only then are the pixels this stroke's.
     */
    private fun takePad(stroke: Stroke) {
        // Already down, which is every stroke that starts after any sort of pause: take it here so
        // the caller's own publish is the first one, rather than re-entering it.
        if (!pad.showing) {
            startFrontInk()
            return
        }
        val gen = handoffGen
        pad.standDown {
            if (gen != handoffGen) return@standDown
            if (wetOwner !== stroke || !startFrontInk()) return@standDown pad.release()
            // Out of the scene's wet buffer and onto the pad, in that order.
            wetMeshed = 0
            wetArc = 0.0
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            publishWetStroke(stroke)
            view.publish()
        }
    }

    /** Give the held strokes to the scene, leaving the pad alone, and outdate any capture for them. */
    private fun settleHeld(): Boolean {
        handoffGen++
        val items = heldItems
        if (items.isEmpty()) return false
        heldItems = emptyList()
        handoverTail = emptyList()
        // One erased while it was held (a scribble over ink still on the pad) must not come back.
        for (item in items) if (document.holds(item)) pushItem(item)
        // Every handover tracks its own publication, whichever path settled: what the caller does
        // next is not what says when these triangles reached the glass.
        awaitingPublish = true
        view.publishThen { mainHandler.post { awaitingPublish = false } }
        return true
    }

    /** [scroll] as the canvas draws it: from tiles it sits on whole pixels, and ink off by the rest would jump as the pen lifts. */
    private fun inkScroll(scroll: Double): Double =
        if (scene.onWholePixels) kotlin.math.round(scroll * viewport.zoom) / viewport.zoom else scroll

    private fun startFrontInk(): Boolean {
        frontInk = pad.beginStroke(inkScroll(viewport.scrollX), inkScroll(viewport.scrollY), viewport.zoom, view.msaaSamples)
        if (!frontInk) return false
        // A shorter run on the front buffer, because there the tail is what a present has to clear
        // and rebuild, and its extent is the size of everything that present does.
        runPoints = FRONT_RUN_POINTS
        view.setUnbufferedStylus(true)
        return true
    }

    /** Give the ink back with nothing to hand over, for a stroke that was abandoned. */
    private fun endFrontInk() {
        if (!frontInk) return
        frontInk = false
        // Strokes that joined this one are still the pad's, and the pad is about to be wiped.
        settleHeld()
        view.setUnbufferedStylus(false)
        pad.endStroke()
    }

    private fun forgetWetStroke() {
        wetOwner = null
        wetMeshed = 0
        wetArc = 0.0
        wetTail = emptyList()
    }

    /**
     * Rebuild the chrome drawn over the content: the selection box and handles, or whichever
     * marquee a drag is sweeping out. It goes through the same transient buffer the wet stroke
     * uses, since inking and selecting can never happen at once.
     */
    private fun publishOverlay() {
        hasSelection = !selection.isEmpty
        refreshSelectionMenu()
        // The canvas has one paper, so the chrome takes one colour that reads on it.
        val accent = palette?.let { com.atlasnotes.canvas.ChromeInk.over(document.background.paperColor ?: it.paper, it.accent, it.isDark) } ?: InkPalette.DEFAULT
        val zoom = viewport.zoom
        // A lasso drag owns the buffer on its own: it clears the selection when it starts and no
        // marquee can be out at the same time, so nothing else needs a place in the same publish.
        if (publishLasso(zoom, accent)) return
        lassoSettled = 0
        val parts = ArrayList<MeshPart>(3)
        var bounds: Rect? = null
        // A shape correction on show is drawn over its strokes until it is applied or dropped; a
        // selection that moved, changed or went away since makes it stale.
        shapeFix?.let { fix ->
            if (!fix.stillFits(selection.items)) {
                shapeFix = null
            } else {
                for (shape in fix.fixes.values) ItemMesher.mesh(shape)?.let { m ->
                    parts += m.parts
                    bounds = bounds?.union(m.bounds) ?: m.bounds
                }
            }
        }
        // A shape or connector being drawn sits under the chrome, in the same buffer.
        pendingItem?.let { item ->
            ItemMesher.mesh(item)?.let { m ->
                parts += m.parts
                bounds = bounds?.union(m.bounds) ?: m.bounds
            }
        }
        if (interaction.marking) {
            val marks = interaction.connectionMarks()
            val hot = interaction.connectHot
            parts += OverlayTessellator.connectionMarks(marks, hot, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE)
            val pad = OverlayTessellator.HOT_PX / zoom
            for (p in marks + hot) bounds = (bounds ?: Rect(p.x, p.y, 0.0, 0.0)).union(Rect(p.x - pad, p.y - pad, 2 * pad, 2 * pad))
        }
        interaction.bandRect?.let {
            parts += OverlayTessellator.band(it, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE, devicePxPerDp)
            bounds = it.outset(4.0 / zoom)
        }
        val margin = OverlayTessellator.FRAME_MARGIN_PX / zoom
        interaction.connectorChrome()?.let { cc ->
            parts += OverlayTessellator.connectorChrome(cc.ends, cc.segments, cc.waypoints, cc.midpoints, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE)
            val pad = OverlayTessellator.END_PX / zoom
            for (p in cc.ends.map { it.first } + cc.segments + cc.waypoints + cc.midpoints) {
                bounds = (bounds ?: Rect(p.x, p.y, 0.0, 0.0)).union(Rect(p.x - pad, p.y - pad, 2 * pad, 2 * pad))
            }
        }
        selection.chromeBox(margin)?.let { box ->
            // A lone shape also shows the dots that edit its points, except while a drag carries it.
            val shape = (selection.items.singleOrNull() as? ShapeItem)?.takeIf { interaction.showsEditDots }
            parts += OverlayTessellator.selection(
                box, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE, devicePxPerDp,
                handles = selection.handles(margin).map { it.content },
                vertexDots = shape?.vertexDots()?.map { it.at }.orEmpty(),
                edgeDots = shape?.edgeDots(OverlayTessellator.EDGE_DOT_MIN_PX / zoom)?.map { it.at }.orEmpty(),
                knobs = shape?.knobDots().orEmpty(),
                grip = selection.turns,
            )
            val b = OverlayTessellator.selectionBounds(box, zoom)
            bounds = bounds?.union(b) ?: b
        }
        if (parts.isEmpty()) {
            scene.setWet(null, InkPalette.DEFAULT, InkPass.OPAQUE, Rect(0.0, 0.0, 0.0, 0.0))
        } else {
            scene.setWetParts(parts, bounds ?: Rect(0.0, 0.0, 0.0, 0.0))
        }
        view.publish()
    }

    /** Lasso vertices already in the scene's settled runs; 0 when no lasso owns the buffer. */
    private var lassoSettled = 0

    /** The zoom those runs were tessellated at, since the marquee's width is an on-screen one. */
    private var lassoZoom = 0.0

    /** Running bounds of the lasso, and how many of its points are in them. */
    private var lassoBounds = Rect(0.0, 0.0, 0.0, 0.0)
    private var lassoBounded = 0

    /** Arc the settled runs spent, which is where the dash pattern has got to. */
    private var lassoArc = 0.0

    /**
     * Publish the lasso as runs and a moving tail, and say whether it took the buffer.
     *
     * A lasso is a polyline that only grows at its end, and the marquee gives every vertex a disc
     * of its own, so rebuilding the loop on every touch sample costs the whole loop again: a long
     * one reached tens of thousands of triangles re-tessellated and re-uploaded at the pen's full
     * rate, and the drag got heavier the longer it ran. The settled stretch is uploaded once and
     * never rewritten and only the last few points are rebuilt, so a sample costs the same at the
     * end of a lasso as at its start.
     */
    private fun publishLasso(zoom: Double, accent: Rgba): Boolean {
        val points = interaction.lassoPoints
        if (points.size < 2 || zoom <= 0.0) return false
        // The marquee's width is an on-screen one, so a zoom would restate every run already up.
        // Nothing can zoom under a lasso, but starting over is the honest way to say so. A list
        // shorter than what is already published is a lasso that restarted, and starts over too.
        if (lassoSettled == 0 || points.size < lassoSettled || zoom != lassoZoom) {
            scene.setWetParts(emptyList(), EMPTY_RECT)
            lassoZoom = zoom
            lassoSettled = 1
            lassoBounded = 0
            lassoArc = 0.0
            lassoBounds = Rect(points[0].x, points[0].y, 0.0, 0.0)
        }
        while (lassoBounded < points.size) {
            val p = points[lassoBounded++]
            lassoBounds = lassoBounds.union(Rect(p.x, p.y, 0.0, 0.0))
        }
        val bounds = lassoBounds.outset(4.0 / zoom)
        if (points.size - lassoSettled >= LASSO_RUN_POINTS) {
            // From one point back, so the segment bridging this run to the last one is drawn. The
            // arc is measured through that same point, so it is both the phase this run starts at
            // and, once its own length is added, the phase the tail starts at.
            val from = lassoSettled - 1
            val run = OverlayTessellator.lassoRun(
                points, from, points.size - from, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE,
                lassoArc, devicePxPerDp,
            )
            if (run.isNotEmpty()) scene.appendWetRun(run, bounds)
            for (k in from + 1 until points.size) {
                lassoArc += points[k].distanceTo(points[k - 1])
            }
            lassoSettled = points.size
        }
        scene.setWetTail(
            OverlayTessellator.lassoTail(
                points, lassoSettled - 1, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE,
                lassoArc, devicePxPerDp,
            ),
            bounds,
        )
        view.publish()
        return true
    }

    /** A finished selection drag: record it, if it changed anything. */
    private fun commitSelection(command: com.atlasnotes.core.history.Command?) {
        if (command == null) return
        history.push(command)
        markDirty()
        refresh()
        maybeSwitchBackAfterSelect()
    }

    /** The shape or connector being drawn, shown live under the chrome until it is committed. */
    private var pendingItem: CanvasItem? = null

    private fun publishPendingShape(item: CanvasItem?) {
        pendingItem = item
        publishOverlay()
    }

    /** Ink written on a sticky or a table joins its group, so the two move, scale and copy as one. */
    private fun adoptInk(ink: Stroke) {
        val box = ink.bounds()
        val under = document.itemsIn(box)
        val hit = CanvasCards.cardFor(box, under) ?: return
        val id = hit.group ?: com.atlasnotes.core.model.Groups.nextId(document.items).also { hit.group = it }
        ink.group = id
    }

    /** Set a sticky note down and open it for typing, high in the view so the keyboard leaves it in sight. */
    fun insertSticky() {
        commitText()
        interaction.clearSelection()
        val at = viewport.viewportToContent(Pt(viewport.widthPx / 2.0, viewport.heightPx * 0.24))
        val card = CanvasCards.sticky(at, STICKY_DP * devicePxPerDp / viewport.zoom)
        commitItem(card)
        publishOverlay()
        startLabelEdit(card)
    }

    /** Puts [item] down, selected, as something just made. */
    private fun place(item: CanvasItem) {
        commitText()
        interaction.clearSelection()
        commitItem(item)
        armTool(Tool.SELECT)
        selection.select(listOf(item))
        publishOverlay()
    }

    /** See [Editor.addonDimensions]. */
    fun addDimensions(lines: List<Triple<Pt, Pt, String>>) {
        commitText()
        val items = lines.map { (a, b, text) -> dimensionItem(a, b, text, toolConfig(Tool.PEN).colorOverride ?: toolbarColors[activeColorIndex.coerceIn(0, toolbarColors.lastIndex)], textMeasurer) }
        document.addAll(items)
        history.push(AddCanvasItems(document, items))
        markDirty()
        refresh()
    }

    /** Sets the picture of a formula or of code down mid-view, its letters [emDp] tall on screen; false when its picture cannot be kept. */
    internal fun insertLatex(image: FormulaImage, latex: String, emDp: Double = FORMULA_EM_DP): Boolean {
        val file = image.toFile(imageDir ?: return false) ?: return false
        val visible = viewport.visibleContentRect()
        val scale = emDp * devicePxPerDp / viewport.zoom / image.emPx
        val w = minOf(image.bitmap.width * scale, visible.w * 0.8)
        val h = w * image.bitmap.height / image.bitmap.width
        val at = viewport.centerContent
        place(ImageItem(ImageData(file, image.bitmap.width, image.bitmap.height), Rect(at.x - w / 2, at.y - h / 2, w, h)).also { it.latex = latex })
        return true
    }

    /** Set a blank three by three table down mid-view, selected. */
    fun insertTable() {
        commitText()
        val unit = devicePxPerDp / viewport.zoom
        val cells = CanvasCards.table(
            viewport.centerContent, 3, 3, CELL_W_DP * unit, CELL_H_DP * unit, view.paperColor, com.atlasnotes.core.model.Groups.nextId(document.items),
        )
        document.addAll(cells)
        history.push(AddCanvasItems(document, cells))
        armTool(Tool.SELECT)
        selection.select(cells)
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun tableEdits(): List<TableEdit> {
        val grid = CanvasCards.gridOf(selection.items) ?: return emptyList()
        return TableEdit.entries.filter {
            (it != TableEdit.REMOVE_ROW || grid.size > 1) && (it != TableEdit.REMOVE_COLUMN || grid[0].size > 1)
        }
    }

    override fun editTable(edit: TableEdit) {
        if (edit !in tableEdits()) return
        val grid = CanvasCards.gridOf(selection.items) ?: return
        val keep = grid[0][0]
        when (edit) {
            TableEdit.ADD_ROW, TableEdit.ADD_COLUMN -> {
                val cells = if (edit == TableEdit.ADD_ROW) CanvasCards.rowAfter(grid) else CanvasCards.columnAfter(grid)
                document.addAll(cells)
                history.push(AddCanvasItems(document, cells))
            }
            TableEdit.REMOVE_ROW, TableEdit.REMOVE_COLUMN -> {
                val cells = if (edit == TableEdit.REMOVE_ROW) grid.last() else grid.map { it.last() }
                val erase = EraseCanvasItems.capture(document, cells)
                erase.redo()
                history.push(erase)
            }
        }
        selection.select(listOf(keep))
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Add a finished item and record the edit, the common tail of every creating tool. */
    private fun commitItem(item: CanvasItem) {
        if (item is Stroke) adoptInk(item)
        committingWetStroke = true
        try {
            document.add(item)
        } finally {
            committingWetStroke = false
        }
        history.push(AddCanvasItem(document, item))
        markDirty()
        refresh()
    }

    /**
     * Insert an encoded image, centred on [atContent] or on the middle of the view. The bytes are
     * written to a file and the item keeps only that path, so a canvas full of photographs never
     * holds their pixels: each is decoded when drawn, at the size the screen can show.
     */
    fun insertImage(atContent: com.atlasnotes.core.geometry.Pt?, read: () -> ByteArray?) {
        val dir = imageDir ?: return
        val doc = document
        kotlin.concurrent.thread(name = "atlasnotes-image-read", isDaemon = true) {
            val image = com.atlasnotes.platform.StoredImage.copy(dir, imageCodec, read)
            mainHandler.post {
                if (image != null && document === doc) {
                    placeImage(image, atContent)
                } else {
                    image?.file?.delete()
                    onMessage?.invoke(appContext.getString(R.string.err_read_image), null)
                }
            }
        }
    }

    private fun placeImage(image: com.atlasnotes.platform.StoredImage, atContent: com.atlasnotes.core.geometry.Pt?) {
        // Land it at a comfortable size for the current view rather than at its pixel size, which
        // on an unbounded canvas would be arbitrary.
        val (iw, ih) = if (image.turn % 180 != 0) image.height to image.width else image.width to image.height
        val visible = viewport.visibleContentRect()
        val maxW = visible.w * 0.6
        val maxH = visible.h * 0.6
        val scale = minOf(1.0, maxW / iw, maxH / ih)
        val w = iw * scale
        val h = ih * scale
        val centre = atContent ?: viewport.centerContent
        val rect = Rect(centre.x - w / 2.0, centre.y - h / 2.0, w, h)
        commitItem(ImageItem(ImageData(image.file, image.width, image.height), rect, orientation = image.turn))
    }

    /** Place [audio] as a pill in the middle of the view, sized for this zoom, selected so it can be dragged at once. */
    fun placeAudio(audio: com.atlasnotes.core.model.AudioData, name: String, rid: Int? = null): com.atlasnotes.core.model.AudioItem {
        val box = com.atlasnotes.core.model.AudioItem.boxAt(viewport.centerContent, document.dpi, viewport.zoom)
        // A recording keeps its own id, so the ink written during it stays tied, unless a pill took it meanwhile.
        val taken = rid != null && document.items.any { it is com.atlasnotes.core.model.AudioItem && it.rid == rid }
        val item = com.atlasnotes.core.model.AudioItem(audio, box, name, rid?.takeUnless { taken } ?: freshRecordingId(), textMeasurer)
        document.add(item)
        history.push(AddCanvasItem(document, item))
        selection.select(listOf(item))
        markDirty()
        refresh()
        publishOverlay()
        return item
    }

    /** Shows a message to the user, with an optional button; the paged editor that owns this canvas sets it. */
    var onMessage: ((String, Pair<String, () -> Unit>?) -> Unit)? = null

    override fun audioRepaint(item: com.atlasnotes.core.model.AudioItem) = audioChanged(item, save = false)

    override fun holdsAudio(item: com.atlasnotes.core.model.AudioItem): Boolean = document.containsRef(item)

    override fun audioPositionKey(rid: Int): String? = document.path?.let { "$it#$rid" }

    override fun audioFailed() {
        onMessage?.invoke(appContext.getString(com.atlasnotes.R.string.err_audio_unplayable), null)
    }

    override fun audioBusy() {
        onMessage?.invoke(appContext.getString(com.atlasnotes.R.string.audio_off_while_recording), null)
    }

    override fun freshRecordingId(): Int = com.atlasnotes.core.audio.RecordingIds.next(document.items)

    override fun placeRecording(audio: com.atlasnotes.core.model.AudioData, name: String, rid: Int) = placeAudio(audio, name, rid)

    override fun recordingMoved(item: com.atlasnotes.core.model.AudioItem, audio: com.atlasnotes.core.model.AudioData) {
        if (!document.containsRef(item)) return
        item.audio = audio
        audioChanged(item)
    }

    override val recordingKey: String get() = document.path?.let { "canvas|$it" } ?: "canvas-session"

    /** Place recordings a crash left behind for this canvas, once it has a size to place them in the middle of. */
    fun recoverRecordings(fromSession: Boolean, tries: Int = 0) {
        view.postDelayed({
            if (view.width <= 0 || view.height <= 0) {
                if (tries < 40) recoverRecordings(fromSession, tries + 1)
                return@postDelayed
            }
            val keys = listOfNotNull(document.path?.let { "canvas|$it" }, "canvas-session".takeIf { fromSession })
            AudioRecording.recover(this, keys)
        }, 250L)
    }

    override fun recordingMessage(text: String, action: Pair<String, () -> Unit>?) {
        onMessage?.invoke(text, action)
    }

    override val recordingDir: java.io.File get() = imageDir ?: appContext.filesDir

    override val recordingTitle: String get() = title

    /**
     * A finger tap at [at] on a pill plays it (see [AudioPlayback.tap]); during playback a tap on ink
     * written during that recording plays from a little before it. False when neither is there.
     */
    fun tapAudio(at: Pt): Boolean {
        val reach = INK_TAP_DP * devicePxPerDp / viewport.zoom
        val near = document.itemsIn(Rect(at.x - reach, at.y - reach, 2 * reach, 2 * reach))
        val item = near.lastOrNull { it is com.atlasnotes.core.model.AudioItem && it.contains(at) } as? com.atlasnotes.core.model.AudioItem
        if (item != null) {
            AudioPlayback.tap(this, item, at)
            return true
        }
        val s = AudioPlayback.session?.takeIf { it.owner === this } ?: return false
        val ink = near.lastOrNull { it.sync?.rid == s.item.rid && (it.contains(at) || it.intersectsCircle(at.x, at.y, reach)) } ?: return false
        AudioPlayback.playFromMoment(ink.sync!!.ms)
        return true
    }

    /** The playing recording's items in moment order, kept until the canvas changes. */
    private var syncIndex: com.atlasnotes.core.audio.SyncIndex<Unit>? = null
    private var syncIndexRevision = -1

    /** Bumped by every item added, removed or reloaded, so the index above knows it is stale. */
    private var itemsRevision = 0

    private fun syncIndexFor(rid: Int): com.atlasnotes.core.audio.SyncIndex<Unit> {
        syncIndex?.takeIf { it.rid == rid && syncIndexRevision == itemsRevision }?.let { return it }
        return com.atlasnotes.core.audio.SyncIndex(rid, document.items.filter { it.sync?.rid == rid }.map { Unit to it }).also {
            syncIndex = it
            syncIndexRevision = itemsRevision
        }
    }

    override fun audioPlayhead(rid: Int?, from: Int, to: Int) {
        val prev = scene.fade
        val next = rid?.let { com.atlasnotes.core.audio.InkFade(it, to) }
        scene.fade = next
        if (prev == null && next == null) return
        // A fade is two uniforms' worth of work on this canvas, so a frame is drawn only when it changes what shows.
        if (prev != null && next != null && prev.rid == next.rid) {
            val crossed = syncIndexFor(next.rid).between(minOf(from, to), maxOf(from, to))
            if (crossed.isEmpty()) return
            if (to > from && AudioPlayback.follow && AudioPlayback.session?.playing == true) followInk(crossed.last().item)
        }
        view.publish()
    }

    /** Bring ink the playback just reached into the middle of the view, the zoom kept; nothing when it is on screen. */
    private fun followInk(item: CanvasItem) {
        val b = item.paintBounds()
        val v = viewport.visibleContentRect()
        if (v.contains(b.topLeft) && v.contains(Pt(b.right, b.bottom))) return
        viewport.centerOn(b.centerX, b.centerY)
        onViewChanged()
    }

    override fun selectedAudio(): com.atlasnotes.core.model.AudioItem? = selection.items.singleOrNull() as? com.atlasnotes.core.model.AudioItem

    override fun playSelectedAudio() {
        val item = selectedAudio() ?: return
        val s = AudioPlayback.session
        if (s != null && s.item === item) AudioPlayback.toggle() else AudioPlayback.open(this, item)
    }

    override fun renameSelectedAudio(name: String) {
        val item = selectedAudio() ?: return
        val next = name.trim()
        if (next.isEmpty() || next == item.name) return
        val command = OnCanvas(document, com.atlasnotes.core.history.RenameAudio(item, item.name, next), listOf(item))
        command.redo()
        history.push(command)
        markDirty()
        refresh()
    }

    override fun unlinkSelectedAudio() {
        val item = selectedAudio() ?: return
        val marks = document.items.mapNotNull { it.sync?.takeIf { m -> m.rid == item.rid }?.let { m -> it to m } }
        if (marks.isEmpty()) {
            onMessage?.invoke(appContext.getString(com.atlasnotes.R.string.audio_nothing_linked), null)
            return
        }
        val command = com.atlasnotes.core.history.UnlinkSync(marks)
        command.redo()
        history.push(command)
        itemsRevision++
        markDirty()
        refresh()
        view.publish()
        onMessage?.invoke(appContext.getString(com.atlasnotes.R.string.audio_unlinked), appContext.getString(com.atlasnotes.R.string.undo) to { undo() })
    }

    /** [item] changed how it looks (its waveform arrived, or playback moved): mesh it again and keep the change. */
    fun audioChanged(item: com.atlasnotes.core.model.AudioItem, save: Boolean = true) {
        if (document.items.none { it === item }) return
        document.itemsChanged(listOf(item))
        if (save) markDirty()
        view.publish()
    }

    private val eraseMeshes = java.util.IdentityHashMap<Stroke, MeshedItem>()

    private fun publishErase(erase: () -> Unit) {
        try {
            scene.batch { document.publishEraseEvent(erase) }
        } finally {
            eraseMeshes.clear()
        }
    }

    /** Pen up on an eraser drag: the whole drag is one undoable edit, however much it cut. */
    private fun commitErase(session: EraseSession) {
        val command = session.buildCommand() ?: return
        history.push(ErasePublication(command, ::publishErase))
        markDirty()
        refresh()
        view.publish()
    }

    /**
     * A scribble over ink: it joins the document and leaves again with what it took, as two undo
     * steps, so one undo says "that was not an erase" and gives both back.
     */
    private fun commitScribbleErase(stroke: Stroke, taken: List<CanvasItem>) {
        dual?.preview(null)
        document.add(stroke)
        history.push(AddCanvasItem(document, stroke))
        val erase = EraseCanvasItems.capture(document, taken + stroke)
        erase.redo()
        history.push(erase)
        markDirty()
        refresh()
        view.publish()
        runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
    }

    /** Pen up: the finished stroke joins the document, and the edit joins the undo stack. */
    private fun commitStroke(stroke: Stroke) {
        dual?.preview(null)
        // The commit message releases the wet buffers on the GL thread, so forget what was in them.
        val tail = wetTail
        forgetWetStroke()
        val front = frontInk
        frontInk = false
        if (!front) {
            if (wandEnabled && stroke.tool.isStroke) holdEphemeral(stroke) else commitItem(stroke)
            return
        }
        pad.freeze()
        // The tail was never settled into a run, so a stroke that joins this one has to do it.
        handoverTail = tail
        view.setUnbufferedStylus(false)
        // The wand's ink never becomes a committed item, so there is nothing to hand it over to.
        if (wandEnabled && stroke.tool.isStroke) {
            holdEphemeral(stroke)
            settleHeld()
            val gen = handoffGen
            view.publishThen { if (gen == handoffGen) pad.release() }
            return
        }
        // A capture in flight was started for a run this stroke has since grown.
        handoffGen++
        // Its triangles are held until the pad is opaque, so the canvas cannot draw the stroke
        // while the pad is also showing it. Everything else about the commit happens now.
        heldItems = heldItems + stroke
        commitItem(stroke)
        // The box to capture is the pad's once it has drawn the last of the stroke.
        val gen = handoffGen
        pad.whenDrawn { if (gen == handoffGen) captureBehindStroke() }
    }

    /**
     * Take the canvas as it stands, put it behind the ink on the pad, and only then hand over.
     *
     * This is the step that makes the handover free rather than timed. Until it runs the pad is
     * transparent and the screen is the two layers together, so hiding the pad has to be raced
     * against the canvas drawing the committed stroke, and one refresh either way is a blink or a
     * doubled antialiased edge. Once the capture is behind the ink the pad holds that composite
     * opaquely, the canvas underneath can change unseen, and the hide lands wherever it likes.
     *
     * Every failure path ends the same way, because a handover that is merely timed is far better
     * than a stroke that never reaches the canvas.
     */
    private fun captureBehindStroke() {
        val box = pad.strokeBox()
        if (box == null || box.width() <= 0 || box.height() <= 0) return handOffStroke()
        val capture = try {
            android.graphics.Bitmap.createBitmap(
                box.width(), box.height(), android.graphics.Bitmap.Config.ARGB_8888,
            )
        } catch (e: OutOfMemoryError) {
            return handOffStroke()
        }
        val gen = handoffGen
        // However the capture goes, the stroke reaches the canvas: late is a blink, never is a
        // lost stroke. One Runnable, held, because a fresh method reference cannot be cancelled.
        val timeout = Runnable { if (gen == handoffGen) handOffStroke() }
        mainHandler.postDelayed(timeout, CAPTURE_TIMEOUT_MS)
        android.view.PixelCopy.request(view, box, capture, { result ->
            mainHandler.removeCallbacks(timeout)
            if (gen != handoffGen) return@request
            if (result != android.view.PixelCopy.SUCCESS) return@request handOffStroke()
            pad.coverWith(capture, box) { if (gen == handoffGen) handOffStroke() }
        }, mainHandler)
    }

    /** Let the held strokes reach the canvas, and take the pad down once that frame is out. */
    private fun handOffStroke() {
        if (!settleHeld()) return
        // The wait is a frame long, which is long enough for a new stroke to have taken the pad.
        // Its ink would then be the only copy on screen, and this would wipe it.
        val gen = handoffGen
        view.publishThen { if (gen == handoffGen) pad.release() }
    }

    // --- disappearing ink (magic wand) ---

    /** A held stroke and the triangles it was meshed into once, recoloured as the batch fades. */
    private class FadingStroke(val stroke: Stroke, val meshed: MeshedItem)

    private val fadingStrokes = mutableListOf<FadingStroke>()
    private var fadeAlpha = 1.0
    private var fading = false
    private var fadeStartMs = 0L
    private var fadeTimer: Runnable? = null

    /** The stroke the wand last saw under the pen, so the next one can re-solidify the batch. */
    private var wandLive: Stroke? = null
    private val fadeHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val choreographer by lazy { android.view.Choreographer.getInstance() }
    private val fadeFrame = android.view.Choreographer.FrameCallback { t -> stepFade(t) }

    /**
     * Pen up under the wand: hold the stroke rather than file it.
     *
     * It is handed to the renderer like any committed item, but never to the document — so it
     * draws, culls and blends exactly as ink does while touching no model, no history, no autosave
     * and nothing on disk. It is meshed once here and only recoloured as it melts, so a fading
     * batch costs an upload a frame instead of a tessellation.
     */
    private fun holdEphemeral(stroke: Stroke) {
        val meshed = ItemMesher.mesh(stroke)
        if (meshed == null || meshed.isEmpty) {
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            view.publish()
            return
        }
        fadingStrokes.add(FadingStroke(stroke, meshed))
        // clearsWet releases the buffer under the pen in the same message this stroke arrives in,
        // so no frame can fall between the two and blink.
        scene.upsert(stroke, meshed.parts, meshed.bounds, clearsWet = true)
        solidifyFading()
        view.publish()
    }

    /** Put the batch back to full strength and restart the hold, so it melts only once drawing
     *  has paused. A no-op when nothing is being held. */
    private fun solidifyFading() {
        if (fadingStrokes.isEmpty()) return
        fading = false
        if (fadeAlpha != 1.0) {
            fadeAlpha = 1.0
            republishFading()
        }
        scheduleFade()
    }

    /** Drop the held batch and stop any pending or running fade. */
    private fun clearFading() {
        cancelFadeTimer()
        fading = false
        fadeAlpha = 1.0
        wandLive = null
        if (fadingStrokes.isEmpty()) return
        for (f in fadingStrokes) scene.remove(f.stroke)
        fadingStrokes.clear()
        view.publish()
    }

    private fun scheduleFade() {
        cancelFadeTimer()
        val r = Runnable { startFade() }
        fadeTimer = r
        fadeHandler.postDelayed(r, InteractionController.WAND_HOLD_MS)
    }

    private fun cancelFadeTimer() {
        fadeTimer?.let { fadeHandler.removeCallbacks(it) }
        fadeTimer = null
    }

    private fun startFade() {
        fadeTimer = null
        if (fadingStrokes.isEmpty()) return
        fading = true
        fadeAlpha = 1.0
        fadeStartMs = System.nanoTime() / 1_000_000L
        choreographer.postFrameCallback(fadeFrame)
    }

    private fun stepFade(frameTimeNanos: Long) {
        if (!fading) return
        val now = frameTimeNanos / 1_000_000L
        val t = ((now - fadeStartMs) / InteractionController.WAND_FADE_MS).coerceIn(0.0, 1.0)
        fadeAlpha = (1.0 - t) * (1.0 - t) // ease-out, so the batch melts rather than blinking off
        if (t >= 1.0) {
            for (f in fadingStrokes) scene.remove(f.stroke)
            fadingStrokes.clear()
            fadeAlpha = 1.0
            fading = false
        } else {
            republishFading()
        }
        view.publish()
        if (fading) choreographer.postFrameCallback(fadeFrame)
    }

    /** Re-file every held stroke at the current alpha, from the triangles it already has. */
    private fun republishFading() {
        for (f in fadingStrokes) {
            scene.upsert(f.stroke, f.meshed.parts.map { fadedPart(it, fadeAlpha) }, f.meshed.bounds)
        }
    }

    /** One meshed run at [alpha] of its own opacity; neon's halos dim with the ink they come from. */
    private fun fadedPart(part: MeshPart, alpha: Double): MeshPart {
        if (alpha >= 1.0) return part
        val g = part.glow
        return MeshPart(
            part.mesh,
            part.color.scaledAlpha(alpha),
            part.pass,
            if (g == null) {
                null
            } else {
                GlowSpec(
                    g.wideRadius, g.wideAlpha * alpha, g.tightRadius, g.tightAlpha * alpha,
                    g.bodyColor.scaledAlpha(alpha), g.coreColor.scaledAlpha(alpha), g.coreScale,
                )
            },
        )
    }

    private fun Rgba.scaledAlpha(f: Double): Rgba = withAlpha((a * f).toInt().coerceIn(0, 255))

    internal var dual: com.atlasnotes.dual.DualSession? = null

    /**
     * Dual's picture of [content] (world space) at [res] px per unit: the paper, its pattern and
     * every item but ink, which Dual sends as lines. The items are picked here, on the UI thread;
     * the job paints them off it.
     */
    internal fun dualBackground(content: com.atlasnotes.core.geometry.Rect, res: Double): () -> android.graphics.Bitmap? {
        val items = document.items.filter { it !is Stroke && it.paintBounds().intersects(content) }
        val paper = view.paperColor
        val bg = document.background
        return {
            val surface = com.atlasnotes.platform.AndroidRasterSurface.create(
                kotlin.math.ceil(content.w * res).toInt().coerceIn(1, 4096),
                kotlin.math.ceil(content.h * res).toInt().coerceIn(1, 4096),
            )
            surface.fill(paper)
            val r = surface.renderer()
            r.scale(res, res)
            r.translate(-content.left, -content.top)
            if (bg.pattern != com.atlasnotes.core.model.PagePattern.NONE) {
                val spacing = bg.clampedSpacing
                val period = spacing * com.atlasnotes.core.infinite.BackgroundPattern.levelMultiplier(spacing, res)
                com.atlasnotes.core.model.paintPagePattern(r, bg.pattern, bg.patternColor, period, content, content)
            }
            for (item in items) item.paint(r)
            surface.bitmap
        }
    }

    internal fun addDualStroke(stroke: Stroke) {
        document.add(stroke)
        history.push(AddCanvasItem(document, stroke))
        markDirty()
        refresh()
    }

    private fun markDirty() {
        dual?.changed()
        document.dirty = true
        onContentChanged?.invoke()
    }

    /** Adopt the app's pen preferences, so the canvas and the paged note behave the same. */
    fun applyInputPrefs(
        fingerDraws: Boolean,
        penButtonTool: Tool?,
        penButton2Tool: Tool?,
        zoomLockPan: String,
        detectShapes: Boolean,
        scrollMomentum: Boolean,
    ) {
        interaction.fingerDraws = fingerDraws
        interaction.flingEnabled = scrollMomentum
        interaction.penButtonTool = penButtonTool
        interaction.penButton2Tool = penButton2Tool
        interaction.zoomLockPan = zoomLockPan
        this.detectShapes = detectShapes
    }

    override fun toggleZoomLock() {
        zoomLocked = !zoomLocked
        interaction.zoomLocked = zoomLocked
    }

    /** Adopt the configured zoom range, then pull the current zoom back into it. */
    fun applyZoomRange(minPercent: Int, maxPercent: Int) {
        viewport.minZoom = (minPercent / 100.0).coerceAtLeast(0.0001)
        viewport.maxZoom = (maxPercent / 100.0).coerceAtLeast(viewport.minZoom)
        viewport.clampZoom()
        onViewChanged()
        view.publish()
    }

    /** Keyboard shortcuts. Only the ones that mean something without pages. */
    fun handleKeyDown(e: android.view.KeyEvent): Boolean {
        // An open label's field takes the keys; only Escape ends it.
        if (editingLabel != null) {
            if (e.keyCode != android.view.KeyEvent.KEYCODE_ESCAPE) return false
            commitText()
            return true
        }
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        when {
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z && shift -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z -> undo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Y -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_A -> selectAll()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_C -> copySelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_X -> cutSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_V -> pasteClipboard()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_D -> duplicateSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_G -> if (shift) ungroupSelection() else groupSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_0 -> zoomToFit()
            ctrl && (e.keyCode == android.view.KeyEvent.KEYCODE_PLUS || e.keyCode == android.view.KeyEvent.KEYCODE_EQUALS) -> zoomBy(ZOOM_STEP)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_MINUS -> zoomBy(1.0 / ZOOM_STEP)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_RIGHT_BRACKET ->
                arrange(if (shift) com.atlasnotes.core.model.Arrange.FRONT else com.atlasnotes.core.model.Arrange.FORWARD)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_LEFT_BRACKET ->
                arrange(if (shift) com.atlasnotes.core.model.Arrange.BACK else com.atlasnotes.core.model.Arrange.BACKWARD)
            e.keyCode == android.view.KeyEvent.KEYCODE_DEL || e.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> deleteSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE -> interaction.clearSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> panStep(-1, 0)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> panStep(1, 0)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP -> panStep(0, -1)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN -> panStep(0, 1)
            else -> return false
        }
        return true
    }

    /** Show more of the canvas toward ([dx], [dy]) by an eighth of the view, as the arrow keys do. */
    private fun panStep(dx: Int, dy: Int) {
        viewport.panByViewport(-dx * viewport.widthPx / PAN_STEPS, -dy * viewport.heightPx / PAN_STEPS)
        onViewChanged()
        view.publish()
    }

    /** Select everything unlocked on the canvas, which on an unbounded one means most of it. */
    fun selectAll() {
        if (document.isEmpty) return
        selection.select(document.items.filter { !it.locked })
        armTool(Tool.SELECT)
        publishOverlay()
    }

    fun zoomBy(factor: Double) {
        if (zoomLocked) return
        viewport.zoomAroundCenter(viewport.zoom * factor)
        onViewChanged()
        view.publish()
    }

    private var palette: Palette? = null

    /** The board's background as drawn: a grid left at its default colour takes the theme's. What is saved never changes. */
    private fun shownBackground(): CanvasBackground {
        val bg = document.background
        val rule = palette?.rule?.takeIf { bg.paperColor == null && bg.patternColor == CanvasBackground.DEFAULT_PATTERN_COLOR }
        return if (rule == null) bg else bg.copy(patternColor = rule)
    }

    /** Adopt the chrome's palette, so the paper and the selection accent match the rest of the app. */
    fun applyPalette(palette: Palette) {
        this.palette = palette
        view.paperColor = document.background.paperColor ?: palette.paper
        view.background = shownBackground()
        view.accent = palette.accent
        // The pills are meshed in the accent, so a new one means new triangles for each.
        val look = com.atlasnotes.core.model.AudioLook.current
        if (look != meshedAudioLook) {
            meshedAudioLook = look
            for (item in document.items) if (item is com.atlasnotes.core.model.AudioItem) pushItem(item)
            view.publish()
        }
    }

    /** The look the canvas's pills were last meshed in. */
    private var meshedAudioLook: com.atlasnotes.core.model.AudioLook? = null

    // --- documents ---

    fun replaceDocument(next: InfiniteDocument) {
        dual?.close()
        closeHandwriting()
        closeFormula()
        AudioRecording.stopFor(this) // closing the canvas places its recording
        AudioPlayback.closeFor(this)
        clearFading() // whatever was melting belongs to the outgoing canvas
        // An open label belongs to the outgoing canvas too; its history goes with it.
        editingLabel?.labelHidden = false
        editingLabel = null
        labelBefore = null
        editingField = null
        textBar = null
        document.listener = null
        document = next
        next.listener = modelListener
        selection = CanvasSelection(next)
        hasSelection = false
        history.clear()
        interaction.resetGestureState()
        view.background = shownBackground()
        view.paperColor = next.background.paperColor ?: view.paperColor
        rebuildScene()
        appliedInitialView = false
        applyInitialView()
        refresh()
        view.publish()
    }

    /** What the tabs off screen hold against their budget, for the debug HUD; installed by the host. */
    var tabsHud: () -> String? = { null }

    /** Puts back the undo and zoom lock a tab kept while this canvas was set aside. */
    fun restoreUndo(stacks: History.Stacks, locked: Boolean) {
        history.restore(stacks)
        zoomLocked = locked
        interaction.zoomLocked = locked
        refresh()
    }

    // --- view ---

    private var appliedInitialView = false

    /**
     * Put the canvas where it was left, or on its content, or at the origin. Runs once the viewport
     * has a size, since both fitting and centring need one.
     */
    private fun applyInitialView() {
        if (appliedInitialView) return
        if (viewport.widthPx <= 0 || viewport.heightPx <= 0) return
        appliedInitialView = true
        val saved = document.lastView
        when {
            saved != null -> viewport.apply(saved)
            else -> document.contentBounds()?.let { viewport.fit(it) } ?: viewport.centerOn(0.0, 0.0)
        }
        onViewChanged()
        view.publish()
    }

    /** Frame every item on the canvas. */
    fun zoomToFit() {
        if (zoomLocked) return
        val bounds = document.contentBounds()
        if (bounds == null) {
            viewport.zoom = 1.0
            viewport.centerOn(0.0, 0.0)
        } else {
            viewport.fit(bounds)
        }
        onViewChanged()
        view.publish()
    }

    /** What a floating toolbar covers of the canvas, in px per edge; centring and fitting keep clear of it. */
    fun setToolbarCover(left: Double, top: Double, right: Double, bottom: Double) {
        val v = viewport
        if (v.insetLeft == left && v.insetTop == top && v.insetRight == right && v.insetBottom == bottom) return
        // What sat in the middle of the clear area stays in the middle as the area changes.
        val center = v.centerContent
        v.insetLeft = left
        v.insetTop = top
        v.insetRight = right
        v.insetBottom = bottom
        v.centerOn(center.x, center.y)
        onViewChanged()
        view.publish()
    }

    /** [fullHeight] is the view's height without the keyboard, which shrinks it while a name is typed. */
    fun jumpTo(waypoint: Waypoint, fullHeight: Int = viewport.heightPx) {
        viewport.apply(waypoint)
        viewport.panByContent(0.0, -keyboardShift(fullHeight))
        onViewChanged()
        view.publish()
    }

    /** Save the current view under [name], replacing any waypoint that already has it. */
    fun saveWaypoint(name: String, fullHeight: Int = viewport.heightPx) {
        val clean = Waypoint.sanitizeName(name)
        if (clean.isEmpty()) return
        document.waypoints.removeAll { it.name.equals(clean, ignoreCase = true) }
        document.waypoints.add(viewport.toWaypoint(clean).let { it.copy(cy = it.cy + keyboardShift(fullHeight)) })
        waypoints = document.waypoints.toList()
        markDirty()
    }

    /** How far the keyboard holds the view's middle above where it stands without one, in content px. */
    private fun keyboardShift(fullHeight: Int) = (fullHeight - viewport.heightPx).coerceAtLeast(0) / 2.0 / viewport.zoom

    fun removeWaypoint(waypoint: Waypoint) {
        document.waypoints.removeAll { it.name == waypoint.name }
        waypoints = document.waypoints.toList()
        markDirty()
    }

    /** A tap on the minimap: centre the view on whatever was tapped. */
    fun minimapTap(vx: Double, vy: Double): Boolean {
        if (!minimapVisible) return false
        val panel = Minimap.panel(viewport.widthPx, viewport.heightPx, viewport.insetRight, viewport.insetBottom)
        if (!panel.contains(Pt(vx, vy))) return false
        val extent = Minimap.mappedExtent(document.contentBounds(), viewport.visibleContentRect())
        val target = Minimap.toContent(Pt(vx, vy), extent, panel)
        viewport.centerOn(target.x, target.y)
        onViewChanged()
        view.publish()
        return true
    }

    fun setBackground(background: CanvasBackground) {
        document.background = background
        view.background = shownBackground()
        view.paperColor = background.paperColor ?: view.paperColor
        markDirty()
    }

    // --- history ---

    // History moves geometry the selection box cannot follow: an undone rotation puts the ink back
    // upright and leaves the box turned over it. The paged editor drops the selection for the same
    // reason, so both surfaces behave alike.
    fun undo() {
        commitText() // a label being typed is the first thing undo takes back
        if (!history.undo()) return
        interaction.clearSelection()
        markDirty()
        refresh()
        view.publish()
    }

    fun redo() {
        commitText()
        if (!history.redo()) return
        interaction.clearSelection()
        markDirty()
        refresh()
        view.publish()
    }

    private fun onViewChanged() {
        overlayTick++
        if (editingLabel != null) refreshField()
        // The connection marks are sized for the screen and only cover what is on it.
        if (interaction.marking) publishOverlay()
        document.lastView = viewport.toWaypoint()
        zoomPercent = Math.round(viewport.zoom * 100).toInt()
        // The menu is anchored in viewport pixels, so a pan or a zoom moves it.
        refreshSelectionMenu()
        // The minimap maps everything drawn, so its extent moves with the content, not the view.
        view.contentBounds = document.contentBounds()
    }

    private fun refresh() {
        overlayTick++
        itemsTick++
        title = document.title
        canUndo = history.canUndo
        canRedo = history.canRedo
        waypoints = document.waypoints.toList()
        view.contentBounds = document.contentBounds()
    }

    companion object {
        /** Whether the infinite canvas can draw and save [item]; a page's text box it can do neither with. */
        internal fun canvasKeeps(item: CanvasItem): Boolean = item !is TextItem

        /** A new sticky's side and a new cell's sides, on screen. */
        private const val FORMULA_EM_DP = 26.0
        private const val STICKY_DP = 180.0
        private const val PASTE_TEXT_MAX = 4000
        private const val CELL_W_DP = 130.0
        private const val CELL_H_DP = 48.0

        /** Items meshed per frame while a whole canvas loads. */
        const val SCENE_CHUNK = 5_000

        /** Zoom step for the keyboard, matching a comfortable notch of a pinch. */
        const val ZOOM_STEP = 1.25

        /** An arrow key moves the view by this fraction of itself, as a divisor. */
        const val PAN_STEPS = 8.0

        /** Content pixels a duplicate lands from its original, so the copy is visibly a copy. */
        const val DUPLICATE_NUDGE = 24.0

        /** Longest a handover waits for a capture before giving the stroke back untimed. */
        const val CAPTURE_TIMEOUT_MS = 120L

        /**
         * Ribbon points that have to settle before the wet stroke gives the scene another run.
         * It sets both halves of the cost: the tail re-meshed each frame is at most this plus the
         * pen's own lookahead, and the runs a stroke leaves behind it are its length over this.
         * Uploading each point the moment it settled would be one buffer slice per sample.
         */
        const val WET_RUN_POINTS = 96

        /**
         * The same, for a stroke on the front buffer. Far shorter, because there the tail is what
         * a present has to clear and rebuild, and it sets the size of everything that present does.
         * At panel rate the nib moves about fourteen pixels between presents, so anything much
         * above this repaints ink that has not moved.
         */
        const val FRONT_RUN_POINTS = 8

        /** Lasso vertices a settled run holds; the tail is rebuilt on every sample. */
        const val LASSO_RUN_POINTS = 16

        private val EMPTY_RECT = Rect(0.0, 0.0, 0.0, 0.0)

        /** The box that stands in for a vector image while it meshes, or where it cannot be drawn. */
        val VECTOR_PLACEHOLDER = Rgba(128, 128, 128, 36)
    }
}
