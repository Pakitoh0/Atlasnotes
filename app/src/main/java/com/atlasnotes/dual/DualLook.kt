package com.atlasnotes.dual

import com.atlasnotes.core.model.AudioItem
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ConnectorItem
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.model.TapeItem
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.text.FlowFrame

/**
 * Huellas de lo que el fondo del PC enseña. Los elementos se editan en el sitio, sin cambiar de
 * objeto, así que cada huella mira también dónde está y cómo se ve; la tinta va aparte.
 */
internal object DualLook {
    private inline fun mix(h: Long, v: Int) = h * 31 + v

    /** Lo que se pinta de [item]. Los trozos inmutables (imagen, trazado, texto maquetado) valen por su identidad. */
    fun of(item: CanvasItem): Long {
        var h = System.identityHashCode(item).toLong()
        fun add(vararg parts: Any?) { for (p in parts) h = mix(h, p.hashCode()) }
        fun same(part: Any?) { h = mix(h, System.identityHashCode(part)) }
        when (item) {
            is Stroke -> Unit
            is TextItem -> { same(item.content); add(item.pos, item.box) }
            is ImageItem -> { same(item.image); add(item.rect, item.orientation, item.angle, item.flip, item.part) }
            is ShapeItem -> {
                same(item.path); same(item.label)
                add(
                    item.shape, item.start, item.end, item.strokeRgba, item.strokeWidth, item.fillRgba, item.neon, item.neonStrength, item.dashed,
                    item.dashLength, item.dashGap, item.rotation, item.adj.contentHashCode(), item.n, item.headStart, item.headEnd, item.flip, item.labelHidden, item.labelAt,
                )
            }
            is ConnectorItem -> {
                same(item.elbow); same(item.label)
                add(
                    item.routing, item.start.at, item.end.at, item.waypoints, item.strokeRgba, item.strokeWidth, item.headStart, item.headEnd,
                    item.dashed, item.dashLength, item.dashGap, item.neon, item.neonStrength, item.labelHidden, item.labelAt,
                )
            }
            is TapeItem -> add(item.shape, item.rgba, item.pattern, item.peeled)
            is AudioItem -> add(item.rect, item.name)
            else -> add(item.paintBounds())
        }
        return h
    }

    /** Lo que se pinta del texto de la nota en la página [index]; 0 sin texto en ella. */
    fun of(frame: FlowFrame, index: Int): Long {
        val page = frame.pages.getOrNull(index) ?: return 0L
        if (page.lines.isEmpty() && page.breaks.isEmpty()) return 0L
        // La maquetación dice dónde va cada cosa; falta qué letras son y de qué color.
        var h = frame.textSignature(index)
        fun add(v: Any?) { h = mix(h, v.hashCode()) }
        add(frame.defaultColor)
        add(frame.codeBg)
        for (line in page.lines) {
            for (seg in line.segs) { add(seg.text); add(seg.style); add(seg.font); add(seg.pending) }
            for (deco in line.decos) add(deco.style)
            line.marker?.let { add(it.kind); add(it.checked); add(it.text) }
            add(line.done)
        }
        for (t in page.tables) { add(t.lineColor); add(t.lineWidth); add(t.borders); add(t.headerFill); add(t.bandFill) }
        return h
    }
}

/**
 * Junta los cambios seguidos del fondo, como los de quien escribe: deja repintar tras [pause] sin
 * ninguno, o al cabo de [most] aunque sigan llegando, para que el PC no se quede atrás.
 */
internal class DualPace(private val pause: Long, private val most: Long) {
    private var first = 0L
    private var last = 0L
    private var waiting = false

    fun changed(now: Long) {
        if (!waiting) first = now
        waiting = true
        last = now
    }

    fun ready(now: Long) = !waiting || now - last >= pause || now - first >= most

    /** Lo pendiente ya va en el repintado que empieza. */
    fun painted() { waiting = false }
}
