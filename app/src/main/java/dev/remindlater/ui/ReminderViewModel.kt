package dev.remindlater.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import dev.remindlater.ReminderApp
import dev.remindlater.data.Place
import dev.remindlater.data.PlaceVisit
import dev.remindlater.data.Reminder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface EditorSave {
    data object Idle : EditorSave
    data object Saving : EditorSave
    data class Saved(val message: String, val placeId: String? = null) : EditorSave
    data class Failure(val message: String) : EditorSave
}

internal data class EditorNotice(val message: String, val undo: (() -> Unit)? = null)

class ReminderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ReminderApp
    private val database = app.database
    private val dao = database.dao()
    private val preferences = app.getSharedPreferences("reminder_editor", Context.MODE_PRIVATE)
    private val lastPlace = MutableStateFlow(preferences.getString(LastUsedPlace, null))
    val lastUsedPlaceId: StateFlow<String?> = lastPlace.asStateFlow()
    val places = dao.observePlaces().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val reminders = dao.observeReminders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val notices = Channel<EditorNotice>(Channel.UNLIMITED)
    internal val notice = notices.receiveAsFlow()
    private var undoGeneration = 0L
    val engine get() = app.engine
    val registrationIssue = engine.registrationIssue
    private val saveResult = MutableStateFlow<EditorSave>(EditorSave.Idle)
    internal val editorSave = saveResult.asStateFlow()

    fun refresh() = perform { engine.sync() }

    internal fun resetEditorSave() { saveResult.value = EditorSave.Idle }

    internal fun savePlace(place: Place) = saveFromEditor {
        val existing = dao.places()
        val saved = validatePlace(place, existing)
        dao.save(saved)
        EditorSave.Saved(if (existing.any { it.id == place.id }) "${saved.name} updated" else "${saved.name} saved")
    }

    internal fun saveReminder(
        text: String,
        placeId: String?,
        trigger: String,
        newPlace: Place?,
        reminderId: String?,
    ) = saveFromEditor {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Enter a reminder." }
        val current = reminderId?.let {
            checkNotNull(dao.reminder(it)) { "This reminder was deleted." }
        }
        val place = if (newPlace != null) {
            validatePlace(newPlace, dao.places()).also { dao.save(it) }
        } else {
            checkNotNull(placeId?.let { dao.place(it) }) { "Choose a saved place." }
        }
        val saved = if (current == null) {
            Reminder(text = trimmed, placeId = place.id, trigger = trigger)
        } else {
            val timingChanged = current.placeId != place.id || current.trigger != trigger
            current.copy(
                text = trimmed,
                placeId = place.id,
                trigger = trigger,
                armedAt = if (timingChanged) System.currentTimeMillis() else current.armedAt,
            )
        }
        if (saved != current) dao.save(saved)
        EditorSave.Saved(if (current == null) "Reminder saved" else "Reminder updated", place.id)
    }

    private fun validatePlace(place: Place, saved: List<Place>): Place {
        val name = place.name.trim()
        require(name.isNotEmpty()) { "Enter a place name." }
        require(place.latitude in -90.0..90.0 && place.longitude in -180.0..180.0) { "Couldn’t use that location. Try again." }
        val bssid = place.wifiBssid?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()
        require(bssid == null || (Bssid.matches(bssid) && bssid != "00:00:00:00:00:00" && bssid != "02:00:00:00:00:00")) {
            "Enter a valid Wi-Fi BSSID, or leave it blank."
        }
        require(saved.none { it.id != place.id && it.name.equals(name, ignoreCase = true) }) { "A place with this name already exists." }
        require(saved.size < MaxPlaces || saved.any { it.id == place.id }) { "You can save up to $MaxPlaces places." }
        return if (name == place.name && bssid == place.wifiBssid) place else place.copy(name = name, wifiBssid = bssid)
    }

    private fun saveFromEditor(write: suspend () -> EditorSave.Saved) {
        if (saveResult.value == EditorSave.Saving || saveResult.value is EditorSave.Saved) return
        saveResult.value = EditorSave.Saving
        perform {
            val savedSuccessfully = engine.withSignalLock {
                val saved = try {
                    database.withTransaction { write() }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    saveResult.value = EditorSave.Failure(e.message ?: "Couldn’t save. Try again.")
                    return@withSignalLock false
                }
                saved.placeId?.let { id ->
                    if (lastPlace.value != id) {
                        preferences.edit().putString(LastUsedPlace, id).apply()
                        lastPlace.value = id
                    }
                }
                saveResult.value = saved
                true
            }
            if (savedSuccessfully) engine.sync()
        }
    }

    fun state(reminder: Reminder, state: String) = mutate {
        val (previous, updated) = database.withTransaction {
            val current = dao.reminder(reminder.id) ?: return@withTransaction null
            if (current.state == state) return@withTransaction null
            val next = current.copy(
                state = state,
                firedAt = null,
                armedAt = if (state == "ARMED") System.currentTimeMillis() else current.armedAt,
            )
            dao.save(next)
            current to next
        } ?: return@mutate
        app.notifications.cancel(reminder.id)
        offerUndo(if (state == "ARMED") "Reminder set for your next visit." else "Reminder marked done.") {
            val place = database.withTransaction {
                checkUndo(dao.reminder(previous.id) == updated)
                val savedPlace = checkNotNull(dao.place(previous.placeId)) { UndoUnavailable }
                dao.save(previous)
                savedPlace
            }
            restoreNotification(previous, place)
        }
    }

    fun delete(reminder: Reminder) = mutate {
        val removed = database.withTransaction {
            val current = dao.reminder(reminder.id) ?: return@withTransaction null
            dao.deleteReminder(current.id)
            current
        } ?: return@mutate
        app.notifications.cancel(removed.id)
        offerUndo("Reminder deleted") {
            val place = database.withTransaction {
                checkUndo(dao.reminder(removed.id) == null)
                val savedPlace = checkNotNull(dao.place(removed.placeId)) { UndoUnavailable }
                dao.save(removed)
                savedPlace
            }
            restoreNotification(removed, place)
        }
    }

    fun delete(place: Place) = mutate {
        val removed = database.withTransaction {
            val current = dao.place(place.id) ?: return@withTransaction null
            val snapshot = DeletedPlace(current, dao.remindersAt(current.id), dao.visit(current.id))
            dao.deletePlace(current.id)
            snapshot
        } ?: return@mutate
        removed.reminders.forEach { app.notifications.cancel(it.id) }
        offerUndo("${removed.place.name} deleted") {
            database.withTransaction {
                val saved = dao.places()
                checkUndo(saved.none { it.id == removed.place.id })
                check(saved.none { it.name.equals(removed.place.name, ignoreCase = true) }) {
                    "A place with this name already exists."
                }
                check(saved.size < MaxPlaces) { "You can save up to $MaxPlaces places." }
                checkUndo(dao.visit(removed.place.id) == null && dao.remindersAt(removed.place.id).isEmpty())

                dao.save(removed.place)
                removed.visit?.let { dao.save(it) }
                dao.restoreReminders(removed.reminders)
            }
            removed.reminders.forEach { restoreNotification(it, removed.place) }
        }
    }

    private fun offerUndo(message: String, restore: suspend () -> Unit) {
        val generation = ++undoGeneration
        notices.trySend(EditorNotice(message) {
            mutate {
                if (undoGeneration != generation) return@mutate
                ++undoGeneration
                restore()
            }
        })
    }

    private fun restoreNotification(reminder: Reminder, place: Place) {
        if (reminder.state == "FIRED") app.notifications.show(reminder, place)
    }

    private fun mutate(block: suspend () -> Unit) = perform {
        // Keep notification changes ordered with delivery, but outside the Room transaction.
        engine.withSignalLock(block)
        engine.sync()
    }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notices.trySend(EditorNotice(e.message ?: "Something went wrong. Try again."))
            }
        }
    }

    private data class DeletedPlace(val place: Place, val reminders: List<Reminder>, val visit: PlaceVisit?)

    private companion object {
        const val LastUsedPlace = "last_used_place_id"
        const val MaxPlaces = 100
        const val UndoUnavailable = "This change can no longer be undone."
        val Bssid = Regex("[0-9a-f][02468ace](?::[0-9a-f]{2}){5}")

        fun checkUndo(condition: Boolean) = check(condition) { UndoUnavailable }
    }
}
