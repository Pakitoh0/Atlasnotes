package com.xnotes.dual

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import com.xnotes.core.model.Stroke
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolConfig
import com.xnotes.ui.InfiniteEditor
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Una sesión por pizarra. Los cambios de documento y el historial solo se tocan en la UI. */
internal class DualSession(
    private val board: InfiniteEditor,
    private val edit: Boolean,
    private val onState: (Boolean) -> Unit,
) {
    private val doc = board.document
    internal var failure: String? = null
        private set
    private val channel = DualChannel()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    private var revision = 0L
    private var accepted = 0L
    private var touching = false
    private var wet: Stroke? = null
    private var dirty = true

    fun touch(action: Int) {
        when (action) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
    }

    fun changed() { revision++; dirty = true }
    fun preview(stroke: Stroke?) { wet = stroke; dirty = true }

    fun close() {
        if (closed) return
        closed = true
        wet = null
        if (board.dual === this) board.dual = null
        runCatching { channel.close() }
        onState(false)
    }

    private fun <T> ui(block: () -> T): T {
        val task = FutureTask<T> {
            check(!closed && board.document === doc && board.dual === this)
            block()
        }
        main.post(task)
        return try { task.get(5, TimeUnit.SECONDS) } finally { task.cancel(false) }
    }

    private data class Line(val points: DoubleArray, val argb: Int, val width: Double)
    private data class Snapshot(val lines: List<Line>, val revision: Long, val accepted: Long) {
        fun encode(edit: Boolean): String {
            val ink = JSONArray()
            for (line in lines) {
                val points = JSONArray()
                for (p in line.points) points.put(p)
                ink.put(JSONArray().put(line.argb).put(line.width).put(points))
            }
            return JSONObject().put("v", 1).put("ink", ink).put("edit", edit)
                .put("revision", revision).put("accepted", accepted).toString()
        }
    }

    private fun snapshot(): Snapshot? {
        if (!dirty) return null
        dirty = false
        check(doc.items.size <= 512)
        val lines = mutableListOf<Line>()
        var count = 0
        fun copy(s: Stroke) {
            count += s.sampleCount
            check(count <= 2400)
            val points = DoubleArray(s.sampleCount * 2) {
                if (it % 2 == 0) s.xAt(it / 2) else s.yAt(it / 2)
            }
            lines.add(Line(points, s.renderColor.toArgb(), s.config.baseWidth))
        }
        for (item in doc.items) if (item is Stroke) copy(item)
        wet?.let(::copy)
        return Snapshot(lines, revision, accepted)
    }

    fun start(credentials: String) {
        check(board.dual == null && board.document === doc)
        board.dual = this
        thread(name = "AtlasNotes-Dual", isDaemon = true) {
            try {
                require(Regex("[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{32}").matches(credentials))
                check(!closed)
                channel.connect(credentials.substringBefore('.'))
                var answer = channel.exchange(JSONObject().put("v", 1)
                    .put("pair", credentials.substringAfter('.')).toString())
                require(JSONObject(answer).getInt("v") == 1)
                ui { onState(true) }
                while (!closed) {
                    val response = JSONObject(answer)
                    require(response.getInt("v") == 1)
                    val op = response.getJSONObject("op")
                    if (op.has("id")) {
                        val id = op.getLong("id")
                        val line = op.getJSONArray("points")
                        require(edit && line.length() in 2..1024)
                        val stroke = Stroke(Tool.PEN, ToolConfig(), List(line.length()) { i ->
                            val point = line.getJSONArray(i)
                            val x = point.getDouble(0)
                            val y = point.getDouble(1)
                            require(point.length() == 2 && x in -1e6..1e6 && y in -1e6..1e6)
                            Sample(x, y, 1.0)
                        })
                        while (!closed && !ui {
                            when {
                                id <= accepted -> true
                                touching -> false
                                else -> {
                                    check(id == accepted + 1)
                                    board.addDualStroke(stroke)
                                    accepted = id
                                    true
                                }
                            }
                        }) Thread.sleep(16)
                    }
                    val state = ui { snapshot() }
                    answer = channel.exchange(state?.encode(edit) ?: "{}")
                    Thread.sleep(32)
                }
            } catch (problem: Exception) {
                failure = problem.javaClass.simpleName + "@" + problem.stackTrace.firstOrNull {
                    it.className.startsWith("com.xnotes.dual.")
                }?.lineNumber
                // Ni credenciales ni contenido en logs. La pizarra sigue funcionando localmente.
            } finally {
                runCatching { channel.close() }
                main.post { close() }
            }
        }
    }
}
