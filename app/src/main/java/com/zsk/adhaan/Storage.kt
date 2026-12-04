package com.zsk.adhaan

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.*
import org.json.*

val Context.preferences by preferencesDataStore("adhaan")

@Entity(tableName = "calendars")
data class CachedCalendar(@PrimaryKey val key: String, val json: String, val fetched: Long)

@Dao
interface CacheDao {
    @Query("SELECT * FROM calendars WHERE `key` = :key")
    suspend fun get(key: String): CachedCalendar?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(value: CachedCalendar)

    @Query("DELETE FROM calendars WHERE fetched < :cutoff") suspend fun prune(cutoff: Long)
}

@Database(entities = [CachedCalendar::class], version = 1, exportSchema = true)
abstract class CalendarDb : RoomDatabase() {
    abstract fun cache(): CacheDao
}

fun Place.toJson(): JSONObject =
    JSONObject()
        .put("id", id)
        .put("name", name)
        .put("lat", latitude)
        .put("lon", longitude)
        .put("tz", timezone)
        .put("provider", provider.name)
        .put("method", method)
        .put("school", school)
        .put("high", highLatitude)
        .put("cityId", myQuranId)
        .put("offsets", offsets)
        .put("sunrise", sunriseMinutes)
        .put("noon", noonMinutes)
        .put("sunset", sunsetMinutes)
        .put("reminders", reminders)
        .put("lead", prayerMinutes)
        .put("enabled", JSONArray(enabledPrayers.toList()))
        .put("sehri", sehriReminder)
        .put("iftar", iftarReminder)
        .put("sehriLead", sehriMinutes)
        .put("iftarLead", iftarMinutes)
        .put("imsak", sehriUsesImsak)
        .put("shift", ramadanShift)

fun placeFromJson(j: JSONObject) =
    Place(
        id = j.getString("id"),
        name = j.getString("name"),
        latitude = j.getDouble("lat"),
        longitude = j.getDouble("lon"),
        timezone = j.getString("tz"),
        provider = Provider.valueOf(j.optString("provider", "ALADHAN")),
        method = j.optInt("method", 2),
        school = j.optInt("school", 0),
        highLatitude = j.optInt("high", 3),
        myQuranId = j.optString("cityId"),
        offsets = j.optString("offsets", "0,0,0,0,0,0,0,0,0"),
        sunriseMinutes = j.optInt("sunrise", 15),
        noonMinutes = j.optInt("noon", 5),
        sunsetMinutes = j.optInt("sunset", 5),
        reminders = j.optBoolean("reminders"),
        prayerMinutes = j.optInt("lead", 10),
        enabledPrayers =
            j.optJSONArray("enabled")?.let { a ->
                (0 until a.length()).map { a.getString(it) }.toSet()
            } ?: prayerNames.toSet(),
        sehriReminder = j.optBoolean("sehri"),
        iftarReminder = j.optBoolean("iftar"),
        sehriMinutes = j.optInt("sehriLead", 20),
        iftarMinutes = j.optInt("iftarLead", 10),
        sehriUsesImsak = j.optBoolean("imsak"),
        ramadanShift = j.optInt("shift", 0),
    )

class SettingsStore(private val context: Context) {
    private val key = stringPreferencesKey("settings")
    val flow: Flow<Settings> =
        context.preferences.data.map { prefs ->
            val j = JSONObject(prefs[key] ?: "{}")
            Settings(
                j.optJSONArray("places")?.let { a ->
                    (0 until a.length()).map { placeFromJson(a.getJSONObject(it)) }
                } ?: emptyList(),
                runCatching { Appearance.valueOf(j.optString("appearance", "SYSTEM")) }
                    .getOrDefault(Appearance.SYSTEM),
                j.optBoolean("twelve", true),
                j.optBoolean("vibration", true),
            )
        }

    suspend fun current() = flow.first()

    suspend fun update(change: (Settings) -> Settings) {
        context.preferences.edit { prefs ->
            val old = JSONObject(prefs[key] ?: "{}")
            val previous =
                Settings(
                    old.optJSONArray("places")?.let { a ->
                        (0 until a.length()).map { placeFromJson(a.getJSONObject(it)) }
                    } ?: emptyList(),
                    runCatching { Appearance.valueOf(old.optString("appearance", "SYSTEM")) }
                        .getOrDefault(Appearance.SYSTEM),
                    old.optBoolean("twelve", true),
                    old.optBoolean("vibration", true),
                )
            val s = change(previous)
            prefs[key] =
                JSONObject()
                    .put("places", JSONArray(s.places.map { it.toJson() }))
                    .put("appearance", s.appearance.name)
                    .put("twelve", s.twelveHour)
                    .put("vibration", s.vibration)
                    .toString()
        }
    }
}
