package com.zsk.adhaan

import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CompactCacheTest {
    private class RecordingCache(val monthly: String) : CacheDao {
        val reads = mutableListOf<String>()

        override suspend fun get(key: String): CachedCalendar? {
            reads.add(key)
            return if (key.contains("/ramadan/")) null
            else CachedCalendar(key, monthly, System.currentTimeMillis())
        }

        override suspend fun put(value: CachedCalendar) {
            error("Widget render must not fetch or write")
        }

        override suspend fun prune(cutoff: Long) {}
    }

    private val p =
        Place(
            id = "toronto",
            name = "Toronto",
            latitude = 43.65,
            longitude = -79.38,
            timezone = "America/Toronto",
        )

    @Test
    fun compactFastingReadsOnlyCurrentMonthlyCacheDespiteFutureYearSelection() = runBlocking {
        val cache = RecordingCache(javaClass.getResource("/aladhan.json")!!.readText())
        val snapshot =
            readCachedWidget(
                PrayerRepository(cache),
                WidgetOptions(p.id, "ramadan", 2030),
                Settings(listOf(p)),
                true,
                Instant.parse("2026-12-04T22:00:00Z"),
            )
        assertNotNull(snapshot.fastingDay)
        assertNull(snapshot.ramadan)
        assertEquals(1, cache.reads.size)
        assertFalse(cache.reads.any { it.contains("ramadan") })
        assertFalse(snapshot.needsFetch)
    }

    @Test
    fun fullRamadanWidgetStillLoadsItsChosenYearFromCache() = runBlocking {
        val cache = RecordingCache(javaClass.getResource("/aladhan.json")!!.readText())
        val snapshot =
            readCachedWidget(
                PrayerRepository(cache),
                WidgetOptions(p.id, "ramadan", 2030),
                Settings(listOf(p)),
                false,
                Instant.parse("2026-12-04T22:00:00Z"),
            )
        assertTrue(cache.reads.any { it.endsWith("ramadan/2030") })
        assertTrue(snapshot.needsFetch)
    }
}
