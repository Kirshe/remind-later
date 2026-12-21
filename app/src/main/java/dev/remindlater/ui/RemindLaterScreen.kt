@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.remindlater.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.remindlater.data.Place
import dev.remindlater.data.Reminder
import kotlinx.coroutines.launch

private val Palette = lightColorScheme(
    primary = Color(0xFF285A42),
    primaryContainer = Color(0xFFE6F1E9),
    onPrimaryContainer = Color(0xFF172820),
    background = Color(0xFFF8FAF7),
    onBackground = Color(0xFF172820),
    surface = Color.White,
    onSurface = Color(0xFF172820),
    surfaceVariant = Color(0xFFF8FAF7),
    onSurfaceVariant = Color(0xFF526258),
    outline = Color(0xFF75877A),
    outlineVariant = Color(0xFFD9E2DB),
    errorContainer = Color(0xFFFFF7DF),
    onErrorContainer = Color(0xFF392D11),
)

@Composable
fun RemindLaterScreen(vm: ReminderViewModel) {
    MaterialTheme(colorScheme = Palette) {
        val places by vm.places.collectAsStateWithLifecycle()
        val reminders by vm.reminders.collectAsStateWithLifecycle()
        val registrationIssue by vm.registrationIssue.collectAsStateWithLifecycle()
        val notice by vm.notice.collectAsStateWithLifecycle()
        val save by vm.editorSave.collectAsStateWithLifecycle()
        val access = rememberReminderAccess(onRefresh = { vm.refresh() })
        var savedPlaces by rememberSaveable { mutableStateOf(false) }
        var editor by rememberSaveable { mutableStateOf<Editor?>(null) }
        var editPlaceId by rememberSaveable { mutableStateOf<String?>(null) }
        var completedExpanded by rememberSaveable { mutableStateOf(false) }
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }

        fun closeEditor() {
            editor = null
            editPlaceId = null
            vm.resetEditorSave()
        }
        LaunchedEffect(notice) {
            notice?.let {
                snackbar.showSnackbar(it)
                vm.notice.compareAndSet(it, null)
            }
        }
        LaunchedEffect(save) {
            if (save == EditorSave.Saved) {
                val message = if (editor == Editor.Reminder) "Reminder saved." else "Place saved."
                closeEditor()
                scope.launch { snackbar.showSnackbar(message) }
            }
        }
        BackHandler(drawer.isOpen || savedPlaces) {
            if (drawer.isOpen) scope.launch { drawer.close() } else savedPlaces = false
        }

        ModalNavigationDrawer(drawerState = drawer, gesturesEnabled = drawer.isOpen, drawerContent = {
            ModalDrawerSheet {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Remind Later", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = { scope.launch { drawer.close() } }) { Icon(Icons.Outlined.Close, "Close menu") }
                }
                Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NavigationDrawerItem(label = { Text("Reminders") }, icon = { Icon(Icons.Outlined.Notifications, null) }, selected = !savedPlaces,
                        onClick = { savedPlaces = false; scope.launch { drawer.close() } })
                    NavigationDrawerItem(label = { Text("Saved places") }, icon = { Icon(Icons.Outlined.Place, null) }, selected = savedPlaces,
                        onClick = { savedPlaces = true; scope.launch { drawer.close() } })
                }
            }
        }) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(
                        title = { Text(if (savedPlaces) "Saved places" else "Reminders", fontWeight = FontWeight.SemiBold) },
                        navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Outlined.Menu, "Open menu") } },
                    )
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                    if (savedPlaces) {
                        PlacesList(places, onAdd = { editor = Editor.Place }, onEdit = {
                            editPlaceId = it.id
                            editor = Editor.Place
                        }, onRemove = { vm.delete(it) })
                    } else {
                        ReminderList(
                            reminders, places, completedExpanded, { completedExpanded = !completedExpanded },
                            access, registrationIssue, onRetry = { vm.refresh() }, onAdd = { editor = Editor.Reminder },
                            onDone = { vm.state(it, "DONE") }, onRearm = { vm.state(it, "ARMED") }, onDelete = { vm.delete(it) },
                        )
                    }
                }
            }
        }

        editor?.let { active ->
            val existing = editPlaceId?.let { id -> places.firstOrNull { it.id == id } }
            if (editPlaceId == null || existing != null) {
                ReminderEditor(active, places, existing, access, save, vm, onDismiss = ::closeEditor)
            }
        }
        access.step?.let { step ->
            AccessDialog(step, access.actionLabel, access.request, access.dismiss)
        }
    }
}

internal enum class Editor { Reminder, Place }

private val ListModifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
private val ListPadding = PaddingValues(start = 18.dp, top = 16.dp, end = 18.dp, bottom = 22.dp)
private val CardShape = RoundedCornerShape(12.dp)

