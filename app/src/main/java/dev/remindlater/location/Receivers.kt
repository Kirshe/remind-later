package dev.remindlater.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import dev.remindlater.ReminderApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        val pending = goAsync()
        val app = context.applicationContext as ReminderApp
        app.scope.launch {
            try {
                withTimeout(8_000) {
                    if (event.hasError()) { app.engine.onGeofenceError(event.errorCode); return@withTimeout }
                    val signal = when (event.geofenceTransition) {
                        Geofence.GEOFENCE_TRANSITION_ENTER -> "ARRIVE"
                        Geofence.GEOFENCE_TRANSITION_EXIT -> "LEAVE"
                        Geofence.GEOFENCE_TRANSITION_DWELL -> "DWELL"
                        else -> return@withTimeout
                    }
                    val now = System.currentTimeMillis()
                    val observedAt = event.triggeringLocation?.time?.takeIf { it > 0 && it <= now } ?: now
                    app.engine.onSignal(event.triggeringGeofences.orEmpty().map { it.requestId }, signal, observedAt)
                }
            } finally { pending.finish() }
        }
    }
}

class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val pending = goAsync()
        val app = context.applicationContext as ReminderApp
        app.scope.launch {
            try { withTimeout(8_000) { app.engine.sync() } } finally { pending.finish() }
        }
    }
}
