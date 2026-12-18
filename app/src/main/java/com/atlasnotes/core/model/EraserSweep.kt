package com.atlasnotes.core.model

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Recorrido de la goma en un evento. Cada tramo barre un rectángulo y dos extremos
 * redondos. Los intervalos se expresan sobre el segmento de tinta, de 0 a 1.
 * Se reutiliza el espacio de trabajo para todos los segmentos de todos los trazos.
 */
internal class EraserSweep(path: List<Pt>, val radius: Double) {
    // Solo se omiten centros intermedios que ya cubre la misma cápsula recta.
    // Una vuelta atrás o un cambio de dirección conserva su extremo.
    val points = if (path.size < 3) path else buildList<Pt> {
        for (c in path) {
            val b = lastOrNull()
            if (b == c) continue
            if (b != null && size >= 2) {
                val a = get(size - 2)
                if ((a.x == b.x && b.x == c.x && b.y in minOf(a.y, c.y)..maxOf(a.y, c.y)) ||
                    (a.y == b.y && b.y == c.y && b.x in minOf(a.x, c.x)..maxOf(a.x, c.x))) {
                    removeAt(lastIndex)
                }
            }
            add(c)
        }
    }
    val bounds = Rect.bounding(points).outset(radius)
    private class Leg(val a: Pt, b: Pt) {
        val length = a.distanceTo(b)
        val ux = (b.x - a.x) / length
        val uy = (b.y - a.y) / length
    }

    private val legs = points.zipWithNext().filter { it.first != it.second }.map { Leg(it.first, it.second) }
    private val intervals = DoubleArray(points.size * 4)
    var count = 0
        private set
    fun start(i: Int) = intervals[2 * i]
    fun end(i: Int) = intervals[2 * i + 1]

    // Insertar en orden y unir solapamientos, incluso si la goma vuelve sobre sí misma.
    private fun add(left: Double, right: Double) {
        var lo = maxOf(0.0, left)
        var hi = minOf(1.0, right)
        if (hi <= lo) return
        var i = 0
        while (i < count && end(i) < lo) i++
        var j = i
        while (j < count && start(j) <= hi) {
            lo = minOf(lo, start(j))
            hi = maxOf(hi, end(j))
            j++
        }
        if (j < count && j != i + 1) intervals.copyInto(intervals, 2 * (i + 1), 2 * j, 2 * count)
        count += 1 - (j - i)
        intervals[2 * i] = lo
        intervals[2 * i + 1] = hi
    }

    fun intersect(x: Double, y: Double, bx: Double, by: Double): Boolean {
        count = 0
        if (maxOf(x, bx) < bounds.left || minOf(x, bx) > bounds.right ||
            maxOf(y, by) < bounds.top || minOf(y, by) > bounds.bottom) return false
        val dx = bx - x
        val dy = by - y
        val length = hypot(dx, dy)
        val r2 = radius * radius
        for (p in points) {
            val px = p.x - x
            val py = p.y - y
            if (length == 0.0) {
                if (px * px + py * py <= r2) add(0.0, 1.0)
                continue
            }
            val across = (px * dy - py * dx) / length
            if (across * across >= r2) continue
            val half = sqrt(r2 - across * across)
            val along = (px * dx + py * dy) / length
            add((along - half) / length, (along + half) / length)
        }
        for (leg in legs) {
            val px = x - leg.a.x
            val py = y - leg.a.y
            val along = px * leg.ux + py * leg.uy
            val across = px * leg.uy - py * leg.ux
            val da = dx * leg.ux + dy * leg.uy
            val db = dx * leg.uy - dy * leg.ux
            var lo = 0.0
            var hi = 1.0
            if (da == 0.0) {
                if (along < 0.0 || along > leg.length) continue
            } else {
                val t0 = -along / da
                val t1 = (leg.length - along) / da
                lo = maxOf(lo, minOf(t0, t1))
                hi = minOf(hi, maxOf(t0, t1))
            }
            if (hi <= lo) continue
            if (db == 0.0) {
                if (kotlin.math.abs(across) >= radius) continue
            } else {
                val t0 = (-radius - across) / db
                val t1 = (radius - across) / db
                lo = maxOf(lo, minOf(t0, t1))
                hi = minOf(hi, maxOf(t0, t1))
            }
            add(lo, hi)
        }
        return count != 0
    }
}
