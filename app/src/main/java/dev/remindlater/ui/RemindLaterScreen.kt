@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.remindlater.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.remindlater.data.*
import dev.remindlater.location.Permissions
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF355F49)
private val Ink = Color(0xFF25352D)
private val Muted = Color(0xFF68766B)
private val Paper = Color(0xFFF7F8F3)
private val Palette = lightColorScheme(primary = Green, secondary = Green, background = Paper,
    surface = Color(0xFFFEFFFA), onSurface = Ink, onBackground = Ink,
    primaryContainer = Color(0xFFE1ECDE), onPrimaryContainer = Ink,
    surfaceVariant = Color(0xFFEBEEE5), onSurfaceVariant = Muted)

@Composable
fun RemindLaterScreen(vm: ReminderViewModel) {
    MaterialTheme(colorScheme = Palette) {
        val context = LocalContext.current
        val places by vm.places.collectAsStateWithLifecycle()
        val reminders by vm.reminders.collectAsStateWithLifecycle()
        val events by vm.events.collectAsStateWithLifecycle()
        val status by vm.status.collectAsStateWithLifecycle()
        val error by vm.error.collectAsStateWithLifecycle()
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var addReminder by rememberSaveable { mutableStateOf(false) }
        var addPlace by rememberSaveable { mutableStateOf(false) }
        var editingPlace by remember { mutableStateOf<Place?>(null) }
        var deletingPlace by remember { mutableStateOf<Place?>(null) }
        var permissionRevision by remember { mutableIntStateOf(0) }
        val snackbar = remember { SnackbarHostState() }
        val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissionRevision++; vm.refresh()
        }
        val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            permissionRevision++; vm.refresh()
        }
        val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            permissionRevision++; vm.refresh()
        }
        fun appSettings() { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissionRevision++; vm.refresh() }
        val fine = remember(permissionRevision) { Permissions.fine(context) }
        val background = remember(permissionRevision) { Permissions.background(context) }
        val alerts = remember(permissionRevision) { Permissions.notifications(context) }
        val locationEnabled = remember(permissionRevision) { Permissions.locationEnabled(context) }
        LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); vm.error.value = null } }
        Scaffold(
            containerColor = Paper,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(containerColor = Color(0xFFF0F3EB)) {
                    listOf("Reminders" to Icons.Outlined.Notifications, "Places" to Icons.Outlined.Place, "Setup" to Icons.Outlined.Tune).forEachIndexed { i, item ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(item.second, item.first) }, label = { Text(item.first) })
                    }
                }
            },
            floatingActionButton = {
                if (tab != 2) ExtendedFloatingActionButton(
                    onClick = { if (tab == 1 || places.isEmpty()) addPlace = true else addReminder = true },
                    containerColor = Green, contentColor = Color.White,
                    icon = { Icon(Icons.Outlined.Add, null) },
                    text = { Text(if (tab == 1 || places.isEmpty()) "Add a place" else "New reminder") })
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Outlined.LocationOn, null, tint = Green, modifier = Modifier.size(20.dp))
                        Text("REMIND LATER", style = MaterialTheme.typography.labelLarge, color = Green, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(when (tab) { 1 -> "Your familiar places."; 2 -> "Ready when you are."; else -> "Right place.\nRight reminder." },
                        fontFamily = FontFamily.Serif, fontSize = 36.sp, lineHeight = 40.sp, color = Ink)
                    Spacer(Modifier.height(8.dp))
                    Text(when (tab) { 1 -> "Give the places in your day a name."; 2 -> "A little setup for reminders that find you."; else -> "Leave the remembering to your surroundings." }, color = Muted)
                }
                if (tab != 2 && (!fine || !background || !alerts || !locationEnabled)) item {
                    Card(onClick = { tab = 2 }, colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEDCE))) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Info, null, tint = Color(0xFF805E27))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text("Finish reminder setup", fontWeight = FontWeight.SemiBold)
                                Text("Location and notifications need your permission.", style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null)
                        }
                    }
                }
                when (tab) {
                    0 -> {
                        item {
                            Surface(shape = RoundedCornerShape(24.dp), color = Color(0xFFE5EDDF)) {
                                Row(Modifier.fillMaxWidth().padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("A little less to carry", fontFamily = FontFamily.Serif, fontSize = 23.sp)
                                        Spacer(Modifier.height(8.dp))
                                        Text("${reminders.count { it.state == "ARMED" }} waiting for the right place", color = Green)
                                        Text("${places.size} saved places · stored on this phone", style = MaterialTheme.typography.bodySmall, color = Muted)
                                    }
                                    Icon(Icons.Outlined.NearMe, null, Modifier.size(45.dp), tint = Green)
                                }
                            }
                        }
                        item { Text("YOUR REMINDERS", style = MaterialTheme.typography.labelMedium, color = Muted, letterSpacing = 1.5.sp) }
                        if (reminders.isEmpty()) item {
                            EmptyCard(Icons.Outlined.NotificationsNone, "Remember it when you get there", if (places.isEmpty()) "Start by saving home, work, or a favorite stop. Then leave a reminder for your next visit." else "Try “Water the plants when I get home.” Your next arrival will do the remembering.")
                        }
                        items(reminders, key = { it.id }) { reminder ->
                            ReminderCard(reminder, places.firstOrNull { it.id == reminder.placeId },
                                onDone = { vm.state(reminder, "DONE") }, onRearm = { vm.state(reminder, "ARMED") }, onDelete = { vm.delete(reminder) })
                        }
                    }
                    1 -> {
                        if (places.isEmpty()) item { EmptyCard(Icons.Outlined.Map, "Every reminder starts somewhere", "Save your current location or enter coordinates. You can optionally remember the connected Wi-Fi too.") }
                        items(places, key = { it.id }) { place ->
                            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Column(Modifier.padding(20.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(color = Color(0xFFE5EDDF), shape = RoundedCornerShape(14.dp)) { Icon(placeIcon(place), null, Modifier.padding(12.dp), tint = Green) }
                                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                            Text(place.name, style = MaterialTheme.typography.titleLarge)
                                            Text("${place.radiusMeters.toInt()} m arrival area", color = Muted, style = MaterialTheme.typography.bodySmall)
                                        }
                                        IconButton(onClick = { editingPlace = place }) { Icon(Icons.Outlined.Edit, "Edit ${place.name}") }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Text(String.format(Locale.US, "%.5f, %.5f", place.latitude, place.longitude), color = Muted, style = MaterialTheme.typography.bodySmall)
                                    if (place.wifiSsid != null) {
                                        Spacer(Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Outlined.Wifi, null, Modifier.size(16.dp), tint = Green)
                                            Text(place.wifiSsid, color = Green, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { deletingPlace = place }) { Text("Remove place", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE5EDDF))) {
                                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                                    Text("Detection status", fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(6.dp)); Text(status, color = Green)
                                    TextButton(onClick = { vm.refresh() }) { Text("Retry registration") }
                                }
                            }
                        }
                        item { SetupRow("1", "Precise location", "Used to save places and detect their arrival areas.", fine, "Allow") {
                            if (fine) appSettings() else locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        } }
                        item { SetupRow("2", "Location all the time", "Needed when your phone is locked. In app permissions, select Location → Allow all the time. Your places stay on this phone.", background, "Open settings") {
                            if (!fine) locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            else if (Build.VERSION.SDK_INT == 29) backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            else appSettings()
                        } }
                        item { SetupRow("3", "Notifications", "Arrival reminders appear as notifications with Done and Next visit actions.", alerts, "Allow") {
                            if (Build.VERSION.SDK_INT >= 33 && !Permissions.notificationRuntime(context)) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else appSettings()
                        } }
                        if (!locationEnabled) item { SetupRow("!", "Turn on device location", "Android needs the phone's location setting enabled.", false, "Open settings") {
                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        } }
                        item { TextButton(onClick = { appSettings() }) { Text("Manage Android permissions") } }
                        item {
                            val monitoring by vm.wifiMonitoringEnabled.collectAsStateWithLifecycle()
                            val monitoringStatus by vm.wifiMonitoringStatus.collectAsStateWithLifecycle()
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Monitor Wi-Fi in background", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        (if (monitoring) monitoringStatus else null)
                                            ?: "Shows a running notification while an arrival reminder for a saved Wi-Fi network is armed.",
                                        color = Muted, style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Switch(checked = monitoring, onCheckedChange = vm::setWifiMonitoring,
                                    modifier = Modifier.semantics { contentDescription = "Monitor Wi-Fi in background" })
                            }
                        }
                        item {
                            Text("WHAT TO EXPECT", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp, color = Muted)
                            Spacer(Modifier.height(10.dp))
                            Text("Arrival areas are approximate. Background alerts may take a few minutes. “While there” waits for about two minutes of dwell time. All reminders target your next visit.", color = Muted)
                            Spacer(Modifier.height(10.dp))
                            Text("Geofencing works without the app open. For Wi-Fi arrivals with the screen off, turn on background Wi-Fi monitoring. Wi-Fi does not trigger departure or dwell reminders.", color = Muted)
                            Spacer(Modifier.height(10.dp))
                            Text("Google Play services is required. Force-stopping the app pauses detection until you reopen it. Phone battery restrictions can delay events.", color = Muted)
                        }
                        item { Text("RECENT DETECTION EVENTS", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp, color = Muted) }
                        if (events.isEmpty()) item { Text("Your first arrival or departure will appear here.", color = Muted) }
                        items(events, key = { it.id }) { event ->
                            Column { Text(event.message, style = MaterialTheme.typography.bodyMedium)
                                Text(SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(event.timestamp)), color = Muted, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
        if (addPlace || editingPlace != null) PlaceDialog(vm, editingPlace, onDismiss = { addPlace = false; editingPlace = null })
        if (addReminder) ReminderDialog(places, onDismiss = { addReminder = false }, onSave = { vm.save(it); addReminder = false })
        deletingPlace?.let { place -> AlertDialog(onDismissRequest = { deletingPlace = null }, title = { Text("Remove ${place.name}?") },
            text = { Text("This also removes its reminders.") }, confirmButton = { TextButton(onClick = { vm.delete(place); deletingPlace = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deletingPlace = null }) { Text("Keep") } }) }
    }
}

