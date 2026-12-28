package com.xaytag.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.xaytag.app.R
import kotlin.concurrent.thread

/** Die Meldung oben im Bild: was Klaus eingetragen hat. Antippen öffnet den Eintrag. */
object Report {
    private const val CHANNEL = "klaus"
    private fun center(c: Context) = c.getSystemService(NotificationManager::class.java).also {
        if (it.getNotificationChannel(CHANNEL) == null) it.createNotificationChannel(NotificationChannel(CHANNEL, "What Klaus did", NotificationManager.IMPORTANCE_HIGH).apply { description = "Appears after Klaus entered something"; setSound(null, null); enableVibration(true); vibrationPattern = longArrayOf(0, 40) })
    }
    private fun base(c: Context) = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.klaus).setColor(0xFF3D679F.toInt()).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)

    fun show(c: Context, app: String, done: Bundle) {
        val title = done.getString("title").orEmpty(); val text = done.getString("text").orEmpty(); val n = center(c)
        // Ohne Erlaubnis für Benachrichtigungen wenigstens kurz einblenden
        if (!n.areNotificationsEnabled() || n.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) { Toast.makeText(c, listOf(title, text).filter { it.isNotEmpty() }.joinToString("\n"), Toast.LENGTH_LONG).show(); return }
        val id = (System.currentTimeMillis() % 1_000_000_000).toInt()
        val open = Intent("com.xaytag.app.SHOW", Uri.fromParts("klaus", done.getString("id"), null)).setClassName(app, "com.xaytag.app.AppActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val undo = Intent(c, UndoReceiver::class.java).putExtra("app", app).putExtra("undo", done.getString("undo")).putExtra("title", title).putExtra("id", id)
        n.notify(id, base(c).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setSubText(Hand.NAMES[app]?.removePrefix("NFD "))
            .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(0, "Undo", PendingIntent.getBroadcast(c, id, undo, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).setTimeoutAfter(6 * 3_600_000L).build())
    }
    fun undone(c: Context, id: Int, title: String, ok: Boolean) = center(c).notify(id, base(c).setContentTitle(if (ok) "Undone" else "Could not undo").setContentText(title).setOnlyAlertOnce(true).setTimeoutAfter(if (ok) 4_000 else 60_000).build())
}

class UndoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = intent.getStringExtra("app") ?: return; val what = intent.getStringExtra("undo") ?: return; val later = goAsync(); val c = context.applicationContext
        thread { try { Report.undone(c, intent.getIntExtra("id", 0), intent.getStringExtra("title").orEmpty(), Hand.undo(c, app, what)) } finally { later.finish() } }
    }
}
