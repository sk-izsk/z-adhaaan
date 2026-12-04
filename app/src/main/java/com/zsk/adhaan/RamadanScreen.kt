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
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton({ if (year > 1900) year-- }, enabled = year > 1900) {
                Icon(Icons.Outlined.ChevronLeft, "Previous year")
            }
            Text("Ramadan $year", style = MaterialTheme.typography.titleLarge)
            IconButton({ if (year < 2100) year++ }, enabled = year < 2100) {
                Icon(Icons.Outlined.ChevronRight, "Next year")
            }
            IconAction(Icons.Outlined.Refresh, "Refresh Ramadan") { refresh++ }
        }
        Row(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton({ jump() }) { Text("Jump to today") }
            TextButton(
                onClick = {
                    val text =
                        "Ramadan $year · ${p.name}\nDay\tDate\tImsak\tFajr\tIftar\n" +
                            days.joinToString("\n") {
                                "${it.hijriDay}\t${it.date}\t${formatTime(it.times["Imsak"],s.twelveHour)}\t${formatTime(it.times["Fajr"],s.twelveHour)}\t${formatTime(it.times["Maghrib"],s.twelveHour)}"
                            } +
                            "\n${data?.source} · ${p.timezone}\nCalculated dates; local moon sighting may differ. Imsak is precautionary. Date shift: ${p.ramadanShift}."
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("Ramadan timetable", text))
                },
                enabled = days.isNotEmpty(),
            ) {
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy table")
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SmallText(
                    "${days.map { it.hijriYear }.distinct().joinToString(" / ")} AH · ${p.timezone}"
                )
                SmallText(
                    "Calculated dates; local moon sighting may differ. Imsak is shown separately from Fajr.${if(p.ramadanShift!=0) " Local date shift: ${p.ramadanShift} days; prayer times use each displayed Gregorian date." else ""}"
                )
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Text(
                        "Day / Date",
                        Modifier.weight(1.4f),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text("Imsak", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Text("Fajr", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Text("Iftar", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                }
            }
            items(days, key = { "${it.hijriYear}-${it.hijriDay}" }) { d ->
                val isToday = d.date == today
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color =
                        if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = .18f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = .94f),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1.4f)) {
                            Text(
                                "${d.hijriDay.toString().padStart(2,'0')}${if(isToday) " · Today" else ""}",
                                fontWeight = FontWeight.Bold,
                            )
                            SmallText(d.date.format(DateTimeFormatter.ofPattern("d MMM")))
                        }
                        Text(
                            formatTime(d.times["Imsak"], s.twelveHour),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            formatTime(d.times["Fajr"], s.twelveHour),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            formatTime(d.times["Maghrib"], s.twelveHour),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            error?.let {
                item {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    TextButton({ refresh++ }) { Text("Try again") }
                }
            }
            data?.let {
                item {
                    SmallText(
                        "${it.source} · ${if(it.stale) "STALE CACHE · " else ""}Fetched ${it.fetched.atZone(ZoneId.of(p.timezone)).format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))}"
                    )
                    it.warning?.let { w -> SmallText(w) }
                }
            }
        }
    }
}
