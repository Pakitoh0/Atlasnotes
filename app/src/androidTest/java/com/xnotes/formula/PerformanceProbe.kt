package com.xnotes.formula

import android.app.Instrumentation
import android.content.Intent
import android.os.Debug
import android.os.SystemClock
import android.os.Trace
import android.view.Choreographer
import com.xnotes.core.geometry.Pt
import com.xnotes.core.infinite.EraseSession
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.Stroke
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.format.CanvasCodec
import com.xnotes.platform.AndroidImageCodec
import com.xnotes.platform.AndroidTextMeasurer
import com.xnotes.ui.InfiniteEditor
import com.xnotes.ui.publishEraseEvent
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.sin

/** Carga repetible de trazo corto. Los tiempos de CPU no son la latencia física del lápiz. */
internal class PerformanceProbe(private val test: Instrumentation, private val report: (String) -> Unit) {
    private val now get() = SystemClock.elapsedRealtime()
    private fun <T> main(block: () -> T): T {
        val task = FutureTask<T> { block() }
        test.runOnMainSync(task)
        return task.get()
    }

    private fun stroke(x: Double, y: Double) = Stroke(Tool.PEN, ToolConfig(),
        List(8) { i -> Sample(x + i * 6, y + sin(i.toDouble()), 1.0) })

    private fun load(count: Int, dense: Boolean): InfiniteDocument {
        val doc = InfiniteDocument()
        repeat(count) { i ->
            val x = if (dense) i % 36 * 55.0 else i % 400 * 80.0
            val y = if (dense) i / 36 % 100 * 11.0 else i / 400 * 40.0
            doc.add(stroke(x, y))
        }
        return doc
    }

    private fun time(label: String, block: () -> Unit): Long {
        Trace.beginSection(label)
        val start = System.nanoTime()
        try {
            block()
            return (System.nanoTime() - start) / 1000
        } finally { Trace.endSection() }
    }

    private fun percentile(values: List<Long>, q: Double) = values.sorted()[ceil(q * values.size).toInt() - 1]

