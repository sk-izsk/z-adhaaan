package com.zsk.adhaan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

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
    var year by remember(p.id) { mutableIntStateOf(initialYear ?: today.year) }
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
    fun jump() {
        val index = days.indexOfFirst { it.date == today }
        if (index >= 0) scope.launch { list.animateScrollToItem(index + 2) }
    }
    var initialJumpDone by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(data, today) {
        if (!initialJumpDone && initialDate != null && days.isNotEmpty()) {
            val index = days.indexOfFirst { it.date == initialDate }
            if (index >= 0) list.scrollToItem(index + 2)
            initialJumpDone = true
        } else jump()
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
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton({ if (year > 1900) year-- }, enabled = year > 1900) {
                Icon(Icons.Outlined.ChevronLeft, "Previous year")
            }
            Text("Ramadan $year", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton({ if (year < 2100) year++ }, enabled = year < 2100) {
                Icon(Icons.Outlined.ChevronRight, "Next year")
            }
            IconAction(Icons.Outlined.Refresh, "Refresh Ramadan") { refresh++ }
            IconButton({ copyTable() }, enabled = days.isNotEmpty()) {
                Icon(Icons.Outlined.ContentCopy, "Copy Ramadan table")
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "overview") {
                GlassCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(
                            Icons.Outlined.NightsStay,
                            null,
                            Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "A month of intention",
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            if (days.isNotEmpty())
                                SmallText(
                                    "${days.map {it.hijriYear}.distinct().joinToString(" / ")} AH · ${days.size} days"
                                )
                        }
                    }
                    val featured = days.find { it.date == today } ?: days.firstOrNull()
                    if (featured != null) {
                        Text(
                            if (featured.date == today) "TODAY · DAY ${featured.hijriDay}"
                            else
                                "OPENING DAY · ${featured.date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RamadanEventTime(
                                if (p.sehriUsesImsak) "Sehri · Imsak" else "Sehri · Fajr",
                                featured.times[if (p.sehriUsesImsak) "Imsak" else "Fajr"],
                                s.twelveHour,
                                Icons.Outlined.WbTwilight,
                                Modifier.weight(1f),
                            )
                            RamadanEventTime(
                                "Iftar",
                                featured.times["Maghrib"],
                                s.twelveHour,
                                Icons.Outlined.NightsStay,
                                Modifier.weight(1f),
                                true,
                            )
                        }
                        if (featured.date == today)
                            LinearProgressIndicator(
                                progress = {
                                    featured.hijriDay.toFloat() /
                                        days
                                            .count { it.hijriYear == featured.hijriYear }
                                            .coerceAtLeast(1)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                    } else
                        SmallText(
                            if (loading) "Preparing your Ramadan calendar…"
                            else "Choose a year and refresh to load its calendar."
                        )
                    if (days.any { it.date == today })
                        TextButton({ jump() }) {
                            Icon(Icons.Outlined.Today, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Jump to today")
                        }
                }
            }
            item(key = "calendar-label") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Your fasting timetable", style = MaterialTheme.typography.titleMedium)
                    SmallText("${days.size} days")
                }
            }
            items(days, key = { "${it.hijriYear}-${it.hijriDay}" }) { d ->
                val isToday = d.date == today
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color =
                        if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = .12f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = .94f),
                    border =
                        androidx.compose.foundation.BorderStroke(
                            if (isToday) 2.dp else 1.dp,
                            if (isToday) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = .22f),
                        ),
                ) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = .12f),
                            ) {
                                Text(
                                    d.hijriDay.toString().padStart(2, '0'),
                                    Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    d.date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                SmallText("Ramadan ${d.hijriYear} AH")
                            }
                            if (isToday)
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(
                                        "Today",
                                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RamadanEventTime(
                                if (p.sehriUsesImsak) "Sehri · Imsak" else "Sehri · Fajr",
                                d.times[if (p.sehriUsesImsak) "Imsak" else "Fajr"],
                                s.twelveHour,
                                Icons.Outlined.WbTwilight,
                                Modifier.weight(1f),
                            )
                            RamadanEventTime(
                                "Iftar",
                                d.times["Maghrib"],
                                s.twelveHour,
                                Icons.Outlined.NightsStay,
                                Modifier.weight(1f),
                                true,
                            )
                        }
                        if (d.times[if (p.sehriUsesImsak) "Fajr" else "Imsak"] != null)
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                SmallText(if (p.sehriUsesImsak) "Fajr" else "Imsak · precautionary")
                                Text(
                                    formatTime(
                                        d.times[if (p.sehriUsesImsak) "Fajr" else "Imsak"],
                                        s.twelveHour,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                    }
                }
            }
            error?.let {
                item {
                    GlassCard {
                        Text(it, color = MaterialTheme.colorScheme.error)
                        TextButton({ refresh++ }) { Text("Try again") }
                    }
                }
            }
            item {
                SmallText(
                    "Calculated dates; local moon sighting may differ. Imsak is separate from Fajr.${if(p.ramadanShift!=0) " Local date shift: ${p.ramadanShift} days." else ""}"
                )
            }
            data?.let { value ->
                item {
                    SmallText(
                        "${value.source} · ${p.timezone}${if(value.stale) " · Saved timetable" else ""}"
                    )
                    SmallText(
                        "Updated ${value.fetched.atZone(ZoneId.of(p.timezone)).format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))}"
                    )
                    value.warning?.let { SmallText(it) }
                }
            }
        }
    }
}

@Composable
private fun RamadanEventTime(
    label: String,
    time: LocalTime?,
    twelve: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    Surface(
        modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = if (accent) .09f else .045f),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    icon,
                    null,
                    Modifier.size(18.dp),
                    tint =
                        if (accent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondary,
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatTime(time, twelve),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color =
                    if (accent) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
