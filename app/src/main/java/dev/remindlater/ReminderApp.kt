package dev.remindlater

import android.app.Application
import androidx.room.Room
import dev.remindlater.data.ReminderDatabase
import dev.remindlater.location.LocationEngine
import dev.remindlater.location.WifiMonitoring
import dev.remindlater.notifications.ReminderNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class ReminderApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database by lazy { Room.databaseBuilder(this, ReminderDatabase::class.java, "remind-later.db").build() }
    val notifications by lazy { ReminderNotifications(this) }
    val engine by lazy { LocationEngine(this, database.dao(), notifications, scope) }
    internal val wifiMonitoring by lazy { WifiMonitoring(this, database.dao()) }
    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        engine.observeWifiWhileProcessLives()
    }
}
