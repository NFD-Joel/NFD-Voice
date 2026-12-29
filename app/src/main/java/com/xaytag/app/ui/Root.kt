package com.xaytag.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.xaytag.app.BuildConfig
import com.xaytag.app.R
import com.xaytag.app.data.Engine
import com.xaytag.app.data.Note
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun copy(context: Context, text: String) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Text", text))
fun share(context: Context, text: String) = context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
private fun whenOf(n: Note): String { val t = Instant.ofEpochMilli(n.time).atZone(ZoneId.systemDefault()); val today = LocalDate.now(); val time = t.format(DateTimeFormatter.ofPattern("HH:mm")); return when (t.toLocalDate()) { today -> "Today, $time"; today.minusDays(1) -> "Yesterday, $time"; else -> t.format(DateTimeFormatter.ofPattern(if (t.year == today.year) "d MMM, HH:mm" else "d MMM yyyy", Locale.ENGLISH)) } }

@Composable
fun Root(model: VoiceModel) {
    val context = LocalContext.current; val snack = remember { SnackbarHostState() }; val message = model.message
    LaunchedEffect(message) { if (message == null) return@LaunchedEffect; if (snack.showSnackbar(message.text, "Undo".takeIf { message.undo != null }, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) message.undo?.invoke(); if (model.message === message) model.message = null }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) model.speak() else model.message = Message("Allow the microphone in Android's settings to speak") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.read(it) }
    fun speak() { if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) model.speak() else mic.launch(Manifest.permission.RECORD_AUDIO) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            when (val s = model.screen) {
                Screen.Speak -> Speak(model) { speak() }
                is Screen.Reading -> Reading(model, s.name)
                is Screen.Open -> model.store.notes.firstOrNull { it.id == s.id }?.let { key(s.id) { TextScreen(model, it) } }
                Screen.Settings -> SettingsScreen(model)
                null -> Home(model, { speak() }) { runCatching { pick.launch(arrayOf("audio/*", "video/*", "application/ogg")) }.onFailure { model.message = Message("Android's file picker is not available") } }
            }
        }
        BackHandler(model.screen != null || model.selected.isNotEmpty() || model.search != null, model::back)
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 84.dp))
    }
}

