package dev.remindlater.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "places")
data class Place(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = 150f,
    val wifiSsid: String? = null,
    val wifiBssid: String? = null,
    val kind: String = "OTHER",
)

@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val text: String,
    val placeId: String,
    val trigger: String = "ARRIVE",
    val requireWifi: Boolean = false,
    val state: String = "ARMED",
    val createdAt: Long = System.currentTimeMillis(),
    val firedAt: Long? = null,
    val armedAt: Long = createdAt,
)

@Entity(tableName = "visits")
data class PlaceVisit(@PrimaryKey val placeId: String, val enteredAt: Long)

@Entity(tableName = "events")
data class DetectionEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
)
