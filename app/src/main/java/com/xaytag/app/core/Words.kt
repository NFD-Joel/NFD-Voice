package com.xaytag.app.core

import java.util.Base64
import kotlin.math.exp
import kotlin.math.ln

/** Die Wortstücke des Modells. */
class Pieces(lines: Sequence<String>) {
    private val text = HashMap<Int, ByteArray>(); private val index = HashMap<String, Int>(); private var longest = 1
    init { lines.forEach { l -> val p = l.split(' '); if (p.size == 2) { val b = runCatching { Base64.getDecoder().decode(p[0]) }.getOrNull(); if (b != null) { val n = p[1].toInt(); text[n] = b; index[String(b, Charsets.ISO_8859_1)] = n; longest = maxOf(longest, b.size) } } } }
    fun text(ids: List<Int>): String { val o = java.io.ByteArrayOutputStream(); ids.forEach { i -> text[i]?.let(o::write) }; return String(o.toByteArray(), Charsets.UTF_8).replace("\uFFFD", "") }
    fun ids(s: String): List<Int> {
        val b = String(s.toByteArray(), Charsets.ISO_8859_1); val out = ArrayList<Int>(); var i = 0
        while (i < b.length) { var n = minOf(longest, b.length - i); while (n > 0 && b.substring(i, i + n) !in index) n--; if (n == 0) { i++; continue }; out += index.getValue(b.substring(i, i + n)); i += n }
        return out
    }
}

/** Eine Lesart. [score] ist die mittlere Sicherheit je Wortstück, 0 wäre ganz sicher. */
data class Heard(val text: String, val language: String, val score: Float)
/** Was in einem Stück zwischen zwei Pausen gesagt wurde, beste Lesart zuerst. */
data class Said(val heard: List<Heard>) { val best get() = heard.first() }

private val NOISE = Regex("[\\[(*♪].*[])*♪]|>>.*|\\W*")
private val FILLER = Regex("(ä+h*m*|e+h*m*|h+m+|m+|ö+h*m*|u+h*m+|este)([.,… ]+(ä+h*m*|e+h*m*|h+m+|m+|ö+h*m*|u+h*m+))*[.,… ]*", RegexOption.IGNORE_CASE)
/** Was Whisper bei Stille gern erfindet, aus Untertiteln gelernt. */
private val GHOST = Regex("(untertitel|subt[ií]tulos|amara\\.org|thanks for watching|gracias por ver|vielen dank f[üu]r|www\\.)", RegexOption.IGNORE_CASE)

/** Räumt eine Lesart auf, null heißt: Da war nichts Verwertbares. */
fun clean(text: String, score: Float, limit: Float = -1.6f): String? {
    val t = text.trim().replace(Regex("\\s+"), " ")
    if (t.isEmpty() || NOISE.matches(t) || FILLER.matches(t) || GHOST.containsMatchIn(t)) return null
    if (score < limit) return null
    return t
}

/** Beginnt das Modell sich zu wiederholen, kommt die Stelle zurück, ab der es überflüssig ist. */
fun repeats(t: String): Int? {
    val n = t.length
    for (len in 6..(n + 1) / 2) {
        val a = t.substring(maxOf(0, n - 2 * len), n - len); val b = t.substring(n - len)
        fun plain(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()
        if (a == b || plain(a).length >= 5 && plain(a) == plain(b)) return n - len
    }
    return null
}

fun logSoftmax(v: FloatArray, at: Int): Float { val m = v.max(); var s = 0.0; for (x in v) s += exp((x - m).toDouble()); return (v[at] - m - ln(s)).toFloat() }

/** Fügt Stücke zu lesbarem Text zusammen. */
fun join(parts: List<String>): String = parts.fold("") { a, b -> if (a.isEmpty()) b else if (a.last() in ".!?…,;:") "$a $b" else if (b.first().isUpperCase() || b.first() == '¿' || b.first() == '¡') "$a. $b" else "$a $b" }

/** So geht das Ergebnis an andere Apps. */
fun List<Said>.json(): String = Json.write(linkedMapOf("format" to 1, "pieces" to map { s -> s.heard.map { linkedMapOf("text" to it.text, "language" to it.language, "score" to it.score.toDouble()) } }))
