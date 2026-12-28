package com.xaytag.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.xaytag.app.core.json
import com.xaytag.app.data.Ask
import com.xaytag.app.data.Listener
import com.xaytag.app.ui.ListenPanel
import java.util.Locale

/**
 * Feld zum Sprechen für andere Apps. Es nimmt nur auf, solange es zu sehen ist.
 *
 * com.xaytag.voice.LISTEN: "words" Beispiele, was gesagt werden könnte, "title" Überschrift. Zurück kommt "result" (JSON aus core/Words.kt).
 * android.speech.action.RECOGNIZE_SPEECH: wie von Android vorgegeben, hört nach einer Pause von selbst auf.
 */
class ListenActivity : ComponentActivity() {
    private val app get() = application as App
    private var ended = false
    private val listener by lazy { Listener(app, lifecycleScope, onEnd = ::end) }
    private val own get() = intent.action == LISTEN
    private val ask by lazy {
        val said = intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.let { Locale.forLanguageTag(it.replace('_', '-')).language }
        Ask(if (!own && said in app.store.languages) listOf(said!!) else app.store.languages, if (own) intent.getStringExtra("words").orEmpty().take(1500) else "")
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) begin() else { listener.error = "Allow the microphone for NFD Voice in Android's settings" } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(); window.isNavigationBarContrastEnforced = false; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setResult(RESULT_CANCELED)
        val title = intent.getStringExtra("title") ?: intent.getStringExtra(RecognizerIntent.EXTRA_PROMPT) ?: "Speak now"
        setContent {
            AppTheme {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, enabled = listener.said.isEmpty(), onClick = ::finish), Alignment.BottomCenter) {
                    ListenPanel(listener, title.take(80), Modifier.background(MaterialTheme.colorScheme.background, RoundedCornerShape(28.dp, 28.dp, 0.dp, 0.dp)).clickable(remember { MutableInteractionSource() }, null) {}.navigationBarsPadding(), ::finish, ::begin) { listener.finish(); if (!listener.busy) end() }
                }
            }
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun begin() = listener.start(ask, if (own) null else 1.6f)
    private fun end() {
        if (ended || isFinishing) return
        // Nichts verstanden: offen lassen, damit man es noch einmal versuchen kann
        if (listener.said.isEmpty()) { if (listener.error == null) listener.error = "Nothing was understood"; return }
        ended = true
        val out = Intent().putExtra("result", listener.said.toList().json()).putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(listener.text)).putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, floatArrayOf(0.9f))
        setResult(RESULT_OK, out); finish()
    }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations && listener.on) { listener.cancel(); finish() } }

    companion object { const val LISTEN = "com.xaytag.voice.LISTEN" }
}