@Composable
private fun Home(model: VoiceModel, onSpeak: () -> Unit, onFile: () -> Unit) {
    val context = LocalContext.current; val colors = MaterialTheme.colorScheme; val notes = model.shown(); val list = rememberLazyListState(); val chosen = model.selected
    Column(Modifier.fillMaxSize()) {
        if (model.search != null) SearchBar(model) else Header(if (chosen.isEmpty()) "Voice" else "${chosen.size} selected", if (chosen.isEmpty()) model.store.languages.joinToString { Engine.NAMES.getValue(it) } else "Hold and drag to select more") {
            IconButton({ model.search = "" }) { Icon(painterResource(R.drawable.search), "Search") }
            IconButton({ model.screen = Screen.Settings }) { Icon(painterResource(R.drawable.settings), "Settings") }
        }
        if (notes.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(if (model.search.isNullOrBlank()) "Speak and get text" else "Nothing found", style = MaterialTheme.typography.titleLarge)
            if (model.search.isNullOrBlank()) Text("You can mix languages from one sentence to the next. Everything is understood on this phone, nothing is sent.", Modifier.padding(top = 8.dp), color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        else LazyColumn(Modifier.weight(1f).dragSelect(list, notes.map { it.id }, chosen, { at -> list.indexAt(at)?.let { notes.getOrNull(it)?.id } }) { model.selected = it }, list, PaddingValues(12.dp, 0.dp, 12.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notes, { it.id }) { n ->
                val on = n.id in chosen
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.surfaceContainerLow).then(if (on) Modifier.border(2.dp, colors.primary, RoundedCornerShape(22.dp)) else Modifier).clickable { if (chosen.isEmpty()) model.screen = Screen.Open(n.id) else model.selected = if (on) chosen - n.id else chosen + n.id }.semantics { selected = on }.padding(18.dp, 14.dp)) {
                    Text(n.text, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(listOfNotNull(whenOf(n), n.name).joinToString(", "), Modifier.padding(top = 5.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (chosen.isEmpty()) Actions { Action(R.drawable.mic, "Speak", colors.primary, onClick = onSpeak); Action(R.drawable.klaus, "Klaus") { context.startActivity(Intent(context, com.xaytag.app.KlausActivity::class.java)) }; Action(R.drawable.file, "Audio file", onClick = onFile) }
        else {
            val all = model.store.notes.filter { it.id in chosen }.joinToString("\n\n") { it.text }
            Actions { Action(R.drawable.copy, "Copy") { copy(context, all); model.selected = emptySet() }; Action(R.drawable.share, "Share") { share(context, all) }; Action(R.drawable.trash, "Delete", colors.error) { model.remove(chosen) }; Action(R.drawable.close, "Cancel") { model.selected = emptySet() } }
        }
    }
}

@Composable
private fun SearchBar(model: VoiceModel) {
    val focus = remember { FocusRequester() }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp, 10.dp, 12.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ model.search = null }) { Icon(painterResource(R.drawable.back), "Back") }
        OutlinedTextField(model.search.orEmpty(), { model.search = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true, placeholder = { Text("Search") }, shape = RoundedCornerShape(18.dp))
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun Speak(model: VoiceModel, onAgain: () -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.Bottom) {
    ListenPanel(model.listener, "Speak now", Modifier.navigationBarsPadding(), model::back, onAgain) { model.listener.finish() }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.listener.finish() }
}

@Composable
private fun Reading(model: VoiceModel, name: String) = Column(Modifier.fillMaxSize()) {
    val l = model.listener; val scroll = rememberScrollState()
    BackHeader(if (l.busy) "Reading" else "Audio file", name, model::back)
    if (l.busy) LinearProgressIndicator({ l.progress }, Modifier.fillMaxWidth().padding(20.dp, 6.dp))
    LaunchedEffect(l.said.size) { scroll.scrollTo(scroll.maxValue) }
    Text(l.error?.takeIf { !l.busy } ?: l.text, Modifier.weight(1f).verticalScroll(scroll).padding(20.dp, 12.dp), style = MaterialTheme.typography.bodyLarge)
    Actions { Action(R.drawable.close, if (l.busy) "Stop" else "Close", onClick = model::back) }
}

@Composable
private fun TextScreen(model: VoiceModel, n: Note) {
    val context = LocalContext.current; var text by remember { mutableStateOf(n.text) }; val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().imePadding()) {
        BackHeader("Text", listOfNotNull(whenOf(n), n.name).joinToString(", "), model::back)
        BasicTextField(text, { text = it; model.store.change(n.id, it) }, Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp, 8.dp), textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground), cursorBrush = SolidColor(colors.primary))
        Actions { Action(R.drawable.copy, "Copy", colors.primary) { copy(context, text) }; Action(R.drawable.share, "Share") { share(context, text) }; Action(R.drawable.trash, "Delete") { model.remove(setOf(n.id)) } }
    }
}

@Composable
private fun SettingsScreen(model: VoiceModel) {
    val context = LocalContext.current; val store = model.store
    fun usable() = context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == context.packageName }
    var enabled by remember { mutableStateOf(usable()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { enabled = usable() }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Settings", null, model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 80.dp)) {
            item { SectionTitle("Languages you speak") }
            item { Card { Engine.NAMES.forEach { (id, name) -> val on = id in store.languages; Line(null, name, null, Modifier.toggleable(on, role = Role.Switch) { store.language(id, it) }) { Switch(on, null) } } } }
            item { Text("Fewer languages means fewer mix-ups.", Modifier.padding(12.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            item { SectionTitle("Klaus") }
            item { Card {
                val pm = context.packageManager; val own = android.content.ComponentName(context, "com.xaytag.app.KlausLauncher"); var icon by remember { mutableStateOf(pm.getComponentEnabledSetting(own) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) }
                Line(null, "Enter right away", "Klaus saves by himself and tells you at the top of the screen. Tap the message to edit, or undo it. If off, he only fills in the app.", Modifier.toggleable(model.store.direct, role = Role.Switch, onValueChange = model.store::enterDirectly)) { Switch(model.store.direct, null, Modifier.padding(start = 12.dp)) }
                fun go(action: String) { runCatching { context.startActivity(Intent(action)) }.recoverCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
                Line(R.drawable.klaus, "Hold both volume keys", "Tap here, choose Klaus in the list, turn on the shortcut and pick the volume keys. Klaus gets no access to your screen.", onClick = { go(Settings.ACTION_ACCESSIBILITY_SETTINGS) })
                if (android.os.Build.VERSION.SDK_INT >= 33) Line(null, "Add the quick settings tile", "Swipe down from the top and tap Klaus", onClick = {
                    context.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(android.content.ComponentName(context, com.xaytag.app.KlausTile::class.java), "Klaus", android.graphics.drawable.Icon.createWithResource(context, R.drawable.klaus), context.mainExecutor) { r -> if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) model.message = Message("The tile is already there") else if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) model.message = Message("Tile added") }
                })
                Line(null, "Swipe from a bottom corner", "Choose NFD Voice as digital assistant. With gesture navigation, also turn on “Swipe to invoke assistant” in Android's navigation settings.", onClick = { go(Settings.ACTION_VOICE_INPUT_SETTINGS) })
                Line(null, "Klaus on the home screen", "A separate icon in the app list", Modifier.toggleable(icon, role = Role.Switch) { icon = it; pm.setComponentEnabledSetting(own, if (it) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }) { Switch(icon, null, Modifier.padding(start = 12.dp)) }
                Line(null, "What Klaus can do", "Events, tasks, notes, checklists, expenses, alarms and timers, in German, Spanish and English. When he is not sure, he asks.")
            } }
            item { SectionTitle("Speak in other apps") }
            item { Card {
                Line(R.drawable.keyboard, "Voice typing", if (enabled) "On. Use the microphone key of your keyboard, or the keyboard switch at the bottom." else "Off. Turn on NFD Voice in Android's keyboard list.", onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } })
                Line(R.drawable.share, "Audio from other apps", "Share a voice message or a recording to NFD Voice to read it.")
            } }
            item { SectionTitle("Appearance") }
            item { Card { val icon = rememberAppIcon("com.xaytag.app.MainActivity", "com.xaytag.app.Icon"); var now by remember { mutableStateOf(icon.current) }; IconPicker("App icon", R.drawable.ic_fg, icon, now) { now = it } } }
            item { SectionTitle("About") }
            item { Card { Line(null, "NFD Voice ${BuildConfig.VERSION_NAME}", "No internet, no Google services. Sound is never stored. Speech model: Whisper small by OpenAI.") } }
        }
    }
}
