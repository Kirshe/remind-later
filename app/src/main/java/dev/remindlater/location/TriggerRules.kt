package dev.remindlater.location

import dev.remindlater.data.Place
import dev.remindlater.data.Reminder

object TriggerRules {
    fun wifiMatches(place: Place, ssid: String?, bssid: String?): Boolean {
        if (ssid.isNullOrBlank() || place.wifiSsid.isNullOrBlank()) return false
        if (place.wifiSsid != ssid) return false
        return place.wifiBssid == null || place.wifiBssid.equals(bssid, ignoreCase = true)
    }

    fun shouldFire(reminder: Reminder, signal: String, wifiMatches: Boolean, visitStartedAt: Long = Long.MAX_VALUE): Boolean =
        reminder.state == "ARMED" && reminder.armedAt <= visitStartedAt && when (signal) {
            "WIFI" -> reminder.trigger == "ARRIVE" && wifiMatches
            "ARRIVE" -> reminder.trigger == "ARRIVE" && (!reminder.requireWifi || wifiMatches)
            "DWELL" -> reminder.trigger == "DWELL" && (!reminder.requireWifi || wifiMatches)
            "LEAVE" -> reminder.trigger == "LEAVE" && !reminder.requireWifi
            else -> false
        }
}
