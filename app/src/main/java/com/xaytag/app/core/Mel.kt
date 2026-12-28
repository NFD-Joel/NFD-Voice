package com.xaytag.app.core

import kotlin.math.*

const val RATE = 16000

/** Rechnet Ton in das Bild um, das Whisper versteht: 80 Tonhöhen, 100 Spalten pro Sekunde. */
object Mel {
    const val BANDS = 80
    private const val N = 400
    private const val HOP = 160
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }
    private val sin = FloatArray(N) { sin(2 * PI * it / N).toFloat() }
    private val cos = FloatArray(N) { cos(2 * PI * it / N).toFloat() }
    /** Je Tonhöhe ab welcher Frequenz und mit welchem Gewicht. */
    private val bank: List<Pair<Int, FloatArray>> = run {
        fun mel(f: Double) = if (f < 1000) f * 3 / 200 else 15 + ln(f / 1000) / (ln(6.4) / 27)
        fun hz(m: Double) = if (m < 15) m * 200 / 3 else 1000 * exp((m - 15) * ln(6.4) / 27)
        val p = DoubleArray(BANDS + 2) { hz(mel(8000.0) * it / (BANDS + 1)) }
        (0 until BANDS).map { b ->
            val w = FloatArray(N / 2 + 1) { k -> val f = k * 40.0; (maxOf(0.0, minOf((f - p[b]) / (p[b + 1] - p[b]), (p[b + 2] - f) / (p[b + 2] - p[b + 1]))) * 2 / (p[b + 2] - p[b])).toFloat() }
            val from = w.indexOfFirst { it > 0 }.coerceAtLeast(0); from to w.copyOfRange(from, w.indexOfLast { it > 0 }.coerceAtLeast(from) + 1)
        }
    }

    /** Fourier für 400 Werte: 16 × 25, gemischt. */
    private fun fft(re: FloatArray, n: Int): FloatArray {
        if (n == 1) return floatArrayOf(re[0], 0f)
        val out = FloatArray(n * 2)
        if (n % 2 == 1) { val step = N / n; for (k in 0 until n) { var a = 0f; var b = 0f; for (i in 0 until n) { val t = (k * i * step) % N; a += re[i] * cos[t]; b -= re[i] * sin[t] }; out[2 * k] = a; out[2 * k + 1] = b }; return out }
        val h = n / 2; val e = fft(FloatArray(h) { re[2 * it] }, h); val o = fft(FloatArray(h) { re[2 * it + 1] }, h); val step = N / n
        for (k in 0 until h) {
            val c = cos[k * step]; val s = -sin[k * step]; val a = o[2 * k]; val b = o[2 * k + 1]; val x = c * a - s * b; val y = c * b + s * a
            out[2 * k] = e[2 * k] + x; out[2 * k + 1] = e[2 * k + 1] + y; out[2 * (k + h)] = e[2 * k] - x; out[2 * (k + h) + 1] = e[2 * k + 1] - y
        }
        return out
    }

    /** [tail] Sekunden Stille dahinter. Ganz ohne wiederholt sich das Modell gern, 30 wie im Original dauern zu lange. */
    fun of(sound: FloatArray, tail: Float = 6f): Pair<FloatArray, Int> {
        val frames = minOf(3000, (ceil((sound.size.toFloat() / RATE + tail) * 100).toInt() / 2) * 2 + 2)
        val out = FloatArray(BANDS * frames); val buf = FloatArray(N); var top = -10f
        // Vorn gespiegelt wie beim Lernen des Modells
        fun at(i: Int) = when { i < 0 -> sound.getOrElse(-i) { 0f }; i < sound.size -> sound[i]; else -> 0f }
        for (t in 0 until frames) {
            val start = t * HOP - N / 2
            if (start >= sound.size) { for (b in 0 until BANDS) out[b * frames + t] = -10f; continue }
            for (i in 0 until N) buf[i] = at(start + i) * window[i]
            val f = fft(buf, N)
            for (b in 0 until BANDS) { val (from, w) = bank[b]; var s = 0f; for (i in w.indices) { val k = from + i; s += w[i] * (f[2 * k] * f[2 * k] + f[2 * k + 1] * f[2 * k + 1]) }; val v = log10(maxOf(s, 1e-10f)); out[b * frames + t] = v; if (v > top) top = v }
        }
        for (i in out.indices) out[i] = (maxOf(out[i], top - 8) + 4) / 4
        return out to frames
    }
}
