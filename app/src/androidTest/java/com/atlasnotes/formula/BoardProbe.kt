package com.atlasnotes.formula

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.stroke.Sample
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.core.tools.ToolConfig
import com.atlasnotes.format.CanvasCodec
import com.atlasnotes.handwriting.HandwritingModel
import com.atlasnotes.handwriting.LineRecognizer
import com.atlasnotes.platform.AndroidImageCodec
import com.atlasnotes.platform.AndroidTextMeasurer
import com.atlasnotes.ui.*
import java.io.File

/** La aplicación y la biblioteca del usuario no participan en el ensayo. */
internal class BoardProbe(private val test: Instrumentation, private val root: File, private val report: (String) -> Unit) {
    private val context = object : ContextWrapper(test.targetContext) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }

    private fun <T> main(block: () -> T): T {
        val task = java.util.concurrent.FutureTask<T> { block() }
        test.runOnMainSync(task)
        return task.get()
    }

    private fun waitFor(condition: () -> Boolean) {
        val start = SystemClock.elapsedRealtime()
        while (!main(condition)) {
            check(SystemClock.elapsedRealtime() - start < 45000) { "Tiempo de espera agotado" }
            SystemClock.sleep(50)
        }
    }

    fun lines(folder: String) {
        val model = HandwritingModel(context)
        File(root, "latin.onnx").inputStream().use { model.install(it) }
        check(runCatching { model.install("bad".byteInputStream()) }.isFailure && model.present)
        val lines = File(root, "$folder/truth.tsv").readLines()
        var correct = 0
        for (line in lines) {
            val (file, expected) = line.split('\t')
            require(file.matches(Regex("[0-9]+[.]png")))
            val bmp = checkNotNull(BitmapFactory.decodeFile(File(root, "$folder/$file").path))
            val start = SystemClock.elapsedRealtime()
            val result = LineRecognizer.read(model, bmp, false) { false }
            val ms = SystemClock.elapsedRealtime() - start
            if (result.firstOrNull() == expected) correct++
            report("$folder ES/EN $file ms=$ms resultado=${result.firstOrNull()}")
            bmp.recycle()
        }
        report("Texto $folder $correct/${lines.size}")
        check(lines.isNotEmpty() && correct > 0)
    }

    private fun stroke(vararg xy: Int) = Stroke(Tool.PEN, ToolConfig(baseWidth = 5.0),
        xy.toList().chunked(2).map { Sample(it[0].toDouble(), it[1].toDouble(), 1.0) })

    fun board(activity: FormulaProbeActivity) {
        val editor = main {
            InfiniteEditor(context).apply {
                imageDir = root
                viewport.widthPx = 1200
                viewport.heightPx = 800
                activity.board.value = this
            }
        }
        val ink = listOf(stroke(100,100,100,175), stroke(145,100,145,175), stroke(100,137,145,137),
            stroke(170,125,170,175), stroke(170,100,170,103))
        main {
            ink.forEach { editor.document.add(it) }
            editor.selection.select(ink)
            check(editor.canReadHandwriting())
            editor.readHandwriting()
            editor.closeHandwriting()
            editor.readHandwriting()
        }
        waitFor { editor.handwriting !is HandwritingState.Reading }
        report("Trazos de prueba: ${main { editor.handwriting }}")
        main {
            check(editor.handwriting is HandwritingState.Ready)
            editor.applyHandwriting("Hi", false)
            check(editor.document.items.size == ink.size + 1)
            editor.undo()
            check(editor.document.items == ink)
            editor.selection.select(ink)
            editor.readHandwriting()
        }
        waitFor { editor.handwriting is HandwritingState.Ready }
        main {
            editor.applyHandwriting("Hola", true)
            check((editor.document.items.single() as ShapeItem).label?.text == "Hola")
            editor.undo()
            check(editor.document.items == ink)
            editor.redo()
            check(editor.document.items.size == 1)
            editor.undo()
        }
        report("Texto: cancelar, reintentar, insertar, sustituir, deshacer y rehacer OK")
        val formula = listOf(stroke(100,280,120,255,120,330), stroke(150,295,205,295),
            stroke(178,267,178,320), stroke(230,280,250,255,250,330))
        main {
            formula.forEach { editor.document.add(it) }
            editor.selection.select(formula)
            check(editor.canReadFormula())
            editor.readFormula()
            editor.closeFormula()
            editor.readFormula()
        }
        waitFor { editor.formulaReading !is FormulaReading.Reading }
        val source = main { (editor.formulaReading as FormulaReading.Read).latex }
        val image = checkNotNull(FormulaImage.render(source, false))
        main {
            check(editor.insertFormula(image.png, image.bitmap.width, image.bitmap.height))
            check(editor.document.items.last() is ImageItem)
            editor.undo()
            check(editor.document.items == ink + formula)
            editor.redo()
        }
        val codec = CanvasCodec(AndroidImageCodec(), AndroidTextMeasurer())
        val saved = File(root, "probe.canvas")
        saved.outputStream().use { codec.write(editor.document, it) }
        val restored = saved.inputStream().use { codec.read(it, File(root, "images").apply { mkdir() }) }
        check(restored.items.filterIsInstance<Stroke>().size == ink.size + formula.size)
        check((restored.items.last() as ImageItem).image.file.readBytes().contentEquals(image.png))
        report("Fórmula $source: cancelar, reintentar, insertar, deshacer, rehacer y reabrir OK")
        main {
            val circle = Stroke(Tool.PEN, ToolConfig(), (0..64).map {
                val angle = 2 * kotlin.math.PI * it / 64
                Sample(400 + 80 * kotlin.math.cos(angle), 400 + 80 * kotlin.math.sin(angle), 1.0)
            })
            editor.document.add(circle)
            editor.selection.select(listOf(circle))
            editor.proposeShapeFix()
            check(editor.fixingShapes)
            editor.settleShapeFix(false)
            check(editor.document.items.last() === circle)
            editor.proposeShapeFix()
            editor.settleShapeFix(true)
            check(editor.document.items.last() is ShapeItem)
            editor.undo()
            check(editor.document.items.last() === circle)
            activity.board.value = null
        }
        report("Círculo: vista previa, cancelar, aplicar y deshacer OK")
        check(FormulaRuntime.loaded)
        val start = SystemClock.elapsedRealtime()
        waitFor { !FormulaRuntime.loaded }
        report("Sesión liberada tras ${SystemClock.elapsedRealtime() - start} ms desde la comprobación")

    }
}
