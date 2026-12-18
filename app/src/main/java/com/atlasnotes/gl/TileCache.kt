package com.atlasnotes.gl

import android.opengl.GLES30
import android.util.Log
import com.atlasnotes.core.geometry.Rect
import kotlin.math.floor

/**
 * La tinta terminada, ya pintada en cuadrados de [SIZE] píxeles a una escala dada.
 *
 * Con decenas de miles de trazos a la vista, volver a dibujarlos todos en cada fotograma es lo que
 * hundía el lienzo a 14 fps al mover. Una tesela se pinta una vez y luego es un cuadro con textura:
 * al desplazar solo se pintan las que entran por el borde, y al escribir o borrar solo las que toca
 * el cambio. Se pintan con el mismo MSAA que la pantalla y se resuelven a una textura sin muestras.
 *
 * La textura guarda color premultiplicado sobre transparente, así que se compone con
 * (ONE, ONE_MINUS_SRC_ALPHA) encima del papel y la cuadrícula, que siguen fuera.
 *
 * Como todo lo residente en la GPU, muere con el contexto EGL y se rehace desde cero.
 */
class TileCache(private val maxTiles: Int = MAX_TILES) {

    class Tile(val level: Double, val ix: Int, val iy: Int) {
        var texture = 0
        var framebuffer = 0
        var dirty = true
        var usedFrame = 0L

        /**
         * Lo que cambió en una tesela ya pintada, en unidades de contenido, cuando es poco: se
         * repinta solo ese trozo. Null si no hay nada pendiente o si la tesela entera está [dirty].
         */
        var damage: Rect? = null

        /** Pendiente de repintar, entera o en parte. */
        val stale: Boolean get() = dirty || damage != null

        /** Lado de la tesela en unidades de contenido. */
        val span: Double get() = SIZE / level
        val left: Double get() = ix * span
        val top: Double get() = iy * span
    }

    private val levels = HashMap<Double, HashMap<Long, Tile>>()
    private var count = 0
    private var frame = 0L
    private var contextGen = -1

    private var scratchFramebuffer = 0
    private val scratchBuffers = IntArray(2)
    private var failed = false

    /** Falso si el driver no da el búfer multimuestra: entonces se dibuja como siempre. */
    val usable: Boolean get() = !failed

    val tileCount: Int get() = count
    val residentBytes: Long get() = count.toLong() * SIZE * SIZE * 4

    fun onContextCreated(gen: Int) {
        // Los nombres del contexto anterior ya no existen: se olvidan, no se borran.
        contextGen = gen
        levels.clear()
        count = 0
        scratchFramebuffer = 0
        scratchBuffers.fill(0)
        failed = false
    }

    fun beginFrame() {
        frame++
    }

    /** Escalas con alguna tesela guardada. */
    val levelScales: Set<Double> get() = levels.keys

    fun get(level: Double, ix: Int, iy: Int): Tile? = levels[level]?.get(key(ix, iy))

    fun obtain(level: Double, ix: Int, iy: Int): Tile {
        val tiles = levels.getOrPut(level) { HashMap() }
        return tiles.getOrPut(key(ix, iy)) {
            count++
            Tile(level, ix, iy)
        }.also { it.usedFrame = frame }
    }

    fun touch(tile: Tile) {
        tile.usedFrame = frame
    }

