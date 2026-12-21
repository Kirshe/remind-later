package dev.remindlater.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import dev.remindlater.ReminderApp
import dev.remindlater.data.Place
import dev.remindlater.data.Reminder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal sealed interface EditorSave {
    data object Idle : EditorSave
    data object Saving : EditorSave
    data object Saved : EditorSave
    data class Failure(val message: String) : EditorSave
}

class ReminderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ReminderApp
    private val database = app.database
    private val dao = database.dao()
    val places = dao.observePlaces().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val reminders = dao.observeReminders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val notice = MutableStateFlow<String?>(null)
    val engine get() = app.engine
    val registrationIssue = engine.registrationIssue
    private val saveResult = MutableStateFlow<EditorSave>(EditorSave.Idle)
    internal val editorSave = saveResult.asStateFlow()

    fun refresh() = perform { engine.sync() }

    internal fun resetEditorSave() { saveResult.value = EditorSave.Idle }

    internal fun savePlace(place: Place) = saveFromEditor { dao.save(validatePlace(place)) }

    internal fun saveReminder(text: String, placeId: String?, trigger: String, newPlace: Place?) = saveFromEditor {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Enter a reminder." }
        val place = if (newPlace != null) {
            validatePlace(newPlace).also { dao.save(it) }
        } else {
            checkNotNull(placeId?.let { dao.place(it) }) { "Choose a saved place." }
        }
        dao.save(Reminder(text = trimmed, placeId = place.id, trigger = trigger))
    }

    private suspend fun validatePlace(place: Place): Place {
        val name = place.name.trim()
        require(name.isNotEmpty()) { "Enter a place name." }
        require(place.latitude in -90.0..90.0 && place.longitude in -180.0..180.0) { "Couldn’t use that location. Try again." }
        val saved = dao.places()
        require(saved.none { it.id != place.id && it.name.equals(name, ignoreCase = true) }) { "A place with this name already exists." }
        require(saved.size < 100 || saved.any { it.id == place.id }) { "You can save up to 100 places." }
        return if (name == place.name) place else place.copy(name = name)
    }

    private fun saveFromEditor(write: suspend () -> Unit) {
        if (saveResult.value == EditorSave.Saving || saveResult.value == EditorSave.Saved) return
        saveResult.value = EditorSave.Saving
        viewModelScope.launch {
            try {
                database.withTransaction { write() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                saveResult.value = EditorSave.Failure(e.message ?: "Couldn’t save. Try again.")
                return@launch
            }
            saveResult.value = EditorSave.Saved
            engine.sync()
        }
    }

    fun state(reminder: Reminder, state: String) = perform {
        dao.setState(reminder.id, state)
        app.notifications.cancel(reminder.id)
        notice.value = if (state == "ARMED") "Reminder set for your next visit." else "Reminder marked done."
        engine.sync()
    }
    fun delete(reminder: Reminder) = perform {
        dao.deleteReminder(reminder.id); app.notifications.cancel(reminder.id); engine.sync()
    }
    fun delete(place: Place) = perform {
        reminders.value.filter { it.placeId == place.id }.forEach { app.notifications.cancel(it.id) }
        dao.deletePlace(place.id); engine.sync()
    }
    private fun perform(block: suspend () -> Unit) { viewModelScope.launch {
        try { block() } catch (e: Exception) {
            if (e is CancellationException) throw e
            notice.value = e.message ?: "Something went wrong"
        }
    } }
}
