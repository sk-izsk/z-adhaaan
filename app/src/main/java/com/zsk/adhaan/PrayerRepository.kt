package com.zsk.adhaan

import java.net.*
import java.time.*
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.*

suspend fun getJson(url: String): JSONObject =
    withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.setRequestProperty("User-Agent", "Z-Azan/0.2 (Android prayer calendar)")
            val code = connection.responseCode
            if (code == 429) error("Provider rate limit reached. Try again later.")
            check(code in 200..299) { "Provider returned HTTP $code" }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            check(body.length < 8_000_000) { "Provider response too large" }
            JSONObject(body)
        } catch (e: java.io.IOException) {
            // The original message names hosts and ports, which helps nobody using the app.
            throw java.io.IOException("Couldn't reach the provider. Check your connection.", e)
        } finally {
            connection.disconnect()
        }
    }

fun parseTime(raw: String): LocalTime? =
    Regex("^(\\d{1,2}):(\\d{2})(?:\\s.*)?$").matchEntire(raw.trim())?.let { m ->
        runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
    }

fun parseAladhan(root: JSONObject): List<PrayerDay> {
    check(root.optInt("code") == 200) { "Aladhan did not return a calendar" }
    val array = root.getJSONArray("data")
    return (0 until array.length())
        .map { i ->
            val j = array.getJSONObject(i)
            val g = j.getJSONObject("date").getJSONObject("gregorian")
            val h = j.getJSONObject("date").getJSONObject("hijri")
            val t = j.getJSONObject("timings")
            val zone = j.getJSONObject("meta").getString("timezone")
            ZoneId.of(zone)
            PrayerDay(
                LocalDate.of(
                    g.getString("year").toInt(),
                    g.getJSONObject("month").getInt("number"),
                    g.getString("day").toInt(),
                ),
                zone,
                t.keys()
                    .asSequence()
                    .mapNotNull { n -> parseTime(t.optString(n))?.let { n to it } }
                    .toMap(),
                h.getString("year").toInt(),
                h.getJSONObject("month").getInt("number"),
                h.getString("day").toInt(),
                "${h.getString("day")} ${h.getJSONObject("month").getString("en")} ${h.getString("year")} AH",
            )
        }
        .sortedBy { it.date }
}

fun parseMyQuran(root: JSONObject, zone: String): List<PrayerDay> {
    check(root.optBoolean("status")) { "MyQuran has no timetable for this request" }
    val array = root.getJSONObject("data").getJSONArray("jadwal")
    val names =
        mapOf(
            "subuh" to "Fajr",
            "imsak" to "Imsak",
            "terbit" to "Sunrise",
            "dzuhur" to "Dhuhr",
            "ashar" to "Asr",
            "maghrib" to "Maghrib",
            "isya" to "Isha",
        )
    return (0 until array.length()).map { i ->
        val j = array.getJSONObject(i)
        val date = LocalDate.parse(j.getString("date"))
        val h = HijrahDate.from(date)
        PrayerDay(
            date,
            zone,
            names
                .mapNotNull { (key, name) -> parseTime(j.optString(key))?.let { name to it } }
                .toMap(),
            h.get(ChronoField.YEAR_OF_ERA),
            h.get(ChronoField.MONTH_OF_YEAR),
            h.get(ChronoField.DAY_OF_MONTH),
            "${h.get(ChronoField.DAY_OF_MONTH)}/${h.get(ChronoField.MONTH_OF_YEAR)}/${h.get(ChronoField.YEAR_OF_ERA)} AH · calculated",
        )
    }
}

class PrayerRepository(private val dao: CacheDao) {
    private val calendarLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private fun params(p: Place) =
        "latitude=${p.latitude}&longitude=${p.longitude}&method=${p.method}&school=${p.school}&latitudeAdjustmentMethod=${p.highLatitude}&tune=${p.offsets}&timezonestring=${URLEncoder.encode(p.timezone, "UTF-8")}"

