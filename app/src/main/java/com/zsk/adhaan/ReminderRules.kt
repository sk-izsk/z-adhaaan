package com.zsk.adhaan

import java.time.*

data class ReminderEvent(
    val key: String,
    val placeId: String,
    val title: String,
    val at: Instant,
    val eventAt: Instant,
)

fun reminderEvents(p: Place, days: List<PrayerDay>, now: Instant): List<ReminderEvent> {
    val result = mutableListOf<ReminderEvent>()
    days.forEach { day ->
        val slots = linkedMapOf<Pair<Instant, Instant>, MutableList<String>>()
        fun add(name: String, at: Instant?, lead: Int) {
            if (at == null) return
            val trigger = at.minusSeconds(lead * 60L)
            if (trigger <= now || trigger > now.plusSeconds(48 * 3600)) return
            slots.getOrPut(trigger to at) { mutableListOf() }.add(name)
        }
        if (p.reminders)
            prayerNames
                .filter { it in p.enabledPrayers }
                .forEach { add(it, day.instant(it), p.prayerMinutes) }
        val calendarDay = days.find { it.date == day.date.minusDays(p.ramadanShift.toLong()) }
        if (calendarDay?.hijriMonth == 9) {
            if (p.sehriReminder)
                add(
                    if (p.sehriUsesImsak) "Sehri · Imsak" else "Sehri · Fajr",
                    day.instant(if (p.sehriUsesImsak) "Imsak" else "Fajr"),
                    p.sehriMinutes,
                )
            if (p.iftarReminder) add("Iftar", day.instant("Maghrib"), p.iftarMinutes)
        }
        slots.forEach { (times, namesList) ->
            val (trigger, eventAt) = times
            val names = namesList.distinct().sorted().joinToString(" / ")
            result.add(
                ReminderEvent(
                    "${p.id}/${day.date}/${trigger.epochSecond}/${eventAt.epochSecond}",
                    p.id,
                    names,
                    trigger,
                    eventAt,
                )
            )
        }
    }
    return result.sortedBy { it.at }
}
