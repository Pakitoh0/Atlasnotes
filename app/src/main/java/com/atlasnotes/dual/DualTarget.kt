package com.atlasnotes.dual

import android.graphics.Bitmap
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.history.ReplaceImage
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ImageData
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.PlacedLine
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.ui.Editor
import com.atlasnotes.ui.InfiniteEditor
import com.atlasnotes.ui.formulaPicture

/**
 * El consentimiento cubre el documento que se ve al confirmar, entero: su tinta y, como imagen,
 * lo que hay bajo ella en la parte que se ve (PDF, imágenes, plantilla). En una nota el espacio
 * compartido es el de su maquetación, con las páginas una tras otra, así que el PC puede seguir
 * el desplazamiento y el zoom de la tablet. Todo se lee en el hilo de la UI.
 */
internal class DualTarget private constructor(
    private val canvas: InfiniteEditor?,
    private val note: Editor?,
) {
    constructor(canvas: InfiniteEditor) : this(canvas, null)
    constructor(note: Editor) : this(null, note)

    val view = canvas?.view ?: requireNotNull(note).view
    private val original = canvas?.document ?: note?.state?.document
    val title get() = canvas?.document?.title ?: note!!.title
    val valid get() = if (canvas != null) canvas.document === original
        else note != null && !note.canvasOpen && note.state.document === original
    val editable get() = note?.readOnly != true
    /** Tipo de documento para el PC: elige el fondo y cómo llama al texto. */
    val kind get() = if (canvas != null) "board" else "note"
    /** Una nota con PDF: el PC muestra «Enlazando PDF…» hasta que llega el primer fondo. */
    val hasPdf get() = note?.state?.document?.pdfFile != null
    var dual: DualSession?
        get() = canvas?.dual ?: note?.dual
        set(value) {
            if (canvas != null) canvas.dual = value else note!!.dual = value
        }

    /** Lo que se ve en la tablet, en el espacio compartido. */
    fun shown(): Rect = canvas?.viewport?.visibleContentRect() ?: note!!.state.visibleContentRect()

    /** Las páginas cuya tinta se comparte ahora: las que se ven, con una pantalla de margen. */
    private fun pages(): IntRange {
        val state = note!!.state
        val near = shown().let { it.outset(maxOf(it.w, it.h)) }
        var first = -1
        var last = -1
        for (i in state.drawablePageRange()) {
            val pr = state.pageRects.getOrNull(i) ?: continue
            if (!pr.intersects(near)) continue
            if (first < 0) first = i
            last = i
        }
        return if (first < 0) IntRange.EMPTY else first..last
    }

    /** Cambia cuando cambian las páginas compartidas o su sitio, para volver a mirar su tinta. */
    fun scope(): Long {
        if (note == null) return 0L
        val state = note.state
        val range = pages()
        var h = range.first.toLong() * 1_000_003L + range.last
        for (i in range) state.pageRects.getOrNull(i)?.let { h = h * 31 + it.hashCode() }
        return h * 31 + state.rotationDeg
    }

    /**
     * La tinta compartida, ya situada en el espacio compartido. En la UI solo se copian las listas;
     * lo que devuelve, que las recorre, es para llamarlo fuera de ella.
     */
    fun strokes(): () -> List<DualSync.Placed> {
        if (canvas != null) {
            val items = ArrayList(canvas.document.items)
            return { items.mapNotNull { (it as? Stroke)?.let { s -> DualSync.Placed(s) } } }
        }
        val state = note!!.state
        val shared = ArrayList<Pair<List<CanvasItem>, DoubleArray>>()
        for (i in pages()) {
            val page = state.document.pages.getOrNull(i) ?: continue
            val o = state.fromPageSpace(i, Pt(0.0, 0.0))
            val ex = state.fromPageSpace(i, Pt(1.0, 0.0))
            val ey = state.fromPageSpace(i, Pt(0.0, 1.0))
            val map = doubleArrayOf(ex.x - o.x, ex.y - o.y, ey.x - o.x, ey.y - o.y, o.x, o.y)
            shared.add(ArrayList(page.items) to map)
        }
        return { shared.flatMap { (items, map) -> items.mapNotNull { (it as? Stroke)?.let { s -> DualSync.Placed(s, map) } } } }
    }

    /** Huella de lo que no es tinta en lo compartido: si cambia, hay que repintar el fondo. */
    fun backdropKey(): Long {
        var h = 17L
        fun take(items: List<Any>) {
            for (item in items) if (item is CanvasItem && item !is Stroke) h = h * 31 + DualLook.of(item)
        }
        if (canvas != null) take(canvas.document.items)
        else for (i in pages()) note!!.state.document.pages.getOrNull(i)?.let { h = h * 31 + pageLook(i, it) }
        return h
    }

    /** Las páginas de una nota, en el espacio compartido; vacío en una pizarra. */
    fun pageRects(): List<Rect> = note?.state?.pageRects?.toList() ?: emptyList()

    /** Lo que se ve de cada página, calculado una vez por cambio: las páginas de un PDF se miran en cada ciclo. */
    private val looks = java.util.IdentityHashMap<Page, Long>()

    /** El documento ha cambiado: hay que volver a mirar sus páginas. */
    fun edited() = looks.clear()

    private fun pageLook(i: Int, page: Page): Long = looks.getOrPut(page) {
        var h = note!!.flowLook(i)
        for (item in page.items) if (item !is Stroke) h = h * 31 + DualLook.of(item)
        h
    }

    /** Huella del fondo de la página [i] (lo que no es tinta) y de su sitio: si cambia, se reenvía. */
    fun pageKey(i: Int): Long {
        val state = note!!.state
        val page = state.document.pages.getOrNull(i) ?: return 0L
        var h = System.identityHashCode(page).toLong() * 31 + (state.pageRects.getOrNull(i)?.hashCode() ?: 0)
        h = h * 31 + state.rotationDeg
        return h * 31 + pageLook(i, page)
    }

    /** El fondo de [content] a [res] px por unidad: se prepara aquí y se pinta fuera de la UI. */
    fun background(content: Rect, res: Double): () -> Bitmap? =
        canvas?.dualBackground(content, res) ?: note!!.dualBackground(content, res)

    /** Un trazo del PC en el espacio compartido. En una nota va a la página bajo su primer punto. */
    fun addDualStroke(tool: String?, argb: Long?, width: Double?, points: List<DoubleArray>) {
        check(valid && editable)
        if (canvas != null) {
            canvas.addDualStroke(DualSync.remoteStroke(tool, argb, width, points))
            return
        }
        val state = note!!.state
        val first = points.first()
        val (index, _) = state.pagePointAt(Pt(first[0], first[1])) ?: return
        val page = state.document.pages[index]
        val local = points.map { p ->
            val q = state.toPageSpace(index, Pt(p[0], p[1]))
            val x = q.x.coerceIn(0.0, page.width)
            val y = q.y.coerceIn(0.0, page.height)
            if (p.size == 3) doubleArrayOf(x, y, p[2]) else doubleArrayOf(x, y)
        }
        note.addDualStroke(page, DualSync.remoteStroke(tool, argb, width, local))
    }

    /** Un texto del PC en el punto compartido (x, y): post-it en una pizarra, cuadro de texto en una nota. */
    fun addDualText(text: String, x: Double, y: Double) {
        check(valid && editable)
        if (canvas != null) canvas.addDualText(Pt(x, y), text)
        else onPage(x, y) { page, at -> note!!.addDualText(page, at, text) }
    }

    /** Una fórmula en LaTeX del PC, en el mismo sitio en que iría un texto. */
    fun addDualFormula(latex: String, x: Double, y: Double) {
        check(valid && editable)
        if (canvas != null) canvas.addDualFormula(Pt(x, y), latex)
        else onPage(x, y) { page, at -> note!!.addDualFormula(page, at, latex) }
    }

    /** Los números con que el PC conoce las fórmulas; los mismos en toda la sesión. */
    val formulas = DualFormulas()

    /** Las fórmulas a la vista que el PC puede corregir: las de una nota (en su texto o en un cuadro) y las de una pizarra. Sin las bloqueadas. */
    fun shownFormulas(): List<DualFormulas.Shown> {
        val out = ArrayList<DualFormulas.Shown>()
        if (canvas != null) {
            for (item in canvas.document.itemsIn(shown())) picture(item)?.let { out += DualFormulas.Shown(it, item.bounds()) }
            return out
        }
        val state = note!!.state
        for (i in pages()) {
            val page = state.document.pages.getOrNull(i) ?: continue
            fun add(known: DualFormulas.Known, at: Rect) { out += DualFormulas.Shown(known, state.fromPageSpaceRect(i, at)) }
            fun lines(flow: TextFlow, lines: List<PlacedLine>, dx: Double, dy: Double) {
                for (line in lines) {
                    // La maquetación puede ir un paso por detrás del texto; la siguiente mirada lo pone en su sitio.
                    val para = flow.paragraphs.getOrNull(line.paraIndex) ?: continue
                    val runs = DualFormulas.runs(para)
                    if (runs.isEmpty()) continue
                    val known = formulas.track(para, runs.map { it.second.text })
                    // También la que se ve como código por no poder componerse: es la que más falta hace corregir.
                    runs.forEachIndexed { k, (start, run) ->
                        if (start < line.startChar || start >= line.endChar) return@forEachIndexed
                        val left = line.caretX(start)
                        add(known[k], Rect(left + dx, line.top + dy, line.caretX(start + run.text.length) - left, line.height))
                    }
                }
            }
            lines(state.document.flow, note.flowLines(i), 0.0, 0.0)
            for (item in page.items) when (item) {
                is TextItem -> if (!item.locked) lines(item.flow, item.content.frame.pages.firstOrNull()?.lines.orEmpty(), item.pos.x, item.pos.y)
                is ImageItem -> picture(item)?.let { add(it, item.bounds()) }
                else -> Unit
            }
        }
        return out
    }

    /** La fórmula de la que [item] es la imagen; null si no lo es (el código también guarda su texto ahí) o está bloqueada. */
    private fun picture(item: CanvasItem): DualFormulas.Known? {
        val latex = (item as? ImageItem)?.takeIf { !it.locked }?.latex ?: return null
        return if (Paper.codeOf(latex) != null) null else formulas.track(item, listOf(latex)).single()
    }

    /** Para una fórmula que es una imagen, cómo hacer la nueva (fuera de la UI); null para las demás. */
    fun pictureFor(id: Long, latex: String): (() -> Pair<ImageData, Rect>?)? {
        val item = formulas.find(id)?.owner as? ImageItem ?: return null
        val dir = (if (canvas != null) canvas.imageDir else note!!.imageDir) ?: return { null }
        val image = item.image
        val part = item.part
        val rect = item.rect
        val angle = item.angle
        return { formulaPicture(latex, image, part, rect, angle, dir) }
    }

    /**
     * El cambio del PC para la fórmula [id], que él vio en la versión [base]. Aquí manda la tablet:
     * si algo no cuadra no se toca nada y se devuelve el motivo.
     */
    fun fixFormula(id: Long, base: Long, latex: String, picture: Pair<ImageData, Rect>?): DualFormulas.Refusal? {
        check(valid && editable)
        val gone = DualFormulas.Refusal(DualFormulas.GONE)
        val known = formulas.find(id) ?: return gone
        // Una ventana antigua aún los ofrece: «bloqueada» es el motivo que ya sabe explicar.
        if (DualFormulas.isNumber(known.latex)) return DualFormulas.Refusal(DualFormulas.LOCKED)
        val owner = known.owner
        if (owner is ImageItem) {
            val page = note?.state?.document?.pages?.firstOrNull { p -> p.items.any { it === owner } }
            if (page == null && canvas?.document?.holds(owner) != true) return gone
            if (owner.locked) return DualFormulas.Refusal(DualFormulas.LOCKED)
            formulas.track(owner, listOfNotNull(owner.latex))
            if (formulas.find(id) == null) return gone
            if (known.version != base) return DualFormulas.Refusal(DualFormulas.CHANGED, known)
            if (picture == null) return DualFormulas.Refusal(DualFormulas.INVALID)
            val edit = ReplaceImage(owner, owner.image to owner.rect, picture, latex)
            if (canvas != null) canvas.fixDualFormula(owner, edit) else note!!.fixDualFormula(edit)
            return null
        }
        val para = owner as Paragraph
        val home = note!!.dualHome(para) ?: return gone
        val runs = DualFormulas.runs(para)
        val k = formulas.track(para, runs.map { it.second.text }).indexOfFirst { it.id == id }
        if (k < 0) return gone
        if (home.box?.locked == true) return DualFormulas.Refusal(DualFormulas.LOCKED)
        if (note.typingIn(para)) return DualFormulas.Refusal(DualFormulas.TYPING)
        if (known.version != base) return DualFormulas.Refusal(DualFormulas.CHANGED, known)
        val (start, run) = runs[k]
        note.fixDualFormula(home, para, start, run, latex)
        return null
    }

    /** La página de la nota bajo el punto compartido (x, y) y ese punto en ella. */
    private fun onPage(x: Double, y: Double, put: (Page, Pt) -> Unit) {
        val state = note!!.state
        val (index, _) = state.pagePointAt(Pt(x, y)) ?: return
        val page = state.document.pages[index]
        val q = state.toPageSpace(index, Pt(x, y))
        put(page, Pt(q.x.coerceIn(0.0, page.width), q.y.coerceIn(0.0, page.height)))
    }
}
