package dev.remindlater.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.remindlater.ReminderApp
import dev.remindlater.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ReminderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ReminderApp
    private val dao = app.database.dao()
    val places = dao.observePlaces().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val reminders = dao.observeReminders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val events = dao.observeEvents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val status = app.engine.status
    val error = MutableStateFlow<String?>(null)
    val engine get() = app.engine
    val wifiMonitoringEnabled = app.wifiMonitoring.enabled
    val wifiMonitoringStatus = app.wifiMonitoring.status.asStateFlow()
    fun setWifiMonitoring(enabled: Boolean) = app.wifiMonitoring.setEnabled(enabled)
    fun refresh() = perform { engine.sync() }
    fun save(place: Place) = perform {
        require(place.name.isNotBlank()) { "Give this place a name" }
        require(place.latitude.isFinite() && place.latitude in -90.0..90.0 && place.longitude.isFinite() && place.longitude in -180.0..180.0) { "Enter valid coordinates" }
        require(place.radiusMeters in 100f..2000f) { "Radius must be between 100 and 2,000 meters" }
        require(dao.places().none { it.id != place.id && it.name.equals(place.name, true) }) { "A place with this name already exists" }
        require(dao.places().size < 100 || dao.places().any { it.id == place.id }) { "You can save up to 100 places" }
        dao.save(place); engine.sync()
    }
    fun save(reminder: Reminder) = perform {
        require(reminder.text.isNotBlank()) { "Write something to remember" }
        val place = dao.places().firstOrNull { it.id == reminder.placeId } ?: error("Choose a saved place")
        require(!reminder.requireWifi || (!place.wifiSsid.isNullOrBlank() && reminder.trigger != "LEAVE")) { "Wi-Fi confirmation needs a saved network and an arrival or dwell reminder" }
        dao.save(reminder); engine.sync()
    }
    fun state(reminder: Reminder, state: String) = perform {
        dao.setState(reminder.id, state); app.notifications.cancel(reminder.id); engine.sync()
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
            if (e is kotlinx.coroutines.CancellationException) throw e
            error.value = e.message ?: "Something went wrong"
        }
    } }
}
