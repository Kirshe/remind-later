package dev.remindlater.location

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import dev.remindlater.notifications.ReminderNotifications

object Permissions {
    fun fine(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)
    fun background(context: Context) = granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun notifications(context: Context) =
        (Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(ReminderNotifications.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    fun notificationRuntime(context: Context) = Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)
    fun locationEnabled(context: Context) = context.getSystemService(LocationManager::class.java).isLocationEnabled
    private fun granted(context: Context, permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
