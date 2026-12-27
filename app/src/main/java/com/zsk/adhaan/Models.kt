package com.zsk.adhaan

import java.time.*
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import kotlin.math.*

enum class Provider(val title: String) {
    ALADHAN("Aladhan · worldwide"),
    MYQURAN("MyQuran · Indonesia"),
}

enum class Appearance {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
}

data class Place(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val provider: Provider = Provider.ALADHAN,
    val method: Int = 2,
    val school: Int = 0,
    val highLatitude: Int = 3,
    val myQuranId: String = "",
    val offsets: String = "0,0,0,0,0,0,0,0,0",
    val sunriseMinutes: Int = 15,
    val noonMinutes: Int = 5,
    val sunsetMinutes: Int = 5,
    val reminders: Boolean = false,
    val prayerMinutes: Int = 10,
    val enabledPrayers: Set<String> = setOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"),
    val sehriReminder: Boolean = false,
    val iftarReminder: Boolean = false,
    val sehriMinutes: Int = 20,
    val iftarMinutes: Int = 10,
    val sehriUsesImsak: Boolean = false,
    val ramadanShift: Int = 0,
)

data class Settings(
    val places: List<Place> = emptyList(),
    val appearance: Appearance = Appearance.SYSTEM,
    val twelveHour: Boolean = true,
    val vibration: Boolean = true,
    /** Colours from the wallpaper. Has no effect before Android 12. */
    val wallpaper: Boolean = false,
)

data class PrayerDay(
    val date: LocalDate,
    val timezone: String,
    val times: Map<String, LocalTime>,
    val hijriYear: Int,
    val hijriMonth: Int,
    val hijriDay: Int,
    val hijriLabel: String,
) {
    fun instant(name: String): Instant? =
        times[name]?.let { date.atTime(it).atZone(ZoneId.of(timezone)).toInstant() }
}

data class CalendarData(
    val days: List<PrayerDay>,
    val fetched: Instant,
    val source: String,
    val stale: Boolean = false,
    val warning: String? = null,
)

data class PrayerEvent(val name: String, val at: Instant, val date: LocalDate)

data class TimeWindow(val label: String, val start: Instant, val end: Instant) {
    fun contains(now: Instant) = now >= start && now < end
}

val prayerNames = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
val displayNames = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")

fun nextPrayer(days: List<PrayerDay>, now: Instant): PrayerEvent? =
    days
        .flatMap { d ->
            prayerNames.mapNotNull { n -> d.instant(n)?.let { PrayerEvent(n, it, d.date) } }
        }
        .filter { it.at > now }
        .minByOrNull { it.at }

fun latestPrayer(days: List<PrayerDay>, now: Instant): PrayerEvent? =
    days
        .flatMap { d ->
            prayerNames.mapNotNull { n -> d.instant(n)?.let { PrayerEvent(n, it, d.date) } }
        }
        .filter { it.at <= now }
        .maxByOrNull { it.at }

fun precautionWindows(day: PrayerDay, p: Place): List<TimeWindow> = buildList {
    day.instant("Sunrise")?.let {
        add(TimeWindow("Sunrise precaution", it, it.plusSeconds(p.sunriseMinutes * 60L)))
    }
    day.instant("Dhuhr")?.let {
        add(TimeWindow("Before Dhuhr precaution", it.minusSeconds(p.noonMinutes * 60L), it))
    }
    (day.instant("Sunset") ?: day.instant("Maghrib"))?.let {
        add(TimeWindow("Before sunset precaution", it.minusSeconds(p.sunsetMinutes * 60L), it))
    }
}

/**
 * The prayer whose time it is, for highlighting on [day]. Null on any other day, during a
 * precaution window, and between sunrise and Dhuhr.
 */
fun currentPrayer(day: PrayerDay, days: List<PrayerDay>, p: Place, now: Instant): String? {
    val latest = latestPrayer(days, now)?.takeIf { it.date == day.date } ?: return null
    val sunrise = day.instant("Sunrise")
    return latest.name.takeUnless {
        precautionWindows(day, p).any { it.contains(now) } ||
            (it == "Fajr" && sunrise != null && now >= sunrise)
    }
}

/**
 * The Gregorian year of the Ramadan under way or coming next. Uses the calculated calendar with a
 * few days' grace, so a locally sighted last day still opens the current month.
 */
fun upcomingRamadanYear(today: LocalDate): Int = runCatching {
    val h = HijrahDate.from(today.minusDays(4))
    val hijriYear =
        h.get(ChronoField.YEAR_OF_ERA) + if (h.get(ChronoField.MONTH_OF_YEAR) > 9) 1 else 0
    LocalDate.from(HijrahDate.of(hijriYear, 9, 1)).year
}
    .getOrDefault(today.year)

/** Shown until the provider's own list loads. */
val calculationMethods =
    listOf(
        2 to "ISNA",
        3 to "Muslim World League",
        5 to "Egyptian",
        4 to "Umm Al-Qura",
        1 to "Karachi",
    )

fun methodName(id: Int, methods: List<Pair<Int, String>> = calculationMethods) =
    methods.find { it.first == id }?.second ?: "Method $id"

fun formatTime(time: LocalTime?, twelve: Boolean): String =
    time?.format(
        DateTimeFormatter.ofPattern(if (twelve) "h:mm a" else "HH:mm", java.util.Locale.ENGLISH)
    ) ?: "—"

fun bearingToKaaba(lat: Double, lon: Double): Double? {
    if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0)
        return null
    val a = Math.toRadians(lat)
    val b = Math.toRadians(21.422487)
    val d = Math.toRadians(39.826206 - lon)
    val y = sin(d) * cos(b)
    val x = cos(a) * sin(b) - sin(a) * cos(b) * cos(d)
    if (hypot(x, y) < 1e-10) return null
    return (Math.toDegrees(atan2(y, x)) + 360) % 360
}

fun angleDifference(target: Double, current: Double) = (target - current + 540) % 360 - 180

fun countdown(at: Instant, now: Instant): String {
    val seconds = Duration.between(now, at).seconds.coerceAtLeast(0)
    return "${seconds/3600}h ${(seconds%3600)/60}m"
}
