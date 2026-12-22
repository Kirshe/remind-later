@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.remindlater.ui

import android.app.NotificationManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.remindlater.ReminderApp
import dev.remindlater.data.Place
import dev.remindlater.data.Reminder
import dev.remindlater.location.TriggerRules
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class Editor { Reminder, Place }

private val Content = Modifier.widthIn(max = 560.dp).fillMaxWidth()
private val CardShape = RoundedCornerShape(16.dp)
private val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp)
private val NoWifi: Pair<String?, String?> = null to null

@Composable
fun RemindLaterScreen(vm: ReminderViewModel) = PreviewTheme {
    val places by vm.places.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val lastUsedPlaceId by vm.lastUsedPlaceId.collectAsStateWithLifecycle()
    val registrationIssue by vm.registrationIssue.collectAsStateWithLifecycle()
    val wifi by vm.engine.wifiSnapshot.collectAsStateWithLifecycle()
    val save by vm.editorSave.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val monitoring = (context.applicationContext as ReminderApp).wifiMonitoring
    val monitoringRunning by monitoring.running.collectAsStateWithLifecycle()
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val access = rememberReminderAccess(onRefresh = {
        vm.engine.refreshWifiSnapshot()
        vm.refresh()
    })

    var showPlaces by rememberSaveable { mutableStateOf(false) }
    var editor by rememberSaveable { mutableStateOf<Editor?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var initialPlaceId by rememberSaveable { mutableStateOf<String?>(null) }
    var presetKind by rememberSaveable { mutableStateOf<PlaceKind?>(null) }
    var filterId by rememberSaveable { mutableStateOf<String?>(null) }
    var completedExpanded by rememberSaveable { mutableStateOf(false) }
    var showNotifications by rememberSaveable { mutableStateOf(false) }
    val reminderScroll = rememberLazyListState()
    val placesScroll = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var snackJob by remember { mutableStateOf<Job?>(null) }

    val placesById = remember(places) { places.associateBy(Place::id) }
    val activeCounts = remember(reminders) { reminders.asSequence().filter { it.state != "DONE" }.groupingBy(Reminder::placeId).eachCount() }
    val selectedFilter = filterId?.takeIf { places.size >= 2 && it in placesById }
    val armed = remember(reminders) { reminders.filter { it.state == "ARMED" } }
    val watched = remember(armed, placesById) {
        armed.asSequence().filter { it.trigger == "ARRIVE" }.map(Reminder::placeId).distinct()
            .mapNotNull(placesById::get).filter { !it.wifiSsid.isNullOrBlank() }.toList()
    }
    val here = remember(places, wifi, access.problem) {
        if (access.problem == null) places.firstOrNull { TriggerRules.wifiMatches(it, wifi.first, wifi.second) } else null
    }
    val problem = access.problem.takeIf { armed.isNotEmpty() }
    val issue = registrationIssue.takeIf { armed.isNotEmpty() && problem == null }

    fun showNotice(message: String, undo: (() -> Unit)? = null) {
        snackJob?.cancel()
        snackJob = scope.launch {
            if (snackbar.showSnackbar(message, actionLabel = undo?.let { "Undo" }, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                undo?.invoke()
            }
        }
    }
    fun closeEditor() {
        editor = null
        vm.resetEditorSave()
    }
    fun openReminder(reminder: Reminder? = null, place: Place? = null, kind: PlaceKind? = null) {
        editId = reminder?.id
        presetKind = kind
        initialPlaceId = reminder?.placeId ?: place?.id ?: if (kind != null) null else
            selectedFilter ?: lastUsedPlaceId?.takeIf(placesById::containsKey) ?: places.firstOrNull()?.id
        editor = Editor.Reminder
    }
    fun openPlace(place: Place? = null) {
        editId = place?.id
        editor = Editor.Place
    }

    val finished = save as? EditorSave.Saved
    LaunchedEffect(finished) {
        if (finished != null) {
            val needsAccess = editor == Editor.Reminder && editId == null && access.problem != null
            if (finished.placeId != null && selectedFilter != null) filterId = finished.placeId
            closeEditor()
            if (needsAccess) access.review() else showNotice(finished.message)
        }
    }
    LaunchedEffect(vm) { vm.notice.collect { showNotice(it.message, it.undo) } }
    BackHandler(showPlaces && editor == null && access.step == null && !showNotifications) { showPlaces = false }

    val colors = LocalPreviewColors.current
    Column(Modifier.fillMaxSize().background(colors.canvas).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Header(
            title = if (showPlaces) "Places" else "Reminders",
            status = when {
                problem != null || issue != null -> "Paused"
                here != null -> "At ${here.name}"
                monitoringRunning && watched.isNotEmpty() -> "Watching ${watched.size} Wi-Fi"
                armed.isNotEmpty() -> "Geofence active"
                else -> "Ready"
            },
            live = here != null || monitoringRunning && watched.isNotEmpty(),
            paused = problem != null || issue != null,
            onStatus = {
                when {
                    problem != null -> access.review()
                    issue != null -> showPlaces = false
                    else -> showNotifications = true
                }
            },
            modifier = Content.align(Alignment.CenterHorizontally),
        )
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
            if (showPlaces) {
                LazyColumn(Content, state = placesScroll, contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (places.isEmpty()) {
                        item {
                            EmptyState(PreviewIcons.Home, "No places saved", "Stand at Home, Work, or anywhere you visit often to save its Wi-Fi and location.") {
                                Button(onClick = { openPlace() }) {
                                    Icon(PreviewIcons.Plus, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Add a place")
                                }
                            }
                        }
                    } else {
                        item { SectionTitle("Your places · ${places.size}") }
                        items(places, key = Place::id) { place ->
                            PlaceCard(place, activeCounts[place.id] ?: 0, onEdit = { openPlace(place) }, onAdd = {
                                showPlaces = false
                                openReminder(place = place)
                            })
                        }
                    }
                }
            } else {
                val filtered = remember(reminders, selectedFilter) { if (selectedFilter == null) reminders else reminders.filter { it.placeId == selectedFilter } }
                val (delivered, upcoming, completed) = remember(filtered) { Triple(
                    filtered.filter { it.state == "FIRED" }, filtered.filter { it.state == "ARMED" }, filtered.filter { it.state == "DONE" },
                ) }
                fun onDone(reminder: Reminder) { vm.state(reminder, "DONE") }
                fun onRearm(reminder: Reminder) { vm.state(reminder, "ARMED") }
                LazyColumn(Content, state = reminderScroll, contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (problem != null) item { Recovery("Reminders are paused", problem.recovery, "Review access", access.review) }
                    if (issue != null) item { Recovery("Detection needs attention", issue, "Retry", { vm.refresh() }) }
                    if (places.size >= 2 && reminders.isNotEmpty()) item {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp, vertical = 4.dp).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            PreviewChip("All", { filterId = null }, selected = selectedFilter == null)
                            places.forEach { place ->
                                PreviewChip(place.name, { filterId = place.id }, icon = place.kindInfo.icon, selected = selectedFilter == place.id)
                            }
                        }
                    }
                    if (delivered.isNotEmpty()) item { SectionTitle("Delivered · ${delivered.size}", amber = true) }
                    items(delivered, key = Reminder::id) { reminder ->
                        ReminderCard(reminder, placesById[reminder.placeId], { openReminder(reminder) }, { onDone(reminder) }, { onRearm(reminder) })
                    }
                    if (upcoming.isNotEmpty()) item { SectionTitle("Upcoming · ${upcoming.size}") }
                    items(upcoming, key = Reminder::id) { reminder ->
                        ReminderCard(reminder, placesById[reminder.placeId], { openReminder(reminder) }, { onDone(reminder) })
                    }
                    if (filtered.isEmpty()) item {
                        EmptyState(PreviewIcons.Pin, "No reminders yet", "Write something once and get nudged the next time you reach a place.") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                if (places.isEmpty()) {
                                    PreviewChip("At Home", { openReminder(kind = PlaceKind.Home) }, icon = PreviewIcons.Plus)
                                    PreviewChip("At Work", { openReminder(kind = PlaceKind.Work) }, icon = PreviewIcons.Plus)
                                    PreviewChip("Custom place", { openReminder(kind = PlaceKind.Other) }, icon = PreviewIcons.Plus)
                                } else {
                                    val starters = selectedFilter?.let(placesById::get)?.let(::listOf) ?: places.take(3)
                                    starters.forEach { place -> PreviewChip("At ${place.name}", { openReminder(place = place) }, icon = PreviewIcons.Plus) }
                                }
                            }
                        }
                    }
                    if (completed.isNotEmpty()) item {
                        Row(
                            Modifier.padding(top = 10.dp).clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = if (completedExpanded) "Collapse" else "Expand") { completedExpanded = !completedExpanded }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(PreviewIcons.Chevron, null, Modifier.size(15.dp).rotate(if (completedExpanded) 90f else 0f), tint = colors.muted)
                            Text("Completed (${completed.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.muted)
                        }
                    }
                    if (completedExpanded) items(completed, key = Reminder::id) { reminder ->
                        ReminderCard(reminder, placesById[reminder.placeId], { openReminder(reminder) }, { onRearm(reminder) }, onDelete = { vm.delete(reminder) })
                    }
                }
            }
            Column(Content.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalAlignment = Alignment.End) {
                FloatingActionButton(
                    onClick = { if (showPlaces) openPlace() else openReminder() },
                    modifier = Modifier.padding(end = 18.dp).size(56.dp),
                    shape = RoundedCornerShape(18.dp), containerColor = colors.primary, contentColor = colors.onPrimary,
                ) { Icon(PreviewIcons.Plus, if (showPlaces) "Add a place" else "New reminder", Modifier.size(24.dp)) }
                SnackbarHost(snackbar, Modifier.padding(horizontal = 14.dp)) { data ->
                    Snackbar(
                        modifier = Modifier.padding(top = 10.dp), snackbarData = data, shape = RoundedCornerShape(14.dp),
                        containerColor = colors.snack, contentColor = colors.onSnack, actionColor = colors.snackAction,
                    )
                }
            }
        }
        BottomTabs(showPlaces, delivered = reminders.any { it.state == "FIRED" }, onSelect = { showPlaces = it })
    }

    editor?.let { active ->
        val reminder = if (active == Editor.Reminder) editId?.let { id -> reminders.firstOrNull { it.id == id } } else null
        val place = if (active == Editor.Place) editId?.let(placesById::get) else null
        if (editId == null || reminder != null || place != null) {
            ReminderEditor(
                active, places, reminder, place, initialPlaceId, presetKind,
                if (place == null) 0 else reminders.count { it.placeId == place.id },
                if (access.captureProblem == null) wifi else NoWifi, access, save, vm,
                onDelete = {
                    reminder?.let { vm.delete(it) }
                    place?.let { vm.delete(it) }
                    closeEditor()
                },
                onDismiss = ::closeEditor,
            )
        }
    }
    access.step?.let { AccessDialog(it, access.actionLabel, access.request, access.dismiss) }
    if (showNotifications) {
        val activeIds = remember { manager.activeNotifications.mapNotNull { it.tag }.toSet() }
        NotificationDialog(
            watched = if (monitoringRunning) watched else emptyList(),
            delivered = reminders.filter { it.state == "FIRED" && it.id in activeIds },
            places = placesById,
            onDismiss = { showNotifications = false },
            onAction = { reminder, state -> showNotifications = false; vm.state(reminder, state) },
        )
    }
}

