package com.zsk.adhaan

import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WidgetTest {
    private val place =
        Place(
            id = "montreal",
            name = "Montreal",
            latitude = 45.5,
            longitude = -73.56,
            timezone = "America/Toronto",
        )

    private class FakeCache(var entry: CachedCalendar?) : CacheDao {
        val reads = mutableListOf<String>()

        override suspend fun get(key: String): CachedCalendar? {
            reads.add(key)
            return entry
        }

        override suspend fun put(value: CachedCalendar) {
            error("Cache-only widget reads must never write or fetch")
        }

        override suspend fun prune(cutoff: Long) {}
    }

    @Test
    fun offlineCacheRendersWithOriginalTimestamp() = runBlocking {
        val body = javaClass.getResource("/aladhan.json")!!.readText()
        val cache = FakeCache(CachedCalendar("fixture", body, 1000))
        val result = PrayerRepository(cache).cachedAround(place, LocalDate.of(2026, 12, 4))!!
        assertEquals(31, result.days.size)
        assertEquals(Instant.ofEpochMilli(1000), result.fetched)
        assertTrue(result.stale)
        assertEquals(1, cache.reads.size)
    }

    @Test
    fun uncachedPlaceReturnsImmediatelyWithoutRemoteFetch() = runBlocking {
        val cache = FakeCache(null)
        assertNull(PrayerRepository(cache).cachedAround(place, LocalDate.of(2026, 12, 4)))
        assertEquals(1, cache.reads.size)
    }

    @Test
    fun clockAndThemeChangesDoNotInvalidateCalendarCache() {
        val options = WidgetOptions(place.id)
        val now = Instant.parse("2026-12-04T20:00:00Z")
        assertEquals(
            options.dataIdentity(place, now),
            options.copy(theme = "amoled").dataIdentity(place, now),
        )
        assertNotEquals(
            options.dataIdentity(place, now),
            options.dataIdentity(place.copy(method = 3), now),
        )
    }

    @Test
    fun changedPlaceNeverDisplaysPreviousPlacesSnapshot() {
        val previous =
            WidgetSnapshot("old-place", daily = CalendarData(emptyList(), Instant.EPOCH, "old"))
        val visible = visibleWidgetSnapshot(previous, "new-place")
        assertNull(visible.daily)
        assertTrue(visible.loading)
        assertEquals("new-place", visible.identity)
    }

    @Test
    fun currentYearUsesPlacesTimezoneAndPinnedYearStaysPinned() {
        val options = WidgetOptions(place.id)
        val now = Instant.parse("2027-01-01T02:00:00Z")
        assertEquals(2026, options.resolvedYear(place, now))
        assertEquals(2030, options.copy(year = 2030).resolvedYear(place, now))
    }

    @Test
    fun explicitWidgetThemeOverridesAppWhileDefaultFollowsIt() {
        assertEquals(Appearance.AMOLED, WidgetOptions().effectiveAppearance(Appearance.AMOLED))
        assertEquals(
            Appearance.LIGHT,
            WidgetOptions(theme = "light").effectiveAppearance(Appearance.AMOLED),
        )
        assertEquals(
            Appearance.AMOLED,
            WidgetOptions(theme = "amoled").effectiveAppearance(Appearance.LIGHT),
        )
    }

    @Test
    fun changingModePreservesWidgetPlaceYearAndTheme() {
        val original = WidgetOptions(place.id, "prayer", 2030, "amoled")
        assertEquals(original.copy(mode = "ramadan"), original.nextMode())
        assertEquals(original, original.nextMode().nextMode().nextMode())
    }
}