@Composable
private fun ReminderList(
    reminders: List<Reminder>,
    places: List<Place>,
    completedExpanded: Boolean,
    toggleCompleted: () -> Unit,
    access: ReminderAccess,
    registrationIssue: String?,
    onRetry: () -> Unit,
    onAdd: () -> Unit,
    onDone: (Reminder) -> Unit,
    onRearm: (Reminder) -> Unit,
    onDelete: (Reminder) -> Unit,
) {
    val byState = remember(reminders) { reminders.groupBy { it.state } }
    val placeNames = remember(places) { places.associate { it.id to it.name } }
    val upcoming = byState["ARMED"].orEmpty()
    val delivered = byState["FIRED"].orEmpty()
    val completed = byState["DONE"].orEmpty()
    LazyColumn(ListModifier, contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("New reminder")
            }
        }
        val accessProblem = access.problem
        if (accessProblem != null) {
            item { RecoveryCard("Reminders are paused", accessProblem.recovery, "Review permissions", access.review) }
        } else if (registrationIssue != null && upcoming.isNotEmpty()) {
            item { RecoveryCard("Location reminders need attention", registrationIssue, "Try again", onRetry) }
        }
        item { SectionTitle("Upcoming") }
        if (upcoming.isEmpty()) item { Detail("No upcoming reminders. Add one for your next visit.") }
        items(upcoming, key = { it.id }) {
            ReminderCard(it, placeNames[it.placeId], onDone, onRearm, onDelete)
        }
        if (delivered.isNotEmpty()) {
            item { SectionTitle("Delivered") }
            items(delivered, key = { it.id }) {
                ReminderCard(it, placeNames[it.placeId], onDone, onRearm, onDelete)
            }
        }
        if (completed.isNotEmpty()) {
            item {
                TextButton(onClick = toggleCompleted, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(if (completedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Completed", Modifier.semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (completedExpanded) items(completed, key = { it.id }) {
                ReminderCard(it, placeNames[it.placeId], onDone, onRearm, onDelete)
            }
        }
    }
}

@Composable
private fun PlacesList(places: List<Place>, onAdd: () -> Unit, onEdit: (Place) -> Unit, onRemove: (Place) -> Unit) {
    LazyColumn(ListModifier, contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add a place")
            }
        }
        item { SectionTitle("Your places") }
        if (places.isEmpty()) item { Detail("No saved places yet.") }
        items(places, key = { it.id }) { place ->
            OutlinedCard(shape = CardShape) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pin()
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(place.name, style = MaterialTheme.typography.titleMedium)
                        Detail(if (place.wifiSsid.isNullOrBlank()) "Location only" else "Wi-Fi and location")
                    }
                    TextButton(onClick = { onEdit(place) }) { Text("Edit") }
                    RemoveMenu("Options for ${place.name}", "Remove place", "Remove ${place.name}?", "This also removes its reminders.") { onRemove(place) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCard(
    reminder: Reminder,
    placeName: String?,
    onDone: (Reminder) -> Unit,
    onRearm: (Reminder) -> Unit,
    onDelete: (Reminder) -> Unit,
) {
    val place = placeName ?: "saved place"
    val detail = when (reminder.trigger) {
        "LEAVE" -> "When I leave $place"
        "DWELL" -> "After about 2 minutes at $place"
        else -> "When I arrive at $place"
    }
    OutlinedCard(shape = CardShape) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp)) {
            Box(Modifier.padding(top = 12.dp)) { Pin() }
            Column(Modifier.weight(1f).padding(start = 10.dp, top = 10.dp)) {
                Text(reminder.text, style = MaterialTheme.typography.titleMedium)
                Detail(detail)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (reminder.state != "DONE") TextButton(onClick = { onDone(reminder) }) { Text("Mark done") }
                    if (reminder.state != "ARMED") TextButton(onClick = { onRearm(reminder) }) { Text("Next visit") }
                }
            }
            RemoveMenu("Reminder options", "Delete reminder", "Delete reminder?", reminder.text) { onDelete(reminder) }
        }
    }
}

@Composable
private fun RemoveMenu(options: String, action: String, title: String, detail: String, onRemove: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Outlined.MoreVert, options) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(action) }, onClick = { expanded = false; confirming = true })
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false }, title = { Text(title) }, text = { Text(detail) },
        confirmButton = { TextButton(onClick = { confirming = false; onRemove() }) { Text(action) } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep") } },
    )
}

@Composable
private fun RecoveryCard(title: String, detail: String, action: String, onAction: () -> Unit) {
    Card(shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(top = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Pin() {
    Icon(Icons.Outlined.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
