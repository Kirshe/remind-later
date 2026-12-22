package dev.remindlater.data

import androidx.room.*
import androidx.room.migration.AutoMigrationSpec
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM places ORDER BY name COLLATE NOCASE") fun observePlaces(): Flow<List<Place>>
    @Query("SELECT * FROM reminders ORDER BY createdAt DESC") fun observeReminders(): Flow<List<Reminder>>
    @Query("SELECT * FROM places") suspend fun places(): List<Place>
    @Query("SELECT * FROM places WHERE id = :id") suspend fun place(id: String): Place?
    @Query("SELECT * FROM reminders WHERE state = 'ARMED'") suspend fun armed(): List<Reminder>
    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM reminders JOIN places ON reminders.placeId = places.id
            WHERE reminders.state = 'ARMED' AND reminders.trigger = 'ARRIVE'
                AND TRIM(places.wifiSsid) <> ''
        )
    """)
    fun observeArmedWifiArrivals(): Flow<Boolean>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun reminder(id: String): Reminder?
    @Query("SELECT * FROM reminders WHERE placeId = :placeId") suspend fun remindersAt(placeId: String): List<Reminder>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(place: Place)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(reminder: Reminder)
    @Insert suspend fun restoreReminders(reminders: List<Reminder>)
    @Insert suspend fun log(event: DetectionEvent)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(visit: PlaceVisit)
    @Query("SELECT * FROM visits WHERE placeId = :placeId") suspend fun visit(placeId: String): PlaceVisit?
    @Query("DELETE FROM visits WHERE placeId = :placeId") suspend fun clearVisit(placeId: String)
    @Query("DELETE FROM events WHERE id NOT IN (SELECT id FROM events ORDER BY timestamp DESC LIMIT 100)") suspend fun trimEvents()
    @Query("UPDATE reminders SET state = :state, firedAt = :firedAt, armedAt = CASE WHEN :state = 'ARMED' THEN :now ELSE armedAt END WHERE id = :id") suspend fun setState(id: String, state: String, firedAt: Long? = null, now: Long = System.currentTimeMillis())
    @Query("DELETE FROM reminders WHERE id = :id") suspend fun deleteReminder(id: String)
    @Query("DELETE FROM reminders WHERE placeId = :placeId") suspend fun deleteRemindersAt(placeId: String)
    @Query("DELETE FROM places WHERE id = :id") suspend fun deletePlaceRow(id: String)
    @Transaction suspend fun deletePlace(id: String) { deleteRemindersAt(id); clearVisit(id); deletePlaceRow(id) }
}

@DeleteColumn(tableName = "reminders", columnName = "requireWifi")
class RemoveStrictWifi : AutoMigrationSpec

@Database(
    entities = [Place::class, Reminder::class, DetectionEvent::class, PlaceVisit::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2, spec = RemoveStrictWifi::class)],
)
abstract class ReminderDatabase : RoomDatabase() { abstract fun dao(): ReminderDao }
