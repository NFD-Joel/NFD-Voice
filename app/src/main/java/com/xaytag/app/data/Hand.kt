package com.xaytag.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.xaytag.app.core.*
import java.time.DayOfWeek
import java.time.ZoneId
import java.util.Calendar

/** Gibt weiter, was Klaus verstanden hat. Jede App zeigt es ausgefüllt, gespeichert wird erst dort. */
object Hand {
    private const val CALENDAR = "com.xaytag.calendar"; private const val NOTES = "com.xaytag.notes"; private const val BUDGET = "com.xaytag.budget"; private const val CLOCK = "com.xaytag.clock"
    val NAMES = mapOf(CALENDAR to "NFD Calendar", NOTES to "NFD Notes", BUDGET to "NFD Budget", CLOCK to "NFD Clock", "com.xaytag.calculator" to "NFD Calculator", "com.xaytag.files" to "NFD Files", "com.xaytag.phone" to "NFD Phone", "com.xaytag.messages" to "NFD Messages", "com.xaytag.mail" to "NFD Mail")
    fun repo(app: String) = "https://github.com/NFD-Joel/" + when (app) { "com.xaytag.files" -> "NFD-Files-Gallery"; else -> NAMES.getValue(app).replace(' ', '-') }
    fun app(p: Plan) = when (p.what) { What.EVENT, What.TASK -> CALENDAR; What.NOTE, What.LIST -> NOTES; What.MONEY -> BUDGET; What.ALARM, What.TIMER -> CLOCK; What.OPEN -> p.app }
    private fun has(c: Context, app: String) = runCatching { c.packageManager.getPackageInfo(app, 0) }.isSuccess

    /** [heard]: die Lesarten für Budget, das selbst am besten weiß, was dort steht. */
    fun intent(c: Context, p: Plan, heard: List<Heard>): Intent {
        val i = when (p.what) {
            What.EVENT, What.TASK -> {
                val zone = ZoneId.systemDefault()
                Intent(Intent.ACTION_INSERT).setType("vnd.android.cursor.item/event").putExtra(CalendarContract.Events.TITLE, p.title).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, p.allDay)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, p.start!!.atZone(zone).toInstant().toEpochMilli()).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, p.end!!.atZone(zone).toInstant().toEpochMilli())
                    .putExtra("com.xaytag.TASK", p.what == What.TASK).putExtra("com.xaytag.REMIND", p.append).apply { if (p.repeat.isNotEmpty()) putExtra(CalendarContract.Events.RRULE, if (p.repeat == "daily") "FREQ=DAILY" else "FREQ=WEEKLY;BYDAY=" + p.days.sorted().joinToString(",") { it.name.take(2) }) }
            }
            What.NOTE -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, p.text)
            What.LIST -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, p.title).putExtra(Intent.EXTRA_TEXT, p.items.ifEmpty { listOf("") }.joinToString("\n") { "- [ ] $it" }).putExtra("com.xaytag.notes.APPEND", p.append)
            What.MONEY -> Intent("com.xaytag.budget.HEARD").putExtra("result", heard.map { h -> Said(listOf(understand(listOf(h.text), java.time.LocalDateTime.now()).let { if (it.what == What.MONEY) h.copy(text = it.text) else h })) }.json())
            What.ALARM -> Intent(AlarmClock.ACTION_SET_ALARM).apply {
                p.start?.let { putExtra(AlarmClock.EXTRA_HOUR, it.hour); putExtra(AlarmClock.EXTRA_MINUTES, it.minute) }; if (p.title.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, p.title)
                if (p.days.isEmpty()) p.start?.let { putExtra("com.xaytag.DATE", it.toLocalDate().toEpochDay()) }
                if (p.days.isNotEmpty()) putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(p.days.sorted().map { if (it == DayOfWeek.SUNDAY) Calendar.SUNDAY else it.value + 1 }))
            }
            What.TIMER -> Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_MESSAGE, p.title).apply { if (p.seconds > 0) putExtra(AlarmClock.EXTRA_LENGTH, p.seconds) }
            What.OPEN -> c.packageManager.getLaunchIntentForPackage(p.app) ?: Intent("com.xaytag.missing")
        }
        val app = app(p)
        // Für Uhr, Kalender und Notizen tut es auch eine andere App, Ausgaben gehen nur ins Budget
        if (has(c, app)) i.setPackage(app)
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    /** Trägt direkt ein. null: Es fehlt etwas oder die App kann das noch nicht, dann öffnet sie sich wie früher. */
    fun enter(c: Context, p: Plan, heard: List<Heard>): Bundle? {
        if (p.what == What.OPEN || missing(c, p)) return null
        val i = intent(c, p, heard)
        return try { c.contentResolver.call(door(app(p)), "add", i.action, i.extras)?.takeIf { it.getString("id") != null } } catch (e: Exception) { android.util.Log.w("NFD", "Klaus", e); null }
    }
    fun undo(c: Context, app: String, what: String): Boolean = try { c.contentResolver.call(door(app), "undo", null, Bundle().apply { putString("undo", what) }); true } catch (e: Exception) { android.util.Log.w("NFD", "Klaus", e); false }
    private fun door(app: String) = Uri.parse("content://$app.klaus")
    fun missing(c: Context, p: Plan) = !has(c, app(p))
}
