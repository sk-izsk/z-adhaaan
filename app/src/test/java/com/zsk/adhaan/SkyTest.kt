package com.zsk.adhaan

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class SkyTest {
    private fun day(fajr: String, sunrise: String, asr: String, maghrib: String, isha: String) =
        PrayerDay(
            LocalDate.of(2026, 6, 21),
            "UTC",
            mapOf(
                "Fajr" to LocalTime.parse(fajr),
                "Sunrise" to LocalTime.parse(sunrise),
                "Dhuhr" to LocalTime.NOON,
                "Asr" to LocalTime.parse(asr),
                "Maghrib" to LocalTime.parse(maghrib),
                "Isha" to LocalTime.parse(isha),
            ),
            1448,
            1,
            1,
            "",
        )

    @Test
    fun sunIsUpOnlyBetweenSunriseAndSunset() {
        assertEquals(0f, sunHeight(420f, 420, 960), .001f)
        assertEquals(1f, sunHeight(690f, 420, 960), .001f)
        assertEquals(0f, sunHeight(960f, 420, 960), .001f)
        assertTrue(sunHeight(0f, 420, 960) < 0)
        assertEquals(sunHeight(0f, 420, 960), sunHeight(1440f, 420, 960), .001f)
        // Sunset a little after midnight.
        assertTrue(sunHeight(1439f, 180, 10) > 0)
        assertTrue(sunHeight(60f, 180, 10) < 0)
    }

    @Test
    fun skyFollowsThePrayerTimesEvenWhenIshaIsAfterMidnight() {
        val winter = day("05:49", "07:17", "13:54", "16:11", "17:40")
        assertNotEquals(skyAt(winter, 720), skyAt(winter, 0))
        assertEquals(skyAt(null, 720), skyAt(winter, 1100))
        val north = day("02:30", "04:30", "17:30", "21:50", "00:20")
        assertEquals(skyAt(null, 0), skyAt(north, 60))
        assertNotEquals(skyAt(null, 0), skyAt(north, 1400))
        assertNotEquals(skyAt(null, 0), skyAt(north, 5))
        assertNotEquals(skyAt(null, 0), skyAt(north, 720))
    }

    @Test
    fun ramadanOpensOnTheCurrentOrNextOne() {
        // Calculated: 18 Feb to 19 Mar 2026, then from 8 Feb 2027.
        assertEquals(2026, upcomingRamadanYear(LocalDate.of(2026, 1, 1)))
        assertEquals(2026, upcomingRamadanYear(LocalDate.of(2026, 3, 1)))
        assertEquals(2026, upcomingRamadanYear(LocalDate.of(2026, 3, 20)))
        assertEquals(2027, upcomingRamadanYear(LocalDate.of(2026, 4, 1)))
        assertEquals(2027, upcomingRamadanYear(LocalDate.of(2026, 12, 26)))
        // 2030 holds two: from January, and again from December.
        assertEquals(2030, upcomingRamadanYear(LocalDate.of(2030, 6, 1)))
    }
}
