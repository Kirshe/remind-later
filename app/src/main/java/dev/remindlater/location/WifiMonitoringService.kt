package dev.remindlater.location

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.LocationManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.remindlater.MainActivity
import dev.remindlater.R
import dev.remindlater.ReminderApp
import dev.remindlater.data.ReminderDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val CHANNEL = "wifi_monitoring"
private const val RUNNING = "Running · watching for saved Wi-Fi arrivals"

internal class WifiMonitoring(private val context: Context, dao: ReminderDao) {
    private val preferences = context.getSharedPreferences("wifi_monitoring", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val optedIn = MutableStateFlow(preferences.getBoolean("enabled", false))
    val enabled = optedIn.asStateFlow()
    val status = MutableStateFlow<String?>(null)
    val requested = combine(enabled, dao.observeArmedWifiArrivals()) { enabled, armed -> enabled && armed }
        .distinctUntilChanged()

    init {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Wi-Fi monitoring", NotificationManager.IMPORTANCE_LOW))
    }

    fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("enabled", enabled).apply()
        status.value = null
        optedIn.value = enabled
    }

    fun blockedReason(): String? = when {
        !Permissions.fine(context) || !Permissions.background(context) -> "Allow precise location all the time to monitor Wi-Fi."
        !Permissions.locationEnabled(context) -> "Turn on device location to monitor Wi-Fi."
        !notifications.areNotificationsEnabled() || notifications.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE ->
            "Allow the Wi-Fi monitoring notification in Android settings."
        else -> null
    }

    // Call only from a visible activity or a user-initiated notification action.
    fun start() {
        blockedReason()?.let { status.value = it; return }
        try {
            ContextCompat.startForegroundService(context, Intent(context, WifiMonitoringService::class.java))
        } catch (_: IllegalStateException) {
            status.value = "Could not start Wi-Fi monitoring. Reopen Remind Later to retry."
        } catch (_: SecurityException) {
            status.value = "Wi-Fi monitoring could not start. Check location and notification permissions."
        }
    }
}

/** Keeps the application process and its existing Wi-Fi callback alive without scanning. */
class WifiMonitoringService : Service() {
    private val monitoring get() = (application as ReminderApp).wifiMonitoring
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null
    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            monitoring.blockedReason()?.let {
                monitoring.status.value = it
                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, settingsReceiver, IntentFilter().apply {
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED)
            addAction(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISABLE) {
            monitoring.setEnabled(false)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, runningNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (_: SecurityException) {
            monitoring.status.value = "Wi-Fi monitoring could not start. Check location and notification permissions."
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (_: IllegalStateException) {
            monitoring.status.value = "Could not start Wi-Fi monitoring. Reopen Remind Later to retry."
            stopSelf(startId)
            return START_NOT_STICKY
        }
        monitoring.blockedReason()?.let {
            monitoring.status.value = it
            stopSelf(startId)
            return START_NOT_STICKY
        }
        monitoring.status.value = RUNNING
        watch?.cancel()
        watch = scope.launch {
            monitoring.requested.first { !it }
            stopSelf(startId)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        scope.cancel()
        unregisterReceiver(settingsReceiver)
        stopForeground(STOP_FOREGROUND_REMOVE)
        monitoring.status.compareAndSet(RUNNING, null)
        super.onDestroy()
    }

    private fun runningNotification(): android.app.Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val disable = PendingIntent.getService(this, 0, Intent(this, WifiMonitoringService::class.java).setAction(ACTION_DISABLE), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Remind Later is running")
            .setContentText("Watching for saved Wi-Fi arrivals")
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Turn off", disable)
            .build()
    }

    private companion object {
        const val NOTIFICATION_ID = 1
        const val ACTION_DISABLE = "dev.remindlater.action.DISABLE_WIFI_MONITORING"
    }
}
