package com.xaytag.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.xaytag.app.ui.Root
import com.xaytag.app.ui.VoiceModel

/** Im Manifest starten die Icons über activity-alias. Der erste heißt .MainActivity und darf nie umbenannt werden. */
class AppActivity : ComponentActivity() {
    private val model: VoiceModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Sonst legt Android einen weißen Streifen hinter die drei Knöpfe.
        window.isNavigationBarContrastEnforced = false
        if (savedInstanceState == null) shared(intent)
        setContent { AppTheme { Root(model) } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); visit.end(); shared(intent) }
    private val visit = Visit(this)
    private fun shared(i: Intent) {
        if (i.action != Intent.ACTION_SEND || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        // Nur was eine andere App freigibt, nie Pfade in die eigenen Dateien
        IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == "content" }?.let { model.read(it); visit.start { model.screen != null } }
    }
}