    private fun cacheKey(p: Place, kind: String) =
        "${p.provider}/${p.latitude}/${p.longitude}/${p.timezone}/${p.method}/${p.school}/${p.highLatitude}/${p.offsets}/${p.myQuranId}/$kind"

    // Decoding a month takes long enough to drop frames, so it runs off the main thread and the
    // last few results are shared by the screens and every widget.
    private val decoded =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, Pair<Long, List<PrayerDay>>>(16, .75f, true) {
                override fun removeEldestEntry(
                    eldest: Map.Entry<String, Pair<Long, List<PrayerDay>>>
                ) = size > 12
            }
        )

    private fun parse(p: Place, json: JSONObject) =
        if (p.provider == Provider.ALADHAN) parseAladhan(json) else parseMyQuran(json, p.timezone)

    private fun CachedCalendar.isFresh() = Instant.now().toEpochMilli() - fetched < 86400000

    private suspend fun saved(
        p: Place,
        row: CachedCalendar,
        stale: Boolean = !row.isFresh(),
        warning: String? = null,
    ): CalendarData {
        val days =
            decoded[row.key]?.takeIf { it.first == row.fetched }?.second
                ?: withContext(Dispatchers.Default) { parse(p, JSONObject(row.json)) }
                    .also { decoded[row.key] = row.fetched to it }
        return CalendarData(
            days,
            Instant.ofEpochMilli(row.fetched),
            p.provider.title,
            stale,
            warning,
        )
    }

    /** Drops calendars nobody has refreshed for over a year; newer ones stay for offline use. */
    suspend fun prune() = dao.prune(Instant.now().minus(Duration.ofDays(400)).toEpochMilli())

    // Cache-only reads deliberately bypass the network mutex so widgets can render immediately.
    private suspend fun cachedMonth(p: Place, month: YearMonth): CalendarData? =
        dao.get(cacheKey(p, month.toString()))?.let { saved(p, it) }

    suspend fun cachedAround(p: Place, date: LocalDate): CalendarData? {
        val current = cachedMonth(p, YearMonth.from(date)) ?: return null
        val previous =
            if (date.dayOfMonth == 1) cachedMonth(p, YearMonth.from(date).minusMonths(1)) else null
        val next =
            if (date.dayOfMonth == date.lengthOfMonth())
                cachedMonth(p, YearMonth.from(date).plusMonths(1))
            else null
        return current.copy(
            days =
                (current.days + (previous?.days ?: emptyList()) + (next?.days ?: emptyList()))
                    .distinctBy { it.date }
                    .sortedBy { it.date }
        )
    }

    suspend fun cachedRamadanAdjusted(p: Place, year: Int): CalendarData? {
        val base =
            if (p.provider == Provider.ALADHAN) {
                saved(p, dao.get(cacheKey(p, "ramadan/$year")) ?: return null)
            } else {
                val h = HijrahDate.from(LocalDate.of(year, 1, 1)).get(ChronoField.YEAR_OF_ERA)
                val starts =
                    (h..h + 2)
                        .map { LocalDate.from(HijrahDate.of(it, 9, 1)) }
                        .filter { it.year == year }
                val months =
                    starts
                        .flatMap { start ->
                            val end =
                                LocalDate.from(
                                        HijrahDate.from(start)
                                            .plus(1, java.time.temporal.ChronoUnit.MONTHS)
                                    )
                                    .minusDays(1)
                            generateSequence(YearMonth.from(start)) { it.plusMonths(1) }
                                .takeWhile { it <= YearMonth.from(end) }
                                .toList()
                        }
                        .distinct()
                        .map { cachedMonth(p, it) ?: return null }
                if (months.isEmpty()) return null
                CalendarData(
                    months
                        .flatMap { it.days }
                        .distinctBy { it.date }
                        .filter { d ->
                            d.hijriMonth == 9 &&
                                starts.any { start ->
                                    d.hijriYear ==
                                        HijrahDate.from(start).get(ChronoField.YEAR_OF_ERA)
                                }
                        }
                        .sortedBy { it.date },
                    months.minOf { it.fetched },
                    "MyQuran · calculated Hijri dates",
                    months.any { it.stale },
                )
            }
        if (p.ramadanShift == 0) return base
        val months =
            base.days
                .map { YearMonth.from(it.date.plusDays(p.ramadanShift.toLong())) }
                .distinct()
                .map { cachedMonth(p, it) ?: return null }
        val byDate = months.flatMap { it.days }.associateBy { it.date }
        return base.copy(
            days =
                base.days.map { original ->
                    val date = original.date.plusDays(p.ramadanShift.toLong())
                    val actual = byDate[date] ?: return null
                    original.copy(date = date, times = actual.times, timezone = actual.timezone)
                },
            stale = base.stale || months.any { it.stale },
        )
    }

    suspend fun month(p: Place, month: YearMonth, fresh: Boolean = false): CalendarData =
        calendarLocks
            .getOrPut(cacheKey(p, month.toString())) { Mutex() }
            .withLock {
                val key = cacheKey(p, month.toString())
                val cached = dao.get(key)
                if (!fresh && cached != null && cached.isFresh())
                    return@withLock saved(p, cached, stale = false)
                try {
                    val url =
                        if (p.provider == Provider.ALADHAN)
                            "https://api.aladhan.com/v1/calendar/${month.year}/${month.monthValue}?${params(p)}"
                        else {
                            check(p.myQuranId.matches(Regex("\\d{4}"))) {
                                "Select a MyQuran Indonesian city"
                            }
                            "https://api.myquran.com/v2/sholat/jadwal/${p.myQuranId}/${month.year}/${month.monthValue}"
                        }
                    val response = getJson(url)
                    val days = withContext(Dispatchers.Default) { parse(p, response) }
                    check(
                        days.size == month.lengthOfMonth() &&
                            days.map { it.date } ==
                                (1..month.lengthOfMonth()).map { month.atDay(it) }
                    ) {
                        "Provider returned an incomplete monthly calendar"
                    }
                    val now = Instant.now()
                    dao.put(CachedCalendar(key, response.toString(), now.toEpochMilli()))
                    CalendarData(days, now, p.provider.title)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (cached == null) throw e
                    saved(p, cached, stale = true, warning = e.message)
                }
            }

    suspend fun around(p: Place, date: LocalDate, fresh: Boolean = false): CalendarData {
        val current = month(p, YearMonth.from(date), fresh)
        val extra = mutableListOf<CalendarData>()
        if (date.dayOfMonth == date.lengthOfMonth())
            runCatching { month(p, YearMonth.from(date).plusMonths(1), fresh) }
                .onSuccess { extra.add(it) }
        if (date.dayOfMonth == 1)
            runCatching { month(p, YearMonth.from(date).minusMonths(1), false) }
                .onSuccess { extra.add(it) }
        return current.copy(
            days =
                (current.days + extra.flatMap { it.days })
                    .distinctBy { it.date }
                    .sortedBy { it.date },
            stale = current.stale || extra.any { it.stale },
        )
    }

    suspend fun ramadanAdjusted(p: Place, year: Int, fresh: Boolean = false): CalendarData {
        val base = ramadan(p, year, fresh)
        if (p.ramadanShift == 0) return base
        val months =
            base.days
                .map { YearMonth.from(it.date.plusDays(p.ramadanShift.toLong())) }
                .distinct()
                .map { month(p, it, fresh) }
        val actual = months.flatMap { it.days }.associateBy { it.date }
        val shifted =
            base.days.map { original ->
                val date = original.date.plusDays(p.ramadanShift.toLong())
                val row = actual[date] ?: error("Missing timetable for adjusted Ramadan date $date")
                original.copy(date = date, times = row.times, timezone = row.timezone)
            }
        return base.copy(
            days = shifted,
            fetched = (months.map { it.fetched } + base.fetched).min(),
            stale = base.stale || months.any { it.stale },
            warning =
                "Local calendar shifted ${p.ramadanShift} days; prayer times belong to each displayed Gregorian date.",
        )
    }

    suspend fun ramadan(p: Place, year: Int, fresh: Boolean = false): CalendarData {
        require(year in 1900..2100) { "Choose a year between 1900 and 2100" }
        if (p.provider == Provider.MYQURAN) {
            val h1 = HijrahDate.from(LocalDate.of(year, 1, 1)).get(ChronoField.YEAR_OF_ERA)
            val starts =
                (h1..h1 + 2)
                    .map { LocalDate.from(HijrahDate.of(it, 9, 1)) }
                    .filter { it.year == year }
            val calendars = starts.flatMap { start ->
                val end =
                    LocalDate.from(
                            HijrahDate.from(start).plus(1, java.time.temporal.ChronoUnit.MONTHS)
                        )
                        .minusDays(1)
                val ms =
                    generateSequence(YearMonth.from(start)) { it.plusMonths(1) }
                        .takeWhile { it <= YearMonth.from(end) }
                        .toList()
                ms.map { month(p, it, fresh) }
            }
            check(calendars.isNotEmpty()) { "Ramadan unavailable for this year" }
            return CalendarData(
                calendars
                    .flatMap { it.days }
                    .distinctBy { it.date }
                    .filter { d ->
                        d.hijriMonth == 9 &&
                            starts.any { s ->
                                s.year == year &&
                                    d.hijriYear == HijrahDate.from(s).get(ChronoField.YEAR_OF_ERA)
                            }
                    }
                    .sortedBy { it.date },
                calendars.minOf { it.fetched },
                "MyQuran times · Android Umm al-Qura dates",
                calendars.any { it.stale },
                "Dates use Android's calculated calendar; local moon sighting can differ.",
            )
        }
        val key = cacheKey(p, "ramadan/$year")
        val cached = dao.get(key)
        try {
            if (!fresh && cached != null && cached.isFresh()) return saved(p, cached, stale = false)
            // Resolve actual Gregorian/Hijri mapping, including years with two Ramadan starts.
            val annual = getJson("https://api.aladhan.com/v1/calendar/$year?${params(p)}")
            check(annual.optInt("code") == 200) { "Future calendar unavailable" }
            val mapped = withContext(Dispatchers.Default) { parseAnnualAladhan(annual) }
            val years = ramadanYearsStartingIn(mapped, year)
            check(years.isNotEmpty()) { "Provider did not identify Ramadan in this year" }
            val raw = JSONArray()
            for (hy in years) {
                val response =
                    getJson("https://api.aladhan.com/v1/hijriCalendar/$hy/9?${params(p)}")
                val days = parseAladhan(response)
                check(
                    days.size in 29..30 &&
                        days.withIndex().all { (i, d) ->
                            d.hijriYear == hy && d.hijriMonth == 9 && d.hijriDay == i + 1
                        }
                ) {
                    "Provider returned incomplete Ramadan"
                }
                val a = response.getJSONArray("data")
                for (i in 0 until a.length()) raw.put(a.getJSONObject(i))
            }
            val row =
                withContext(Dispatchers.Default) {
                    val packed = JSONObject().put("code", 200).put("data", raw)
                    CachedCalendar(key, packed.toString(), Instant.now().toEpochMilli())
                }
            dao.put(row)
            return saved(p, row, stale = false)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (cached == null) throw e
            return saved(p, cached, stale = true, warning = e.message)
        }
    }
}

fun parseAnnualAladhan(root: JSONObject): List<PrayerDay> {
    check(root.optInt("code") == 200) { "Annual calendar unavailable" }
    val months = root.getJSONObject("data")
    val all =
        months
            .keys()
            .asSequence()
            .flatMap { key ->
                val a = months.getJSONArray(key)
                (0 until a.length()).map { a.getJSONObject(it) }.asSequence()
            }
            .toList()
    return parseAladhan(JSONObject().put("code", 200).put("data", JSONArray(all)))
}

fun ramadanYearsStartingIn(days: List<PrayerDay>, year: Int) =
    days
        .filter { it.date.year == year && it.hijriMonth == 9 && it.hijriDay == 1 }
        .map { it.hijriYear }
        .distinct()
