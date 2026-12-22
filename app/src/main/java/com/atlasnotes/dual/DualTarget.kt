package com.atlasnotes.dual

import android.graphics.Bitmap
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.ui.Editor
import com.atlasnotes.ui.InfiniteEditor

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
            for (item in items) if (item !is Stroke) h = h * 31 + System.identityHashCode(item)
        }
        if (canvas != null) take(canvas.document.items)
        else for (i in pages()) note!!.state.document.pages.getOrNull(i)?.let { take(it.items) }
        return h
    }

    /** Las páginas de una nota, en el espacio compartido; vacío en una pizarra. */
    fun pageRects(): List<Rect> = note?.state?.pageRects?.toList() ?: emptyList()

    /** Huella del fondo de la página [i] (lo que no es tinta) y de su sitio: si cambia, se reenvía. */
    fun pageKey(i: Int): Long {
        val state = note!!.state
        val page = state.document.pages.getOrNull(i) ?: return 0L
        var h = System.identityHashCode(page).toLong() * 31 + (state.pageRects.getOrNull(i)?.hashCode() ?: 0)
        h = h * 31 + state.rotationDeg
        for (item in page.items) if (item !is Stroke) h = h * 31 + System.identityHashCode(item)
        return h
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
        if (canvas != null) {
            canvas.addDualText(Pt(x, y), text)
            return
        }
        val state = note!!.state
        val (index, _) = state.pagePointAt(Pt(x, y)) ?: return
        val page = state.document.pages[index]
        val q = state.toPageSpace(index, Pt(x, y))
        note.addDualText(page, Pt(q.x.coerceIn(0.0, page.width), q.y.coerceIn(0.0, page.height)), text)
    }
}
