package com.xaytag.app.data

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.xaytag.app.core.*
import java.io.FileInputStream
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import kotlinx.coroutines.*

/** Was gerade gefragt ist: [words] sind Beispiele, die die Erkennung auf die richtigen Wörter bringen. */
class Ask(val languages: List<String>, val words: String = "")

/** Whisper auf dem Handy. Geladen wird erst beim ersten Sprechen, nach fünf Minuten Ruhe ist der Speicher wieder frei. */
class Engine(private val context: Context) {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "voice").apply { priority = Thread.NORM_PRIORITY + 1 } }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + thread)
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private class Model(val encoder: OrtSession, val decoder: OrtSession, val pieces: Pieces) { fun close() { encoder.close(); decoder.close() } }
    private var model: Model? = null
    private var rest: Job? = null

    private fun session(name: String): OrtSession = context.assets.openFd("model/$name.onnx").use { fd ->
        val map = FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
        OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4)); o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT); env.createSession(map, o) }
    }
    private fun load(): Model = model ?: Model(session("encoder"), session("decoder"), context.assets.open("model/tokens.txt").bufferedReader().useLines { Pieces(it) }).also { model = it }

    /** Schon laden, während der Nutzer noch spricht. */
    fun warm() { scope.launch { runCatching { load() }; later() } }
    private fun later() { rest?.cancel(); rest = scope.launch { delay(5 * 60_000); free() } }
    private fun free() { model?.close(); model = null }

    /** Versteht ein Stück bis etwa 28 Sekunden. null: Da war nichts zu verstehen. */
    suspend fun hear(sound: FloatArray, ask: Ask): Said? = withContext(thread) {
        rest?.cancel()
        try { val m = load(); ensureActive(); read(m, sound, ask) } finally { later() }
    }

    private suspend fun read(m: Model, sound: FloatArray, ask: Ask): Said? {
        val (mel, frames) = Mel.of(sound.copyOf(minOf(sound.size, RATE * 28)))
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(mel), longArrayOf(1, Mel.BANDS.toLong(), frames.toLong())).use { x ->
            m.encoder.run(mapOf(m.encoder.inputNames.first() to x)).use { cross ->
                currentCoroutineContext().ensureActive()
                val hint = if (ask.words.isBlank()) emptyList() else listOf(PREVIOUS) + m.pieces.ids(" " + ask.words.trim()).takeLast(200)
                val from = zeros().use { a -> zeros().use { b -> step(m, cross, (hint + START).toLongArray(), a, b, 0) } }
                from.use {
                    // Das Modell sagt selbst, welche Sprache es hört
                    val order = ask.languages.filter { it in LANGUAGES }.ifEmpty { listOf("en") }.sortedByDescending { from.logits[LANGUAGES.getValue(it)] }
                    val best = if (hint.isEmpty()) order.take(1) else order.take(2)
                    val most = 12 + sound.size / RATE * 8
                    val limit = if (hint.isEmpty()) -1.6f else -1.2f
                    val heard = best.mapNotNull { l -> write(m, cross, from, hint.size + 1, l, most, limit) }
                    if (heard.isEmpty()) null else Said(heard.sortedByDescending { it.score })
                }
            }
        }
    }

    /** Stand des Decoders nach einem Schritt. */
    private class State(private val result: OrtSession.Result, val logits: FloatArray) : AutoCloseable {
        val k get() = result[1] as OnnxTensor; val v get() = result[2] as OnnxTensor
        override fun close() = result.close()
    }
    private fun zeros() = OnnxTensor.createTensor(env, java.nio.ByteBuffer.allocateDirect(LAYERS * CONTEXT * WIDTH * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer(), longArrayOf(LAYERS.toLong(), 1, CONTEXT.toLong(), WIDTH.toLong()))

    private fun step(m: Model, cross: OrtSession.Result, tokens: LongArray, k: OnnxTensor, v: OnnxTensor, offset: Int): State =
        OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1, tokens.size.toLong())).use { t ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(offset.toLong())), longArrayOf(1)).use { o ->
                val r = m.decoder.run(mapOf("tokens" to t, "in_n_layer_self_k_cache" to k, "in_n_layer_self_v_cache" to v, "n_layer_cross_k" to cross[0] as OnnxTensor, "n_layer_cross_v" to cross[1] as OnnxTensor, "offset" to o))
                val all = (r[0] as OnnxTensor).floatBuffer; val out = FloatArray(VOCABULARY); all.position((tokens.size - 1) * VOCABULARY); all.get(out)
                State(r, out)
            }
        }

    private suspend fun write(m: Model, cross: OrtSession.Result, from: State, at: Int, language: String, most: Int, limit: Float): Heard? {
        // Nach dem Anfang nimmt der Decoder nur noch ein Wortstück auf einmal
        var s = step(m, cross, longArrayOf(LANGUAGES.getValue(language).toLong()), from.k, from.v, at); var offset = at + 1
        for (t in longArrayOf(WRITE, NO_TIMES)) { val next = try { step(m, cross, longArrayOf(t), s.k, s.v, offset++) } finally { s.close() }; s = next }
        val ids = ArrayList<Int>(); var sum = 0f; var n = 0; var cut: String? = null
        try {
            while (n < most && offset < CONTEXT - 1) {
                currentCoroutineContext().ensureActive()
                val l = s.logits; for (i in END + 1 until l.size) l[i] = -1e9f
                val best = l.indices.maxBy { l[it] }; sum += logSoftmax(l, best); n++
                if (best == END) break
                ids += best
                val t = m.pieces.text(ids); val r = if (ids.size > 5) repeats(t) else null
                if (r != null) { cut = t.take(r); break }
                val next = step(m, cross, longArrayOf(best.toLong()), s.k, s.v, offset++); s.close(); s = next
            }
        } finally { s.close() }
        val score = sum / maxOf(1, n)
        return clean(cut ?: m.pieces.text(ids), score, limit)?.let { Heard(it, language, score) }
    }

    companion object {
        private const val LAYERS = 12; private const val CONTEXT = 448; private const val WIDTH = 768; private const val VOCABULARY = 51865
        private const val END = 50257; private const val START = 50258; private const val WRITE = 50359L; private const val PREVIOUS = 50361; private const val NO_TIMES = 50363L
        private val LANGUAGES = mapOf("en" to 50259, "de" to 50261, "es" to 50262, "fr" to 50265, "it" to 50274, "pt" to 50267)
        /** Zum Auswählen in den Einstellungen. */
        val NAMES = linkedMapOf("de" to "German", "es" to "Spanish", "en" to "English", "pt" to "Portuguese", "fr" to "French", "it" to "Italian")
        private fun List<Int>.toLongArray() = LongArray(size) { this[it].toLong() }
    }
}
