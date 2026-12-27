package com.zsk.adhaan

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

/** The current time, updated as each minute starts and only while the screen is in use. */
@Composable
fun rememberNow(): State<Instant> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(Instant.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Instant.now()
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
    }
}

@Composable
fun TodayScreen(
    p: Place,
    s: Settings,
    repository: PrayerRepository,
    sky: SkyBlend,
    onRamadan: () -> Unit,
    onCalendarChanged: () -> Unit = {},
    initialDate: LocalDate? = null,
) {
    val now by rememberNow()
    val local = now.atZone(ZoneId.of(p.timezone))
    val today = local.toLocalDate()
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
            // Saved times first, so a slow connection never hides what is already on the phone.
            if (live == null) live = repository.cachedAround(p, today)
            if (calendar?.days?.any { it.date == selected } != true)
                calendar = if (selected == today) live else repository.cachedAround(p, selected)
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
    val todaysWindows = currentDay?.let { precautionWindows(it, p) }.orEmpty()
    val active = todaysWindows.firstOrNull { it.contains(now) }

    val colors =
        skyAt(currentDay, minuteOfDay(local.toLocalTime())).towards(LocalWallpaperAccent.current)
    val top = animateColorAsState(colors.top, tween(900), label = "sky top")
    val bottom = animateColorAsState(colors.bottom, tween(900), label = "sky bottom")
    DisposableEffect(p.id, sky) {
        sky.set(p.id, top, bottom)
        onDispose { sky.remove(p.id) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().drawBehind {
                val shown = sky.current()
                drawRect(Brush.verticalGradient(listOf(shown.top, shown.bottom)))
            }
        ) {
            NextPrayer(
                live?.let { nextPrayer(it.days, now) },
                if (loading) "Loading…" else "Unavailable",
                active,
                now,
                p,
                s.twelveHour,
            )
            val glide = remember { Animatable(if (sky.glided) 1f else 0f) }
            LaunchedEffect(currentDay != null) {
                if (currentDay != null) {
                    sky.glided = true
                    glide.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
                }
            }
            SunPath(
                currentDay?.let { sunTimes(it, todaysWindows) },
                minuteOfDay(local.toLocalTime()),
                Color(0xFFFFBF5E),
                { glide.value },
                Modifier.fillMaxWidth().height(108.dp),
            )
        }
        LoadingLine(loading)
        DayRow(
            selected,
            day?.hijriLabel,
            onPrevious = {
                followingToday = false
                selected = selected.minusDays(1)
            },
            onNext = {
                followingToday = false
                selected = selected.plusDays(1)
            },
            onRefresh = { refresh++ },
        )
        AnimatedVisibility(selected != today, Modifier.align(Alignment.CenterHorizontally)) {
            TextButton({
                followingToday = true
                selected = today
            }) {
                Text("Return to today")
            }
        }
        error?.let { Notice(it, "Try again", isError = true) { refresh++ } }
        calendar
            ?.takeIf { it.stale && !loading }
            ?.let {
                Notice(
                    "Saved times from ${it.fetchedLabel(p)}. ${it.warning.orEmpty()}".trim(),
                    "Try again",
                ) {
                    refresh++
                }
            }
        if (day != null || loading)
            PrayerTable(
                day,
                if (selected == today) currentPrayer(day, calendar, p, now) else null,
                day?.let { precautionWindows(it, p) }.orEmpty(),
                if (selected == today) active else null,
                s.twelveHour,
            )
        Links(p, onRamadan)
        calendar?.let { Source(it, p) }
        Spacer(Modifier.height(12.dp))
    }
}

private fun currentPrayer(day: PrayerDay?, calendar: CalendarData?, p: Place, now: Instant) =
    if (day == null || calendar == null) null else currentPrayer(day, calendar.days, p, now)

fun CalendarData.fetchedLabel(p: Place): String =
    fetched.atZone(ZoneId.of(p.timezone)).format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))

@Composable
private fun NextPrayer(
    next: PrayerEvent?,
    placeholder: String,
    active: TimeWindow?,
    now: Instant,
    p: Place,
    twelveHour: Boolean,
) {
    val zone = ZoneId.of(p.timezone)
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp).semantics(
                mergeDescendants = true
            ) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text(next?.name ?: placeholder, style = MaterialTheme.typography.titleLarge)
                Text(
                    formatTime(next?.at?.atZone(zone)?.toLocalTime(), twelveHour),
                    fontSize = 46.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.Light,
                    style = MaterialTheme.typography.displayMedium,
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (next != null) {
                    Text(
                        "in ${countdown(next.at, now)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                    )
                    Text(
                        if (next.date == now.atZone(zone).toLocalDate()) "today" else "tomorrow",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    "${formatTime(now.atZone(zone).toLocalTime(), twelveHour)} local",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (active != null)
            Text(
                "${active.label} active",
                Modifier.padding(horizontal = 22.dp),
                color = Color(0xFFFFCB77),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
    }
}

@Composable
private fun DayRow(
    date: LocalDate,
    hijri: String?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.Outlined.ChevronLeft, "Previous day", onPrevious)
        Column(
            Modifier.weight(1f).semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
            )
            SmallText(hijri ?: "—")
        }
        IconAction(Icons.Outlined.ChevronRight, "Next day", onNext)
        IconAction(Icons.Outlined.Refresh, "Refresh calendar", onRefresh)
    }
}

