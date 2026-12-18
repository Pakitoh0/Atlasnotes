package com.atlasnotes.core.model

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.geometry.Affine
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.history.Command
import com.atlasnotes.core.history.History
import com.atlasnotes.core.infinite.AddCanvasItems
import com.atlasnotes.core.infinite.CanvasSelection
import com.atlasnotes.core.infinite.EraseCanvasItems
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.infinite.sameOrder
import com.atlasnotes.core.shapes.Head
import com.atlasnotes.core.shapes.ShapeKind
import com.atlasnotes.core.vector.PathFlattener
import com.atlasnotes.format.CanvasCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI

class ShapeConnectorGateTest {

    private val ink = Rgba(25, 50, 75, 255)
    private val measurer = FakeTextMeasurer()

    @Test fun drawingShapesRecoverTheirOutlineAfterInverseTransforms() {
        val pivot = Pt(11.0, -7.0)
        val mirror = Affine.scaleAbout(pivot, -1.0, 1.0)
        for (kind in ShapeKind.DRAW_TOOL_KINDS) {
            val isCircle = kind == ShapeKind.CIRCLE
            val shape = ShapeItem(kind, Pt(19.0, 23.0), Pt(99.0, if (isCircle) 103.0 else 71.0), ink)
            if (kind == ShapeKind.TRIANGLE) shape.adj[0] = 0.3
            val original = shape.deepCopy(measurer) as ShapeItem
            // A nonuniform stretch changes a circle into an ellipse, so keep its scale uniform.
            val sy = if (isCircle) 1.5 else 0.75
            val steps = listOf(
                Affine.translateBy(23.0, -17.0) to Affine.translateBy(-23.0, 17.0),
                Affine.scaleAbout(pivot, 1.5, sy) to Affine.scaleAbout(pivot, 1.0 / 1.5, 1.0 / sy),
                mirror to mirror,
                Affine.rotateAbout(pivot, PI / 7) to Affine.rotateAbout(pivot, -PI / 7),
            )

            for ((forward, _) in steps) {
                val before = shape.snapshotGeometry()
                shape.applyTransform(forward)
                assertNotEquals("forward transform of ${kind.id}", before, shape.snapshotGeometry())
            }
            for ((_, inverse) in steps.asReversed()) shape.applyTransform(inverse)

            assertShapeGeometry(original, shape)
        }
    }

    @Test fun movingEachShapeUpdatesItsOwnConnectorEnd() {
        val scene = scene()
        val (source, destination, connector) = scene
        val doc = scene.document()
        val start = connector.start.at
        val end = connector.end.at
        val waypoint = connector.waypoints.single()

        move(doc, source, Pt(17.0, -21.0))
        assertEquals(listOf(start + Pt(17.0, -21.0), waypoint, end), connector.route())

        move(doc, destination, Pt(-13.0, 29.0))
        assertEquals(listOf(start + Pt(17.0, -21.0), waypoint, end + Pt(-13.0, 29.0)), connector.route())
        assertAnchored(connector.start, source)
        assertAnchored(connector.end, destination)
    }

    @Test fun deletingTheSourceLeavesItsEndAtTheLastAnchorPosition() {
        val scene = scene()
        val (source, destination, connector) = scene
        val doc = scene.document()
        move(doc, source, Pt(31.0, -19.0))
        val lastStart = connector.start.at
        val routeBeforeDeletion = connector.route()

        EraseCanvasItems.capture(doc, listOf(source)).redo()

        assertTrue(sameOrder(listOf(destination, connector), doc.items))
        assertFalse(doc.holds(source))
        assertEquals(routeBeforeDeletion, connector.route())
        // KNOWN GAP: deletion leaves the target reference in memory while the endpoint acts fixed.
        assertSame(source, connector.start.target)

        val lastEnd = connector.end.at
        move(doc, destination, Pt(51.0, 37.0))
        assertEquals(lastStart, connector.route().first())
        assertEquals(lastEnd + Pt(51.0, 37.0), connector.route().last())
        assertAnchored(connector.end, destination)
    }

