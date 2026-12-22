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
import android.util.Log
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val CHANNEL = "wifi_monitoring"
private const val TAG = "WifiMonitoring"

internal class WifiMonitoring(private val context: Context, dao: ReminderDao) {
    private val notifications = context.getSystemService(NotificationManager::class.java)
    val armedArrivals = dao.observeArmedWifiArrivals().distinctUntilChanged()
    private val isRunning = MutableStateFlow(false)
    val running = isRunning.asStateFlow()

    fun setRunning(running: Boolean) { isRunning.value = running }

    init {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Wi-Fi monitoring", NotificationManager.IMPORTANCE_LOW))
    }

    fun isAvailable(): Boolean =
        Permissions.fine(context) && Permissions.background(context) && Permissions.locationEnabled(context) &&
            Permissions.notifications(context) &&
            notifications.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE

    // Call only from a visible activity or a user-initiated notification action.
    fun start() {
        if (!isAvailable()) return
        try {
            ContextCompat.startForegroundService(context, Intent(context, WifiMonitoringService::class.java))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Could not start Wi-Fi monitoring service", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not start Wi-Fi monitoring service", e)
        }
    }
}

/** Keeps the application process and its existing Wi-Fi callback alive without scanning. */
class WifiMonitoringService : Service() {
    private val monitoring get() = (application as ReminderApp).wifiMonitoring
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null
    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (watch != null && !monitoring.isAvailable()) stopMonitoring()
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
        try {
            if (watch == null) {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, runningNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not promote Wi-Fi monitoring to foreground", e)
            stopMonitoring()
            return START_NOT_STICKY
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Could not promote Wi-Fi monitoring to foreground", e)
            stopMonitoring()
            return START_NOT_STICKY
        }
        if (!monitoring.isAvailable()) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        monitoring.setRunning(true)
        watch?.cancel()
        watch = scope.launch {
            monitoring.armedArrivals.first { !it }
            stopSelf(startId)
        }
        return START_STICKY
    }

    private fun stopMonitoring() {
        watch?.cancel()
        watch = null
        stopSelf()
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        scope.cancel()
        unregisterReceiver(settingsReceiver)
        stopForeground(STOP_FOREGROUND_REMOVE)
        monitoring.setRunning(false)
        super.onDestroy()
    }

    private fun runningNotification(): android.app.Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Remind Later is running")
            .setContentText("Watching for saved Wi-Fi arrivals")
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setSilent(true)
            .build()
    }

    private companion object {
        const val NOTIFICATION_ID = 1
    }
}
