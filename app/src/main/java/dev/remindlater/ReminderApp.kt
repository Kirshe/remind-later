package dev.remindlater

import android.app.Application
import androidx.room.Room
import dev.remindlater.data.ReminderDatabase
import dev.remindlater.location.LocationEngine
import dev.remindlater.notifications.ReminderNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class ReminderApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database by lazy { Room.databaseBuilder(this, ReminderDatabase::class.java, "remind-later.db").build() }
    val notifications by lazy { ReminderNotifications(this) }
    val engine by lazy { LocationEngine(this, database.dao(), notifications, scope) }
    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        engine.observeWifiWhileProcessLives()
    }
}
