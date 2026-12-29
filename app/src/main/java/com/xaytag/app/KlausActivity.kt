package com.xaytag.app

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.xaytag.app.core.*
import com.xaytag.app.data.Ask
import com.xaytag.app.data.Hand
import com.xaytag.app.data.Listener
import com.xaytag.app.data.Report
import com.xaytag.app.ui.ChoosePanel
import com.xaytag.app.ui.ListenPanel
import com.xaytag.app.ui.copy
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Klaus hört einen Auftrag und öffnet die passende App, schon ausgefüllt. Ist er sich nicht sicher, fragt er. */
class KlausActivity : ComponentActivity() {
    private val app get() = application as App
    private val listener by lazy { Listener(app, lifecycleScope, onEnd = ::end) }
    private var plan by mutableStateOf<Plan?>(null)
    private var heard = emptyList<Heard>()
    /** Fehlt diese App, bietet Klaus die Adresse an. */
    private var missing by mutableStateOf<String?>(null)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (mayListen()) begin() else listener.error = "Allow the microphone for NFD Voice in Android's settings" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(); window.isNavigationBarContrastEnforced = false; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            AppTheme {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = ::finish), Alignment.BottomCenter) {
                    val sheet = Modifier.background(MaterialTheme.colorScheme.background, RoundedCornerShape(28.dp, 28.dp, 0.dp, 0.dp)).clickable(remember { MutableInteractionSource() }, null) {}.navigationBarsPadding().imePadding()
                    val p = plan
                    if (p != null) ChoosePanel(p, missing?.let { Hand.NAMES[it] }, sheet, ::finish, ::ask, { copy(this@KlausActivity, Hand.repo(missing!!)); finish() }) { heard = listOf(Heard(it.text, "", 0f)); go(it) }
                    else ListenPanel(listener, "Klaus is listening", sheet, ::finish, ::begin, "“Morgen um 15 Uhr Zahnarzt”, “lista de compras: pan, leche” or “timer 10 minutes”") { listener.finish() }
                }
            }
        }
        if (savedInstanceState == null) ask()
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); if (!listener.busy) ask() }

    private fun mayListen() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun ask() {
        plan = null; missing = null
        val notices = app.store.direct && !app.store.askedNotices && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (notices) app.store.askedNotices = true
        val need = listOfNotNull(Manifest.permission.RECORD_AUDIO.takeIf { !mayListen() }, if (notices) Manifest.permission.POST_NOTIFICATIONS else null)
        if (need.isEmpty()) begin() else permission.launch(need.toTypedArray())
    }
    private fun begin() { plan = null; listener.start(Ask(app.store.languages, KLAUS_WORDS), 2f) }
    private fun end() {
        if (isFinishing) return
        if (listener.said.isEmpty()) { if (listener.error == null) listener.error = "Nothing was understood"; return }
        val (p, h) = listener.said.toList().plan(LocalDateTime.now()); heard = h
        if (p.sure) go(p) else plan = p
    }
    private var busy = false
    private fun go(p: Plan) {
        if (busy) return
        if (!app.store.direct || p.what == What.OPEN) return open(p)
        busy = true
        lifecycleScope.launch {
            val done = withContext(Dispatchers.IO) { Hand.enter(applicationContext, p, heard) }
            busy = false
            if (done != null) { Report.show(applicationContext, Hand.app(p), done); finish() } else if (!isFinishing) open(p)
        }
    }
    /** Öffnet die App ausgefüllt, weil noch etwas fehlt oder der Nutzer es so will. */
    private fun open(p: Plan) {
        val i = Hand.intent(this, p, heard)
        if (runCatching { startActivity(i) }.isSuccess) finish() else { missing = Hand.app(p); plan = p }
    }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) { listener.cancel(); finish() } }
}

/** Kachel in den Schnelleinstellungen. */
class KlausTile : TileService() {
    override fun onStartListening() { qsTile?.apply { state = android.service.quicksettings.Tile.STATE_INACTIVE; updateTile() } }
    @Suppress("DEPRECATION") @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() = unlockAndRun {
        val i = Intent(this, KlausActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE)) else startActivityAndCollapse(i)
    }
}
