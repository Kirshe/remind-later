package dev.remindlater.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.remindlater.location.Permissions
import dev.remindlater.notifications.ReminderNotifications

internal enum class AccessStep(val title: String, val reason: String, val recovery: String) {
    Precise(
        "Allow precise location",
        "We use your location to save places, recognize a visit, and recognize saved Wi-Fi networks.",
        "Allow precise location to turn on location reminders.",
    ),
    Background(
        "Allow location in the background",
        "Choose “Allow all the time” for location so reminders can work when your screen is locked.",
        "Allow location all the time for reminders when your phone is locked.",
    ),
    Notifications(
        "Allow notifications",
        "This lets us show your reminders and a quiet notification when Wi-Fi monitoring is running.",
        "Allow notifications so you can see your reminders.",
    ),
    DeviceLocation(
        "Turn on device location",
        "Android needs device location turned on to save places and recognize visits.",
        "Turn on device location for location reminders.",
    ),
}

private enum class Review { Reminders, Capture }

internal data class AccessState(val precise: Boolean, val background: Boolean, val notifications: Boolean, val location: Boolean) {
    val problem get() = when {
        !precise -> AccessStep.Precise
        !background -> AccessStep.Background
        !notifications -> AccessStep.Notifications
        !location -> AccessStep.DeviceLocation
        else -> null
    }
    val captureProblem get() = when {
        !precise -> AccessStep.Precise
        !location -> AccessStep.DeviceLocation
        else -> null
    }
}

private fun readAccess(context: Context) = AccessState(
    Permissions.fine(context), Permissions.background(context), Permissions.notifications(context), Permissions.locationEnabled(context),
)

internal data class ReminderAccess(
    val problem: AccessStep?,
    val captureProblem: AccessStep?,
    val step: AccessStep?,
    val reviewingCapture: Boolean,
    val actionLabel: String,
    val review: () -> Unit,
    val reviewCapture: () -> Unit,
    val request: () -> Unit,
    val dismiss: () -> Unit,
)

@Composable
internal fun rememberReminderAccess(onRefresh: () -> Unit): ReminderAccess {
    val activity = checkNotNull(LocalActivity.current)
    val preferences = remember(activity) { activity.getSharedPreferences("reminder_access", Context.MODE_PRIVATE) }
    var state by remember { mutableStateOf(readAccess(activity)) }
    val firstLaunch = remember(preferences) { !preferences.getBoolean("intro_shown", false) }
    var review by rememberSaveable { mutableStateOf(if (firstLaunch && state.problem != null) Review.Reminders else null) }
    var requestedStep by rememberSaveable { mutableStateOf<AccessStep?>(null) }

    fun refresh() {
        state = readAccess(activity)
        onRefresh()
    }
    fun permissionResult() {
        refresh()
        if (requestedStep == state.problem || requestedStep == state.captureProblem) review = null
        requestedStep = null
    }
    val preciseLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissionResult() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionResult() }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        requestedStep = null
        refresh()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    LaunchedEffect(Unit) {
        if (firstLaunch) preferences.edit().putBoolean("intro_shown", true).apply()
    }
    val step = when (review) {
        Review.Reminders -> state.problem
        Review.Capture -> state.captureProblem
        null -> null
    }
    LaunchedEffect(review, step) { if (step == null) review = null }

    fun canRequest(permission: String) = !preferences.getBoolean(permission, false) || activity.shouldShowRequestPermissionRationale(permission)
    fun markRequested(permission: String) { preferences.edit().putBoolean(permission, true).apply() }
    val runtimePermission = when (step) {
        AccessStep.Precise -> Manifest.permission.ACCESS_FINE_LOCATION.takeIf { canRequest(it) }
        AccessStep.Background -> Manifest.permission.ACCESS_BACKGROUND_LOCATION.takeIf { Build.VERSION.SDK_INT == 29 && canRequest(it) }
        AccessStep.Notifications -> if (Build.VERSION.SDK_INT >= 33 && !Permissions.notificationRuntime(activity)) {
            Manifest.permission.POST_NOTIFICATIONS.takeIf { canRequest(it) }
        } else null
        else -> null
    }
    val action = when (runtimePermission) {
        Manifest.permission.ACCESS_FINE_LOCATION -> "Allow location"
        Manifest.permission.ACCESS_BACKGROUND_LOCATION -> "Allow background location"
        else -> if (Build.VERSION.SDK_INT >= 33 && runtimePermission == Manifest.permission.POST_NOTIFICATIONS) "Allow notifications" else "Open settings"
    }
    return ReminderAccess(
        problem = state.problem,
        captureProblem = state.captureProblem,
        step = step.takeIf { requestedStep == null },
        reviewingCapture = review == Review.Capture && step != null,
        actionLabel = action,
        review = { review = Review.Reminders },
        reviewCapture = { review = Review.Capture },
        request = {
            if (step != null && requestedStep == null) {
                requestedStep = step
                if (runtimePermission != null) {
                    markRequested(runtimePermission)
                    if (step == AccessStep.Precise) {
                        preciseLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    } else permissionLauncher.launch(runtimePermission)
                } else {
                    val intent = when (step) {
                        AccessStep.DeviceLocation -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        AccessStep.Notifications -> {
                            val manager = activity.getSystemService(NotificationManager::class.java)
                            val notifications = if (manager.areNotificationsEnabled()) {
                                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderNotifications.CHANNEL)
                            } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            notifications.putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                        }
                        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${activity.packageName}".toUri())
                    }
                    settingsLauncher.launch(intent)
                }
            }
        },
        dismiss = { review = null },
    )
}

@Composable
internal fun AccessDialog(step: AccessStep, action: String, onRequest: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(step.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step != AccessStep.DeviceLocation) {
                    Text("Reminders access · ${step.ordinal + 1} of 3", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
                Text(step.reason)
                if (step == AccessStep.Background && action == "Open settings") {
                    Text("Open Permissions → Location in the app’s Android settings.")
                }
            }
        },
        confirmButton = { Button(onClick = onRequest) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}
