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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.remindlater.location.Permissions
import dev.remindlater.notifications.ReminderNotifications

internal enum class AccessStep(val title: String, val reason: String, val recovery: String) {
    Precise(
        "Allow precise location",
        "Used to save places, detect visits, and read the connected Wi-Fi name.",
        "Allow precise location to capture places and detect visits.",
    ),
    Background(
        "Allow location all the time",
        "So reminders fire even when Remind Later is closed or your screen is locked.",
        "Choose “Allow all the time” so reminders work with your screen off.",
    ),
    Notifications(
        "Allow notifications",
        "Shows your reminders and a quiet notification while watching saved Wi-Fi.",
        "Allow notifications so you can see reminders when you arrive.",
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
    var review by rememberSaveable { mutableStateOf<Review?>(null) }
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
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { permissionResult() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccessDialog(step: AccessStep, action: String, onRequest: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalPreviewColors.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 14.dp).widthIn(max = 392.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp), color = colors.sheet,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (step != AccessStep.DeviceLocation) {
                    Text("ACCESS · ${step.ordinal + 1} OF 3", color = colors.primary, style = MaterialTheme.typography.labelSmall)
                }
                Text(step.title, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                Text(step.reason, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                if (step == AccessStep.Background) {
                    Spacer(Modifier.height(6.dp))
                    Surface(shape = RoundedCornerShape(12.dp), color = colors.canvas, border = BorderStroke(1.dp, colors.line)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (action == "Open settings") {
                                Text("Open Permissions → Location.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                            }
                            PermissionChoice("Allow all the time", true)
                            PermissionChoice("Allow only while using the app", false)
                        }
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = colors.muted)) {
                        Text("Not now")
                    }
                    Button(onClick = onRequest) { Text(action) }
                }
            }
        }
    }
}

@Composable
private fun PermissionChoice(label: String, recommended: Boolean) {
    val colors = LocalPreviewColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(15.dp).border(2.dp, if (recommended) colors.primary else colors.strongLine, CircleShape), contentAlignment = Alignment.Center) {
            if (recommended) Box(Modifier.size(7.dp).background(colors.primary, CircleShape))
        }
        Text(
            label, color = if (recommended) colors.ink else colors.muted, style = MaterialTheme.typography.bodySmall,
            fontWeight = if (recommended) FontWeight(650) else FontWeight.Normal,
        )
    }
}
