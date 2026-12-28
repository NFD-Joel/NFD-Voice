package com.xaytag.app.core

import kotlin.math.sqrt

/** Teilt laufenden Ton an den Sprechpausen. Kurze Stücke versteht das Modell besser, und das erste Ergebnis kommt schon beim Sprechen. */
class Pauses(private val gap: Float = 0.65f, private val longest: Float = 24f, private val onPiece: (FloatArray) -> Unit) {
    private val step = RATE / 50
    private var hold = FloatArray(RATE * 40); private var size = 0
    private val loud = ArrayList<Float>()
    private var from = -1; private var last = -1; private var spoken = 0
    private var rest = FloatArray(0)
    /** 0 bis 1, für die Anzeige. */
    var level = 0f; private set
    val speaking get() = from >= 0

    fun add(sound: FloatArray, n: Int = sound.size) {
        val all = if (rest.isEmpty()) sound.copyOf(n) else rest + sound.copyOf(n)
        var i = 0
        while (i + step <= all.size) { frame(all, i); i += step }
        rest = all.copyOfRange(i, all.size)
    }

    private fun frame(s: FloatArray, at: Int) {
        if (size + step > hold.size) drop((size - RATE * 2) / step)
        System.arraycopy(s, at, hold, size, step); size += step
        var e = 0f; for (i in at until at + step) e += s[i] * s[i]
        val r = sqrt(e / step); loud += r
        val now = loud.takeLast(500)
        // Ruhe im Raum und lauteste Stelle der letzten zehn Sekunden
        val calm = now.sorted()[now.size / 6]; val peak = now.max()
        level = if (peak > 0) (r / maxOf(peak, 0.02f)).coerceIn(0f, 1f) else 0f
        val on = r > maxOf(minOf(calm * 3f, peak * 0.35f), peak * 0.06f, 0.0025f)
        val n = loud.size - 1
        if (on) { if (from < 0) { from = n; spoken = 0 }; last = n; spoken++ }
        if (from >= 0 && (n - last) * 0.02f >= gap) cut(last)
        else if (from >= 0 && (n - from) * 0.02f >= longest) {
            // Zu lang: an der leisesten Stelle der letzten Sekunden trennen
            val at2 = (n - 150..n).minBy { loud[it] }; cut(at2)
            if (n - at2 > 5) { from = 0; last = loud.size - 1; spoken = loud.size }
        }
    }

    private fun cut(end: Int) {
        val a = maxOf(0, from * step - RATE / 4); val b = minOf(size, (end + 1) * step + RATE / 4)
        val piece = hold.copyOfRange(a, b); val enough = spoken >= 9
        from = -1; spoken = 0
        // Etwas Vorlauf fürs nächste Stück behalten
        drop(maxOf(0, end + 1))
        if (enough) onPiece(even(piece))
    }
    private fun drop(frames: Int) {
        val n = minOf(frames, loud.size) ; if (n <= 0) return
        System.arraycopy(hold, n * step, hold, 0, size - n * step); size -= n * step
        repeat(n) { loud.removeAt(0) }
        if (from >= 0) { from = maxOf(0, from - n); last = maxOf(0, last - n) }
    }
    /** Was noch offen ist. */
    fun finish() { if (from >= 0) cut(last) }

    private fun even(p: FloatArray): FloatArray { val m = p.maxOf { kotlin.math.abs(it) }; return if (m < 1e-4f) p else FloatArray(p.size) { p[it] * 0.7f / m } }
}
