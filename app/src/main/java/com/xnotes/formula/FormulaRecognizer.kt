package com.xnotes.formula

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * TexTeller (Apache-2.0) run on the device by ONNX Runtime: a picture of handwritten maths in,
 * LaTeX out. The model is not shipped: the owner imports its three files once (see [ModelFiles]).
 * Greedy decoding, as the reference does; the exported decoder keeps no cache, so each step
 * re-reads the tokens so far, which a formula's few dozen tokens make affordable.
 */
class FormulaRecognizer private constructor(
    private val env: OrtEnvironment,
    private val encoder: OrtSession,
    private val decoder: OrtSession,
    private val tokens: LatexTokens,
    private val options: OrtSession.SessionOptions,
) : AutoCloseable {

    /** Reads [argb] ([w] × [h]); [cancelled] is polled between decoder steps. Null when cancelled. */
    fun recognize(argb: IntArray, w: Int, h: Int, cancelled: () -> Boolean = { false }): String? {
        if (cancelled()) return null
        val pixels = FormulaInput.tensor(argb, w, h)
        val side = FormulaInput.SIZE.toLong()
        val ids = mutableListOf(LatexTokens.BOS.toLong())
        if (cancelled()) return null
        val started = android.os.SystemClock.elapsedRealtime()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(pixels), longArrayOf(1, 1, side, side)).use { image ->
            encoder.run(mapOf("pixel_values" to image)).use { encoded ->
                val ready = android.os.SystemClock.elapsedRealtime()
                // Conservar la salida nativa evita copiar el tensor del codificador dos veces.
                val states = encoded[0] as OnnxTensor
                while (ids.size <= MAX_TOKENS) {
                    if (cancelled()) return null
                    val next = OnnxTensor.createTensor(env, LongBuffer.wrap(ids.toLongArray()), longArrayOf(1, ids.size.toLong())).use { input ->
                        decoder.run(mapOf("input_ids" to input, "encoder_hidden_states" to states)).use { out ->
                            val logits = (out[0] as OnnxTensor).floatBuffer
                            val vocab = logits.remaining() / ids.size
                            argmax(logits, (ids.size - 1) * vocab, vocab)
                        }
                    }
                    if (next == LatexTokens.EOS) break
                    ids += next.toLong()
                }
                android.util.Log.i("AtlasNotes", "F19 encoderMs=${ready - started} decoderMs=${android.os.SystemClock.elapsedRealtime() - ready} tokens=${ids.size - 1}")
            }
        }
        return tokens.decode(ids.map { it.toInt() })
    }

    override fun close() {
        options.use { encoder.use { decoder.close() } }
    }

    /** Where the imported model lives, in the app's private storage. */
    class ModelFiles internal constructor(val dir: File) {
        constructor(context: Context) : this(File(context.filesDir, "formula"))
        val encoder = File(dir, "encoder.onnx")
        val decoder = File(dir, "decoder.onnx")
        val tokenizer = File(dir, "tokenizer.json")
        val all get() = listOf(encoder, decoder, tokenizer)
        val present: Boolean get() = FormulaModelInstaller.present(this)
        val bytes: Long get() = all.sumOf { it.length() }
        fun delete() = FormulaModelInstaller.remove(this)
    }

    companion object {
        private const val MAX_TOKENS = 256

        /** Whether this build carries the runtime: it is packaged for arm64 only. */
        internal val environment by lazy { OrtEnvironment.getEnvironment().apply { setTelemetry(false) } }
        val supported: Boolean by lazy { runCatching { environment }.isSuccess }

        fun open(files: ModelFiles): FormulaRecognizer {
            val tokens = LatexTokens.fromJson(files.tokenizer.readText())
            val env = environment
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(com.xnotes.performance.Workload.current.modelThreads) }
            val encoder = runCatching { env.createSession(files.encoder.path, options) }
                .getOrElse { options.close(); throw it }
            val decoder = runCatching { env.createSession(files.decoder.path, options) }
                .getOrElse { encoder.close(); options.close(); throw it }
            return FormulaRecognizer(env, encoder, decoder, tokens, options)
        }

        private fun argmax(b: FloatBuffer, from: Int, n: Int): Int {
            var best = 0
            var max = Float.NEGATIVE_INFINITY
            for (i in 0 until n) { val v = b.get(from + i); if (v > max) { max = v; best = i } }
            return best
        }
    }
}
