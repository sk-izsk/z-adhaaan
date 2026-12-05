package com.zsk.adhaan

import java.time.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CalendarTest {
    private fun fixture(name: String) =
        JSONObject(javaClass.getResource("/$name.json")!!.readText())

    @Test
    fun aladhanCalendarHasTimezoneAndValidDates() {
        val days = parseAladhan(fixture("aladhan"))
        assertEquals(31, days.size)
        assertEquals("America/Toronto", days.first().timezone)
        assertEquals(Instant.parse("2026-12-01T11:06:00Z"), days.first().instant("Fajr"))
    }

    @Test
    fun myQuranIsIndependentProvider() {
        val days = parseMyQuran(fixture("myquran"), "Asia/Jakarta")
        assertEquals(31, days.size)
        assertEquals(LocalTime.of(4, 6), days.first().times["Fajr"])
        assertEquals("Asia/Jakarta", days.first().timezone)
    }

    @Test
    fun invalidTimesStayUnknown() {
        assertNull(parseTime("NaN:NaN"))
        assertNull(parseTime("25:20"))
        assertEquals(LocalTime.of(6, 7), parseTime("06:07 (EST)"))
    }

    @Test
    fun sunriseNeverNextPrayer() {
        val days = parseAladhan(fixture("aladhan"))
        val next = nextPrayer(days, Instant.parse("2026-12-01T12:00:00Z"))
        assertEquals("Dhuhr", next!!.name)
    }

    @Test
    fun afterIshaUsesNextDayFajr() {
        val days = parseAladhan(fixture("aladhan"))
        val next = nextPrayer(days, Instant.parse("2026-12-02T03:00:00Z"))!!
        assertEquals("Fajr", next.name)
        assertEquals(LocalDate.of(2026, 12, 2), next.date)
    }

    @Test
    fun noFutureDataMeansNoInventedPrayer() {
        assertNull(
            nextPrayer(parseAladhan(fixture("aladhan")), Instant.parse("2027-01-01T04:00:00Z"))
        )
    }

    @Test
    fun knownQiblaBearings() {
        assertEquals(54.6, bearingToKaaba(43.6532, -79.3832)!!, 0.5)
        assertEquals(118.99, bearingToKaaba(51.5074, -0.1278)!!, 0.5)
        assertEquals(295.15, bearingToKaaba(-6.2088, 106.8456)!!, 0.5)
    }

    @Test
    fun compassWrapsShortestWay() {
        assertEquals(2.0, angleDifference(1.0, 359.0), 0.001)
        assertEquals(-2.0, angleDifference(359.0, 1.0), 0.001)
    }

    @Test
    fun gregorian2030ContainsTwoRamadanStarts() {
        val days = parseAnnualAladhan(fixture("aladhan-2030"))
        assertEquals(listOf(1451, 1452), ramadanYearsStartingIn(days, 2030))
    }

    @Test
    fun singularOrInvalidCompassOrigin() {
        assertNull(bearingToKaaba(21.422487, 39.826206))
        assertNull(bearingToKaaba(Double.NaN, 0.0))
    }

    @Test
    fun windowsUseCityZoneAndConfiguredDurations() {
        val day = parseAladhan(fixture("aladhan")).first()
        val p =
            Place(name = "Toronto", latitude = 43.65, longitude = -79.38, timezone = day.timezone)
        val w = precautionWindows(day, p)
        assertEquals(3, w.size)
        assertEquals(Duration.ofMinutes(15), Duration.between(w[0].start, w[0].end))
        assertTrue(w[0].contains(day.instant("Sunrise")!!))
        assertFalse(w[0].contains(w[0].end))
    }
}
