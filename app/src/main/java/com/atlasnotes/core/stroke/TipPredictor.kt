package com.atlasnotes.core.stroke

import com.atlasnotes.core.geometry.Pt
import kotlin.math.hypot

/**
 * Predicción de la punta: dónde estará el lápiz dentro de [leadMs], para dibujar el trazo húmedo
 * hasta ahí y que se sienta pegado a la punta.
 *
 * Toma las últimas muestras del lápiz en píxeles de pantalla, estima la velocidad por mínimos
 * cuadrados sobre una ventana corta y la proyecta hacia delante. Es prudente a propósito: no
 * predice con el lápiz casi quieto, ni cuando acaba de dar la vuelta, recorta la predicción si el
 * trazo está frenando y nunca la deja pasar de [maxPx]. Lo predicho solo se pinta como punta
 * provisional: nunca se guarda en el trazo.
 */
class TipPredictor(
    val leadMs: Double = LEAD_MS,
    val maxPx: Double = MAX_PX,
) {

    private val xs = DoubleArray(CAPACITY)
    private val ys = DoubleArray(CAPACITY)
    private val ts = DoubleArray(CAPACITY)
    private var count = 0
    private var head = 0 // índice de la siguiente escritura

    fun reset() {
        count = 0
        head = 0
    }

    /** Una muestra del lápiz en píxeles de pantalla, con su hora en ms. */
    fun add(x: Double, y: Double, tMs: Double) {
        if (count > 0) {
            val last = (head - 1 + CAPACITY) % CAPACITY
            // Misma hora: la muestra nueva sustituye a la anterior en lugar de dividir por cero.
            if (tMs <= ts[last]) {
                xs[last] = x
                ys[last] = y
                return
            }
        }
        xs[head] = x
        ys[head] = y
        ts[head] = tMs
        head = (head + 1) % CAPACITY
        if (count < CAPACITY) count++
    }

    /** La última muestra recibida, en píxeles de pantalla. */
    fun lastPoint(): Pt? {
        if (count == 0) return null
        val i = (head - 1 + CAPACITY) % CAPACITY
        return Pt(xs[i], ys[i])
    }

    /** Desplazamiento predicho desde la última muestra, en píxeles de pantalla, o null si no conviene predecir. */
    fun predict(): Pt? {
        if (count < MIN_POINTS) return null
        val newest = (head - 1 + CAPACITY) % CAPACITY
        val tNow = ts[newest]
        // Solo las muestras recientes: una ventana larga arrastra la dirección de hace una curva.
        var n = 0
        var sumT = 0.0
        var sumX = 0.0
        var sumY = 0.0
        for (k in 0 until count) {
            val i = (newest - k + CAPACITY) % CAPACITY
            if (tNow - ts[i] > WINDOW_MS) break
            n++
            sumT += ts[i]
            sumX += xs[i]
            sumY += ys[i]
        }
        if (n < MIN_POINTS) return null
        val oldest = (newest - (n - 1) + CAPACITY) % CAPACITY
        if (tNow - ts[oldest] < MIN_SPAN_MS) return null
        val mt = sumT / n
        val mx = sumX / n
        val my = sumY / n
        var stt = 0.0
        var stx = 0.0
        var sty = 0.0
        for (k in 0 until n) {
            val i = (newest - k + CAPACITY) % CAPACITY
            val dt = ts[i] - mt
            stt += dt * dt
            stx += dt * (xs[i] - mx)
            sty += dt * (ys[i] - my)
        }
        if (stt <= 0.0) return null
        val vx = stx / stt // px/ms
        val vy = sty / stt
        val speed = hypot(vx, vy)
        if (speed < MIN_SPEED) return null
        // El último tramo tiene que ir hacia donde apunta la media: si no, el lápiz está girando.
        val prev = (newest - 1 + CAPACITY) % CAPACITY
        val dtLast = ts[newest] - ts[prev]
        if (dtLast <= 0.0) return null
        val lx = (xs[newest] - xs[prev]) / dtLast
        val ly = (ys[newest] - ys[prev]) / dtLast
        val lastSpeed = hypot(lx, ly)
        if (lx * vx + ly * vy <= 0.0) return null
        // Frenando: el último tramo va más lento que la media, así que se adelanta menos.
        val brake = (lastSpeed / speed).coerceIn(0.0, 1.0)
        var dx = vx * leadMs * brake
        var dy = vy * leadMs * brake
        val len = hypot(dx, dy)
        if (len < MIN_PX) return null
        if (len > maxPx) {
            dx *= maxPx / len
            dy *= maxPx / len
        }
        return Pt(dx, dy)
    }

    companion object {
        /** Cuánto se adelanta la punta, ms. */
        const val LEAD_MS = 12.0

        /** Lo más que puede adelantarse, en píxeles de pantalla. */
        const val MAX_PX = 40.0

        /** Por debajo de esto no se dibuja nada predicho, en píxeles de pantalla. */
        const val MIN_PX = 0.5

        /** Velocidad mínima para predecir, en px/ms (unos 150 px/s). */
        const val MIN_SPEED = 0.15

        /** Ventana de muestras que cuentan para la velocidad, ms. */
        const val WINDOW_MS = 30.0

        /** Tiempo mínimo que tienen que cubrir esas muestras, ms. */
        const val MIN_SPAN_MS = 4.0

        /** Tras este tiempo sin muestras nuevas, la punta predicha se retira, ms. */
        const val SETTLE_MS = 24L

        private const val MIN_POINTS = 3
        private const val CAPACITY = 16
    }
}
