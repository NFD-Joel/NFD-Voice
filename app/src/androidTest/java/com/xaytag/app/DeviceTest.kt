package com.xaytag.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import com.xaytag.app.core.*
import com.xaytag.app.data.*
import com.xaytag.app.ui.VoiceModel
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** Bedient die App wie ein Nutzer. Gesprochen wird mit künstlichen Stimmen, alle Beträge sind erfunden. Bilder landen auf dem Zweig "shots", bei Fehlern als FAIL-*.png. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context: Context = inst.targetContext
    private val app = context.applicationContext as App
    private val device = UiDevice.getInstance(inst)
    private val shots = File(context.filesDir, "shots").apply { mkdirs() }

    @get:Rule val onFailure = object : TestWatcher() { override fun failed(e: Throwable?, d: Description) { device.takeScreenshot(File(shots, "FAIL-${d.methodName}.png")) } }

    @Before fun clean() {
        inst.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO); inst.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        device.executeShellCommand("cmd uimode night no")
        main { app.store.remove(app.store.notes.map { it.id }.toSet()) }
    }
    private fun <T> main(work: () -> T): T { var out: Result<T>? = null; inst.runOnMainSync { out = runCatching(work) }; return out!!.getOrThrow() }
    private fun wav(name: String): FloatArray { val b = inst.context.assets.open(name).use { it.readBytes() }; val s = ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); return FloatArray(s.remaining()) { s.get() / 32768f } }
    /** Spielt eine Datei statt des Mikrofons, in echter Geschwindigkeit. */
    private fun play(name: String, end: Boolean = true) { val x = wav(name); app.sound = { object : Source { var at = 0; override fun read(into: FloatArray): Int { Thread.sleep(100); if (at >= x.size) { if (end && at > x.size + RATE) return -1; at += into.size; into.fill(0f); return into.size }; val n = minOf(into.size, x.size - at); x.copyInto(into, 0, at, at + n); at += n; return n }; override fun close() {} } } }
    private fun launch() { context.startActivity(Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); obj("Speak") }
    private fun shot(name: String) { Thread.sleep(700); device.takeScreenshot(File(shots, "$name.png")) }
    private fun find(t: String): UiObject2? = inst.uiAutomation.clearCache().let { device.findObject(By.desc(t).pkg(context.packageName)) ?: device.findObject(By.text(t).pkg(context.packageName)) }
    private fun obj(t: String, sec: Int = 8): UiObject2 { repeat(sec * 5) { find(t)?.let { return it }; device.findObject(By.pkg("android").text("Wait"))?.click(); Thread.sleep(200) }; throw AssertionError("'$t' nicht gefunden") }
    private fun until(what: String, sec: Int, ok: () -> Boolean) { repeat(sec * 5) { if (main(ok)) return; Thread.sleep(200) }; throw AssertionError("$what kam nicht") }
    private fun note(s: String) { Log.e("NFD", s) }

    @Test fun a_expenses() = runBlocking {
        val parts = ArrayList<FloatArray>(); Pauses { parts += it }.apply { add(wav("ausgaben.wav")); finish() }
        val words = "Peaje, nafta, pan, leche, Milch, Brot, Butter, Toilettenpapier, papel higiénico. 10.000 peaje. 25.000 Brot und Milch. 60.000 nafta."
        val all = StringBuilder()
        for (p in parts) { val t = System.nanoTime(); val s = app.engine.hear(p, Ask(listOf("de", "es"), words)); note("%.1f s Ton, %.1f s Rechnen: %s".format(p.size / 16000.0, (System.nanoTime() - t) / 1e9, s?.heard)); all.append(s?.heard?.joinToString(" ") { it.text }.orEmpty()).append(" | ") }
        val t = all.toString().replace(".", ""); for (x in listOf("20000", "12500", "38000", "7000", "4000")) assertTrue("$x fehlt: $t", x in t)
    }

    @Test fun b_dictate() {
        play("diktat.wav", end = false); launch(); shot("00-leer"); obj("Speak").click(); obj("Done"); Thread.sleep(2500); shot("01-sprechen")
        until("Text", 90) { model().listener.said.size >= 2 }; shot("02-verstanden"); obj("Done").click(); obj("Copy", 60); shot("03-text")
        val n = main { app.store.notes.single() }; note("Diktat: ${n.text}"); assertTrue(n.text, n.text.length > 40)
        main { app.store.add("Morgen um acht den Motor von der Pumpe abholen und die Lager bestellen."); app.store.add("La reunión empieza a las nueve. Traer las medidas del tablero.", "PTT-20261228-WA0003.opus"); model().screen = null }
        obj("Audio file"); shot("04-liste"); device.executeShellCommand("cmd uimode night yes"); Thread.sleep(1500); shot("05-liste-dunkel"); device.executeShellCommand("cmd uimode night no"); Thread.sleep(1500)
        obj("Settings").click(); obj("German"); shot("06-einstellungen"); device.pressBack(); obj("Search").click(); obj("Back"); shot("07-suche")
    }

    @Test fun c_listen() {
        play("ausgaben.wav", end = false)
        val i = Intent(ListenActivity.LISTEN).setPackage(context.packageName).putExtra("words", "Milch, Brot, Butter, nafta, peaje. 10.000 peaje. 25.000 Brot und Milch.").putExtra("title", "What did you spend?")
        ActivityScenario.launchActivityForResult<ListenActivity>(i).use { s -> obj("What did you spend?"); Thread.sleep(16000); shot("10-feld"); obj("Done").click(); val r = s.result; assertEquals(Activity.RESULT_OK, r.resultCode); val j = r.resultData.getStringExtra("result")!!; note(j.replace(Regex("\\s+"), " ")); assertTrue(j, ((Json.read(j) as Map<*, *>)["pieces"] as List<*>).size >= 3) }
    }

    @Test fun d_recognize() {
        play("diktat.wav", end = false)
        ActivityScenario.launchActivityForResult<ListenActivity>(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).setPackage(context.packageName)).use { s -> val r = s.result; assertEquals(Activity.RESULT_OK, r.resultCode); assertTrue(r.resultData.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)!!.single().length > 15) }
    }

    @Test fun e_keyboard() {
        play("diktat.wav"); val id = "${context.packageName}/com.xaytag.app.Keyboard"
        device.executeShellCommand("ime enable $id"); device.executeShellCommand("ime set $id"); launch(); main { model().screen = com.xaytag.app.ui.Screen.Open(app.store.add("").id) }
        obj("Share"); device.click(device.displayWidth / 2, device.displayHeight / 4); obj("Stop"); shot("20-tastatur")
        until("Text im Feld", 90) { app.store.notes.first().text.length > 40 }; obj("Speak", 30); shot("21-tastatur-text"); note("Tastatur: " + main { app.store.notes.first().text })
        val before = main { app.store.notes.first().text.length }; obj("Delete"); device.findObjects(By.desc("Delete").pkg(context.packageName)).last().click(); until("Löschen", 5) { app.store.notes.first().text.length == before - 1 }
        device.executeShellCommand("cmd uimode night yes"); Thread.sleep(2500); shot("22-tastatur-dunkel"); device.executeShellCommand("ime reset")
    }

    private fun other(app: String, t: String, sec: Int = 60): UiObject2 { repeat(sec * 4) { inst.uiAutomation.clearCache(); device.findObject(By.pkg(app).textContains(t))?.let { return it }; Thread.sleep(250) }; throw AssertionError("'$t' in $app nicht gefunden") }
    /** Die Meldung oben im Bild. */
    private fun banner(t: String, sec: Int = 60): UiObject2 { repeat(sec * 5) { inst.uiAutomation.clearCache(); device.findObject(By.pkg("com.android.systemui").textContains(t))?.let { return it }; Thread.sleep(200) }; throw AssertionError("Meldung '$t' fehlt") }
    private fun klaus() = context.startActivity(Intent(context, KlausActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    @Test fun g_klaus() {
        // Über die Assistent-Taste, wie mit dem Ein-Aus-Knopf
        note("Assistent: " + device.executeShellCommand("cmd role add-role-holder android.app.role.ASSISTANT ${context.packageName}") + device.executeShellCommand("cmd role get-role-holders android.app.role.ASSISTANT"))
        play("klaus-termin.wav", end = false); device.pressHome(); Thread.sleep(1000); device.executeShellCommand("input keyevent KEYCODE_ASSIST"); obj("Klaus is listening", 15); shot("40-klaus")
        // Er trägt selbst ein und meldet es oben, der Startbildschirm bleibt
        banner("Zahnarzt"); shot("41-meldung"); banner("Zahnarzt").click(); other("com.xaytag.calendar", "Zahnarzt"); Thread.sleep(1500); shot("42-kalender"); device.pressBack(); device.pressHome()
        play("klaus-liste.wav", end = false); klaus(); banner("Einkaufsliste"); shot("43-meldung-liste"); banner("Einkaufsliste").click(); other("com.xaytag.notes", "Milch"); Thread.sleep(1200); shot("44-liste"); device.pressHome()
        play("klaus-timer.wav", end = false); klaus(); banner("Timer"); shot("45-meldung-timer"); (device.findObject(By.pkg("com.android.systemui").text("Undo")) ?: device.findObject(By.pkg("com.android.systemui").text("UNDO")))!!.click(); banner("Undone"); shot("46-zurueck"); device.pressHome()
        play("klaus-geld.wav", end = false); klaus(); banner("30.000"); shot("47-meldung-geld"); banner("30.000").click(); other("com.xaytag.budget", "30"); Thread.sleep(1500); shot("48-geld"); device.pressHome()
        // Auf Wunsch wie früher nur ausfüllen, und ohne die App deren Adresse
        main { app.store.enterDirectly(false) }; play("klaus-liste.wav", end = false); klaus(); other("com.xaytag.notes", "Milch"); device.pressHome(); main { app.store.enterDirectly(true) }
        device.executeShellCommand("pm uninstall com.xaytag.budget"); play("klaus-geld.wav", end = false); klaus(); obj("NFD Budget is missing", 60); shot("49-fehlt"); obj("Cancel").click(); Thread.sleep(800)
        // Kein klarer Auftrag: nachfragen
        play("diktat.wav", end = false); klaus(); val end = System.currentTimeMillis() + 90_000; while (find("Say it again") == null && device.currentPackageName == context.packageName && System.currentTimeMillis() < end) Thread.sleep(300)
        note("Diktat bei Klaus: ${device.currentPackageName}"); shot("45-diktat"); device.pressHome()
    }

    /** Beide Lautstärketasten halten, so wie der Nutzer es in Android einschaltet. */
    @Test fun j_volumeKeys() {
        play("klaus-unklar.wav", end = false); val t = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        note("Kurzbefehle: " + context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.ACCESSIBILITY_SHORTCUT_TARGET").setPackage(context.packageName), 0).map { it.activityInfo.name } + t.isEnabled)
        device.executeShellCommand("settings put secure accessibility_shortcut_dialog_shown 1"); device.executeShellCommand("settings put secure accessibility_shortcut_target_service ${context.packageName}/com.xaytag.app.KlausActivity"); Thread.sleep(2000)
        device.pressHome(); Thread.sleep(1000); device.executeShellCommand("input keycombination -t 4500 KEYCODE_VOLUME_UP KEYCODE_VOLUME_DOWN"); Thread.sleep(1500); shot("50-lautstaerke"); obj("What should this become?", 60); obj("Cancel").click(); device.executeShellCommand("settings delete secure accessibility_shortcut_target_service"); Thread.sleep(800)
        // So findet man es in Android
        context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(3000); shot("51-android-liste")
        inst.uiAutomation.clearCache(); device.wait(androidx.test.uiautomator.Until.findObject(By.pkg("com.android.settings").text("Klaus")), 5000)!!.click(); Thread.sleep(2500); shot("52-android-klaus")
        device.findObject(By.pkg("com.android.settings").textContains("shortcut"))?.click(); Thread.sleep(2500); shot("54-android-kurzbefehl"); device.pressHome()
    }

    @Test fun i_choose() {
        play("klaus-unklar.wav", end = false); device.pressHome(); klaus(); obj("What should this become?", 60); shot("48-was-daraus"); note("Unklar: " + device.findObject(By.clazz("android.widget.EditText")).text)
        obj("Note").click(); banner("Note saved"); banner("Note saved").click(); other("com.xaytag.notes", "Motor"); Thread.sleep(1200); shot("49-notiz"); device.pressHome()
        klaus(); obj("What should this become?", 60); device.findObject(By.clazz("android.widget.EditText")).text = "Morgen um 9 Uhr Motor prüfen"; obj("Add to calendar").click(); banner("Motor prüfen"); device.pressHome()
    }

    @Test fun h_ask() {
        launch(); val a = app.sound; app.sound = { object : Source { var n = 0; override fun read(into: FloatArray): Int { Thread.sleep(5); into.fill(0f); return if (n++ > 30) -1 else into.size }; override fun close() {} } }
        klaus(); obj("Nothing was understood", 20); shot("46-stille"); app.sound = a; device.pressBack(); Thread.sleep(800)
        launch(); obj("Settings").click(); obj("German"); device.findObject(By.scrollable(true)).scroll(androidx.test.uiautomator.Direction.DOWN, 0.55f); Thread.sleep(500); shot("47-klaus-einstellungen"); obj("Hold both volume keys"); obj("Add the quick settings tile").click(); Thread.sleep(2000); shot("53-kachel"); device.pressBack(); Thread.sleep(500)
        // Jeder Auftrag findet eine App, oder Klaus merkt, dass sie fehlt
        val now = java.time.LocalDateTime.now()
        for ((s, what) in listOf("Morgen um 15 Uhr Zahnarzt" to What.EVENT, "Weck mich um 6 Uhr" to What.ALARM, "Einkaufsliste: Milch" to What.LIST, "Öffne den Kalender" to What.OPEN)) { val p = understand(listOf(s), now); assertEquals(what, p.what); val i = Hand.intent(context, p, listOf(Heard(s, "de", 0f))); assertNotNull("$s $i", i.resolveActivity(context.packageManager)) }
        val m = understand(listOf("Klaus, trag 12.500 Milch ins Budget ein"), now); assertTrue(Hand.intent(context, m, listOf(Heard("Klaus, trag 12.500 Milch ins Budget ein", "de", 0f))).getStringExtra("result")!!.contains("\"12.500 Milch\""))
    }

    @Test fun f_file() {
        val f = File(context.cacheDir, "Recording.wav"); inst.context.assets.open("diktat.wav").use { i -> f.outputStream().use { i.copyTo(it) } }
        launch(); main { model().read(Uri.fromFile(f)) }; Thread.sleep(1500); shot("30-datei"); obj("Copy", 90); val n = main { app.store.notes.single() }; note("Datei: ${n.text}"); assertTrue(n.text, n.text.length > 40)
        obj("Delete").click(); obj("Undo").click(); until("Zurück", 5) { app.store.notes.size == 1 }
        // Eine Datei ohne Ton stürzt nicht ab
        f.writeText("kein Ton"); main { model().read(Uri.fromFile(f)) }; until("Fehler", 20) { model().listener.error != null }; shot("31-fehler")
    }
    private fun model() = ViewModelProvider(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).first() as AppActivity)[VoiceModel::class.java]
}
