package com.zsk.adhaan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

@Composable
fun rememberNow(): State<Instant> =
    produceState(Instant.now()) {
        while (true) {
            value = Instant.now()
            delay(10000)
        }
    }

@Composable
fun TodayScreen(
    p: Place,
    s: Settings,
    repository: PrayerRepository,
    onRamadan: () -> Unit,
    onCalendarChanged: () -> Unit = {},
    initialDate: LocalDate? = null,
) {
    val now by rememberNow()
    val today = now.atZone(ZoneId.of(p.timezone)).toLocalDate()
    var selected by remember(p.id) { mutableStateOf(initialDate ?: today) }
    var followingToday by
        remember(p.id) { mutableStateOf(initialDate == null || initialDate == today) }
    LaunchedEffect(today) { if (followingToday) selected = today }
    var refresh by remember { mutableIntStateOf(0) }
    var handledRefresh by remember(p.id) { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var calendar by remember(p) { mutableStateOf<CalendarData?>(null) }
    var live by remember(p) { mutableStateOf<CalendarData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(p, selected, today, refresh) {
        val force = refresh > handledRefresh
        handledRefresh = refresh
        loading = true
        error = null
        try {
            live = repository.around(p, today, force)
            calendar = if (selected == today) live else repository.around(p, selected, force)
            if (force) onCalendarChanged()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: "Calendar unavailable"
            calendar = null
        } finally {
            loading = false
        }
    }
    val day = calendar?.days?.find { it.date == selected }
    val currentDay = live?.days?.find { it.date == today }
    val next = live?.let { nextPrayer(it.days, now) }
    val latest = live?.let { latestPrayer(it.days, now) }
    val windows = day?.let { precautionWindows(it, p) } ?: emptyList()
    val active = currentDay?.let { precautionWindows(it, p).firstOrNull { w -> w.contains(now) } }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            GlassCard {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        SmallText("NEXT PRAYER")
                        Text(
                            next?.name ?: if (loading) "Loading…" else "Unavailable",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Icon(
                        if (next?.name == "Isha" || next?.name == "Fajr") Icons.Outlined.NightsStay
                        else Icons.Outlined.WbSunny,
                        null,
                        Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    next?.let {
                        formatTime(it.at.atZone(ZoneId.of(p.timezone)).toLocalTime(), s.twelveHour)
                    } ?: "—",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Light,
                )
                next?.let {
                    Text(
                        "In ${countdown(it.at,now)}${if(it.date!=today) " · tomorrow" else ""}",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                SmallText(
                    "${formatTime(now.atZone(ZoneId.of(p.timezone)).toLocalTime(),s.twelveHour)} local · ${p.timezone}"
                )
                if (active != null)
                    Text("${active.label} active", color = MaterialTheme.colorScheme.secondary)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction(Icons.Outlined.ChevronLeft, "Previous day") {
                    followingToday = false
                    selected = selected.minusDays(1)
                }
                TextButton({
                    followingToday = true
                    selected = today
                }) {
                    Text(if (selected == today) "Today" else "Return to today")
                }
                IconAction(Icons.Outlined.ChevronRight, "Next day") {
                    followingToday = false
                    selected = selected.plusDays(1)
                }
                IconAction(Icons.Outlined.Refresh, "Refresh calendar") { refresh++ }
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let {
            item {
                GlassCard {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    TextButton({ refresh++ }) { Text("Try again") }
                }
            }
        }
        if (day != null)
            item {
                GlassCard {
                    Text(
                        day.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SmallText(day.hijriLabel)
                    displayNames.forEach { name ->
                        val highlight =
                            selected == today &&
                                latest?.name == name &&
                                latest.date == selected &&
                                active == null &&
                                !(name == "Fajr" && now >= (day.instant("Sunrise") ?: Instant.MAX))
                        Surface(
                            color =
                                if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = .13f)
                                else androidx.compose.ui.graphics.Color.Transparent,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    when (name) {
                                        "Fajr",
                                        "Sunrise" -> Icons.Outlined.WbTwilight
                                        "Isha" -> Icons.Outlined.NightsStay
                                        "Maghrib" -> Icons.Outlined.WbTwilight
                                        else -> Icons.Outlined.WbSunny
                                    },
                                    null,
                                    tint =
                                        if (name == "Isha") MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.secondary,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        name,
                                        fontWeight =
                                            if (highlight) FontWeight.Bold else FontWeight.Normal,
                                    )
                                    if (highlight) SmallText("Latest prayer")
                                    if (name == "Sunrise") SmallText("Informational")
                                }
                                Text(
                                    formatTime(day.times[name], s.twelveHour),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                    TextButton(onRamadan) {
                        Icon(Icons.Outlined.CalendarMonth, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Ramadan timetable")
                    }
                }
            }
        if (day != null)
            item {
                var expanded by remember { mutableStateOf(false) }
                GlassCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Forbidden-time precautions",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        IconAction(
                            if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            "Show precaution windows",
                        ) {
                            expanded = !expanded
                        }
                    }
                    windows.forEach { w ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                w.label,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "${formatTime(w.start.atZone(ZoneId.of(day.timezone)).toLocalTime(),s.twelveHour)}–${formatTime(w.end.atZone(ZoneId.of(day.timezone)).toLocalTime(),s.twelveHour)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (expanded)
                        SmallText(
                            "These are editable precaution windows: ${p.sunriseMinutes} min after sunrise, ${p.noonMinutes} min before Dhuhr (noon proxy), ${p.sunsetMinutes} min before sunset. They are estimates, not exact religious boundaries. Other restrictions depend on prayer type and tradition. Adjust in Places → Edit."
                        )
                }
            }
        calendar?.let {
            item {
                SmallText(
                    "${it.source} · ${if(it.stale) "STALE CACHE · " else ""}Fetched ${it.fetched.atZone(ZoneId.of(p.timezone)).format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))}"
                )
                SmallText(
                    if (p.provider == Provider.ALADHAN)
                        "Method ${p.method} · ${if(p.school==0) "Standard" else "Hanafi"} Asr · Calculated times"
                    else "Provider fixed times · Calculated Hijri dates"
                )
                it.warning?.let { warning -> SmallText(warning) }
            }
        }
    }
}
