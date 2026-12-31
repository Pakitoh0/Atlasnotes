package com.atlasnotes.dual

import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import org.json.JSONArray
import org.json.JSONObject
import java.util.IdentityHashMap

/**
 * Las fórmulas del documento con el número y la versión con que las conoce el PC. El PC manda su
 * cambio sobre la versión que vio; si ya no es esa, aquí no se toca nada y se le dice por qué.
 * Vive lo que la sesión, así que un corte del cable no cambia los números. Solo en la UI.
 */
internal class DualFormulas {
    class Known(val id: Long, val owner: Any, var latex: String) {
        var version = 1L
    }

    /** Una fórmula a la vista: [rect] en el espacio compartido. */
    class Shown(val known: Known, val rect: Rect)

    /** Por qué no se aplicó un cambio. Con [CHANGED] van la versión y el LaTeX que hay ahora. */
    class Refusal(val reason: String, val now: Known? = null)

    private val byOwner = IdentityHashMap<Any, List<Known>>()
    private val byId = HashMap<Long, Known>()
    private var lastId = 0L

    /** Los últimos cambios no aplicados, ya en JSON; el PC los recibe todos al volver de un corte. */
    private val refused = ArrayDeque<JSONArray>()

    /**
     * Las fórmulas de [owner] (un párrafo o una imagen) son ahora [latex], en orden. Las del
     * principio y del final que siguen igual conservan su número aunque entre ellas entre o salga
     * alguna; las demás, si son las mismas en cantidad, son esas cambiadas.
     */
    fun track(owner: Any, latex: List<String>): List<Known> {
        val old = byOwner[owner].orEmpty()
        if (old.size == latex.size && old.indices.all { old[it].latex == latex[it] }) return old
        val most = minOf(old.size, latex.size)
        var head = 0
        while (head < most && old[head].latex == latex[head]) head++
        var tail = 0
        while (tail < most - head && old[old.size - 1 - tail].latex == latex[latex.size - 1 - tail]) tail++
        val same = old.size == latex.size
        val next = latex.mapIndexed { i, text ->
            when {
                i < head || same -> old[i]
                i >= latex.size - tail -> old[old.size - latex.size + i]
                else -> Known(++lastId, owner, text).also { byId[it.id] = it }
            }.also { if (it.latex != text) { it.latex = text; it.version++ } }
        }
        if (!same) for (i in head until old.size - tail) byId.remove(old[i].id)
        byOwner[owner] = next
        return next
    }

    fun find(id: Long): Known? = byId[id]

    fun refuse(op: Long, why: Refusal) {
        val entry = JSONArray().put(op).put(why.reason)
        why.now?.let { entry.put(it.version).put(it.latex) }
        refused.addLast(entry)
        while (refused.size > MAX_REFUSED) refused.removeFirst()
    }

    fun refusedFrame(): String? =
        if (refused.isEmpty()) null else JSONObject().put("v", 2).put("refused", JSONArray(refused.toList())).toString()

    companion object {
        const val GONE = "gone"
        const val CHANGED = "changed"
        const val LOCKED = "locked"
        const val TYPING = "typing"
        const val INVALID = "invalid"
        private const val MAX_REFUSED = 8
        private const val MAX_SHOWN = 400
        private const val MAX_TEXT = 2000

        private val NUMBER = Regex("\\s*(\\\\(label|ref|eqref)\\{[^{}]*\\}\\s*)+")

        /** Un número automático («Teorema 1», «(1)») y nada más: lo pone la nota, no se corrige desde el PC. */
        fun isNumber(latex: String) = NUMBER.matches(latex)

        /** Dónde empieza cada fórmula de [para] y su tramo, en orden. */
        fun runs(para: Paragraph): List<Pair<Int, Run>> {
            var at = 0
            return para.runs.mapNotNull { run -> (at to run).takeIf { run.style.math }.also { at += run.text.length } }
        }

        /** La lista para el PC; las que no caben en un mensaje no se ofrecen. */
        fun frame(shown: List<Shown>): String {
            val out = StringBuilder("{\"v\":2,\"formulas\":[")
            var bytes = out.length + 2
            var count = 0
            for (s in shown) {
                val r = s.rect
                if (count == MAX_SHOWN) break
                if (s.known.latex.isBlank() || isNumber(s.known.latex) || s.known.latex.length > MAX_TEXT || r.w <= 0.0 || r.h <= 0.0) continue
                val text = JSONArray(listOf<Any>(s.known.id, s.known.version, r.left, r.top, r.right, r.bottom, s.known.latex)).toString()
                val size = text.toByteArray().size + 1
                if (bytes + size > DualSync.FRAME_LIMIT) continue
                if (count++ > 0) out.append(',')
                out.append(text)
                bytes += size
            }
            return out.append("]}").toString()
        }
    }
}
