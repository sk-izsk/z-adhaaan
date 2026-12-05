package com.zsk.adhaan

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ReminderTest {
    private val date = LocalDate.of(2027, 2, 8)
    private val p =
        Place(
            id = "montreal",
            name = "Montreal",
            latitude = 45.5,
            longitude = -73.56,
            timezone = "America/Toronto",
            reminders = true,
        )

    private fun day(d: LocalDate = date, month: Int = 9) =
        PrayerDay(
            d,
            p.timezone,
            mapOf(
                "Imsak" to LocalTime.of(5, 30),
                "Fajr" to LocalTime.of(5, 40),
                "Sunrise" to LocalTime.of(7, 0),
                "Dhuhr" to LocalTime.of(12, 0),
                "Asr" to LocalTime.of(15, 0),
                "Maghrib" to LocalTime.of(17, 10),
                "Isha" to LocalTime.of(18, 40),
            ),
            1448,
            month,
            1,
            "1 Ramadan",
        )

    private val now = Instant.parse("2027-02-08T08:00:00Z")

    @Test
    fun configuredPrayerLeadUsesActualCityInstant() {
        val events = reminderEvents(p, listOf(day()), now)
        assertEquals(5, events.size)
        assertEquals(Instant.parse("2027-02-08T10:30:00Z"), events.first().at)
    }

    @Test
    fun disabledPrayersAndPastTriggersDoNotSchedule() {
        assertTrue(
            reminderEvents(p.copy(enabledPrayers = emptySet()), listOf(day()), now).isEmpty()
        )
        assertTrue(
            reminderEvents(p, listOf(day()), Instant.parse("2027-02-09T00:00:00Z")).isEmpty()
        )
    }

    @Test
    fun overlappingFajrAndSehriAreOneAlert() {
        val events =
            reminderEvents(p.copy(sehriReminder = true, sehriMinutes = 10), listOf(day()), now)
        assertEquals(5, events.size)
        assertTrue(events.first().title.contains("Sehri"))
        assertTrue(events.first().title.contains("Fajr"))
    }

    @Test
    fun imsakCutoffRemainsDistinctFromFajr() {
        val events =
            reminderEvents(
                p.copy(
                    reminders = false,
                    sehriReminder = true,
                    sehriUsesImsak = true,
                    sehriMinutes = 20,
                ),
                listOf(day()),
                now,
            )
        assertEquals(1, events.size)
        assertEquals(Instant.parse("2027-02-08T10:10:00Z"), events.single().at)
    }

    @Test
    fun sameTriggerWithDifferentCutoffsKeepsAccurateEventTimes() {
        val events =
            reminderEvents(
                p.copy(sehriReminder = true, sehriUsesImsak = true, sehriMinutes = 0),
                listOf(day()),
                now,
            )
        assertEquals(6, events.size)
        val at = Instant.parse("2027-02-08T10:30:00Z")
        assertEquals(2, events.count { it.at == at })
        assertEquals(2, events.filter { it.at == at }.map { it.eventAt }.distinct().size)
    }

    @Test
    fun fastingAlertsOnlyInRamadan() {
        assertTrue(
            reminderEvents(
                    p.copy(reminders = false, sehriReminder = true, iftarReminder = true),
                    listOf(day(month = 8)),
                    now,
                )
                .isEmpty()
        )
    }

    @Test
    fun shiftedRamadanUsesActualDaysPrayerTimes() {
        val days =
            listOf(
                day(date, 9),
                day(date.plusDays(1), 10)
                    .copy(times = day().times + ("Maghrib" to LocalTime.of(17, 12))),
            )
        val events =
            reminderEvents(
                p.copy(reminders = false, iftarReminder = true, ramadanShift = 1),
                days,
                now,
            )
        assertEquals(1, events.size)
        assertEquals(Instant.parse("2027-02-09T22:12:00Z"), events.single().eventAt)
    }

    @Test
    fun dstUsesCityOffsetOnEachDate() {
        val before = day(LocalDate.of(2027, 3, 13))
        val after = day(LocalDate.of(2027, 3, 14))
        assertEquals(Instant.parse("2027-03-13T10:40:00Z"), before.instant("Fajr"))
        assertEquals(Instant.parse("2027-03-14T09:40:00Z"), after.instant("Fajr"))
    }

    @Test
    fun alertsBoundedTo48Hours() {
        assertTrue(reminderEvents(p, listOf(day(date.plusDays(4))), now).isEmpty())
    }
}
