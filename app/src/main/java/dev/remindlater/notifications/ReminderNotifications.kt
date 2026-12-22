package dev.remindlater.notifications

import android.app.*
import android.content.*
import androidx.core.net.toUri
import androidx.core.app.NotificationCompat
import dev.remindlater.MainActivity
import dev.remindlater.R
import dev.remindlater.ReminderApp
import dev.remindlater.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class ReminderNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    fun createChannel() {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Location reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Reminders when you arrive at or leave your saved places"
        })
    }
    fun show(reminder: Reminder, place: Place) {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun action(action: String): PendingIntent {
            val intent = Intent(context, ReminderActionReceiver::class.java).setAction(action)
                .setData("remindlater://reminder/${reminder.id}/$action".toUri()).putExtra("id", reminder.id)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val label = when (reminder.trigger) { "LEAVE" -> "Leaving"; "DWELL" -> "While at"; else -> "At" }
        manager.notify(reminder.id, 0, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(reminder.text)
            .setContentText("$label ${place.name}").setStyle(NotificationCompat.BigTextStyle().bigText("${reminder.text}\n$label ${place.name}"))
            .setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "Done", action("DONE")).addAction(0, "Next visit", action("REARM")).build())
    }
    fun cancel(id: String) = manager.cancel(id, 0)
    companion object { const val CHANNEL = "location_reminders" }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        if (intent.action !in listOf("DONE", "REARM")) return
        val pending = goAsync()
        val app = context.applicationContext as ReminderApp
        app.scope.launch {
            try {
                withTimeout(8_000) {
                    val rearm = intent.action == "REARM"
                    val dao = app.database.dao()
                    val changed = app.engine.withSignalLock {
                        if (dao.reminder(id)?.state != "FIRED") false else {
                            dao.setState(id, if (rearm) "ARMED" else "DONE")
                            app.notifications.cancel(id)
                            true
                        }
                    }
                    if (!changed) return@withTimeout
                    if (rearm) {
                        val monitoring = app.wifiMonitoring
                        if (monitoring.armedArrivals.first()) monitoring.start()
                    }
                    app.engine.sync()
                }
            } finally { pending.finish() }
        }
    }
}
