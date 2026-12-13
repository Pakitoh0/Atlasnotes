package com.xnotes.formula

import android.app.Activity
import android.app.Instrumentation
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import com.xnotes.formula.FormulaRecognizer.ModelFiles
import java.io.File

/** Prueba manual ARM64 con datos sintéticos en una carpeta exclusiva de caché. */
class FormulaProbe : Instrumentation() {
    private var duration: Int? = null
    override fun onCreate(arguments: Bundle?) {
        duration = arguments?.getString("performance")?.toIntOrNull()
        start()
    }

    private fun report(message: String) = sendStatus(1, Bundle().apply { putString("stream", "$message\n") })

    override fun onStart() {
        val root = File(targetContext.cacheDir, "an803-probe")
        val result = runCatching {
            duration?.let {
                PerformanceProbe(this, ::report).run(it)
                return@runCatching
            }
            val files = ModelFiles(File(root, "formula"))
            check(files.present)
            val samples = File(root, "truth.tsv").readLines().filter { it.isNotBlank() }
            require(samples.isNotEmpty())
            val bad = listOf("invalid", "invalid", "{}").map { { it.byteInputStream() } }
            var validating = false
            val rejected = runCatching {
                FormulaModelInstaller.replace(files, bad, {}) {
                    validating = true
                    FormulaRecognizer.open(it).close()
                }
            }
            check(validating && rejected.isFailure && files.present)
            report("Sustitución inválida rechazada")
            val intent = android.content.Intent(targetContext, FormulaProbeActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = startActivitySync(intent) as FormulaProbeActivity
            try {
                val board = if (File(root, "latin.onnx").isFile) BoardProbe(this, root, ::report) else null
                board?.lines("lines")
                board?.lines("evaluation")
                var correct = 0
                for (line in samples) {
                    val (name, expected) = line.split('\t', limit = 2)
                    require(name.matches(Regex("[0-9]+[.]png")))
                    val bmp = checkNotNull(BitmapFactory.decodeFile(File(root, name).path))
                    val w = bmp.width
                    val h = bmp.height
                    val pixels = IntArray(w * h)
                    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                    bmp.recycle()
                    val before = SystemClock.elapsedRealtime()
                    val actual = checkNotNull(FormulaRuntime.read(files, pixels, w, h) { false })
                    val elapsed = SystemClock.elapsedRealtime() - before
                    val renderStart = SystemClock.elapsedRealtime()
                    val image = checkNotNull(com.xnotes.ui.FormulaImage.render(actual, false))
                    val renderMs = SystemClock.elapsedRealtime() - renderStart
                    val decoded = checkNotNull(BitmapFactory.decodeByteArray(image.png, 0, image.png.size))
                    check(decoded.hasAlpha() && decoded.width > 0 && decoded.height > 0)
                    File(root, "render-$name").writeBytes(image.png)
                    runOnMainSync { activity.preview.value = decoded }
                    val ok = normalize(actual) == normalize(expected)
                    if (ok) correct++
                    report("$name ok=$ok ms=$elapsed renderMs=$renderMs pssKiB=${Debug.getPss()} latex=$actual")
                }
                report("Exactas $correct/${samples.size}")
                board?.board(activity)
                check(if (board == null) correct == samples.size else correct * 100 >= 85 * samples.size)
            } finally {
                FormulaRuntime.trim()
                runOnMainSync { activity.finish() }
            }
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", result.exceptionOrNull()?.stackTraceToString() ?: "OK") })
    }

    private fun normalize(value: String) = value.replace(" ", "")
        .replace("\\rightarrow", "\\to").replace("\\left(", "(").replace("\\right)", ")")
}