/** The day's six times. Without a [day] the rows keep their place while times load. */
@Composable
private fun PrayerTable(
    day: PrayerDay?,
    current: String?,
    windows: List<TimeWindow>,
    active: TimeWindow?,
    twelveHour: Boolean,
) {
    val rows = remember { List(displayNames.size) { mutableStateOf(Rect.Zero) } }
    // The highlight slides from one prayer to the next. Everything animated is read while drawing.
    val index = displayNames.indexOf(current)
    val position = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
    val shown = animateFloatAsState(if (index < 0) 0f else 1f, label = "highlight")
    val motion = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(index) {
        if (index >= 0) {
            if (shown.value == 0f) position.snapTo(index.toFloat())
            else position.animateTo(index.toFloat(), motion)
        }
    }
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = .14f)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).drawBehind {
            if (shown.value == 0f) return@drawBehind
            val from = position.value.toInt()
            val area =
                lerp(
                    rows[from].value,
                    rows[(from + 1).coerceAtMost(rows.lastIndex)].value,
                    position.value - from,
                )
            drawRoundRect(
                highlight,
                area.topLeft,
                area.size,
                CornerRadius(15.dp.toPx()),
                alpha = shown.value,
            )
        }
    ) {
        displayNames.forEachIndexed { i, name ->
            val window = windows.firstOrNull {
                it.label ==
                    when (name) {
                        "Sunrise" -> "Sunrise precaution"
                        "Dhuhr" -> "Before Dhuhr precaution"
                        "Maghrib" -> "Before sunset precaution"
                        else -> null
                    }
            }
            val strip: @Composable () -> Unit = {
                if (window != null && day != null)
                    ForbiddenTimeRow(window, day.timezone, twelveHour, window == active)
            }
            if (name != "Sunrise") strip()
            PrayerRow(
                name,
                day?.let { formatTime(it.times[name], twelveHour) },
                name == current,
                Modifier.onPlaced { rows[i].value = it.boundsInParent() },
            )
            if (name == "Sunrise") strip()
        }
    }
}

@Composable
private fun PrayerRow(name: String, time: String?, current: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val weight = if (current) FontWeight.Bold else FontWeight.Normal
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                if (current) stateDescription = "Latest prayer"
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (current) colors.primary else colors.onBackground
        ) {
            Icon(
                when (name) {
                    "Fajr",
                    "Sunrise",
                    "Maghrib" -> Icons.Outlined.WbTwilight
                    "Isha" -> Icons.Outlined.NightsStay
                    else -> Icons.Outlined.WbSunny
                },
                null,
                Modifier.size(22.dp),
                tint = if (current) colors.primary else colors.secondary,
            )
            Text(name, fontWeight = weight)
            Box(Modifier.weight(1f)) {
                if (current) SmallText("Latest prayer")
                else if (name == "Sunrise") SmallText("Informational")
            }
            if (time == null)
                Box(
                    Modifier.size(64.dp, 13.dp)
                        .background(colors.surfaceVariant, RoundedCornerShape(7.dp))
                )
            else
                AnimatedContent(
                    time,
                    transitionSpec = {
                        slideInVertically { it / 2 } + fadeIn() togetherWith
                            slideOutVertically { -it / 2 } + fadeOut() using
                            SizeTransform(clip = false)
                    },
                    label = "time",
                ) {
                    Text(it, fontWeight = weight)
                }
        }
    }
}

@Composable
private fun Links(p: Place, onRamadan: () -> Unit) {
    var explain by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onRamadan) {
            Icon(Icons.Outlined.CalendarMonth, null)
            Spacer(Modifier.width(8.dp))
            Text("Ramadan timetable")
        }
        Spacer(Modifier.weight(1f))
        IconAction(Icons.Outlined.Info, "About forbidden-time precautions") { explain = !explain }
    }
    AnimatedVisibility(explain) {
        Box(Modifier.padding(start = 26.dp, end = 26.dp, bottom = 10.dp)) {
            SmallText(
                "Editable precaution windows: ${p.sunriseMinutes} min after sunrise, ${p.noonMinutes} min before Dhuhr (noon proxy), ${p.sunsetMinutes} min before sunset. These are estimates, not exact religious boundaries. Adjust in Places → Edit."
            )
        }
    }
}

@Composable
private fun Source(calendar: CalendarData, p: Place) {
    Column(Modifier.padding(horizontal = 26.dp)) {
        SmallText("${calendar.source}, fetched ${calendar.fetchedLabel(p)}. ${p.timezone}.")
        SmallText(
            if (p.provider == Provider.ALADHAN)
                "${methodName(p.method)}, ${if (p.school == 0) "Standard" else "Hanafi"} Asr. Calculated times."
            else "Provider fixed times. Calculated Hijri dates."
        )
    }
}