    private fun pan(board: InfiniteEditor, frames: Int) {
        val done = CountDownLatch(1)
        val intervals = ArrayList<Long>()
        main {
            var last = 0L
            board.view.setInteractive(true)
            val choreographer = Choreographer.getInstance()
            choreographer.postFrameCallback(object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (last > 0) intervals.add((frameTimeNanos - last) / 1000)
                    last = frameTimeNanos
                    val t = intervals.size * 0.045
                    board.viewport.scrollX = 180 * (1 - kotlin.math.cos(t))
                    board.viewport.scrollY = 0.0
                    board.viewport.zoom = 1.0 + 0.2 * sin(t)
                    board.requestRender()
                    if (intervals.size < frames) choreographer.postFrameCallback(this)
                    else {
                        board.view.setInteractive(false, false)
                        done.countDown()
                    }
                }
            })
        }
        check(done.await(60, TimeUnit.SECONDS))
        val stats = board.view.stats
        check(stats.items == 0 || stats.visibleItems > 0) { "Sin trazos visibles $stats" }
        report("pan n=$frames callbackUs=${percentile(intervals,0.5)}/${percentile(intervals,0.95)}/${percentile(intervals,0.99)} visible=${stats.visibleItems} calls=${stats.drawCalls} glBytes=${stats.geometryBytes} glFps=${stats.fps}")
    }

    private fun scenario(board: InfiniteEditor, n: Int, dense: Boolean, shapes: Int = 0) {
        val doc = load(n, dense)
        repeat(shapes) { i ->
            val x = i % 20 * 90.0
            val y = i / 20 * 44.0
            doc.add(ShapeItem(ShapeKind.RECTANGLE, Pt(x, y), Pt(x + 75, y + 34), Rgba(20, 90, 160)))
        }
        val start = now
        main { board.replaceDocument(doc) }
        while (board.view.stats.items != n + shapes) {
            check(now - start < 60000) { "Carga incompleta ${board.view.stats}" }
            SystemClock.sleep(10)
        }
        report("load n=$n dense=$dense shapes=$shapes ms=${now - start} pssKiB=${Debug.getPss()}")
        pan(board, 120)
        val times = List(25) { i ->
            val item = stroke(100.0, 100.0 + i)
            main { time("AN9.add") { doc.add(item); check(doc.holds(item)) } }
        }
        report("add n=$n dense=$dense us=${percentile(times,.5)}/${percentile(times,.95)}/${times.max()}")
    }

    private fun cuts(n: Int) {
        val doc = InfiniteDocument()
        repeat(1000) { doc.add(stroke(10.0, it * 0.2)) }
        repeat(n - 1000) { doc.add(stroke(5000.0 + it % 400 * 80, it / 400 * 40.0)) }
        val original = doc.items.toList()
        repeat(4) { round ->
            val session = EraseSession(doc)
            val cut = time("AN9.cut") { session.sweep(listOf(Pt(30.0,-10.0), Pt(30.0,220.0)), 4.0, true) { false } }
            val command = checkNotNull(session.buildCommand())
            check(doc.items.size == n + 1000)
            val undo = time("AN9.undo") { command.undo() }
            check(doc.items == original)
            val redo = time("AN9.redo") { command.redo() }
            check(doc.items.size == n + 1000)
            command.undo()
            check(doc.items == original)
            report("cuts n=$n round=$round cutUs=$cut undoUs=$undo redoUs=$redo")
        }
    }

    private fun endurance(board: InfiniteEditor, seconds: Int) {
        val file = File.createTempFile("an9-", ".atlascanvas", test.targetContext.cacheDir)
        try {
            val codec = CanvasCodec(AndroidImageCodec(), AndroidTextMeasurer())
            val start = now
            var rounds = 0
            while (now - start < seconds * 1000L) {
                val doc = board.document
                main {
                    val item = stroke(100.0, 100.0 + rounds % 300)
                    doc.add(item)
                    val erase = EraseSession(doc)
                    doc.publishEraseEvent { erase.erase(110.0, 100.0 + rounds % 300, 6.0, false) }
                    doc.publishEraseEvent { checkNotNull(erase.buildCommand()).undo() }
                    check(doc.items.last() === item)
                }
                pan(board, 180)
                if (rounds % 10 == 0) {
                    file.outputStream().use { codec.write(doc, it) }
                    val copy = file.inputStream().use { codec.read(it) }
                    check(copy.items.size == doc.items.size)
                    report("saved elapsed=${(now - start)/1000} count=${doc.items.size} pssKiB=${Debug.getPss()}")
                }
                rounds++
                SystemClock.sleep(800)
            }
            report("endurance seconds=${(now - start)/1000} rounds=$rounds")
        } finally { file.delete() }
    }

    private fun dual(board: InfiniteEditor) {
        check(test.targetContext.packageName == "local.atlasnotes.app.lab")
        val key = File(test.targetContext.cacheDir, "dual-test-key")
        val code = key.readText().trim()
        check(key.delete())
        val connected = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val session = main {
            board.replaceDocument(load(2, false))
            com.xnotes.dual.DualSession(board, true) {
                if (it) connected.countDown() else stopped.countDown()
            }.also { it.start(code) }
        }
        try {
            check(connected.await(15, TimeUnit.SECONDS)) { "No se pudo emparejar ${session.failure}" }
            report("dual connected")
            val deadline = now + 25000
            while (main { board.document.items.size } < 3) {
                check(now < deadline)
                SystemClock.sleep(50)
            }
            main {
                check(board.document.dirty)
                board.undo()
                check(board.document.items.size == 2)
                board.redo()
                check(board.document.items.size == 3)
                board.addDualStroke(stroke(10.0, 90.0))
            }
            report("dual undo redo OK")
            SystemClock.sleep(1500)
            main { board.replaceDocument(InfiniteDocument()) }
            check(stopped.await(2, TimeUnit.SECONDS))
        } finally { main { session.close() } }
    }

    fun run(seconds: Int) {
        val intent = Intent(test.targetContext, PerformanceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = test.startActivitySync(intent) as PerformanceActivity
        val board = activity.board
        try {
            test.waitForIdleSync()
            report("hz=${main { board.view.display.refreshRate }}")
            if (seconds == -3) dual(board)
            else if (seconds == -1 || seconds == -2) {
                val dense = seconds == -1
                for (n in listOf(1000, 10000, 25000, 50000, 100000)) {
                    scenario(board, n, dense, if (dense) 0 else n / 100)
                }
            } else if (seconds > 0) {
                scenario(board, 10000, false)
                endurance(board, seconds)
            } else {
                for (n in listOf(0,1000,10000,25000,50000,100000)) scenario(board, n, false)
                scenario(board, 10000, true)
                main { board.replaceDocument(InfiniteDocument()) }
                cuts(10000)
                cuts(100000)
            }
        } finally { main { activity.finish() } }
    }
}
