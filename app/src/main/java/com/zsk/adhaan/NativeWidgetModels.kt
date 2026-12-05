package com.zsk.adhaan

import java.time.*
import java.time.format.DateTimeFormatter

data class NativeWidgetSnapshot(
    val options: WidgetOptions,
    val settings: Settings,
    val place: Place?,
    val daily: CalendarData?,
    val ramadan: CalendarData?,
    val compact: Boolean,
    val now: Instant,
    val error: String? = null,
) {
    val today
        get() = now.atZone(ZoneId.of(place?.timezone ?: "UTC")).toLocalDate()

    val identity
        get() =
            "${place?.let {options.dataIdentity(it,now)}}/${settings.twelveHour}/${settings.appearance}/${options.background}/$compact"

    val fastingDay
        get() = daily?.days?.find { it.date == today }

    val next
        get() = daily?.let { nextPrayer(it.days, now) }

    val saved
        get() = daily?.stale == true || ramadan?.stale == true || error != null

    val needsFetch
        get() =
            place != null &&
                (daily == null ||
                    daily.stale ||
                    (options.mode != "prayer" && !compact && (ramadan == null || ramadan.stale)) ||
                    (compact && options.mode == "prayer" && next == null))
}

data class WidgetTableRow(
    val id: Long,
    val label: String,
    val middle: String = "",
    val value: String = "",
    val active: Boolean = false,
    val heading: Boolean = false,
    val date: LocalDate? = null,
    val screen: String = "today",
)

fun nativeWidgetRows(s: NativeWidgetSnapshot): List<WidgetTableRow> {
    val p = s.place ?: return emptyList()
    return buildList {
        if (s.options.mode != "ramadan") {
            val d = s.fastingDay
            val latest = s.daily?.let { latestPrayer(it.days, s.now) }
            val restricted =
                d?.let { precautionWindows(it, p).any { w -> w.contains(s.now) } } ?: false
            if (d != null)
                displayNames.forEachIndexed { i, name ->
                    val active =
                        latest?.name == name &&
                            latest.date == d.date &&
                            !restricted &&
                            !(name == "Fajr" && s.now >= (d.instant("Sunrise") ?: Instant.MAX))
                    add(
                        WidgetTableRow(
                            i + 1L,
                            name,
                            value = formatTime(d.times[name], s.settings.twelveHour),
                            active = active,
                            date = d.date,
                        )
                    )
                }
        }
        if (s.options.mode == "combined" && s.fastingDay == null)
            add(WidgetTableRow(10, "No saved prayer times · tap refresh", heading = true))
        if (s.options.mode != "prayer") {
            add(
                WidgetTableRow(
                    100,
                    "Day / Date",
                    if (p.sehriUsesImsak) "Sehri · Imsak" else "Sehri · Fajr",
                    "Iftar",
                    heading = true,
                    screen = "ramadan",
                )
            )
            if (s.ramadan?.days.isNullOrEmpty())
                add(
                    WidgetTableRow(
                        101,
                        "No saved Ramadan times · tap refresh",
                        heading = true,
                        screen = "ramadan",
                    )
                )
            s.ramadan?.days?.forEach { d ->
                add(
                    WidgetTableRow(
                        d.date.toEpochDay() + 1000000,
                        "${d.hijriDay.toString().padStart(2,'0')} · ${d.date.format(DateTimeFormatter.ofPattern("d MMM"))}${if(d.date==s.today)"\nToday" else ""}",
                        formatTime(
                            d.times[if (p.sehriUsesImsak) "Imsak" else "Fajr"],
                            s.settings.twelveHour,
                        ),
                        formatTime(d.times["Maghrib"], s.settings.twelveHour),
                        active = d.date == s.today,
                        date = d.date,
                        screen = "ramadan",
                    )
                )
            }
        }
    }
}

fun refreshRequestActive(started: Long, now: Long) =
    started > 0 && now >= started && now - started < 45000

fun compactFastingCaption(snapshot: NativeWidgetSnapshot): String {
    val p = snapshot.place ?: return "Choose a place"
    val calendarDate = snapshot.today.minusDays(p.ramadanShift.toLong())
    val ramadan = snapshot.daily?.days?.find { it.date == calendarDate }?.hijriMonth == 9
    return if (ramadan) "Ramadan · Today" else "Today's fasting times"
}

suspend fun readCachedWidget(
    repository: PrayerRepository,
    options: WidgetOptions,
    settings: Settings,
    compact: Boolean,
    now: Instant,
    error: String? = null,
): NativeWidgetSnapshot {
    val p = settings.places.find { it.id == options.placeId }
    val date = now.atZone(ZoneId.of(p?.timezone ?: "UTC")).toLocalDate()
    val daily = p?.let { repository.cachedAround(it, date) }
    val ramadan =
        if (p != null && !compact && options.mode != "prayer")
            repository.cachedRamadanAdjusted(p, options.resolvedYear(p, now))
        else null
    return NativeWidgetSnapshot(options, settings, p, daily, ramadan, compact, now, error)
}
