package com.atlasnotes.dual

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import androidx.annotation.StringRes
import com.atlasnotes.R
import com.atlasnotes.core.model.Stroke
import org.json.JSONException
import org.json.JSONObject
import com.atlasnotes.core.geometry.Rect
import java.security.cert.CertificateException
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Una sesión por pizarra. Los cambios de documento y el historial solo se tocan en la UI. */
internal class DualSession(
    private val board: DualTarget,
    private val edit: Boolean,
    /** En la UI: activa o terminada, con el motivo legible si terminó por un fallo. */
    private val onState: (active: Boolean, failure: Int?) -> Unit,
) {
    fun checkTarget() {
        if (!board.valid || (edit && !board.editable)) close()
    }
    /** Motivo de cierre como texto localizable; nunca deriva de la clave ni de la excepción. */
    @StringRes @Volatile internal var failure: Int? = null
        private set
    private lateinit var channel: DualChannel
    private val main = Handler(Looper.getMainLooper())
    private var sync = DualSync()
    @Volatile private var closed = false
    private var accepted = 0L
    private var sentAccepted = -1L
    @Volatile private var touching = false
    private var wet: Stroke? = null
    /** La UI lo marca con cada cambio; el trabajador, cuando a la tinta le quedan ciclos por mandar. */
    @Volatile private var dirty = true

    // Lo que se ve en la tablet: el último rectángulo enviado y desde cuándo está quieto.
    private var sentView: Rect? = null
    private var lastView: Rect? = null
    private var viewAt = 0L
    private var scope = Long.MIN_VALUE

    // El fondo (PDF, imágenes, plantilla) va como imagen de lo que se ve, solo con la vista quieta.
    private var backdrop = Long.MIN_VALUE
    private var backdropAt = 0L
    /** Lo que se edita sin moverse de sitio se junta: escribir no reenvía la página en cada letra. */
    private val pace = DualPace(EDIT_PAUSE_MS, EDIT_MOST_MS)
    /** Zonas ya enviadas en esta conexión: dónde, a qué ancho de vista y con qué fondo. */
    private class Sent(val area: Rect, val shownW: Double, val backdrop: Long)
    private val sent = ArrayList<Sent>()
    /** Ya hubo un fondo en esta conexión: el siguiente espera a que la vista se quede quieta. */
    private var bgStarted = false
    private var bgId = 0L
    /** Hacia dónde se movió la vista por última vez, para preparar la pantalla siguiente. */
    private var panX = 0.0
    private var panY = 1.0
    private var prefetched: Rect? = null
    /** Nota con PDF: cada página va entera como su propia imagen; la huella de la que se envió, por índice. */
    private val pageSent = HashMap<Int, Long>()
    /** Páginas que se dijeron al PC por última vez (-1: ninguna aún). */
    private var sentPages = -1
    /** Las fórmulas que el PC puede corregir: hay que volver a mirarlas, cuándo se miraron y lo último que se le dijo. */
    private var formulasDue = true
    private var formulasAt = 0L
    private var sentFormulas: String? = null
    private var sentRefused: String? = null
    /** Píxeles de la ventana del PC, para pintar el fondo a su medida. */
    @Volatile private var window = intArrayOf(1600, 1000)
    @Volatile private var painting: Future<*>? = null
    /** Trozos de fondo listos: el pintor los añade en cuanto tiene cada imagen y el bucle los manda. */
    private val outgoing = ConcurrentLinkedDeque<String>()
    private val painter = Executors.newSingleThreadExecutor { task ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "AtlasNotes-DualBg").apply { isDaemon = true }
    }

    private enum class Stage { KEY, CONNECT, TLS, HELLO, RUNNING }

    /** El PC habla otra versión del protocolo. */
    private class VersionMismatch : Exception()

    fun touch(action: Int) {
        when (action) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                preview(null)
            }
        }
    }

    fun changed() {
        board.edited()
        dirty = true
    }
    fun preview(stroke: Stroke?) { wet = stroke; dirty = true }

    fun close() {
        if (closed) return
        closed = true
        finish()
    }

    /** En la UI: suelta la pizarra y avisa de que la sesión terminó. */
    private fun finish() {
        wet = null
        painter.shutdownNow()
        if (board.dual === this) board.dual = null
        // El trabajador cierra el canal y avisa al PC tras el último intercambio.
        onState(false, failure)
    }

    private fun <T> ui(block: () -> T): T {
        val task = FutureTask<T> {
            check(!closed && board.valid && (!edit || board.editable) && board.dual === this)
            block()
        }
        main.post(task)
        return try { task.get(5, TimeUnit.SECONDS) } finally { task.cancel(false) }
    }

    /** Lo que ha cambiado desde el último ciclo. En la UI: lee el documento y la vista. */
    private class Cycle(
        /** Compara la tinta con lo enviado; se llama fuera de la UI. */
        val ink: (() -> DualSync.Delta)?,
        val accepted: Long,
        val force: Boolean,
        val view: Rect?,
        val paint: (() -> Unit)?,
        /** Ni lápiz ni dedo en la pantalla y la vista quieta: el fondo puede enviarse en ráfaga. */
        val still: Boolean,
        val pdf: Boolean,
        val pages: Int,
        /** Las fórmulas a la vista y los cambios del PC que no se aplicaron, si hay algo nuevo que decir. */
        val formulas: List<String>,
    )

    private fun cycle(): Cycle {
        val now = android.os.SystemClock.uptimeMillis()
        val shown = board.shown()
        if (!near(shown, lastView)) {
            lastView?.let { last ->
                val dx = shown.centerX - last.centerX
                val dy = shown.centerY - last.centerY
                if (dx != 0.0 || dy != 0.0) {
                    // Solo el eje dominante: la siguiente pantalla es la de al lado, no una diagonal.
                    if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) { panX = kotlin.math.sign(dx); panY = 0.0 }
                    else { panX = 0.0; panY = kotlin.math.sign(dy) }
                }
            }
            lastView = shown
            viewAt = now
        }
        val pdf = board.hasPdf
        val pages = if (pdf) board.pageRects().size else 0
        val view = if (!near(shown, sentView) || pages != sentPages) shown.also { sentView = it; sentPages = pages } else null
        val now2 = board.scope()
        val moved = now2 != scope
        if (moved) {
            scope = now2
            dirty = true
        }
        if (dirty || view != null) formulasDue = true
        var ink: (() -> DualSync.Delta)? = null
        var force = false
        if (dirty || accepted != sentAccepted) {
            dirty = false
            val key = board.backdropKey()
            if (key != backdrop) {
                backdrop = key
                if (moved) backdropAt = now else pace.changed(now)
            }
            val strokes = board.strokes()
            val top = wet?.let(DualSync::Placed)
            ink = { sync.diffPlaced(strokes(), top).also { if (it.pending) dirty = true } }
            force = accepted != sentAccepted
            sentAccepted = accepted
        }
        val still = !touching && now - viewAt >= SETTLE_MS
        return Cycle(ink, accepted, force, view, backgroundJob(shown, now), still, pdf, pages, if (edit) formulas(now, still) else emptyList())
    }

    /** Con la vista quieta y unas pocas veces por segundo como mucho: solo sirven para pulsarlas. */
    private fun formulas(now: Long, still: Boolean): List<String> {
        val news = ArrayList<String>()
        if (formulasDue && still && now - formulasAt >= FORMULAS_MS) {
            formulasDue = false
            formulasAt = now
            DualFormulas.frame(board.shownFormulas()).takeIf { it != sentFormulas }?.let { news += it; sentFormulas = it }
        }
        board.formulas.refusedFrame()?.takeIf { it != sentRefused }?.let { news += it; sentRefused = it }
        return news
    }

    /**
     * El fondo que pintar ahora. Si ninguna zona ya enviada cubre la vista a un zoom parecido y con
     * el fondo actual, una vista previa a ¼ y después la nítida. Con la vista quieta más de un
     * segundo y nada que repintar, prepara una vez la pantalla siguiente en la dirección del último
     * desplazamiento.
     */
    private fun backgroundJob(shown: Rect, now: Long): (() -> Unit)? {
        if (painting != null || outgoing.isNotEmpty() || touching) return null
        if (shown.w <= 0.0 || shown.h <= 0.0) return null
        // El primero de la conexión sale sin esperar: es el que el PC está mirando en blanco.
        if (bgStarted && (now - viewAt < SETTLE_MS || now - backdropAt < SETTLE_MS || !pace.ready(now))) return null
        // Lo que ya se veía se queda en el PC hasta que llega nítido lo nuevo: sin pasar por la vista previa borrosa.
        val seen = sent.any { covers(it.area, shown) }
        sent.removeAll { it.backdrop != backdrop }
        fun covered(r: Rect) = sent.any { covers(it.area, r) && r.w >= it.shownW * 0.7 && r.w <= it.shownW * 1.4 }
        if (board.hasPdf) {
            // Una nota con PDF va por páginas enteras; la vista nítida solo cuando el zoom pide más.
            val rects = board.pageRects()
            pageJob(shown, rects)?.let { return it }
            val under = rects.firstOrNull { it.contains(shown.center) } ?: return null
            if (viewRes(shown) <= pageRes(under) * 1.25 || covered(shown)) return null
            return paintJob(shown, preview = false)
        }
        if (!covered(shown)) return paintJob(shown, preview = !seen)
        if (now - viewAt < PREFETCH_MS || prefetched === lastView) return null
        prefetched = lastView
        val next = shown.translate(panX * shown.w, panY * shown.h)
        return if (covered(next)) null else paintJob(next, preview = false)
    }

    /**
     * La siguiente página que enviar entera: la del centro de la vista y luego alternando hacia
     * fuera, abajo primero. Una página vuelve a salir si cambia lo que no es tinta o su sitio.
     */
    private fun pageJob(shown: Rect, rects: List<Rect>): (() -> Unit)? {
        if (rects.isEmpty()) return null
        val c = shown.center
        val middle = rects.indices.minBy { i ->
            val r = rects[i]
            kotlin.math.abs(r.centerX - c.x) + kotlin.math.abs(r.centerY - c.y)
        }
        for (d in 0 until rects.size) {
            for (i in intArrayOf(middle + d, middle - d)) {
                if (i !in rects.indices || (d == 0 && i != middle)) continue
                val key = board.pageKey(i)
                if (pageSent[i] != key) return paintPage(i, rects[i], key)
            }
        }
        return null
    }

    /** Resolución de una página entera: el ancho de la ventana del PC, con un tope de píxeles. */
    private fun pageRes(page: Rect): Double =
        minOf(window[0] / page.w, kotlin.math.sqrt(PAGE_PIXELS / (page.w * page.h)), MAX_RES)

    /** Resolución que pide la vista [shown] en la ventana del PC. */
    private fun viewRes(shown: Rect): Double = minOf(window[0] / shown.w, window[1] / shown.h, MAX_RES)

    private fun paintPage(index: Int, page: Rect, key: Long): (() -> Unit)? {
        val res = pageRes(page)
        if (!res.isFinite() || res <= 0.0) return null
        val draw = board.background(page, res)
        pageSent[index] = key
        bgStarted = true
        pace.painted()
        val id = ++bgId
        val box = "[${page.left},${page.top},${page.right},${page.bottom}]"
        return { encode(draw(), id, box, 0L, quick = false, page = index) }
    }

    /** Prepara en la UI el pintado de [shown] con su margen; el trabajo codifica y encola fuera de ella. */
    private fun paintJob(shown: Rect, preview: Boolean): (() -> Unit)? {
        val area = shown.outset(maxOf(shown.w, shown.h) * MARGIN)
        val win = window
        var res = minOf(win[0] / shown.w, win[1] / shown.h, MAX_RES)
        res = minOf(res, MAX_SIDE / area.w, MAX_SIDE / area.h, kotlin.math.sqrt(MAX_PIXELS / (area.w * area.h)))
        if (!res.isFinite() || res <= 0.0) return null
        val quick = if (preview) board.background(area, res / PREVIEW_SCALE) else null
        val sharp = board.background(area, res)
        val generation = backdrop
        bgStarted = true
        pace.painted()
        sent.add(Sent(area, shown.w, generation))
        if (sent.size > MAX_SENT) sent.removeAt(0)
        val quickId = if (quick != null) ++bgId else 0L
        val sharpId = ++bgId
        val box = "[${area.left},${area.top},${area.right},${area.bottom}]"
        return {
            if (quick != null) encode(quick(), quickId, box, generation, quick = true)
            encode(sharp(), sharpId, box, generation, quick = false)
        }
    }

    /** En el pintor: comprime [bitmap] y pone sus trozos en la cola de salida. */
    private fun encode(bitmap: android.graphics.Bitmap?, id: Long, box: String, generation: Long, quick: Boolean, page: Int? = null) {
        if (bitmap == null) return
        // WebP con pérdida pesa bastante menos que JPEG con la misma nitidez; Android 11 en adelante.
        // Las páginas enteras van en JPEG: WebP tardaba ~190 ms por página en comprimir y JPEG unas pocas decenas.
        val webp = page == null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            if (webp) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, if (quick) 45 else 80, out)
            } else {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, if (quick) 60 else JPEG_QUALITY, out)
            }
            out.toByteArray()
        }
        bitmap.recycle()
        val data = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        val parts = (data.length + CHUNK - 1) / CHUNK
        val type = if (webp) "webp" else "jpeg"
        // La generación viaja sin signo: el daemon la lee como u64.
        val g = java.lang.Long.toUnsignedString(generation)
        for (i in 0 until parts) {
            outgoing.add(
                """{"v":2,"bg":{"id":$id,"i":$i,"n":$parts,"rect":$box,"t":"$type","g":$g${if (page != null) ",\"p\":$page" else ""},"d":"""" +
                    data.substring(i * CHUNK, minOf(data.length, (i + 1) * CHUNK)) + "\"}}"
            )
        }
    }

    private fun near(a: Rect, b: Rect?): Boolean {
        if (b == null) return false
        val tolerance = maxOf(a.w, a.h) * 0.002
        return kotlin.math.abs(a.left - b.left) <= tolerance && kotlin.math.abs(a.top - b.top) <= tolerance &&
            kotlin.math.abs(a.right - b.right) <= tolerance && kotlin.math.abs(a.bottom - b.bottom) <= tolerance
    }

    private fun covers(outer: Rect, inner: Rect) = inner.left >= outer.left && inner.top >= outer.top &&
        inner.right <= outer.right && inner.bottom <= outer.bottom

    private fun version(message: JSONObject) {
        if (message.getInt("v") != 2) throw VersionMismatch()
    }

    /** Aplica la operación del PC de una respuesta, si la trae. */
    private fun handle(answer: String) {
        val response = JSONObject(answer)
        version(response)
        // «Desconectar» en el PC: cierre normal, sin «Reconectando…» ni error.
        if (response.optBoolean("close")) {
            if (!closed) {
                closed = true
                main.post { finish() }
            }
            return
        }
        response.optJSONArray("win")?.let { win ->
            val w = win.optInt(0)
            val h = win.optInt(1)
            if (w in 64..8192 && h in 64..8192) window = intArrayOf(w, h)
        }
        val op = response.getJSONObject("op")
        if (!op.has("id")) return
        require(edit)
        val id = op.getLong("id")
        val add: () -> Unit = if (op.has("formula")) fixOp(op, id) else if (op.has("text")) {
            val at = op.getJSONArray("at")
            require(at.length() == 2)
            val x = at.getDouble(0)
            val y = at.getDouble(1)
            val text = DualSync.remoteText(op.getString("text"), x, y)
            val math = op.optBoolean("math")
            fun addText() = if (math) board.addDualFormula(text.replace('\n', ' '), x, y) else board.addDualText(text, x, y)
            ::addText
        } else strokeOp(op)
        while (!closed && !ui {
            when {
                id <= accepted -> true
                touching -> false
                else -> {
                    require(id == accepted + 1)
                    add()
                    accepted = id
                    true
                }
            }
        }) Thread.sleep(16)
    }

    /** Una fórmula corregida en el PC. Aplicada o no, queda aceptada; si no, el PC recibe el motivo antes que el acuse. */
    private fun fixOp(op: JSONObject, id: Long): () -> Unit {
        val formula = op.getLong("formula")
        val base = op.getLong("base")
        val latex = DualSync.remoteText(op.getString("text"), 0.0, 0.0).replace('\n', ' ')
        val picture = ui { board.pictureFor(formula, latex) }?.invoke()
        return { board.fixFormula(formula, base, latex, picture)?.let { board.formulas.refuse(id, it) } }
    }

    /** Un trazo del PC, comprobado aquí, fuera de la UI; lo devuelve listo para añadir en ella. */
    private fun strokeOp(op: JSONObject): () -> Unit {
        val line = op.getJSONArray("points")
        require(line.length() in 2..1024)
        val points = List(line.length()) { i ->
            val point = line.getJSONArray(i)
            DoubleArray(point.length()) { point.getDouble(it) }
        }
        val tool = if (op.isNull("tool")) null else op.getString("tool")
        val argb = if (op.isNull("argb")) null else op.getLong("argb")
        val width = if (op.isNull("width")) null else op.getDouble("width")
        // Comprobado aquí, fuera de la UI: un trazo inválido cierra la sesión como fallo de protocolo.
        DualSync.remoteStroke(tool, argb, width, points)
        return { board.addDualStroke(tool, argb, width, points) }
    }

    fun start(manualKey: String? = null) {
        check(board.dual == null && board.valid && (!edit || board.editable))
        board.dual = this
        thread(name = "AtlasNotes-Dual", isDaemon = true) {
            var stage = Stage.CONNECT
            try {
                val credentials = manualKey ?: checkNotNull(
                    DualUsb.request(board.view.context, true) { closed }
                )
                stage = Stage.KEY
                require(Regex("[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{32}").matches(credentials))
                var deadline = 0L
                while (!closed) {
                    channel = DualChannel()
                    try {
                        stage = Stage.CONNECT
                        channel.open()
                        stage = Stage.TLS
                        channel.connect(credentials.substringBefore('.'))
                        if (closed) break
                        stage = Stage.HELLO
                        val hello = channel.exchange(JSONObject().put("v", 2)
                            .put("pair", credentials.substringAfter('.')).toString())
                        version(JSONObject(hello))
                        stage = Stage.RUNNING
                        ui {
                            sync = DualSync()
                            dirty = true
                            sentAccepted = -1L
                            sentView = null
                            sent.clear()
                            pageSent.clear()
                            sentPages = -1
                            formulasDue = true
                            sentFormulas = null
                            sentRefused = null
                            bgStarted = false
                            prefetched = null
                            outgoing.clear()
                            onState(true, null)
                        }
                        handle(hello)
                        while (!closed) {
                            val cycle = ui { cycle() }
                            cycle.paint?.let { job -> painting = painter.submit(job) }
                            painting?.takeIf { it.isDone }?.let { done ->
                                painting = null
                                runCatching { done.get() }
                            }
                            val frames = ArrayList(cycle.formulas)
                            cycle.ink?.let { frames.addAll(DualSync.frames(it(), edit, cycle.accepted, cycle.force)) }
                            cycle.view?.let { v -> frames.add("""{"v":2,"view":[${v.left},${v.top},${v.right},${v.bottom}],"pdf":${cycle.pdf},"pages":${cycle.pages},"doc":"${board.kind}","math":true}""") }
                            // El fondo, a trozos: dos por ciclo para que la tinta no espere; en ráfaga si no hay tinta.
                            // Con el lápiz o el dedo encima, o la vista moviéndose, el fondo espera: sin tirones.
                            val burst = if (!cycle.still) 0 else if (frames.isEmpty()) BURST else 2
                            repeat(burst) { outgoing.pollFirst()?.let(frames::add) }
                            if (frames.isEmpty()) frames.add("{}")
                            for (frame in frames) {
                                if (closed) break
                                handle(channel.exchange(frame))
                                deadline = 0L
                            }
                            if (outgoing.isEmpty()) Thread.sleep(32)
                        }
                    } catch (error: Exception) {
                        if (closed) break
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (manualKey != null || (stage != Stage.RUNNING && deadline == 0L) ||
                            error is VersionMismatch || error is JSONException ||
                            error is IllegalArgumentException || causedBy<CertificateException>(error)
                        ) throw error
                        if (deadline == 0L) {
                            deadline = now + 30_000L
                            ui { onState(true, R.string.dual_retry) }
                        }
                        if (now >= deadline) {
                            stage = Stage.RUNNING
                            throw error
                        }
                        Thread.sleep(450)
                    } finally {
                        if (closed && stage == Stage.RUNNING) {
                            runCatching { channel.sendFrame("""{"v":2,"close":true}""") }
                        }
                        runCatching { channel.close() }
                    }
                }
            } catch (problem: Exception) {
                // Ni credenciales ni contenido en logs. La pizarra sigue funcionando localmente.
                if (!closed) failure = explain(stage, problem)
            } finally {
                main.post { close() }
            }
        }
    }

    private companion object {
        /** Tiempo con la vista quieta antes de pintar el fondo. */
        const val SETTLE_MS = 250L
        /** Sin editar este rato se repinta el fondo; si no se para, al cabo de este otro. */
        const val EDIT_PAUSE_MS = 600L
        const val EDIT_MOST_MS = 3000L
        /** Fondo de más alrededor de lo que se ve, para que mover un poco no obligue a repintar. */
        const val MARGIN = 0.15
        const val MAX_RES = 4.0
        const val MAX_SIDE = 3072.0
        const val MAX_PIXELS = 4_000_000.0
        const val JPEG_QUALITY = 82
        /** La vista previa va a ¼ de resolución: 1/16 de los píxeles. */
        const val PREVIEW_SCALE = 4.0
        /** Zonas enviadas que se recuerdan, como las que guarda el daemon. */
        const val MAX_SENT = 16
        /** Vista quieta antes de preparar la pantalla siguiente. */
        const val PREFETCH_MS = 1000L
        /** Entre una mirada a las fórmulas y la siguiente. */
        const val FORMULAS_MS = 200L
        /** Trozos por ciclo cuando no hay tinta que mandar. */
        const val BURST = 12
        /** Píxeles por página entera enviada. */
        const val PAGE_PIXELS = 2_500_000.0
        /** Base64 por mensaje: cabe de sobra en los 64 KiB del canal. */
        const val CHUNK = 48_000
    }

    @StringRes
    private fun explain(stage: Stage, problem: Exception): Int = when {
        problem is VersionMismatch -> R.string.dual_error_version
        stage == Stage.KEY -> R.string.dual_error_key
        stage == Stage.CONNECT -> R.string.dual_error_connect
        stage == Stage.TLS -> if (causedBy<CertificateException>(problem)) R.string.dual_error_trust
            else R.string.dual_error_connect
        stage == Stage.HELLO -> R.string.dual_error_rejected
        problem is JSONException || problem is IllegalArgumentException -> R.string.dual_error_protocol
        else -> R.string.dual_error_lost
    }

    private inline fun <reified T : Throwable> causedBy(problem: Throwable): Boolean {
        var cause: Throwable? = problem
        while (cause != null) {
            if (cause is T) return true
            cause = cause.cause.takeIf { it !== cause }
        }
        return false
    }
}
