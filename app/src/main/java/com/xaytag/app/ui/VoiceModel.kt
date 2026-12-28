package com.xaytag.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xaytag.app.App
import com.xaytag.app.data.*

class Message(val text: String, val undo: (() -> Unit)? = null)
sealed interface Screen { data object Speak : Screen; data class Reading(val name: String) : Screen; data class Open(val id: String) : Screen; data object Settings : Screen }

class VoiceModel(app: Application) : AndroidViewModel(app) {
    val app = app as App; val store = this.app.store
    var screen by mutableStateOf<Screen?>(null)
    var message by mutableStateOf<Message?>(null)
    var selected by mutableStateOf(emptySet<String>())
    var search by mutableStateOf<String?>(null)
    private var file: String? = null
    val listener = Listener(this.app, viewModelScope, onEnd = ::end)

    fun speak() { file = null; screen = Screen.Speak; listener.start(Ask(store.languages)) }
    fun read(uri: Uri) {
        if (listener.busy) { message = Message("Wait until the current one is finished"); return }
        val name = runCatching { app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: "Audio"
        file = name; selected = emptySet(); screen = Screen.Reading(name); listener.start(Ask(store.languages)) { SoundFile(app, uri) }
    }
    private fun end() {
        val s = screen; if (s != Screen.Speak && s !is Screen.Reading) return
        val text = listener.text
        if (text.isBlank()) { if (listener.error == null) listener.error = "Nothing was understood"; return }
        screen = Screen.Open(store.add(text, file).id)
    }
    fun back() {
        when { screen == Screen.Speak || screen is Screen.Reading -> { listener.cancel(); screen = null }; screen != null -> screen = null; selected.isNotEmpty() -> selected = emptySet(); search != null -> search = null }
    }
    fun remove(ids: Set<String>) { val old = store.remove(ids); selected = emptySet(); if ((screen as? Screen.Open)?.id in ids) screen = null; message = Message(if (old.size == 1) "Deleted" else "${old.size} deleted") { store.back(old) } }
    fun shown(): List<Note> { val q = search?.trim().orEmpty(); return if (q.isEmpty()) store.notes else store.notes.filter { it.text.contains(q, true) || it.name?.contains(q, true) == true } }
}
