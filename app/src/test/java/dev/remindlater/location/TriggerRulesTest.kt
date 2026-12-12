package dev.remindlater.location

import dev.remindlater.data.Place
import dev.remindlater.data.Reminder
import org.junit.Assert.*
import org.junit.Test

class TriggerRulesTest {
    private val home = Place(id = "home", name = "Home", latitude = 12.0, longitude = 77.0, wifiSsid = "Home WiFi", wifiBssid = "aa:bb:cc:dd:ee:ff")
    private val reminder = Reminder(id = "task", text = "Water plants", placeId = "home")

    @Test fun arrivalWorksWithoutWifiByDefault() {
        assertTrue(TriggerRules.shouldFire(reminder, "ARRIVE", false))
    }
    @Test fun strictArrivalRequiresWifi() {
        assertFalse(TriggerRules.shouldFire(reminder.copy(requireWifi = true), "ARRIVE", false))
        assertTrue(TriggerRules.shouldFire(reminder.copy(requireWifi = true), "ARRIVE", true))
    }
    @Test fun deliveredAndCompletedRemindersCannotFireAgain() {
        for (state in listOf("FIRED", "DONE")) for (signal in listOf("ARRIVE", "DWELL", "LEAVE", "WIFI")) {
            assertFalse(TriggerRules.shouldFire(reminder.copy(state = state), signal, true))
        }
    }
    @Test fun dwellRequiresDwellEventEvenOnWifi() {
        val dwell = reminder.copy(trigger = "DWELL")
        assertFalse(TriggerRules.shouldFire(dwell, "ARRIVE", true))
        assertFalse(TriggerRules.shouldFire(dwell, "WIFI", true))
        assertTrue(TriggerRules.shouldFire(dwell, "DWELL", false))
    }
    @Test fun departureCannotFireOnArrivalOrWifi() {
        val leave = reminder.copy(trigger = "LEAVE")
        assertFalse(TriggerRules.shouldFire(leave, "ARRIVE", true))
        assertFalse(TriggerRules.shouldFire(leave, "WIFI", true))
        assertTrue(TriggerRules.shouldFire(leave, "LEAVE", false))
    }
    @Test fun wifiConnectionCanTriggerArrival() {
        assertTrue(TriggerRules.shouldFire(reminder, "WIFI", true))
        assertFalse(TriggerRules.shouldFire(reminder, "WIFI", false))
    }
    @Test fun ssidAndBssidMustMatchWhenSaved() {
        assertTrue(TriggerRules.wifiMatches(home, "Home WiFi", "AA:BB:CC:DD:EE:FF"))
        assertFalse(TriggerRules.wifiMatches(home, "Home WiFi", "00:11:22:33:44:55"))
        assertFalse(TriggerRules.wifiMatches(home, "Office", home.wifiBssid))
        assertFalse(TriggerRules.wifiMatches(home, null, null))
    }
    @Test fun ssidOnlyPlaceDoesNotRequireBssid() {
        assertTrue(TriggerRules.wifiMatches(home.copy(wifiBssid = null), "Home WiFi", null))
        assertFalse(TriggerRules.wifiMatches(home.copy(wifiSsid = null), "Home WiFi", home.wifiBssid))
    }
    @Test fun unknownEventsNeverFire() {
        assertFalse(TriggerRules.shouldFire(reminder, "UNKNOWN", true))
    }
    @Test fun dwellCreatedOrRearmedDuringVisitWaitsForNextVisit() {
        val dwell = reminder.copy(trigger = "DWELL", armedAt = 2_000)
        assertFalse(TriggerRules.shouldFire(dwell, "DWELL", true, visitStartedAt = 1_000))
        assertTrue(TriggerRules.shouldFire(dwell, "DWELL", true, visitStartedAt = 3_000))
    }
    @Test fun queuedArrivalFromBeforeArmingDoesNotFire() {
        assertFalse(TriggerRules.shouldFire(reminder.copy(armedAt = 2_000), "ARRIVE", false, visitStartedAt = 1_000))
    }
}