@Composable private fun EmptyCard(icon: ImageVector, title: String, body: String) {
    OutlinedCard(shape = RoundedCornerShape(22.dp), colors = CardDefaults.outlinedCardColors(containerColor = Color.Transparent)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = Green, modifier = Modifier.size(30.dp))
            Text(title, fontFamily = FontFamily.Serif, fontSize = 23.sp)
            Text(body, color = Muted, lineHeight = 23.sp)
        }
    }
}

@Composable private fun ReminderCard(reminder: Reminder, place: Place?, onDone: () -> Unit, onRearm: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(reminder.text, style = MaterialTheme.typography.titleMedium, lineHeight = 25.sp)
                    Spacer(Modifier.height(8.dp))
                    val trigger = when (reminder.trigger) { "LEAVE" -> "Leaving"; "DWELL" -> "While at"; else -> "Arriving at" }
                    Text("$trigger ${place?.name ?: "removed place"}", color = Green, style = MaterialTheme.typography.bodyMedium)
                    if (reminder.requireWifi) Text("Wi-Fi confirmation required", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Box {
                    IconButton(onClick = { menu = true }, Modifier.size(32.dp)) { Icon(Icons.Outlined.MoreVert, "Reminder options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val label = when (reminder.state) { "DONE" -> "Completed"; "FIRED" -> "Delivered"; else -> "Next visit" }
                Surface(color = if (reminder.state == "ARMED") Color(0xFFEDF1E8) else Paper, shape = RoundedCornerShape(8.dp)) {
                    Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Muted, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.weight(1f))
                if (reminder.state != "DONE") TextButton(onClick = onDone) { Text("Done") }
                if (reminder.state != "ARMED") TextButton(onClick = onRearm) { Text("Next visit") }
            }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete reminder?") }, text = { Text(reminder.text) },
        confirmButton = { TextButton(onClick = { onDelete(); confirmDelete = false }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } })
}

@Composable private fun SetupRow(number: String, title: String, detail: String, granted: Boolean, action: String, onClick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (granted) "✓" else number, color = Green, fontWeight = FontWeight.Bold)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp)); Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onClick) { Text(if (granted) "Enabled · manage" else action) }
        }
    }
}