    @Test fun duplicatingASelectedGroupLinksTheCopiesToEachOther() {
        val scene = scene()
        val (source, destination, connector) = scene
        scene.items.forEach { it.group = 7 }
        val doc = scene.document()
        val selection = CanvasSelection(doc)
        selection.select(listOf(destination))
        val originals = selection.items
        assertEquals(scene.items.toSet(), originals.toSet())
        val originalRoute = connector.route()

        val copies = originals.deepCopyAll(measurer)
        Groups.refresh(copies, doc.items)
        val offset = Pt(32.0, 32.0)
        copies.forEach { it.translate(offset.x, offset.y) }
        doc.addAll(copies)

        val sourceCopy = copies[originals.indexOf(source)]
        val destinationCopy = copies[originals.indexOf(destination)]
        val connectorCopy = copies.filterIsInstance<ConnectorItem>().single()
        assertTrue(sameOrder(scene.items + copies, doc.items))
        assertNotNull(connectorCopy.group)
        assertNotEquals(connector.group, connectorCopy.group)
        assertTrue(copies.all { it.group == connectorCopy.group })
        assertNotSame(source, sourceCopy)
        assertNotSame(destination, destinationCopy)
        assertNotSame(connector, connectorCopy)
        assertAnchored(connectorCopy.start, sourceCopy, connector.start.point)
        assertAnchored(connectorCopy.end, destinationCopy, connector.end.point)
        assertEquals(originalRoute.map { it + offset }, connectorCopy.route())
        assertAnchored(connector.start, source)
        assertAnchored(connector.end, destination)
        assertEquals(originalRoute, connector.route())
    }

    @Test fun theSavedConnectorStillFollowsTheReloadedShapes() {
        val scene = scene()
        val (source, destination, connector) = scene
        val doc = scene.document()
        val selection = CanvasSelection(doc)
        selection.select(listOf(source))
        selection.beginTransform(rigid = true)
        selection.applyLive(Affine.rotateAbout(source.box.center, PI / 7))
        checkNotNull(selection.buildCommand(movedOnly = false))
        move(doc, destination, Pt(24.0, 33.0))

        val codec = CanvasCodec(FakeImageCodec(), measurer)
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val reloaded = bytes.inputStream().use { codec.read(it) }
        assertEquals(3, reloaded.items.size)
        val reloadedDestination = reloaded.items[0] as ShapeItem
        val reloadedSource = reloaded.items[1] as ShapeItem
        val reloadedConnector = reloaded.items[2] as ConnectorItem
        assertShapeGeometry(source, reloadedSource)
        assertShapeGeometry(destination, reloadedDestination)
        assertEquals(connector.routing, reloadedConnector.routing)
        assertEquals(connector.headEnd, reloadedConnector.headEnd)
        assertPoints("reloaded route", connector.route(), reloadedConnector.route())
        assertAnchored(reloadedConnector.start, reloadedSource, connector.start.point)
        assertAnchored(reloadedConnector.end, reloadedDestination, connector.end.point)

        val start = reloadedConnector.start.at
        val end = reloadedConnector.end.at
        val delta = Pt(-12.0, 18.0)
        move(reloaded, reloadedSource, delta)
        assertPoints("route after moving a reloaded shape", listOf(start + delta, reloadedConnector.waypoints.single(), end), reloadedConnector.route())
        assertAnchored(reloadedConnector.start, reloadedSource)
    }

