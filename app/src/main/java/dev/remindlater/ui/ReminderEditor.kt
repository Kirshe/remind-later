@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.remindlater.ui

import android.location.Location
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.remindlater.data.Place
import dev.remindlater.data.Reminder
import dev.remindlater.location.TriggerRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

private const val NewPlaceId = "new-place"
private const val DefaultRadius = 150f
private val Triggers = listOf("ARRIVE" to "Arrive", "DWELL" to "Stay 2m", "LEAVE" to "Leave")
private val Radii = listOf(100f, DefaultRadius, 250f, 500f)
private val BssidFormat = Regex("[0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5}")
private val InputShape = RoundedCornerShape(12.dp)

private enum class FormIssue { Reminder, Place, Name, Duplicate, Capture, BssidWithoutWifi, BssidFormat }

@Composable
internal fun ReminderEditor(
    editor: Editor,
    places: List<Place>,
    reminder: Reminder?,
    existing: Place?,
    initialPlaceId: String?,
    presetKind: PlaceKind?,
    placeReminderCount: Int,
    wifi: Pair<String?, String?>,
    access: ReminderAccess,
    save: EditorSave,
    vm: ReminderViewModel,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPreviewColors.current
    val forReminder = editor == Editor.Reminder
    var text by rememberSaveable { mutableStateOf(reminder?.text.orEmpty()) }
    var placeId by rememberSaveable {
        mutableStateOf(reminder?.placeId ?: initialPlaceId ?: if (presetKind != null) NewPlaceId else places.firstOrNull()?.id ?: NewPlaceId)
    }
    var trigger by rememberSaveable { mutableStateOf(reminder?.trigger ?: "ARRIVE") }
    var name by rememberSaveable {
        mutableStateOf(existing?.name ?: presetKind?.takeUnless { it == PlaceKind.Other }?.label.orEmpty())
    }
    var kind by rememberSaveable {
        mutableStateOf(existing?.kindInfo ?: presetKind ?: if (forReminder) PlaceKind.Other else PlaceKind.Home)
    }
    var radius by rememberSaveable { mutableFloatStateOf(existing?.radiusMeters ?: DefaultRadius) }
    var bssid by rememberSaveable { mutableStateOf(existing?.wifiBssid.orEmpty()) }
    var location by rememberSaveable { mutableStateOf<Location?>(null) }
    var capturedSsid by rememberSaveable { mutableStateOf<String?>(null) }
    var captureRequested by rememberSaveable { mutableStateOf(false) }
    var captureError by rememberSaveable { mutableStateOf<String?>(null) }
    var validationError by rememberSaveable { mutableStateOf<FormIssue?>(null) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }

    val inlinePlace = forReminder && placeId == NewPlaceId
    val showPlace = !forReminder || inlinePlace
    val selectedPlace = if (forReminder && !inlinePlace) places.firstOrNull { it.id == placeId } else null
    val saving = save == EditorSave.Saving || save is EditorSave.Saved
    val canDismiss = rememberUpdatedState(!saving)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = remember { { target -> target != SheetValue.Hidden || canDismiss.value } },
    )

    LaunchedEffect(captureRequested, access.reviewingCapture, access.captureProblem) {
        if (!captureRequested || access.reviewingCapture) return@LaunchedEffect
        if (access.captureProblem == null) {
            try {
                val captured = vm.engine.currentLocation()
                val ssid = vm.engine.connectedWifi().first
                val previousSsid = if (location != null) capturedSsid else existing?.wifiSsid
                if (previousSsid != null && previousSsid != ssid) bssid = ""
                location = captured
                capturedSsid = ssid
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

    ModalBottomSheet(
        onDismissRequest = { if (canDismiss.value) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        containerColor = colors.sheet,
        contentColor = colors.ink,
        scrimColor = colors.backdrop,
        contentWindowInsets = { WindowInsets.safeDrawing },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !saving),
        dragHandle = { BottomSheetDefaults.DragHandle(width = 38.dp, height = 4.dp, color = colors.strongLine) },
    ) {
        val focus = LocalFocusManager.current
        val reminderFocus = remember { FocusRequester() }
        val nameFocus = remember { FocusRequester() }
        val captureFocus = remember { FocusRequester() }
        val bssidFocus = remember { FocusRequester() }
        var focusBssidError by remember { mutableStateOf(false) }
        LaunchedEffect(advanced, focusBssidError) {
            if (advanced && focusBssidError) {
                bssidFocus.requestFocus()
                focusBssidError = false
            }
        }

        fun submit() {
            clearValidation()
            val trimmedName = name.trim()
            val captured = location
            val ssid = if (captured != null) capturedSsid else existing?.wifiSsid
            val restriction = bssid.trim().takeIf { !inlinePlace && it.isNotEmpty() }
            when {
                forReminder && text.isBlank() -> {
                    validationError = FormIssue.Reminder
                    reminderFocus.requestFocus()
                    return
                }
                forReminder && !inlinePlace && selectedPlace == null -> {
                    validationError = FormIssue.Place
                    return
                }
                showPlace && trimmedName.isEmpty() -> {
                    validationError = FormIssue.Name
                    nameFocus.requestFocus()
                    return
                }
                showPlace && places.any { it.id != existing?.id && it.name.equals(trimmedName, ignoreCase = true) } -> {
                    validationError = FormIssue.Duplicate
                    nameFocus.requestFocus()
                    return
                }
                showPlace && captured == null && existing == null -> {
                    validationError = FormIssue.Capture
                    focus.clearFocus()
                    captureFocus.requestFocus()
                    return
                }
                showPlace && restriction != null && (ssid.isNullOrBlank() || !BssidFormat.matches(restriction)) -> {
                    validationError = if (ssid.isNullOrBlank()) FormIssue.BssidWithoutWifi else FormIssue.BssidFormat
                    advanced = true
                    focusBssidError = true
                    return
                }
            }
            focus.clearFocus()
            val place = if (showPlace) {
                val latitude = captured?.latitude ?: checkNotNull(existing).latitude
                val longitude = captured?.longitude ?: checkNotNull(existing).longitude
                existing?.copy(
                    name = trimmedName, latitude = latitude, longitude = longitude, radiusMeters = radius,
                    wifiSsid = ssid, wifiBssid = restriction, kind = kind.value,
                ) ?: Place(
                    name = trimmedName, latitude = latitude, longitude = longitude, radiusMeters = radius,
                    wifiSsid = ssid, wifiBssid = restriction, kind = kind.value,
                )
            } else null
            if (forReminder) vm.saveReminder(text.trim(), selectedPlace?.id, trigger, place, reminder?.id)
            else vm.savePlace(checkNotNull(place))
        }

        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        reminder != null -> "Edit reminder"
                        forReminder -> "New reminder"
                        existing != null -> "Edit place"
                        else -> "Add a place"
                    },
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (reminder != null || existing != null) {
                    IconButton(
                        onClick = { focus.clearFocus(); confirmingDelete = true },
                        enabled = !saving && !confirmingDelete,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = colors.danger),
                    ) { Icon(PreviewIcons.Trash, if (forReminder) "Delete reminder" else "Delete place", Modifier.size(20.dp)) }
                }
                IconButton(onClick = onDismiss, enabled = !saving) { Icon(PreviewIcons.Close, "Close", Modifier.size(20.dp)) }
            }
            if (confirmingDelete) {
                val message = when {
                    existing == null -> "Delete this reminder?"
                    placeReminderCount == 0 -> "Delete ${existing.name}?"
                    placeReminderCount == 1 -> "Delete ${existing.name} and 1 reminder?"
                    else -> "Delete ${existing.name} and $placeReminderCount reminders?"
                }
                DeleteConfirmation(message, !saving, onCancel = { confirmingDelete = false }, onDelete = onDelete)
            }
            if (forReminder) {
                EditorTextField(
                    "Reminder", text, { text = it.take(500); clearValidation() }, "e.g. Buy milk", !saving, reminderFocus,
                    error = "Enter a reminder first.".takeIf { validationError == FormIssue.Reminder },
                )
                EditorField("When") {
                    Row(
                        Modifier.fillMaxWidth().clip(CircleShape).background(colors.subtle).padding(3.dp).selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Triggers.forEach { (value, label) ->
                            EditorOption(
                                label, trigger == value, !saving, CircleShape, Modifier.weight(1f),
                                selectedColor = colors.surface, selectedInk = colors.ink, selectedBorder = colors.line,
                                onClick = { trigger = value; clearValidation() },
                            )
                        }
                    }
                }
                EditorField("Where") {
                    EditorChipRow {
                        places.forEach { place ->
                            PreviewChip(
                                text = place.name, icon = place.kindInfo.icon, selected = place.id == placeId, enabled = !saving,
                                onClick = {
                                    if (inlinePlace) focus.clearFocus()
                                    captureRequested = false
                                    placeId = place.id
                                    clearValidation()
                                },
                            )
                        }
                        PreviewChip(
                            text = "New", icon = PreviewIcons.Plus, selected = inlinePlace, dashed = true, enabled = !saving,
                            onClick = { placeId = NewPlaceId; clearValidation() },
                        )
                    }
                    if (validationError == FormIssue.Place) EditorStatus("Choose a place.", colors.dangerTint, colors.danger)
                }
            }
            if (showPlace) {
                Surface(
                    shape = RoundedCornerShape(16.dp), color = colors.canvas, contentColor = colors.ink,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        if (inlinePlace) Text("New place", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                        EditorTextField(
                            "Place name", name, { name = it.take(60); clearValidation() }, "e.g. Home", !saving, nameFocus,
                            error = when (validationError) {
                                FormIssue.Name -> "Enter a place name."
                                FormIssue.Duplicate -> "“${name.trim()}” is already saved."
                                else -> null
                            },
                        )
                        EditorField("Type") {
                            EditorChipRow {
                                PlaceKind.entries.forEach { option ->
                                    PreviewChip(
                                        text = option.label, icon = option.icon, selected = kind == option, enabled = !saving,
                                        onClick = { kind = option; clearValidation() },
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                focus.clearFocus()
                                captureError = null
                                clearValidation()
                                captureRequested = true
                                if (access.captureProblem != null) access.reviewCapture()
                            },
                            modifier = Modifier.fillMaxWidth().focusRequester(captureFocus),
                            enabled = !saving && !captureRequested,
                            shape = CircleShape,
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.ink),
                            border = BorderStroke(1.dp, colors.strongLine),
                        ) {
                            Icon(PreviewIcons.Locate, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    captureRequested && !access.reviewingCapture && access.captureProblem == null -> "Finding location…"
                                    location != null -> "Re-capture location"
                                    existing != null -> "Update current location"
                                    else -> "Use current location"
                                },
                            )
                        }
                        if (location != null) {
                            EditorStatus(
                                capturedSsid?.let { "Captured · $it saved" } ?: "Captured · no Wi-Fi, using GPS only",
                                colors.tint, colors.onTint,
                            )
                        } else if (existing != null) {
                            EditorStatus(
                                existing.wifiSsid?.let { "Saved · $it" } ?: "Saved · GPS only (${existing.radiusMeters.toInt()}m)",
                                colors.subtle, colors.ink,
                            )
                        }
                        val captureMessage = if (validationError == FormIssue.Capture) {
                            "Tap “Use current location” while you’re at this place."
                        } else captureError
                        captureMessage?.let { EditorStatus(it, colors.dangerTint, colors.danger) }
                        Text(
                            "Capture while you’re at the place. Connected Wi-Fi is saved automatically; GPS covers places without Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall, color = colors.muted,
                        )
                        if (!inlinePlace) {
                            AdvancedSettings(
                                expanded = advanced, onToggle = { advanced = !advanced }, enabled = !saving,
                                radius = radius, onRadiusChange = { radius = it; clearValidation() },
                                bssid = bssid, onBssidChange = { bssid = it.take(64); clearValidation() }, bssidFocus = bssidFocus,
                                bssidError = when (validationError) {
                                    FormIssue.BssidWithoutWifi -> "Capture while connected to Wi-Fi to use a BSSID, or leave it blank."
                                    FormIssue.BssidFormat -> "Enter a Wi-Fi BSSID like a4:2b:8c:10:f3:21, or leave it blank."
                                    else -> null
                                },
                            )
                        }
                    }
                }
            }
            val captured = location
            val timingPlace = if (inlinePlace && captured != null) {
                remember(captured, capturedSsid) {
                    Place(id = NewPlaceId, name = "", latitude = captured.latitude, longitude = captured.longitude, wifiSsid = capturedSsid)
                }
            } else selectedPlace
            timingPlace?.let {
                val timingName = if (inlinePlace) name.trim().ifEmpty { "this place" } else it.name
                TimingNote(it, timingName, trigger, wifi)
            }
            (save as? EditorSave.Failure)?.message?.let {
                EditorStatus(it, colors.dangerTint, colors.danger)
            }
            Button(
                onClick = ::submit, enabled = !saving && !captureRequested,
                modifier = Modifier.fillMaxWidth(), shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
            ) {
                Text(
                    when {
                        reminder != null -> "Save changes"
                        forReminder -> "Save reminder"
                        existing != null -> "Save place"
                        else -> "Add place"
                    },
                )
            }
        }
    }
}

