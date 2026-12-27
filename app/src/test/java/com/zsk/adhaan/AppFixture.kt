package com.zsk.adhaan

import android.content.Context
import androidx.room.Room
import java.time.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.RuntimeEnvironment

/** Seeds the on-device storage exactly as version 0.1.5 wrote it, and blocks all network access. */
object AppFixture {
    val context: Context
        get() = RuntimeEnvironment.getApplication()

    // Every editable field differs from its default so a lost field shows up in a comparison.
    val montreal =
        Place(
            id = "montreal",
            name = "Montreal, Quebec, Canada",
            latitude = 45.50884,
            longitude = -73.58781,
            timezone = "America/Toronto",
            method = 3,
            school = 1,
            highLatitude = 2,
            offsets = "0,1,0,-2,0,3,0,0,0",
            sunriseMinutes = 12,
            noonMinutes = 7,
            sunsetMinutes = 9,
            reminders = true,
            prayerMinutes = 15,
            enabledPrayers = setOf("Fajr", "Dhuhr", "Maghrib", "Isha"),
            sehriReminder = true,
            iftarReminder = true,
            sehriMinutes = 35,
            iftarMinutes = 5,
        )
    val makkah =
        Place(
            id = "makkah",
            name = "Makkah, Saudi Arabia",
            latitude = 21.5,
            longitude = 39.2,
            timezone = "Asia/Riyadh",
            method = 4,
        )
    val montrealTimes =
        mapOf(
            "Imsak" to "05:39",
            "Fajr" to "05:49",
            "Sunrise" to "07:17",
            "Dhuhr" to "11:45",
            "Asr" to "13:54",
            "Sunset" to "16:11",
            "Maghrib" to "16:11",
            "Isha" to "17:40",
        )
    val makkahTimes = montrealTimes + ("Fajr" to "05:21") + ("Isha" to "19:08")
    val ramadanStart: LocalDate = LocalDate.of(2027, 2, 8)

    fun reset(
        settings: Settings = Settings(listOf(montreal, makkah)),
        fetched: Long = System.currentTimeMillis(),
        ramadanStart: LocalDate = this.ramadanStart,
    ) {
        for (scheme in listOf("http", "https")) {
            System.setProperty("$scheme.proxyHost", "127.0.0.1")
            System.setProperty("$scheme.proxyPort", "9")
        }
        runCatching {
            androidx.work.WorkManager.initialize(
                context,
                androidx.work.Configuration.Builder().build(),
            )
        }
        AppGraph::class
            .java
            .getDeclaredField("instance")
            .apply { isAccessible = true }
            .set(null, null)
        context
            .getSharedPreferences("permission-prompts", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("notification-onboarding-shown", true)
            .commit()
        runBlocking {
            AppGraph.get(context).store.update { settings }
            val db = Room.databaseBuilder(context, CalendarDb::class.java, "calendars.db").build()
            for (p in settings.places) {
                val times = if (p.id == "makkah") makkahTimes else montrealTimes
                val month = YearMonth.now(ZoneId.of(p.timezone))
                for (m in listOf(month.minusMonths(1), month, month.plusMonths(1))) {
                    val days = (1..m.lengthOfMonth()).map { m.atDay(it) }
                    db.cache().put(row(p, m.toString(), calendar(days, p, times, 7, 1448), fetched))
                }
                val ramadan = (0L..29L).map { ramadanStart.plusDays(it) }
                db.cache()
                    .put(
                        row(
                            p,
                            "ramadan/${ramadanStart.year}",
                            calendar(ramadan, p, times, 9, 1448),
                            fetched,
                        )
                    )
            }
            db.close()
        }
    }

    private fun row(p: Place, kind: String, json: JSONObject, fetched: Long) =
        CachedCalendar(
            "${p.provider}/${p.latitude}/${p.longitude}/${p.timezone}/${p.method}/${p.school}/${p.highLatitude}/${p.offsets}/${p.myQuranId}/$kind",
            json.toString(),
            fetched,
        )

    private fun calendar(
        days: List<LocalDate>,
        p: Place,
        times: Map<String, String>,
        hijriMonth: Int,
        hijriYear: Int,
    ): JSONObject {
        val data = JSONArray()
        days.forEachIndexed { i, d ->
            data.put(
                JSONObject()
                    .put("timings", JSONObject(times.mapValues { "${it.value} (EST)" }))
                    .put("meta", JSONObject().put("timezone", p.timezone))
                    .put(
                        "date",
                        JSONObject()
                            .put(
                                "gregorian",
                                JSONObject()
                                    .put("day", d.dayOfMonth.toString())
                                    .put("month", JSONObject().put("number", d.monthValue))
                                    .put("year", d.year.toString()),
                            )
                            .put(
                                "hijri",
                                JSONObject()
                                    .put("day", "${i + 1}")
                                    .put(
                                        "month",
                                        JSONObject()
                                            .put("number", hijriMonth)
                                            .put("en", if (hijriMonth == 9) "Ramadan" else "Rajab"),
                                    )
                                    .put("year", "$hijriYear"),
                            ),
                    )
            )
        }
        return JSONObject().put("code", 200).put("data", data)
    }

    fun settings() = runBlocking { AppGraph.get(context).store.current() }
}

/** Robolectric keeps every trace section in memory, which fills the heap during Compose tests. */
@org.robolectric.annotation.Implements(android.os.Trace::class)
class NoTrace {
    companion object {
        @JvmStatic @org.robolectric.annotation.Implementation fun beginSection(name: String) {}

        @JvmStatic @org.robolectric.annotation.Implementation fun endSection() {}
    }
}