@Composable
private fun Header(title: String, status: String, live: Boolean, paused: Boolean, onStatus: () -> Unit, modifier: Modifier) {
    val colors = LocalPreviewColors.current
    Row(modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
        BoxWithConstraints {
            Row(
                Modifier.widthIn(max = maxWidth * .46f).heightIn(min = 48.dp)
                    .clip(CircleShape).clickable(role = Role.Button, onClick = onStatus),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.heightIn(min = 32.dp).border(1.dp, if (paused) colors.amberBorder else colors.line, CircleShape)
                        .background(if (paused) colors.amberBackground else colors.surface, CircleShape).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(13.dp).background(if (live && !paused) colors.success.copy(alpha = .2f) else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(7.dp).background(when { paused -> colors.amber; live -> colors.success; else -> colors.muted }, CircleShape))
                    }
                    Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
                        color = when { paused -> colors.amberInk; live -> colors.ink; else -> colors.muted })
                }
            }
        }
    }
}

@Composable
private fun BottomTabs(places: Boolean, delivered: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = LocalPreviewColors.current
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(color = colors.line)
        Row(
            Content.align(Alignment.CenterHorizontally).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 10.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BottomTab("Reminders", PreviewIcons.Bell, !places, delivered, { onSelect(false) }, Modifier.weight(1f))
            BottomTab("Places", PreviewIcons.Pin, places, false, { onSelect(true) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BottomTab(label: String, icon: ImageVector, selected: Boolean, badge: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = LocalPreviewColors.current
    Column(
        modifier.clip(CardShape).selectable(selected, role = Role.Tab, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(58.dp, 30.dp).background(if (selected) colors.tint else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (selected) colors.onTint else colors.muted)
            if (badge) Box(Modifier.align(Alignment.TopEnd).offset(x = (-10).dp, y = 2.dp).size(12.dp)
                .background(colors.amber, CircleShape).border(2.dp, colors.surface, CircleShape)
                .semantics { contentDescription = "Delivered reminders" })
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) colors.ink else colors.muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold)
    }
}

@Composable
private fun SectionTitle(text: String, amber: Boolean = false) {
    val colors = LocalPreviewColors.current
    Text(text.uppercase(), Modifier.padding(start = 4.dp, top = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.labelSmall, color = if (amber) colors.amber else colors.muted)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCard(
    reminder: Reminder, place: Place?, onEdit: () -> Unit, onCheck: () -> Unit,
    onRearm: (() -> Unit)? = null, onDelete: (() -> Unit)? = null,
) {
    val colors = LocalPreviewColors.current
    val delivered = reminder.state == "FIRED"
    val done = reminder.state == "DONE"
    val accent = if (delivered) colors.amber else colors.primary
    Surface(
        modifier = Modifier.fillMaxWidth().alpha(if (done) .72f else 1f), shape = CardShape,
        color = if (delivered) colors.amberBackground else colors.surface,
        border = BorderStroke(1.dp, if (delivered) colors.amberBorder else colors.line),
    ) {
        Row(
            Modifier.height(IntrinsicSize.Min).padding(end = 14.dp),
            verticalAlignment = if (delivered) Alignment.Top else Alignment.CenterVertically,
        ) {
            if (delivered) Box(Modifier.padding(vertical = 12.dp).width(4.dp).fillMaxHeight().background(accent, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
            Box(
                Modifier.padding(start = if (delivered) 2.dp else 6.dp, end = 4.dp, top = if (delivered) 6.dp else 0.dp).size(44.dp)
                    .clip(CircleShape).clickable(role = Role.Button, onClick = onCheck)
                    .semantics { contentDescription = if (done) "Restore: ${reminder.text}" else "Mark done: ${reminder.text}" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(28.dp).background(if (done) colors.primary else Color.Transparent, CircleShape)
                        .border(1.8.dp, if (delivered || done) accent else colors.strongLine, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (done) Icon(PreviewIcons.Check, null, Modifier.size(14.dp), tint = colors.onPrimary) }
            }
            Column(Modifier.weight(1f).padding(vertical = 11.dp)) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Edit reminder", onClick = onEdit)
                        .padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(reminder.text, style = MaterialTheme.typography.titleMedium, color = colors.ink,
                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (place != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(place.kindInfo.icon, null, Modifier.size(13.dp), tint = colors.muted)
                                Meta(place.name)
                            }
                            Meta("·")
                        }
                        Meta(when (reminder.trigger) {
                            "LEAVE" -> if (delivered) "Left" else "Leave"
                            "DWELL" -> if (delivered) "Stayed 2m" else "Stay 2m"
                            else -> if (delivered) "Arrived" else "Arrive"
                        })
                        if (place != null && reminder.trigger == "ARRIVE") SignalBadge(!place.wifiSsid.isNullOrBlank(), delivered)
                    }
                }
                if (onRearm != null) {
                    Spacer(Modifier.height(7.dp))
                    SmallAction("Next visit", onRearm, icon = PreviewIcons.Repeat, amber = true)
                }
            }
            if (onDelete != null) IconButton(onClick = onDelete) {
                Icon(PreviewIcons.Trash, "Delete: ${reminder.text}", Modifier.size(19.dp), tint = colors.muted)
            }
        }
    }
}

@Composable
private fun Meta(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = LocalPreviewColors.current.muted)
}

@Composable
private fun SignalBadge(wifi: Boolean, delivered: Boolean) {
    val colors = LocalPreviewColors.current
    val color = if (!wifi) colors.muted else if (delivered) colors.amberInk else colors.onTint
    Row(
        Modifier.background(when { !wifi -> colors.subtle; delivered -> colors.amber.copy(alpha = .14f).compositeOver(colors.surface); else -> colors.tint }, CircleShape)
            .padding(horizontal = 7.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (wifi) Icon(PreviewIcons.Wifi, null, Modifier.size(11.dp), tint = color)
        Text(if (wifi) "Wi-Fi" else "GPS", style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun PlaceCard(place: Place, count: Int, onEdit: () -> Unit, onAdd: () -> Unit) {
    val colors = LocalPreviewColors.current
    val wifi = !place.wifiSsid.isNullOrBlank()
    Surface(shape = CardShape, color = colors.surface, border = BorderStroke(1.dp, colors.line)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 9.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Edit place", onClick = onEdit).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).background(if (wifi) colors.tint else colors.subtle, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(place.kindInfo.icon, null, Modifier.size(19.dp), tint = if (wifi) colors.onTint else colors.muted)
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(place.name, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (wifi) Icon(PreviewIcons.Wifi, null, Modifier.size(13.dp), tint = colors.muted)
                        Meta("${if (wifi) place.wifiSsid else "GPS only · ${place.radiusMeters.toInt()}m"} · $count active")
                    }
                }
            }
            IconButton(onClick = onAdd) {
                Box(Modifier.size(38.dp).background(colors.tint, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(PreviewIcons.Plus, "Add reminder at ${place.name}", Modifier.size(19.dp), tint = colors.onTint)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, detail: String, actions: @Composable () -> Unit) {
    val colors = LocalPreviewColors.current
    Surface(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(top = 28.dp), RoundedCornerShape(20.dp), colors.surface,
        border = BorderStroke(1.dp, colors.line)) {
        Column(Modifier.padding(vertical = 28.dp, horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(52.dp).background(colors.tint, CardShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(26.dp), tint = colors.onTint)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.ink, textAlign = TextAlign.Center)
            Text(detail, Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
            Box(Modifier.padding(top = 6.dp)) { actions() }
        }
    }
}

@Composable
private fun Recovery(title: String, detail: String, action: String, onClick: () -> Unit) {
    val colors = LocalPreviewColors.current
    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), CardShape, colors.amberBackground, border = BorderStroke(1.dp, colors.amberBorder)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(PreviewIcons.Alert, null, Modifier.size(19.dp), tint = colors.amber)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = colors.amberInk)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.amberInk)
                Spacer(Modifier.height(1.dp))
                SmallAction(action, onClick)
            }
        }
    }
}

@Composable
private fun SmallAction(text: String, onClick: () -> Unit, icon: ImageVector? = null, amber: Boolean = false) {
    val colors = LocalPreviewColors.current
    Row(
        Modifier.heightIn(min = if (amber) 30.dp else 34.dp).clip(CircleShape).background(colors.surface)
            .border(1.dp, if (amber) colors.amberBorder else colors.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val ink = if (amber) colors.amberInk else colors.ink
        icon?.let { Icon(it, null, Modifier.size(16.dp), tint = ink) }
        Text(text, style = MaterialTheme.typography.labelMedium, color = ink, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NotificationDialog(watched: List<Place>, delivered: List<Reminder>, places: Map<String, Place>, onDismiss: () -> Unit, onAction: (Reminder, String) -> Unit) {
    val colors = LocalPreviewColors.current
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(24.dp), containerColor = colors.sheet,
        title = { Text("Android notifications") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (watched.isNotEmpty()) item {
                    NotificationCard(PreviewIcons.Wifi, "Remind Later · Silent", "Watching for arrivals", "Watching ${watched.joinToString { it.name }} Wi-Fi")
                }
                items(delivered, key = Reminder::id) { reminder ->
                    val whenText = when (reminder.trigger) { "LEAVE" -> "Left"; "DWELL" -> "Stayed at"; else -> "At" }
                    NotificationCard(PreviewIcons.Bell, "Remind Later", reminder.text, places[reminder.placeId]?.let { "$whenText ${it.name}" }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onAction(reminder, "DONE") }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Done") }
                            OutlinedButton(onClick = { onAction(reminder, "ARMED") }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Next visit") }
                        }
                    }
                }
                if (watched.isEmpty() && delivered.isEmpty()) item { Meta("No active notifications right now.") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun NotificationCard(icon: ImageVector, app: String, title: String, detail: String?, actions: (@Composable () -> Unit)? = null) {
    val colors = LocalPreviewColors.current
    Surface(Modifier.fillMaxWidth(), CardShape, colors.canvas, border = BorderStroke(1.dp, colors.line)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(icon, null, Modifier.size(14.dp), tint = colors.primary)
                Meta(app)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            detail?.let { Meta(it) }
            actions?.invoke()
        }
    }
}