    @Test fun historyRestoresTheWholeModelAcrossCreateMoveAndDelete() {
        val scene = scene()
        val (source, destination, connector) = scene
        val doc = InfiniteDocument().apply { add(destination) }
        val history = History()
        val initial = snapshot(doc)

        val create = AddCanvasItems(doc, listOf(source, connector))
        create.redo()
        history.push(create)
        assertTrue(sameOrder(scene.items, doc.items))
        val created = snapshot(doc)

        val start = connector.start.at
        val delta = Pt(34.0, -22.0)
        history.push(move(doc, source, delta))
        assertEquals(start + delta, connector.route().first())
        assertAnchored(connector.start, source)
        val moved = snapshot(doc)

        val delete = EraseCanvasItems.capture(doc, listOf(source))
        delete.redo()
        history.push(delete)
        assertTrue(sameOrder(listOf(destination, connector), doc.items))
        val deleted = snapshot(doc)

        for (expected in listOf(moved, created, initial)) {
            history.undo()
            assertEquals(expected, snapshot(doc))
        }
        assertFalse(history.canUndo)
        for (expected in listOf(created, moved, deleted)) {
            history.redo()
            assertEquals(expected, snapshot(doc))
        }
        assertFalse(history.canRedo)
    }

    private fun scene(): Scene {
        val source = ShapeItem(ShapeKind.TRIANGLE, Pt(4.0, 12.0), Pt(104.0, 76.0), ink)
        val destination = ShapeItem(ShapeKind.ELLIPSE, Pt(286.0, 125.0), Pt(396.0, 197.0), ink)
        val start = ConnectorEnd(Glue.points(source).first().at, source, 0)
        val end = ConnectorEnd(Glue.points(destination)[2].at, destination, 2)
        val connector = ConnectorItem(Routing.STRAIGHT, start, end, ink, headEnd = Head.FILLED).apply {
            waypoints = listOf(Pt(184.0, 108.0))
        }
        return Scene(source, destination, connector)
    }

    private data class Scene(val source: ShapeItem, val destination: ShapeItem, val connector: ConnectorItem) {
        val items: List<CanvasItem> = listOf(destination, source, connector)

        fun document() = InfiniteDocument().also { it.addAll(items) }
    }

    private fun move(doc: InfiniteDocument, item: CanvasItem, delta: Pt): Command {
        val selection = CanvasSelection(doc)
        selection.select(listOf(item))
        selection.beginTransform(rigid = true)
        selection.moveLive(delta.x, delta.y)
        return checkNotNull(selection.buildCommand(movedOnly = true, dx = delta.x, dy = delta.y))
    }

    private fun snapshot(doc: InfiniteDocument) =
        doc.items.map { it to it.snapshotGeometry() }

    private fun assertAnchored(end: ConnectorEnd, target: CanvasItem, point: Int = end.point) {
        assertSame(target, end.target)
        assertEquals(point, end.point)
        val anchor = checkNotNull(Glue.point(target, point))
        assertEquals("anchor position", 0.0, anchor.at.distanceTo(end.at), EPSILON)
    }

    private fun assertShapeGeometry(expected: ShapeItem, actual: ShapeItem) {
        val kind = expected.shape
        assertEquals(kind, actual.shape)
        assertEquals(expected.headStart, actual.headStart)
        assertEquals(expected.headEnd, actual.headEnd)
        val wanted = expected.paths()
        val actualPaths = actual.paths()
        assertEquals(kind.id, wanted.size, actualPaths.size)
        for ((expectedPath, actualPath) in wanted.zip(actualPaths)) {
            assertEquals(expectedPath.role, actualPath.role)
            assertEquals(expectedPath.contours.size, actualPath.contours.size)
            for ((expectedContour, actualContour) in expectedPath.contours.zip(actualPath.contours)) {
                assertEquals(expectedContour.closed, actualContour.closed)
                assertPoints(
                    kind.id,
                    PathFlattener.flatten(expectedContour, 0.1),
                    PathFlattener.flatten(actualContour, 0.1),
                )
            }
        }
    }

    private fun assertPoints(label: String, expected: List<Pt>, actual: List<Pt>) {
        assertEquals(label, expected.size, actual.size)
        for (index in expected.indices) {
            assertEquals("$label point $index", 0.0, expected[index].distanceTo(actual[index]), EPSILON)
        }
    }

    private companion object {
        const val EPSILON = 1e-6
    }
}
