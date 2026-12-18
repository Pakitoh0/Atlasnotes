package com.atlasnotes.core.infinite

import com.atlasnotes.core.model.EraserSweep
import com.atlasnotes.core.model.Stroke
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger

/** Cada tarea lee trazos distintos y solo construye fragmentos privados. La publicación,
 * el índice y el historial siguen en el hilo del editor, en orden de documento. */
internal object DenseErase {
    private val workers = Executors.newFixedThreadPool(2) { task ->
        Thread(task, "AtlasErase").apply { isDaemon = true }
    }

    fun cut(
        strokes: List<Stroke>,
        sweep: EraserSweep,
        prepared: (Stroke, MeshedItem) -> Unit,
        apply: (Stroke, List<Stroke>) -> Unit,
    ) {
        val cuts = arrayOfNulls<List<Stroke>>(strokes.size)
        val next = AtomicInteger()
        fun work(local: EraserSweep): List<Pair<Stroke, MeshedItem>> {
            val meshes = ArrayList<Pair<Stroke, MeshedItem>>()
            while (true) {
                val start = next.getAndAdd(8)
                if (start >= strokes.size) return meshes
                for (i in start until minOf(start + 8, strokes.size)) {
                    val pieces = strokes[i].erasedBy(local, true) ?: continue
                    cuts[i] = pieces
                    for (piece in pieces) ItemMesher.mesh(piece)?.let { meshes.add(piece to it) }
                }
            }
        }

        // El editor consume también bloques. Si un trabajador aún no arrancó, el editor
        // puede completar su tarea sin esperar a que el sistema le dé un turno.
        val jobs = List(2) {
            FutureTask { work(EraserSweep(sweep.points, sweep.radius)) }.also(workers::execute)
        }
        val own = work(sweep)
        for (job in jobs) job.run()
        for (job in jobs) for ((stroke, mesh) in job.get()) prepared(stroke, mesh)
        for ((stroke, mesh) in own) prepared(stroke, mesh)
        for (i in strokes.indices) cuts[i]?.let { apply(strokes[i], it) }
    }
}
