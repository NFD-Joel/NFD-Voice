package com.xaytag.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xaytag.app.core.Json
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.*

/** Ein gesprochener Text. [name] ist die Datei, aus der er kommt. */
data class Note(val id: String, val time: Long, val text: String, val name: String? = null)

class Store(context: Context) {
    private val file = File(context.filesDir, "texts.json"); private val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    val notes = mutableStateListOf<Note>()
    var languages by mutableStateOf(prefs.getString("languages", null)?.split(',')?.filter { it in Engine.NAMES }?.ifEmpty { null } ?: listOf("de", "es", "en").let { a -> val l = Locale.getDefault().language; if (l in Engine.NAMES && l !in a) a + l else a }); private set

    /** Klaus trägt gleich ein, statt die App nur auszufüllen. */
    var direct by mutableStateOf(prefs.getBoolean("direct", true)); private set
    fun enterDirectly(on: Boolean) { direct = on; prefs.edit().putBoolean("direct", on).apply() }
    /** Nach Benachrichtigungen fragt Klaus nur einmal von sich aus. */
    var askedNotices get() = prefs.getBoolean("askedNotices", false); set(v) = prefs.edit().putBoolean("askedNotices", v).apply()

    init {
        // Eine kaputte Datei nie überschreiben, sondern beiseitelegen
        if (file.exists()) runCatching { ((Json.read(file.readText()) as Map<*, *>)["texts"] as List<*>).map { val m = it as Map<*, *>; Note(m["id"] as String, (m["time"] as Number).toLong(), m["text"] as String, m["name"] as? String) } }.onSuccess { notes += it }.onFailure { file.renameTo(File(file.path + ".broken-" + System.currentTimeMillis())) }
    }
    fun language(l: String, on: Boolean) { val n = Engine.NAMES.keys.filter { if (it == l) on else it in languages }; if (n.isEmpty()) return; languages = n; prefs.edit().putString("languages", n.joinToString(",")).apply() }

    fun add(text: String, name: String? = null): Note = Note(UUID.randomUUID().toString(), System.currentTimeMillis(), text, name).also { notes.add(0, it); save() }
    fun change(id: String, text: String) { val i = notes.indexOfFirst { it.id == id }; if (i >= 0 && notes[i].text != text) { notes[i] = notes[i].copy(text = text); save() } }
    fun remove(ids: Set<String>): List<Note> { val gone = notes.filter { it.id in ids }; notes.removeAll { it.id in ids }; save(); return gone }
    fun back(old: List<Note>) { notes += old.filter { o -> notes.none { it.id == o.id } }; notes.sortByDescending { it.time }; save() }
    private fun save() { val text = Json.write(linkedMapOf("format" to 1, "texts" to notes.map { linkedMapOf("id" to it.id, "time" to it.time, "text" to it.text, "name" to it.name) })); scope.launch { val t = File(file.path + ".new"); t.writeText(text); t.renameTo(file) } }
}