    /**
     * Marca para repintar toda tesela que toque [r], crecido [padPx] píxeles de cada escala: el
     * antialias y el grosor mínimo de una línea alejada se salen un poco de los límites del trazo.
     */
    fun invalidate(r: Rect, padPx: Double = PAD_PX) {
        if (count == 0) return
        for ((level, tiles) in levels) {
            val span = SIZE / level
            val pad = padPx / level
            val x0 = index(r.left - pad, span)
            val y0 = index(r.top - pad, span)
            val x1 = index(r.right + pad, span)
            val y1 = index(r.bottom + pad, span)
            val grown = r.outset(pad)
            if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong() > tiles.size) {
                for (tile in tiles.values) {
                    if (tile.ix in x0..x1 && tile.iy in y0..y1) damage(tile, grown)
                }
            } else {
                for (iy in y0..y1) for (ix in x0..x1) tiles[key(ix, iy)]?.let { damage(it, grown) }
            }
        }
    }

    /**
     * Junta [r] al trozo pendiente de [tile]. Un trazo cortado por la goma suele tocar una esquina
     * de cada tesela; repintar la tesela entera con miles de trazos debajo es lo que dejaba la goma
     * por debajo de 60 fps con la pizarra entera a la vista. Si el trozo crece hasta media tesela,
     * sale más a cuenta repintarla entera.
     */
    private fun damage(tile: Tile, r: Rect) {
        if (tile.dirty) return
        if (tile.texture == 0) {
            tile.dirty = true
            return
        }
        val span = tile.span
        val l = maxOf(r.left, tile.left)
        val t = maxOf(r.top, tile.top)
        val rr = minOf(r.right, tile.left + span)
        val b = minOf(r.bottom, tile.top + span)
        if (!(rr > l && b > t)) return
        val clipped = Rect(l, t, rr - l, b - t)
        val merged = tile.damage?.union(clipped) ?: clipped
        if (merged.w * merged.h > PARTIAL_MAX_FRACTION * span * span) {
            tile.dirty = true
            tile.damage = null
        } else {
            tile.damage = merged
        }
    }

    /** The painted tiles of every scale that [r] reaches, grown as [invalidate] grows it. */
    fun touching(r: Rect, padPx: Double = PAD_PX): List<Tile> {
        val out = ArrayList<Tile>()
        for ((level, tiles) in levels) {
            val span = SIZE / level
            val pad = padPx / level
            val x0 = index(r.left - pad, span)
            val y0 = index(r.top - pad, span)
            val x1 = index(r.right + pad, span)
            val y1 = index(r.bottom + pad, span)
            if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong() > tiles.size) {
                for (tile in tiles.values) if (tile.ix in x0..x1 && tile.iy in y0..y1) out.add(tile)
            } else {
                for (iy in y0..y1) for (ix in x0..x1) tiles[key(ix, iy)]?.let { out.add(it) }
            }
        }
        return out
    }

    fun invalidateAll() {
        for (tiles in levels.values) for (tile in tiles.values) {
            tile.dirty = true
            tile.damage = null
        }
    }

    /** Libera las menos usadas hasta quedar en el presupuesto, sin tocar las de este fotograma. */
    fun evict() {
        if (count <= maxTiles) return
        val all = ArrayList<Tile>(count)
        for (tiles in levels.values) all.addAll(tiles.values)
        all.sortBy { it.usedFrame }
        for (tile in all) {
            if (count <= maxTiles) break
            if (tile.usedFrame == frame) break
            release(tile)
            val tiles = levels[tile.level] ?: continue
            tiles.remove(key(tile.ix, tile.iy))
            if (tiles.isEmpty()) levels.remove(tile.level)
            count--
        }
    }

    /** Prepara el búfer multimuestra para pintar una tesela. Falso si no se puede. */
    fun beginTile(): Boolean {
        if (failed) return false
        if (scratchFramebuffer == 0 && !buildScratch()) {
            failed = true
            return false
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scratchFramebuffer)
        GLES30.glViewport(0, 0, SIZE, SIZE)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClearStencil(0)
        GLES30.glDepthMask(true)
        GLES30.glStencilMask(0xFF)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT or GLES30.GL_STENCIL_BUFFER_BIT)
        GLES30.glDepthMask(false)
        return true
    }

    /**
     * Resuelve el MSAA en la textura de [tile]. Con [px] (izquierda, abajo, ancho, alto en píxeles
     * del búfer) solo se resuelve ese trozo y el resto de la textura se queda como estaba.
     */
    fun finishTile(tile: Tile, px: IntArray? = null) {
        if (tile.texture == 0) allocate(tile)
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, scratchFramebuffer)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, tile.framebuffer)
        if (px == null) {
            GLES30.glBlitFramebuffer(
                0, 0, SIZE, SIZE, 0, 0, SIZE, SIZE, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST,
            )
        } else {
            val x1 = px[0] + px[2]
            val y1 = px[1] + px[3]
            GLES30.glBlitFramebuffer(
                px[0], px[1], x1, y1, px[0], px[1], x1, y1, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST,
            )
        }
        // Lo multimuestra no hace falta guardarlo: así la GPU por teselas no lo escribe en memoria.
        GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 2, DISCARD, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        tile.dirty = false
        tile.damage = null
        tile.usedFrame = frame
    }

    /**
     * El trozo pendiente de [tile] en píxeles del búfer (izquierda, abajo, ancho, alto), redondeado
     * hacia fuera. La primera fila del búfer es el borde inferior de la tesela.
     */
    fun damagePixels(tile: Tile): IntArray? {
        val d = tile.damage ?: return null
        val level = tile.level
        val left = floor((d.left - tile.left) * level).toInt() - 1
        val right = kotlin.math.ceil((d.right - tile.left) * level).toInt() + 1
        val top = floor((d.top - tile.top) * level).toInt() - 1
        val bottom = kotlin.math.ceil((d.bottom - tile.top) * level).toInt() + 1
        val x0 = left.coerceIn(0, SIZE)
        val x1 = right.coerceIn(0, SIZE)
        val y0 = (SIZE - bottom).coerceIn(0, SIZE)
        val y1 = (SIZE - top).coerceIn(0, SIZE)
        if (x1 <= x0 || y1 <= y0) return null
        return intArrayOf(x0, y0, x1 - x0, y1 - y0)
    }

    /** Vuelve a pintar en pantalla. */
    fun endTiles(viewportW: Int, viewportH: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    /** Suelta todas las teselas, borrando sus texturas. Con el contexto activo. */
    fun clear() {
        for (tiles in levels.values) for (tile in tiles.values) release(tile)
        levels.clear()
        count = 0
    }

    private fun allocate(tile: Tile) {
        val names = IntArray(1)
        GLES30.glGenTextures(1, names, 0)
        tile.texture = names[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tile.texture)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, SIZE, SIZE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glGenFramebuffers(1, names, 0)
        tile.framebuffer = names[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, tile.framebuffer)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tile.texture, 0,
        )
    }

    private fun release(tile: Tile) {
        if (tile.texture != 0) GLES30.glDeleteTextures(1, intArrayOf(tile.texture), 0)
        if (tile.framebuffer != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(tile.framebuffer), 0)
        tile.texture = 0
        tile.framebuffer = 0
    }

    private fun buildScratch(): Boolean {
        val max = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_SAMPLES, max, 0)
        val samples = minOf(SAMPLES, max[0]).coerceAtLeast(0)
        GLES30.glGenRenderbuffers(2, scratchBuffers, 0)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, scratchBuffers[0])
        GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples, GLES30.GL_RGBA8, SIZE, SIZE)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, scratchBuffers[1])
        GLES30.glRenderbufferStorageMultisample(
            GLES30.GL_RENDERBUFFER, samples, GLES30.GL_DEPTH24_STENCIL8, SIZE, SIZE,
        )
        val names = IntArray(1)
        GLES30.glGenFramebuffers(1, names, 0)
        scratchFramebuffer = names[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scratchFramebuffer)
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, scratchBuffers[0],
        )
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_STENCIL_ATTACHMENT, GLES30.GL_RENDERBUFFER, scratchBuffers[1],
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) return true
        Log.w(TAG, "tile framebuffer incomplete ($status); drawing without tiles")
        GLES30.glDeleteFramebuffers(1, names, 0)
        GLES30.glDeleteRenderbuffers(2, scratchBuffers, 0)
        scratchFramebuffer = 0
        scratchBuffers.fill(0)
        return false
    }

    companion object {
        private const val TAG = "atlasnotes.gl"

        /** Lado de una tesela en píxeles. */
        const val SIZE = 256

        /** Muestras del búfer de pintado, las mismas que pide la pantalla. */
        private const val SAMPLES = 4

        /** Unos 80 MB de texturas: dos pantallas de la tablet con margen. */
        const val MAX_TILES = 320

        /** Píxeles que la tinta puede salirse de sus límites (antialias, grosor mínimo, cubierta). */
        const val PAD_PX = 3.0

        /** Por encima de esta fracción de la tesela, el trozo pendiente se repinta como tesela entera. */
        const val PARTIAL_MAX_FRACTION = 0.5

        private val DISCARD = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_DEPTH_STENCIL_ATTACHMENT)

        fun index(v: Double, span: Double): Int =
            if (!v.isFinite()) 0 else floor(v / span).coerceIn(-1e9, 1e9).toInt()

        fun key(ix: Int, iy: Int): Long = (ix.toLong() shl 32) or (iy.toLong() and 0xffffffffL)
    }
}
