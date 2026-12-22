package dev.remindlater.location

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.location.*
import dev.remindlater.data.*
import dev.remindlater.notifications.ReminderNotifications
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

class LocationEngine(
    private val context: Context,
    private val dao: ReminderDao,
    private val notifications: ReminderNotifications,
    private val scope: CoroutineScope,
) {
    private val issue = MutableStateFlow<String?>(null)
    val registrationIssue = issue.asStateFlow()
    private val syncMutex = Mutex()
    private val fireMutex = Mutex()
    private val currentWifi = MutableStateFlow<Pair<String?, String?>>(null to null)
    internal val wifiSnapshot = currentWifi.asStateFlow()

    internal suspend fun <T> withSignalLock(block: suspend () -> T): T = fireMutex.withLock { block() }

    internal fun refreshWifiSnapshot() {
        currentWifi.value = connectedWifi()
    }

    private var registeredPlaces: List<Place>? = null
    private val client = LocationServices.getGeofencingClient(context)
    private val pendingIntent: PendingIntent
        get() = PendingIntent.getBroadcast(context, 0, Intent(context, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)

    @SuppressLint("MissingPermission")
    suspend fun sync() = syncMutex.withLock {
        if (!Permissions.fine(context) || !Permissions.background(context) || !Permissions.locationEnabled(context)) {
            registeredPlaces = null
            issue.value = null
            return@withLock
        }
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
            registeredPlaces = null
            issue.value = "Check that Google Play services is installed and up to date."
            return@withLock
        }
        try {
            val armed = dao.armed()
            val places = dao.places().filter { p -> armed.any { it.placeId == p.id } }.sortedBy { it.id }
            if (places == registeredPlaces) {
                issue.value = null
                return@withLock
            }
            client.removeGeofences(pendingIntent).await()
            if (places.isEmpty()) { registeredPlaces = places; issue.value = null; return@withLock }
            val fences = places.map { place ->
                Geofence.Builder().setRequestId(place.id)
                    .setCircularRegion(place.latitude, place.longitude, place.radiusMeters)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT or Geofence.GEOFENCE_TRANSITION_DWELL)
                    .setLoiteringDelay(120_000).setNotificationResponsiveness(120_000).build()
            }
            // No initial trigger: reminders mean the next visit, not the current visit.
            client.addGeofences(GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build(), pendingIntent).await()
            registeredPlaces = places
            issue.value = null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            registeredPlaces = null
            issue.value = "Couldn’t set up location detection for your saved places."
            log("Registration failed: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(): android.location.Location {
        check(Permissions.fine(context)) { "Allow precise location first" }
        check(Permissions.locationEnabled(context)) { "Turn on the phone's location setting" }
        val token = com.google.android.gms.tasks.CancellationTokenSource()
        return try {
            withTimeout(20_000) {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token).await()
                    ?: error("Couldn’t get your location. Try again outdoors.")
            }
        } finally { token.cancel() }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("InlinedApi") // UNKNOWN_SSID is a string constant, also used by Android 10.
    fun connectedWifi(): Pair<String?, String?> {
        if (!Permissions.fine(context) || !Permissions.locationEnabled(context)) return null to null
        return try {
            val info = context.getSystemService(WifiManager::class.java).connectionInfo
            val ssid = info.ssid?.removeSurrounding("\"")?.takeUnless { it == WifiManager.UNKNOWN_SSID || it.isBlank() }
            val bssid = info.bssid?.takeUnless { it == "02:00:00:00:00:00" }
            ssid to bssid
        } catch (_: SecurityException) { null to null }
    }

    suspend fun onSignal(placeIds: List<String>, signal: String, observedAt: Long = System.currentTimeMillis()) = fireMutex.withLock {
        val places = dao.places().filter { it.id in placeIds }
        val wifi = if (signal == "WIFI") connectedWifi() else null
        val reminders = dao.armed()
        for (place in places) {
            log("$signal · ${place.name}")
            if (signal == "ARRIVE") dao.save(PlaceVisit(place.id, observedAt))
            val visitStartedAt = when (signal) {
                "DWELL" -> dao.visit(place.id)?.enteredAt ?: (observedAt - 120_000)
                "WIFI" -> dao.visit(place.id)?.enteredAt ?: observedAt
                else -> observedAt
            }
            if (signal == "LEAVE") dao.clearVisit(place.id)
            val wifiMatches = wifi != null && TriggerRules.wifiMatches(place, wifi.first, wifi.second)
            for (reminder in reminders.filter { it.placeId == place.id }) {
                if (TriggerRules.shouldFire(reminder, signal, wifiMatches, visitStartedAt)) {
                    if (!Permissions.notifications(context)) {
                        log("Notification blocked · ${reminder.text}. Reminder remains armed.")
                        continue
                    }
                    try {
                        notifications.show(reminder, place)
                        dao.setState(reminder.id, "FIRED", System.currentTimeMillis())
                    } catch (e: SecurityException) { log("Notification permission missing: ${e.message}") }
                }
            }
        }
    }

    @Suppress("DEPRECATION") // Snapshot existing networks before subscribing to connection changes.
    fun observeWifiWhileProcessLives() {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        // Seed existing connections: opening the app at home must not count as a new arrival.
        val seenNetworks = connectivity.allNetworks.filter {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.toMutableSet()
        refreshWifiSnapshot()
        val flags = if (Build.VERSION.SDK_INT >= 31) ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO else 0
        val callbacks = object {
            private var displayedNetwork: Network? = null

            fun update(network: Network, wifi: Pair<String?, String?>) {
                val newConnection = seenNetworks.add(network)
                if (wifi.first != null) {
                    displayedNetwork = network
                    currentWifi.value = wifi
                    if (newConnection) handleWifi(wifi.first, wifi.second)
                }
            }

            fun lost(network: Network) {
                seenNetworks.remove(network)
                if (displayedNetwork == network) {
                    displayedNetwork = null
                    currentWifi.value = null to null
                }
            }
        }
        val callback = if (Build.VERSION.SDK_INT >= 31) object : ConnectivityManager.NetworkCallback(flags) {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val info = caps.transportInfo as? WifiInfo
                val ssid = info?.ssid?.removeSurrounding("\"")?.takeUnless { it == WifiManager.UNKNOWN_SSID || it.isBlank() }
                callbacks.update(network, ssid to info?.bssid?.takeUnless { it == "02:00:00:00:00:00" })
            }
            override fun onLost(network: Network) = callbacks.lost(network)
        } else object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = callbacks.update(network, connectedWifi())
            override fun onLost(network: Network) = callbacks.lost(network)
        }
        try {
            connectivity.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), callback)
        } catch (e: SecurityException) {
            Log.w("LocationEngine", "Wi-Fi connection events unavailable", e)
        }
    }

    private fun handleWifi(ssid: String?, bssid: String?) {
        scope.launch {
            val matching = dao.places().filter { TriggerRules.wifiMatches(it, ssid, bssid) }
            if (matching.isNotEmpty()) onSignal(matching.map { it.id }, "WIFI")
        }
    }

    suspend fun log(message: String) { dao.log(DetectionEvent(message = message)); dao.trimEvents() }

    suspend fun onGeofenceError(code: Int) {
        syncMutex.withLock {
            registeredPlaces = null
            issue.value = "Location detection was interrupted."
        }
        log("Geofence error: ${GeofenceStatusCodes.getStatusCodeString(code)}")
    }
}
