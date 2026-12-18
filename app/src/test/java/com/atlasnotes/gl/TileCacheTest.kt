package com.atlasnotes.gl

import com.atlasnotes.core.geometry.Affine
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.infinite.InkPass
import com.atlasnotes.core.infinite.MeshData
import com.atlasnotes.core.infinite.MeshPart
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.GeometrySnapshot
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.pal.Renderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TileCacheTest {

    @Test fun invalidateMarksOnlyTheTilesTheChangeReaches() {
        val cache = TileCache()
        val span = TileCache.SIZE.toDouble() // escala 1: una tesela = SIZE unidades
        val a = cache.obtain(1.0, 0, 0).also { it.dirty = false }
        val b = cache.obtain(1.0, 1, 0).also { it.dirty = false }
        val far = cache.obtain(1.0, 5, 5).also { it.dirty = false }
        cache.invalidate(Rect(span - 10, 10.0, 5.0, 5.0))
        assertTrue(a.dirty)
        assertFalse(b.dirty)
        assertFalse(far.dirty)
        // El margen del antialias alcanza la vecina cuando el cambio roza el borde.
        cache.invalidate(Rect(span - 1, 10.0, 0.5, 0.5))
        assertTrue(b.dirty)
        assertEquals(listOf(a, b), cache.touching(Rect(span - 1, 10.0, 0.5, 0.5)))
    }

    @Test fun aSmallChangeOnAPaintedTileIsRepaintedOnlyWhereItLanded() {
        val cache = TileCache()
        val span = TileCache.SIZE.toDouble()
        val tile = cache.obtain(1.0, 0, 0).also {
            it.dirty = false
            it.texture = 1 // ya pintada
        }
        cache.invalidate(Rect(10.0, 20.0, 5.0, 5.0))
        assertFalse(tile.dirty)
        val pad = TileCache.PAD_PX
        assertEquals(Rect(10.0 - pad, 20.0 - pad, 5.0 + 2 * pad, 5.0 + 2 * pad), tile.damage)
        // En píxeles del búfer, con la primera fila abajo y un píxel de margen.
        val px = cache.damagePixels(tile)!!
        assertEquals(6, px[0])
        assertEquals(TileCache.SIZE - 29, px[1])
        assertEquals(13, px[2])
        assertEquals(13, px[3])
        // Un segundo cambio se junta con el primero.
        cache.invalidate(Rect(40.0, 20.0, 5.0, 5.0))
        assertEquals(40.0 + 5.0 + pad, tile.damage!!.right, 1e-9)
        // Si el trozo pasa de media tesela, se repinta entera.
        cache.invalidate(Rect(0.0, 0.0, span * 0.9, span * 0.9))
        assertTrue(tile.dirty)
        assertEquals(null, tile.damage)
    }

    @Test fun invalidateAllForgetsThePartialPatch() {
        val cache = TileCache()
        val tile = cache.obtain(1.0, 0, 0).also {
            it.dirty = false
            it.texture = 1
        }
        cache.invalidate(Rect(10.0, 10.0, 1.0, 1.0))
        cache.invalidateAll()
        assertTrue(tile.dirty)
        assertEquals(null, tile.damage)
    }

    @Test fun evictKeepsTheTilesOfThisFrame() {
        val cache = TileCache(maxTiles = 2)
        cache.obtain(1.0, 0, 0)
        cache.beginFrame()
        cache.obtain(1.0, 1, 0)
        cache.obtain(1.0, 2, 0)
        cache.evict()
        assertEquals(2, cache.tileCount)
        assertEquals(null, cache.get(1.0, 0, 0))
    }

    @Test fun dirtyRangesMergeNeighboursAndCollapseWhenScattered() {
        val r = DirtyRanges()
        r.add(0, 100)
        r.add(200, 300)
        assertEquals(listOf(0 until 300), r.spans())
        r.add(10_000_000, 10_000_100)
        assertEquals(2, r.count)
        for (k in 0 until DirtyRanges.MAX - 1) r.add(k * 1_000_000 + 50_000_000, k * 1_000_000 + 50_000_010)
        assertEquals(1, r.count)
        assertEquals(0, r.spans().single().first)
    }

    @Test fun orderSlotsNewItemsBetweenTheirNeighboursAndFollowsReorders() {
        val scene = CanvasScene()
        val items = List(6) { Item(it) }
        val (a, b, c, d, e, f) = items
        for (item in listOf(a, b, c, d)) scene.upsert(item, mesh(), item.bounds())
        scene.setOrder(listOf(a, b, c, d))
        scene.prepare(FRAME)
        assertEquals(listOf(a, b, c, d), scene.depthOrder())

        // Lo que deja una goma: un trazo fuera y dos trozos nuevos en su sitio, más uno encima.
        scene.remove(b)
        scene.upsert(e, mesh(), e.bounds())
        scene.upsert(f, mesh(), f.bounds())
        scene.setOrder(listOf(a, e, c, d, f))
        scene.prepare(FRAME)
        assertEquals(listOf(a, e, c, d, f), scene.depthOrder())

        // Un cambio de orden de verdad también se respeta.
        scene.setOrder(listOf(d, a, e, c, f))
        scene.prepare(FRAME)
        assertEquals(listOf(d, a, e, c, f), scene.depthOrder())

        // Varias órdenes en cola: manda la última.
        scene.setOrder(listOf(a, d, e, c, f))
        scene.setOrder(listOf(f, c, e, d, a))
        scene.prepare(FRAME)
        assertEquals(listOf(f, c, e, d, a), scene.depthOrder())
    }

    @Test fun anItemTakenOutAndPutBackKeepsItsPlace() {
        val scene = CanvasScene()
        val (a, b, c) = List(3) { Item(it) }
        for (item in listOf(a, b, c)) scene.upsert(item, mesh(), item.bounds())
        scene.setOrder(listOf(a, b, c))
        scene.prepare(FRAME)
        scene.remove(b)
        scene.upsert(b, mesh(), b.bounds())
        scene.setOrder(listOf(a, b, c))
        scene.prepare(FRAME)
        assertEquals(listOf(a, b, c), scene.depthOrder())
    }

    private operator fun <T> List<T>.component6(): T = this[5]

    private fun mesh() = listOf(
        MeshPart(
            MeshData(
                positions = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 0.0, 1.0),
                offsets = DoubleArray(6),
                indices = intArrayOf(0, 1, 2),
            ),
            Rgba(0, 0, 0, 255),
            InkPass.OPAQUE,
        ),
    )

    private class Item(val n: Int) : CanvasItem {
        override val kind = "test"
        override val resizable = false
        override var locked = false
        override fun paint(r: Renderer) = Unit
        override fun bounds() = Rect(n * 10.0, 0.0, 5.0, 5.0)
        override fun translate(dx: Double, dy: Double) = Unit
        override fun contains(p: Pt) = false
        override fun centroid() = Pt.ZERO
        override fun intersectsCircle(cx: Double, cy: Double, radius: Double) = false
        override fun snapshotGeometry(): GeometrySnapshot = throw UnsupportedOperationException()
        override fun restoreGeometry(snap: GeometrySnapshot) = Unit
        override fun applyTransform(t: Affine) = Unit
        override fun toString() = "item$n"
    }

    private companion object {
        val FRAME = FrameState.EMPTY.copy(widthPx = 800, heightPx = 600)
    }
}