@Composable
private fun EditorField(label: String, labelModifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label.uppercase(), labelModifier, color = LocalPreviewColors.current.muted,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp,
        )
        content()
    }
}

@Composable
private fun EditorTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    error: String? = null,
) {
    val colors = LocalPreviewColors.current
    EditorField(label, Modifier.clearAndSetSemantics {}) {
        OutlinedTextField(
            value, onChange,
            Modifier.fillMaxWidth().focusRequester(focusRequester).semantics { contentDescription = label },
            placeholder = { Text(placeholder) }, enabled = enabled, singleLine = true, isError = error != null,
            supportingText = error?.let { message ->
                { Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.danger) }
            },
            keyboardOptions = keyboardOptions, shape = InputShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surface, unfocusedContainerColor = colors.canvas,
                focusedBorderColor = colors.primary, unfocusedBorderColor = colors.strongLine,
                focusedTextColor = colors.ink, unfocusedTextColor = colors.ink,
                focusedPlaceholderColor = colors.muted, unfocusedPlaceholderColor = colors.muted,
            ),
        )
    }
}

@Composable
private fun EditorChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 1.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun EditorOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    shape: Shape,
    modifier: Modifier,
    selectedColor: Color,
    selectedInk: Color,
    selectedBorder: Color,
    idleColor: Color = Color.Transparent,
    idleBorder: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    val colors = LocalPreviewColors.current
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (selected) selectedColor else idleColor)
            .border(1.dp, if (selected) selectedBorder else idleBorder, shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (selected) selectedInk else colors.muted
        Text(
            label, color = if (enabled) ink else ink.copy(alpha = 0.5f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun AdvancedSettings(
    expanded: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean,
    radius: Float,
    onRadiusChange: (Float) -> Unit,
    bssid: String,
    onBssidChange: (String) -> Unit,
    bssidFocus: FocusRequester,
    bssidError: String?,
) {
    val colors = LocalPreviewColors.current
    Surface(shape = InputShape, color = colors.canvas, border = BorderStroke(1.dp, colors.line)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Advanced signal settings", Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.labelMedium)
                Icon(PreviewIcons.Chevron, null, Modifier.size(16.dp).rotate(if (expanded) 90f else 0f), tint = colors.muted)
            }
            if (expanded) {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorTextField(
                        "Wi-Fi BSSID (optional)", bssid, onBssidChange, "e.g. a4:2b:8c:10:f3:21", enabled, bssidFocus,
                        KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        error = bssidError,
                    )
                    EditorField("Geofence radius") {
                        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Radii.forEach { option ->
                                EditorOption(
                                    "${option.toInt()}m", radius == option, enabled, RoundedCornerShape(9.dp), Modifier.weight(1f),
                                    selectedColor = colors.tint, selectedInk = colors.onTint, selectedBorder = colors.primary,
                                    idleColor = colors.surface, idleBorder = colors.line, onClick = { onRadiusChange(option) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimingNote(place: Place, name: String, trigger: String, wifi: Pair<String?, String?>) {
    val colors = LocalPreviewColors.current
    val here = TriggerRules.wifiMatches(place, wifi.first, wifi.second)
    val message = if (here) {
        when (trigger) {
            "LEAVE" -> "You’re at $name now — departure uses GPS after a recorded visit."
            "DWELL" -> "You’re at $name now — fires on your next visit."
            else -> "You’re at $name now — fires next time you arrive."
        }
    } else {
        when (trigger) {
            "LEAVE" -> "$name · GPS · when you leave after a recorded visit"
            "DWELL" -> "$name · GPS · triggers after about 2 min there"
            else -> "$name · ${if (place.wifiSsid.isNullOrBlank()) "GPS" else "Wi-Fi or GPS"} · triggers on your next visit"
        }
    }
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(7.dp).background(if (here) colors.amber else colors.success, CircleShape))
        Text(message, color = if (here) colors.ink else colors.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun EditorStatus(message: String, background: Color, foreground: Color) {
    Text(
        message,
        Modifier.fillMaxWidth().background(background, RoundedCornerShape(10.dp)).padding(horizontal = 11.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = foreground, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun DeleteConfirmation(message: String, enabled: Boolean, onCancel: () -> Unit, onDelete: () -> Unit) {
    val colors = LocalPreviewColors.current
    Column(
        Modifier.fillMaxWidth().background(colors.dangerTint, InputShape).padding(start = 12.dp, end = 12.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = colors.danger, fontWeight = FontWeight.SemiBold,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = colors.muted)) {
                Text("Cancel")
            }
            TextButton(onClick = onDelete, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = colors.danger)) {
                Text("Delete", fontWeight = FontWeight.Bold)
            }
        }
    }
}
