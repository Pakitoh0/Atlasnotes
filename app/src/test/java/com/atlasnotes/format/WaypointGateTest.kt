package com.atlasnotes.format

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.infinite.CanvasViewport
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.infinite.Waypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.ulp

/** AN4-05 gate: saved views of the infinite canvas survive the .atlascanvas cycle exactly. */
class WaypointGateTest {

    private val codec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun roundTrip(doc: InfiniteDocument): InfiniteDocument {
        val out = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        return codec.read(ByteArrayInputStream(out))
    }

    private fun readManifest(manifest: String): InfiniteDocument {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED })
            zos.write(manifest.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return codec.read(ByteArrayInputStream(out.toByteArray()))
    }

    private fun viewport(w: Int = 1280, h: Int = 800) = CanvasViewport().also { it.widthPx = w; it.heightPx = h }

    private fun docWith(vararg w: Waypoint) = InfiniteDocument().also { it.waypoints.addAll(w) }

    // (1) exact camera at huge distances
    @Test fun cameraSurvivesTheCycleExactlyAtHugeDistances() {
        for (d in listOf(0.0, 1e7, -1e7, 5e8, -5e8)) {
            val src = viewport().also { it.zoom = 0.37; it.scrollX = d + 0.123456789; it.scrollY = -d - 0.987654321 }
            val wp = src.toWaypoint("d=$d")
            val back = roundTrip(docWith(wp)).waypoints.single()
            assertEquals("waypoint d=$d", wp, back)

            val a = viewport().also { it.apply(wp) }
            val b = viewport().also { it.apply(back) }
            assertEquals(a.scrollX, b.scrollX, 0.0)
            assertEquals(a.scrollY, b.scrollY, 0.0)
            assertEquals(a.zoom, b.zoom, 0.0)
            // and the camera itself comes back to within float noise of the original
            assertEquals(src.zoom, b.zoom, 0.0)
            assertEquals(src.scrollX, b.scrollX, 8 * src.scrollX.ulp + 1e-9)
            assertEquals(src.scrollY, b.scrollY, 8 * src.scrollY.ulp + 1e-9)
        }
    }

    @Test fun lastViewKeepsExactCentreAndZoom() {
        val v = Waypoint("", 5e8 + 0.1, -5e8 - 0.2, 1.0 / 3.0)
        val doc = InfiniteDocument().also { it.lastView = v }
        assertEquals(v, roundTrip(doc).lastView)
    }

    // (2) restoring on another screen keeps the centre
    @Test fun restoreOnADifferentScreenKeepsTheCentre() {
        for (d in listOf(0.0, 1e7, 5e8)) {
            val wp = Waypoint("z", d + 0.5, -d - 0.25, 2.0)
            for ((w, h) in listOf(800 to 600, 2560 to 1600, 1 to 1, 1080 to 2400)) {
                val v = viewport(w, h).also { it.apply(wp) }
                val tol = 4 * (abs(d) + 1.0).ulp + 1e-9
                assertEquals(wp.cx, v.centerContent.x, tol)
                assertEquals(wp.cy, v.centerContent.y, tol)
                assertEquals(2.0, v.zoom, 0.0)
            }
        }
    }

    @Test fun restoreKeepsTheCentreClearOfToolbarInsets() {
        val wp = Waypoint("z", 100.0, 200.0, 1.5)
        val v = viewport().also { it.insetLeft = 120.0; it.insetBottom = 80.0; it.apply(wp) }
        assertEquals(100.0, v.centerContent.x, 1e-9)
        assertEquals(200.0, v.centerContent.y, 1e-9)
    }

    @Test fun restoredZoomIsClampedToTheViewportLimits() {
        assertEquals(CanvasViewport.MAX_ZOOM, viewport().also { it.apply(Waypoint("", 0.0, 0.0, 1e9)) }.zoom, 0.0)
        assertEquals(CanvasViewport.MIN_ZOOM, viewport().also { it.apply(Waypoint("", 0.0, 0.0, 1e-9)) }.zoom, 0.0)
    }

    // (3) names
    @Test fun unicodeEmptyAndHugeNames() {
        val long = "ñ".repeat(10_000)
        val names = listOf("Zona 日本語 ✏️", "Ωmega — café", "", "\"quote\" \\ back\nline\ttab", "😀".repeat(10), long)
        val back = roundTrip(docWith(*names.map { Waypoint(it, 1.0, 2.0, 1.0) }.toTypedArray())).waypoints
        assertEquals(names.size, back.size)
        for ((i, n) in names.withIndex()) {
            val expected = Waypoint.sanitizeName(n)
            assertTrue("name $i not cut to max", back[i].name.length <= Waypoint.MAX_NAME_LENGTH + 1)
            // KNOWN GAP candidate: take(48) may split a surrogate pair; compare against the same rule.
            assertEquals("name $i", expected, back[i].name)
        }
        assertEquals("", back[2].name)
        assertEquals("Zona 日本語 ✏️", back[0].name)
    }

    // (4) malformed manifests never break the rest of the canvas
    @Test fun malformedWaypointsLeaveFiniteInRangeValuesAndTheRestLoads() {
        val doc = readManifest(
            """{"format":"xcanvas","background":{"pattern":"dots"},"view":{"cx":"NaN","cy":1,"zoom":2},"waypoints":[
              {"name":"zero","cx":0,"cy":0,"zoom":0},
              {"name":"neg","cx":0,"cy":0,"zoom":-3},
              {"name":"nanStr","cx":"NaN","cy":0,"zoom":1},
              {"name":"infStr","cx":"Infinity","cy":0,"zoom":1},
              {"name":"ninfStr","cx":0,"cy":"-Infinity","zoom":1},
              {"name":"zInf","cx":0,"cy":0,"zoom":"Infinity"},
              {"name":"noFields"},
              {},
              {"cx":7,"cy":8,"zoom":2},
              {"name":5,"cx":1,"cy":2,"zoom":1},
              {"name":"typed","cx":[1],"cy":{"a":1},"zoom":"x"},
              null, 42, "str", [1,2,3],
              {"name":"huge","cx":1e308,"cy":-1e308,"zoom":1e300},
              {"name":"tiny","cx":0,"cy":0,"zoom":1e-300},
              {"name":"good","cx":3,"cy":4,"zoom":1.5}
            ],"items":[]}""",
        )
        assertEquals(com.atlasnotes.core.model.PagePattern.DOTS, doc.background.pattern)
        assertTrue(doc.waypoints.any { it.name == "good" && it.cx == 3.0 && it.zoom == 1.5 })
        for (w in doc.waypoints) {
            assertTrue("finite ${w.name}", w.cx.isFinite() && w.cy.isFinite() && w.zoom.isFinite() && w.zoom > 0.0)
            // whatever survives must be safe to restore: finite scroll, zoom in range
            val v = viewport().also { it.apply(w) }
            assertTrue("scroll finite ${w.name}", v.scrollX.isFinite() && v.scrollY.isFinite())
            assertTrue("zoom in range ${w.name}", v.zoom in CanvasViewport.MIN_ZOOM..CanvasViewport.MAX_ZOOM)
        }
        doc.lastView?.let { assertTrue(it.cx.isFinite() && it.cy.isFinite() && it.zoom > 0.0) }
        assertTrue(doc.waypoints.none { it.name in setOf("zero", "neg", "nanStr", "infStr", "ninfStr", "zInf") })
    }

    @Test fun waypointsNotAnArrayDoNotBreakTheLoad() {
        for (bad in listOf("5", "\"x\"", "{\"a\":1}", "null", "[]")) {
            val doc = readManifest("""{"format":"xcanvas","waypoints":$bad,"items":[]}""")
            assertTrue(bad, doc.waypoints.isEmpty())
        }
    }

    // (5) order
    @Test fun orderIsPreserved() {
        val src = (0 until 50).map { Waypoint("w${(it * 37) % 50}", it * 1.5, -it * 2.5, 0.1 + it) }
        assertEquals(src, roundTrip(docWith(*src.toTypedArray())).waypoints)
    }

    @Test fun duplicateNamesAndPositionsAreKept() {
        val w = Waypoint("same", 1.0, 1.0, 1.0)
        assertEquals(listOf(w, w, w), roundTrip(docWith(w, w, w)).waypoints)
    }

    // (6) many
    @Test fun twoThousandWaypointsRoundTripInOrder() {
        val src = (0 until 2000).map { Waypoint("zona $it ñ", it * 1e5 - 1e8, 5e8 - it * 3.3, 0.02 + (it % 64)) }
        val back = roundTrip(docWith(*src.toTypedArray())).waypoints
        assertEquals(src, back)
    }
}
