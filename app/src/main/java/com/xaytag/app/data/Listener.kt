package com.xaytag.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xaytag.app.App
import com.xaytag.app.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Hört zu und versteht schon während des Sprechens. Von allen Ansichten und der Tastatur benutzt. */
class Listener(private val app: App, private val scope: CoroutineScope, private val onSaid: (Said) -> Unit = {}, private val onEnd: () -> Unit = {}) {
    val said = mutableStateListOf<Said>()
    var on by mutableStateOf(false); private set
    var level by mutableFloatStateOf(0f); private set
    var progress by mutableFloatStateOf(0f); private set
    /** Stücke, die noch verstanden werden müssen. */
    var waiting by mutableIntStateOf(0); private set
    var error by mutableStateOf<String?>(null)
    val busy get() = on || waiting > 0
    private var job: Job? = null
    @Volatile private var stop = false

    /** [quiet]: hört nach dieser Pause in Sekunden von selbst auf. */
    fun start(ask: Ask, quiet: Float? = null, from: () -> Source = app.sound) {
        if (busy) return
        said.clear(); error = null; progress = 0f; on = true; stop = false; app.engine.warm()
        job = scope.launch {
            val pieces = Channel<FloatArray>(if (from === app.sound) Channel.UNLIMITED else 3)
            val rec = launch(Dispatchers.IO) {
                try {
                    from().use { src ->
                        val buf = FloatArray(1600); var spoke = false; var still = 0; var shown = 0L
                        val p = Pauses { spoke = true; scope.launch(Dispatchers.Main.immediate) { waiting++ }; runBlocking { runCatching { pieces.send(it) } } }
                        while (!stop && isActive) {
                            val n = src.read(buf); if (n < 0) break
                            if (n == 0) { delay(10); continue }
                            p.add(buf, n)
                            still = if (p.speaking) 0 else still + n
                            if (quiet != null && (spoke && still > quiet * RATE || still > 12 * RATE)) break
                            val now = System.currentTimeMillis(); if (now - shown > 60) { shown = now; val l = p.level; scope.launch(Dispatchers.Main) { if (on) level = l; if (src is SoundFile) progress = src.progress } }
                        }
                        p.finish()
                    }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { withContext(Dispatchers.Main) { error = e.message ?: "The microphone is not available" } } finally { pieces.close(); withContext(NonCancellable + Dispatchers.Main) { on = false; level = 0f; progress = 1f } }
            }
            try { for (x in pieces) {
                val s = try { app.engine.hear(x, ask) } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.e("NFD", "hear", e); error = "The speech model could not run. It needs about 1 GB of free memory."; null }
                if (s != null) { said += s; onSaid(s) }
                waiting = maxOf(0, waiting - 1)
            } } finally { pieces.cancel() }
            rec.join(); waiting = 0; onEnd()
        }
    }
    /** Aufhören zu hören, der Rest wird noch verstanden. */
    fun finish() { stop = true }
    fun cancel() { stop = true; job?.cancel(); job = null; on = false; waiting = 0; level = 0f }
    val text get() = join(said.map { it.best.text })
}