private fun placeIcon(place: Place) = when (place.kind) { "HOME" -> Icons.Outlined.Home; "OFFICE" -> Icons.Outlined.WorkOutline; "MARKET" -> Icons.Outlined.ShoppingBag; else -> Icons.Outlined.Place }

@Composable private fun PlaceDialog(vm: ReminderViewModel, existing: Place?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var kind by remember { mutableStateOf(existing?.kind ?: "HOME") }
    var lat by remember { mutableStateOf(existing?.latitude?.toString().orEmpty()) }
    var lon by remember { mutableStateOf(existing?.longitude?.toString().orEmpty()) }
    var radius by remember { mutableFloatStateOf(existing?.radiusMeters ?: 150f) }
    var ssid by remember { mutableStateOf(existing?.wifiSsid) }
    var bssid by remember { mutableStateOf(existing?.wifiBssid) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val valid = name.isNotBlank() && lat.toDoubleOrNull()?.let { it.isFinite() && it in -90.0..90.0 } == true && lon.toDoubleOrNull()?.let { it.isFinite() && it in -180.0..180.0 } == true
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "Save a familiar place" else "Edit ${existing.name}", fontFamily = FontFamily.Serif) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { OutlinedTextField(name, { name = it.take(60) }, label = { Text("Place name") }, placeholder = { Text("Home, office, the market…") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("HOME" to "Home", "OFFICE" to "Work", "MARKET" to "Shop", "OTHER" to "Other").forEach { (value, label) ->
                            FilterChip(selected = kind == value, onClick = { kind = value; if (name.isBlank()) name = when(value) { "OFFICE" -> "Office"; "MARKET" -> "Market"; "HOME" -> "Home"; else -> "" } }, label = { Text(label, fontSize = 12.sp) })
                        }
                    }
                }
                item { OutlinedButton(onClick = {
                    busy = true; feedback = null
                    scope.launch {
                        try {
                            val location = vm.engine.currentLocation()
                            lat = location.latitude.toString(); lon = location.longitude.toString()
                            feedback = "Location captured · accuracy about ${location.accuracy.toInt()} m"
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                            feedback = if (e is kotlinx.coroutines.TimeoutCancellationException) "Location timed out. Try outdoors or enter coordinates." else e.message
                        } finally { busy = false }
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.MyLocation, null); Spacer(Modifier.width(8.dp)); Text(if (busy) "Finding location…" else "Use current location") } }
                item { Text("Or enter coordinates from your maps app.", color = Muted, style = MaterialTheme.typography.bodySmall) }
                item { OutlinedTextField(lat, { lat = it }, label = { Text("Latitude (−90 to 90)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(lon, { lon = it }, label = { Text("Longitude (−180 to 180)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth()) }
                item {
                    Text("Arrival area · ${radius.toInt()} meters", fontWeight = FontWeight.Medium)
                    Slider(value = radius, onValueChange = { radius = it }, valueRange = 100f..1000f, steps = 17)
                    Text("Larger areas work better for markets. Start with 150–250 m for home.", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                item {
                    OutlinedButton(onClick = {
                        val wifi = vm.engine.connectedWifi()
                        if (wifi.first == null) feedback = "Connect to Wi-Fi and allow precise location to capture its name."
                        else { ssid = wifi.first; bssid = wifi.second; feedback = "Connected Wi-Fi saved for this place." }
                    }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Wifi, null); Spacer(Modifier.width(8.dp)); Text("Remember connected Wi-Fi") }
                    ssid?.let { Text("$it · optional confirmation", color = Green); TextButton(onClick = { ssid = null; bssid = null }) { Text("Remove Wi-Fi") } }
                }
                feedback?.let { item { Text(it, color = Green, style = MaterialTheme.typography.bodySmall) } }
            }
        },
        confirmButton = { Button(enabled = valid && !busy, onClick = {
            vm.save(Place(id = existing?.id ?: java.util.UUID.randomUUID().toString(), name = name.trim(), latitude = lat.toDouble(), longitude = lon.toDouble(), radiusMeters = radius, wifiSsid = ssid, wifiBssid = bssid, kind = kind)); onDismiss()
        }) { Text("Save place") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable private fun ReminderDialog(places: List<Place>, onDismiss: () -> Unit, onSave: (Reminder) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var placeId by rememberSaveable { mutableStateOf(places.firstOrNull()?.id.orEmpty()) }
    var trigger by rememberSaveable { mutableStateOf("ARRIVE") }
    var requireWifi by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val place = places.firstOrNull { it.id == placeId }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("A reminder for later", fontFamily = FontFamily.Serif) }, text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { OutlinedTextField(text, { text = it.take(500) }, label = { Text("What do you want to remember?") }, placeholder = { Text("Water the plants") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth()) }
            item {
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Place, null); Spacer(Modifier.width(8.dp)); Text(place?.name ?: "Choose a place"); Spacer(Modifier.weight(1f)); Icon(Icons.Outlined.ExpandMore, null)
                    }
                    DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                        places.forEach { p -> DropdownMenuItem(text = { Text(p.name) }, onClick = { placeId = p.id; expanded = false; requireWifi = false }) }
                    }
                }
            }
            item { Text("REMIND ME", color = Muted, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp) }
            items(listOf("ARRIVE" to "When I arrive", "DWELL" to "While I'm there · after about 2 minutes", "LEAVE" to "When I leave")) { (value, label) ->
                Surface(onClick = { trigger = value; if (value == "LEAVE") requireWifi = false }, shape = RoundedCornerShape(12.dp), color = if (trigger == value) Color(0xFFE5EDDF) else Paper) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(trigger == value, onClick = { trigger = value; if (value == "LEAVE") requireWifi = false }); Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (place?.wifiSsid != null && trigger != "LEAVE") item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Require saved Wi-Fi", fontWeight = FontWeight.Medium); Text("May miss an arrival if Wi-Fi connects later.", color = Muted, style = MaterialTheme.typography.bodySmall) }
                    Switch(requireWifi, onCheckedChange = { requireWifi = it })
                }
            }
            item { Text("For your next visit. If you're already there, leave and return to trigger it.", color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
    }, confirmButton = { Button(enabled = text.isNotBlank() && place != null, onClick = { onSave(Reminder(text = text.trim(), placeId = placeId, trigger = trigger, requireWifi = requireWifi)) }) { Text("Set reminder") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
