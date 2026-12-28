package com.xaytag.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import com.xaytag.app.data.Ask
import com.xaytag.app.data.Listener
import kotlinx.coroutines.*

/** Tastatur nur zum Einsprechen. Was verstanden wurde, steht sofort im Textfeld der anderen App. */
class Keyboard : InputMethodService() {
    private val app get() = application as App
    private val scope = MainScope()
    private val listener by lazy { Listener(app, scope, onSaid = { put(it.best.text) }) }
    private var mic: ImageView? = null; private var status: TextView? = null; private var watch: Job? = null; private var asking = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    override fun onCreateInputView(): View {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val ground = getColor(R.color.ground); val key = if (dark) 0xFF26272A.toInt() else 0xFFFFFFFF.toInt(); val ink = if (dark) 0xFFE8E8EA.toInt() else 0xFF202124.toInt(); val soft = if (dark) 0xFFA8A9AD.toInt() else 0xFF5C5E63.toInt()
        fun button(icon: Int, name: String, hold: Boolean = false, act: () -> Unit) = ImageView(this).apply {
            setImageResource(icon); setColorFilter(ink); scaleType = ImageView.ScaleType.CENTER; background = shape(key, 14); contentDescription = name; layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
            setOnClickListener { act() }
            // Gedrückt halten löscht weiter
            if (hold) { var job: Job? = null; setOnTouchListener { v, e -> if (e.action == MotionEvent.ACTION_DOWN) job = scope.launch { delay(450); while (isActive) { act(); delay(70) } } else if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) { job?.cancel() }; v.onTouchEvent(e) } }
        }
        status = TextView(this).apply { setTextColor(soft); textSize = 15f; gravity = Gravity.CENTER; maxLines = 2; typeface = resources.getFont(R.font.figtree_medium) }
        mic = ImageView(this).apply { setImageResource(R.drawable.mic); scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(22), dp(22), dp(22), dp(22)); background = shape(0xFF3D679F.toInt(), 40); contentDescription = "Speak"; setOnClickListener { if (listener.on) listener.finish() else begin() } }
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(ground); setPadding(dp(8), dp(12), dp(8), dp(10))
            addView(status, LinearLayout.LayoutParams(-1, dp(44)))
            addView(FrameLayout(this@Keyboard).apply { addView(mic, FrameLayout.LayoutParams(dp(80), dp(80), Gravity.CENTER)) }, LinearLayout.LayoutParams(-1, dp(104)))
            addView(LinearLayout(this@Keyboard).apply {
                addView(button(R.drawable.keyboard, "Keyboard") { leave() })
                addView(button(R.drawable.space, "Space") { currentInputConnection?.commitText(" ", 1) }.apply { (layoutParams as LinearLayout.LayoutParams).weight = 2f })
                addView(button(R.drawable.backspace, "Delete", true) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) })
                addView(button(R.drawable.enter, "Enter") { enter() })
            }, LinearLayout.LayoutParams(-1, dp(52)))
        }
        // Unten liegt Androids eigene Leiste mit dem Tastaturwechsel darüber
        val bar = getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.windowInsets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
        rows.setPadding(dp(8), dp(12), dp(8), dp(10) + maxOf(bar, dp(48)))
        window.window?.apply { isNavigationBarContrastEnforced = false; val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS; insetsController?.setSystemBarsAppearance(if (dark) 0 else light, light) }
        watch?.cancel(); watch = scope.launch { snapshotFlow { listOf(listener.on, listener.waiting, listener.error) }.collect { show() } }
        return rows
    }

    private fun show() {
        status?.text = when { asking -> "Open NFD Voice once and allow the microphone"; listener.error != null -> listener.error; listener.on -> "Listening. Tap to stop."; listener.waiting > 0 -> "One moment"; else -> "Tap and speak" }
        mic?.setImageResource(if (listener.on) R.drawable.stop else R.drawable.mic); mic?.contentDescription = if (listener.on) "Stop" else "Speak"
    }
    private fun begin() {
        asking = checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        if (asking) { startActivity(Intent(this, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); show(); return }
        listener.start(Ask(app.store.languages))
    }
    private fun put(text: String) {
        val c = currentInputConnection ?: return; val before = c.getTextBeforeCursor(1, 0)?.lastOrNull()
        c.commitText((if (before == null || before.isWhitespace() || before in "([¿¡\"") "" else " ") + text, 1)
    }
    private fun enter() {
        val e = currentInputEditorInfo; val action = e.imeOptions and EditorInfo.IME_MASK_ACTION
        if (e.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) else currentInputConnection?.performEditorAction(action)
    }
    private fun leave() { listener.cancel(); if (!switchToPreviousInputMethod()) switchToNextInputMethod(false) }

    /** In Passwortfeldern nie zuhören. */
    private fun secret(e: EditorInfo): Boolean { val v = e.inputType and EditorInfo.TYPE_MASK_VARIATION; val c = e.inputType and EditorInfo.TYPE_MASK_CLASS; return c == EditorInfo.TYPE_CLASS_TEXT && (v == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD || v == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD) || c == EditorInfo.TYPE_CLASS_NUMBER && v == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD }
    override fun onStartInputView(info: EditorInfo, restarting: Boolean) { super.onStartInputView(info, restarting); asking = false; show(); if (!restarting && !listener.busy && !secret(info) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin() }
    override fun onFinishInputView(finishing: Boolean) { super.onFinishInputView(finishing); listener.cancel() }
    override fun onEvaluateFullscreenMode() = false
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
