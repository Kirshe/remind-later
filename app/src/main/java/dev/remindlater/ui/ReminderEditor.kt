@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.remindlater.ui

import android.location.Location
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.remindlater.data.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

private const val AddPlace = "add-place"
private const val AddPlaceLabel = "+ Add a place…"
private val Triggers = listOf("ARRIVE" to "When I arrive", "DWELL" to "After about 2 minutes there", "LEAVE" to "When I leave")

@Composable
internal fun ReminderEditor(
    editor: Editor,
    places: List<Place>,
    existing: Place?,
    access: ReminderAccess,
    save: EditorSave,
    vm: ReminderViewModel,
    onDismiss: () -> Unit,
) {
    val forReminder = editor == Editor.Reminder
    var text by rememberSaveable { mutableStateOf("") }
    var placeId by rememberSaveable { mutableStateOf<String?>(null) }
    var trigger by rememberSaveable { mutableStateOf("ARRIVE") }
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var location by rememberSaveable { mutableStateOf<Location?>(null) }
    var ssid by rememberSaveable { mutableStateOf<String?>(null) }
    var bssid by rememberSaveable { mutableStateOf<String?>(null) }
    var captureRequested by rememberSaveable { mutableStateOf(false) }
    var captureError by rememberSaveable { mutableStateOf<String?>(null) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }
    val inlinePlace = forReminder && placeId == AddPlace
    val showPlace = !forReminder || inlinePlace
    val saving = save == EditorSave.Saving || save == EditorSave.Saved
    val focus = LocalFocusManager.current

    LaunchedEffect(captureRequested, access.reviewingCapture, access.captureProblem) {
        if (!captureRequested || access.reviewingCapture) return@LaunchedEffect
        if (access.captureProblem == null) {
            try {
                val captured = vm.engine.currentLocation()
                val wifi = vm.engine.connectedWifi()
                location = captured
                ssid = wifi.first
                bssid = wifi.second
            } catch (_: TimeoutCancellationException) {
                captureError = "Finding your location took too long. Try again outdoors."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                captureError = "Couldn’t get your location. Try again outdoors."
            }
        }
        captureRequested = false
    }

    fun clearValidation() {
        validationError = null
        if (save is EditorSave.Failure) vm.resetEditorSave()
    }
    fun submit() {
        clearValidation()
        val captured = location
        val problem = when {
            forReminder && text.isBlank() -> "Enter a reminder."
            forReminder && placeId == null -> "Choose a place."
            showPlace && name.isBlank() -> "Enter a place name."
            showPlace && captured == null && existing == null -> "Use your current location to save this place."
            else -> null
        }
        if (problem != null) {
            validationError = problem
            return
        }
        focus.clearFocus()
        val place = if (!showPlace) null else if (captured != null) {
            existing?.copy(name = name, latitude = captured.latitude, longitude = captured.longitude, wifiSsid = ssid, wifiBssid = bssid)
                ?: Place(name = name, latitude = captured.latitude, longitude = captured.longitude, wifiSsid = ssid, wifiBssid = bssid)
        } else checkNotNull(existing).copy(name = name)
        if (forReminder) vm.saveReminder(text, placeId.takeUnless { inlinePlace }, trigger, place)
        else vm.savePlace(checkNotNull(place))
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(when {
                    forReminder -> "New reminder"
                    existing != null -> "Edit place"
                    else -> "Add a place"
                }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss, enabled = !saving) { Icon(Icons.Outlined.Close, "Close editor") }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (forReminder) {
                    OutlinedTextField(
                        text, { text = it.take(500); clearValidation() }, Modifier.fillMaxWidth(), enabled = !saving,
                        label = { Text("Reminder") }, placeholder = { Text("e.g. Pick up groceries") }, maxLines = 4,
                    )
                    val selectedPlace = if (inlinePlace) AddPlaceLabel else places.firstOrNull { it.id == placeId }?.name
                    EditorDropdown("Place", selectedPlace ?: "Choose a place", !saving) { dismiss ->
                        places.forEach { place ->
                            DropdownMenuItem(text = { Text(place.name) }, onClick = { placeId = place.id; clearValidation(); dismiss() })
                        }
                        DropdownMenuItem(text = { Text(AddPlaceLabel) }, onClick = { placeId = AddPlace; clearValidation(); dismiss() })
                    }
                }
                if (showPlace) {
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.fillMaxWidth().padding(if (inlinePlace) 12.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (inlinePlace) Text("New place", style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(
                                name, { name = it.take(60); clearValidation() }, Modifier.fillMaxWidth(), enabled = !saving,
                                label = { Text("Place name") }, placeholder = { Text("e.g. Office") }, singleLine = true,
                            )
                            OutlinedButton(
                                onClick = {
                                    focus.clearFocus()
                                    captureError = null
                                    clearValidation()
                                    captureRequested = true
                                    if (access.captureProblem != null) access.reviewCapture()
                                },
                                enabled = !saving && !captureRequested,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.MyLocation, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (captureRequested && access.captureProblem == null && !access.reviewingCapture) "Finding location…" else "Use current location")
                            }
                            val locationNote = when {
                                location != null && ssid != null -> "Location selected · $ssid saved"
                                location != null -> "Location selected · no Wi-Fi. Using location only."
                                existing != null && !existing.wifiSsid.isNullOrBlank() -> "Wi-Fi and location"
                                existing != null -> "Location only"
                                else -> null
                            }
                            locationNote?.let {
                                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary)
                            }
                            captureError?.let { EditorError(it) }
                            Detail("Do this while you’re at the place. Connected Wi-Fi is saved automatically; no Wi-Fi is needed for location reminders.")
                        }
                    }
                }
                if (forReminder) {
                    EditorDropdown("When", Triggers.first { it.first == trigger }.second, !saving) { dismiss ->
                        Triggers.forEach { (value, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { trigger = value; dismiss() })
                        }
                    }
                    Detail("This reminder is for your next visit.")
                }
                (validationError ?: (save as? EditorSave.Failure)?.message)?.let { EditorError(it) }
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = !saving && !captureRequested) {
                Text(if (forReminder) "Save reminder" else "Save place")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } },
    )
}

@Composable
private fun EditorDropdown(label: String, value: String, enabled: Boolean, items: @Composable (() -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it && enabled }) {
        OutlinedTextField(
            value, {}, Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled),
            readOnly = true, enabled = enabled, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { items { expanded = false } }
    }
}

@Composable
private fun EditorError(message: String) {
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
}
