package com.zsk.adhaan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

// The list starts with the summary and the column titles.
private const val FIRST_DAY = 2
private val TitlesHeight = 40.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RamadanScreen(
    p: Place,
    s: Settings,
    repository: PrayerRepository,
    initialYear: Int? = null,
    initialDate: LocalDate? = null,
    onCalendarChanged: () -> Unit = {},
) {
    val now by rememberNow()
    val today = now.atZone(ZoneId.of(p.timezone)).toLocalDate()
    var year by remember(p.id) { mutableIntStateOf(initialYear ?: upcomingRamadanYear(today)) }
    var refresh by remember { mutableIntStateOf(0) }
    var handledRefresh by remember(p.id) { mutableIntStateOf(0) }
    var data by remember(p, year) { mutableStateOf<CalendarData?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(p, year, refresh) {
        val force = refresh > handledRefresh
        handledRefresh = refresh
        loading = true
        error = null
        try {
            data = repository.ramadanAdjusted(p, year, force)
            if (force) onCalendarChanged()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: "Ramadan unavailable"
        }
        loading = false
    }
    val days = data?.days ?: emptyList()
    // Rows scroll under the pinned column titles, so stop below them.
    val titles = with(LocalDensity.current) { TitlesHeight.roundToPx() }
    suspend fun scrollTo(date: LocalDate, animate: Boolean) {
        val day = days.indexOfFirst { it.date == date }
        if (day < 0) return
        val index = day + FIRST_DAY
        // New data reaches the list a moment later. Scrolling before that would stop short.
        snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > index }
        if (animate) list.animateScrollToItem(index, -titles) else list.scrollToItem(index, -titles)
    }
    var initialJumpDone by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(data, today) {
        if (!initialJumpDone && initialDate != null && days.isNotEmpty()) {
            initialJumpDone = true
            scrollTo(initialDate, animate = false)
        } else scrollTo(today, animate = true)
    }
    fun copyTable() {
        val text =
            "Ramadan $year · ${p.name}\nDay\tDate\tImsak\tFajr\tIftar\n" +
                days.joinToString("\n") {
                    "${it.hijriDay}\t${it.date}\t${formatTime(it.times["Imsak"],s.twelveHour)}\t${formatTime(it.times["Fajr"],s.twelveHour)}\t${formatTime(it.times["Maghrib"],s.twelveHour)}"
                } +
                "\n${data?.source} · ${p.timezone}\nCalculated dates; local moon sighting may differ. Imsak is precautionary. Date shift: ${p.ramadanShift}."
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(
            ClipData.newPlainText("Ramadan timetable", text)
        )
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Ramadan $year",
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton({ year-- }, enabled = year > 1900) {
                Icon(Icons.Outlined.ChevronLeft, "Previous year")
            }
            IconButton({ year++ }, enabled = year < 2100) {
                Icon(Icons.Outlined.ChevronRight, "Next year")
            }
            IconAction(Icons.Outlined.Refresh, "Refresh Ramadan") { refresh++ }
            IconButton({ copyTable() }, enabled = days.isNotEmpty()) {
                Icon(Icons.Outlined.ContentCopy, "Copy Ramadan table")
            }
        }
        LoadingLine(loading)
        error?.let { Notice(it, "Try again", isError = true) { refresh++ } }
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            item(key = "overview", contentType = "overview") {
                Overview(days, today, p, s.twelveHour, loading) {
                    scope.launch { scrollTo(today, animate = true) }
                }
            }
            stickyHeader(key = "titles", contentType = "titles") {
                ColumnTitles(if (p.sehriUsesImsak) "Sehri, Imsak" else "Sehri, Fajr")
            }
            itemsIndexed(
                days,
                key = { _, d -> "${d.hijriYear}-${d.hijriDay}" },
                contentType = { _, _ -> "day" },
            ) { i, d ->
                Column {
                    // Some Gregorian years hold two Ramadans.
                    if (i > 0 && days[i - 1].hijriYear != d.hijriYear)
                        Text(
                            "Ramadan ${d.hijriYear} AH",
                            Modifier.padding(start = 24.dp, top = 22.dp, bottom = 8.dp).semantics {
                                heading()
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    DayRow(d, d.date == today, p.sehriUsesImsak, s.twelveHour)
                }
            }
            item(key = "notes", contentType = "notes") {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                    SmallText(
                        "Calculated dates; local moon sighting may differ. Imsak is separate from Fajr.${if (p.ramadanShift != 0) " Local date shift: ${p.ramadanShift} days." else ""}"
                    )
                    data?.let {
                        SmallText(
                            "${it.source}, ${p.timezone}. ${if (it.stale) "Saved timetable from" else "Updated"} ${it.fetchedLabel(p)}."
                        )
                        it.warning?.let { warning -> SmallText(warning) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Overview(
    days: List<PrayerDay>,
    today: LocalDate,
    p: Place,
    twelveHour: Boolean,
    loading: Boolean,
    onJump: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val current = days.find { it.date == today }
    val featured = current ?: days.firstOrNull()
    Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
        if (featured == null) {
            AppCard {
                SmallText(
                    if (loading) "Preparing your Ramadan calendar…"
                    else "Choose a year and refresh to load its calendar."
                )
            }
            return@Column
        }
        val month = days.count { it.hijriYear == featured.hijriYear }
        SmallText(
            "${days.map { it.hijriYear }.distinct().joinToString(" and ")} AH, ${days.size} days",
            Modifier.padding(horizontal = 10.dp),
        )
        Moons(month, current?.hijriDay)
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (current != null) "Today, day ${featured.hijriDay} of $month"
                    else "Opening day",
                    Modifier.weight(1f),
                    color = colors.primary,
                    style = MaterialTheme.typography.titleSmall,
                )
                SmallText(featured.date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")))
            }
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(12.dp)) {
                BigTime(
                    if (p.sehriUsesImsak) "Sehri, Imsak" else "Sehri, Fajr",
                    formatTime(
                        featured.times[if (p.sehriUsesImsak) "Imsak" else "Fajr"],
                        twelveHour,
                    ),
                    colors.onSurface,
                )
                BigTime("Iftar", formatTime(featured.times["Maghrib"], twelveHour), colors.primary)
            }
            if (current != null)
                TextButton(onJump, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Icon(Icons.Outlined.Today, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Jump to today")
                }
        }
    }
}

@Composable
private fun RowScope.BigTime(label: String, time: String, color: Color) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        SmallText(label)
        Text(
            time,
            color = color,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** The lit part of the moon on a given day of the lunar month, centred on 0,0. */
private fun litMoon(day: Int, radius: Float): Path {
    val phase = (day + .3) / 29.53 * 2 * PI
    val waxing = phase < PI
    val width = (abs(cos(phase)) * radius).toFloat()
    return Path().apply {
        arcTo(Rect(Offset.Zero, radius), -90f, if (waxing) 180f else -180f, true)
        arcTo(
            Rect(-width, -radius, width, radius),
            90f,
            if ((cos(phase) > 0) == waxing) -180f else 180f,
            false,
        )
        close()
    }
}

@Composable
private fun Moons(count: Int, today: Int?) {
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val light = colors.background.luminance() > .5f
    val wallpaper = LocalWallpaperAccent.current != null
    val dark =
        if (wallpaper) if (light) colors.onSurfaceVariant else colors.outlineVariant
        else if (light) Color(0xFF3D5A55) else Color(0xFF33413F)
    val lit =
        if (wallpaper) if (light) colors.inversePrimary else colors.secondary
        else if (light) Color(0xFFFFE0A3) else Color(0xFFFFD18C)
    val columns = 10
    val rows = (count + columns - 1) / columns
    Spacer(
        Modifier.fillMaxWidth()
            .height((rows * 34).dp)
            .semantics {
                contentDescription =
                    if (today == null) "The moon on each of the $count days"
                    else "The moon on each of the $count days, now on day $today"
            }
            .drawWithCache {
                val radius = 9.dp.toPx()
                val moons = List(count) { litMoon(it + 1, radius) }
                val cell = size.width / columns
                val line = 34.dp.toPx()
                onDrawBehind {
                    moons.forEachIndexed { i, moon ->
                        translate(cell * (i % columns + .5f), line * (i / columns + .5f)) {
                            if (i + 1 == today) drawCircle(primary, 14.dp.toPx(), Offset.Zero)
                            drawCircle(dark, radius, Offset.Zero)
                            drawPath(moon, lit)
                        }
                    }
                }
            }
    )
}

@Composable
private fun ColumnTitles(sehri: String) {
    Row(
        Modifier.fillMaxWidth()
            .height(TitlesHeight)
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallText("Day", Modifier.weight(1.35f))
        SmallText(sehri, Modifier.weight(1f))
        SmallText("Iftar", Modifier.weight(.9f))
    }
}

@Composable
private fun DayRow(d: PrayerDay, isToday: Boolean, usesImsak: Boolean, twelveHour: Boolean) {
    val colors = MaterialTheme.colorScheme
    val weight = if (isToday) FontWeight.Bold else FontWeight.Normal
    val sehri = formatTime(d.times[if (usesImsak) "Imsak" else "Fajr"], twelveHour)
    val iftar = formatTime(d.times["Maghrib"], twelveHour)
    val other = if (usesImsak) "Fajr" else "Imsak"
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 10.dp)
            .background(
                if (isToday) colors.primary.copy(alpha = .14f) else Color.Transparent,
                RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1.35f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${d.hijriDay}",
                Modifier.width(34.dp),
                color = colors.primary,
                style = MaterialTheme.typography.titleMedium,
            )
            Column {
                Text(
                    d.date.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                    fontWeight = weight,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (isToday)
                    Text(
                        "Today",
                        color = colors.primary,
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                sehri,
                Modifier.semantics { contentDescription = "Sehri $sehri" },
                fontWeight = weight,
            )
            d.times[other]?.let { SmallText("$other ${formatTime(it, twelveHour)}") }
        }
        Text(
            iftar,
            Modifier.weight(.9f).semantics { contentDescription = "Iftar $iftar" },
            fontWeight = weight,
        )
    }
}
