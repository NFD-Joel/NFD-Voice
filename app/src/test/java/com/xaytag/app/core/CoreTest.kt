package com.xaytag.app.core

import java.util.Base64
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    /** Vergleich mit der Rechnung, auf der das Modell gelernt hat. */
    @Test fun mel() {
        val s = FloatArray(16000) { (0.5 * sin(2 * PI * 440 * it / 16000) + 0.2 * sin(2 * PI * 2500 * it / 16000)).toFloat() }
        val (m, n) = Mel.of(s, 0.6f); assertEquals(162, n)
        for ((b, t, v) in listOf(Triple(0, 0, 0.9967f), Triple(10, 50, 1.3487f), Triple(11, 50, 1.4382f), Triple(45, 60, -0.5013f), Triple(79, 99, -0.472f), Triple(20, 140, -0.5618f))) assertEquals("$b $t", v, m[b * n + t], 0.02f)
        assertEquals(3000, Mel.of(FloatArray(16000 * 29)).second)
    }

    private fun tone(sec: Double, loud: Double = 0.3) = FloatArray((16000 * sec).toInt()) { (loud * sin(2 * PI * 220 * it / 16000) * (0.6 + 0.4 * sin(2 * PI * 4 * it / 16000))).toFloat() }
    private fun quiet(sec: Double) = FloatArray((16000 * sec).toInt()) { (0.002 * sin(it * 1.7) * sin(it * 0.013)).toFloat() }
    private fun cut(x: FloatArray, block: Int = 700): List<Double> { val out = ArrayList<Double>(); val p = Pauses { out += it.size / 16000.0 }; var i = 0; while (i < x.size) { val n = minOf(block, x.size - i); p.add(x.copyOfRange(i, i + n)); i += n }; p.finish(); return out }
    @Test fun pauses() {
        val r = cut(quiet(1.0) + tone(1.5) + quiet(1.0) + tone(2.0) + quiet(0.3) + tone(1.0) + quiet(1.2) + tone(0.06) + quiet(1.0) + tone(1.0)); assertEquals("$r", 3, r.size)
        assertEquals(1.9, r[0], 0.25); assertEquals(3.7, r[1], 0.3); assertEquals(1.2, r[2], 0.3)
        assertTrue(cut(quiet(8.0)).isEmpty()); assertTrue(cut(FloatArray(16000 * 3)).isEmpty())
        // Leise gesprochen, und sehr lang am Stück
        assertEquals(2, cut(quiet(0.5) + tone(1.0, 0.03) + quiet(1.0) + tone(1.0, 0.03) + quiet(1.0)).size)
        val long = cut(tone(70.0)); assertTrue("$long", long.size in 3..5 && long.all { it <= 26 } && long.sum() > 66)
        assertEquals(r, cut(quiet(1.0) + tone(1.5) + quiet(1.0) + tone(2.0) + quiet(0.3) + tone(1.0) + quiet(1.2) + tone(0.06) + quiet(1.0) + tone(1.0), 4096))
    }

    @Test fun pieces() {
        val p = Pieces(listOf("a", " a", "ñ", "na", "n", "f", "t", " naf", "ta").mapIndexed { i, s -> Base64.getEncoder().encodeToString(s.toByteArray()) + " $i" }.asSequence())
        assertEquals(listOf(7, 8), p.ids(" nafta")); assertEquals(" nafta", p.text(listOf(7, 8, 999))); assertEquals("ñ", p.text(p.ids("ñ")))
    }

    @Test fun cleaning() {
        for (t in listOf("", " ", "[Musik]", "*Musik*", "(Música)", ">>", "Ähm...", "Ähm, ähm.", "M", "Mm.", "Eh", "...", "Untertitel der Amara.org-Community", "Thanks for watching!")) assertNull(t, clean(t, -0.5f))
        for (t in listOf("50.000 Nafta", "Milch", "Este sábado", "Eher nicht", "Hm, vielleicht morgen", "80.726")) assertEquals(t, clean(" $t ", -0.5f)); assertNull(clean("für eine Erwärmung", -1.7f))
        assertEquals("50 mil nafta", "50 mil nafta 50 mil nafta".let { it.substring(0, repeats(it)!!) }.trim()); assertNull(repeats("7000 Brot und 4000 Butter")); assertNull(repeats("35.425 Toilettenpapier")); assertEquals("5.000 peaje,", "5.000 peaje, 5.000 peaje".let { t -> (12..t.length).firstNotNullOf { repeats(t.take(it))?.let { c -> t.take(c).trim() } } })
        assertEquals("Hallo. Wie geht es? Gut, danke", join(listOf("Hallo", "Wie geht es?", "Gut,", "danke"))); assertEquals(-0.6931f, logSoftmax(floatArrayOf(1f, 1f), 0), 0.001f)
        assertEquals("""{"format":1,"pieces":[[{"text":"a","language":"de","score":-0.5}]]}""", listOf(Said(listOf(Heard("a", "de", -0.5f)))).json().replace(Regex("\\s"), ""))
    }
}
