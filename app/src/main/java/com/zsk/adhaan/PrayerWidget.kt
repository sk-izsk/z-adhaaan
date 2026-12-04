package com.zsk.adhaan

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.*
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import java.time.*
import java.time.format.DateTimeFormatter

private val actionKey = ActionParameters.Key<String>("action")

class PrayerWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val graph = AppGraph.get(context)
        val initialSettings = graph.store.current()
        // Network requests are never part of the render path.
        provideContent {
            val state = currentState<Preferences>()
            val settings by graph.store.flow.collectAsState(initialSettings)
            val options = widgetOptions(context, widgetId, state)
            val place = settings.places.find { it.id == options.placeId }
            val now = Instant.now()
            val identity = place?.let { options.dataIdentity(it, now) } ?: "unconfigured"
            val version = state[WidgetKeys.version] ?: 0L
            val refreshing = state[WidgetKeys.refreshing] ?: false
            val requested = remember(identity) { mutableSetOf<String>() }
            val loaded by
                produceState(WidgetSnapshot(identity, loading = true), identity, version) {
                    if (place == null) {
                        value = WidgetSnapshot(identity)
                        return@produceState
                    }
                    val today = now.atZone(ZoneId.of(place.timezone)).toLocalDate()
                    val daily = graph.repository.cachedAround(place, today)
                    val ramadan =
                        if (options.mode != "prayer")
                            graph.repository.cachedRamadanAdjusted(
                                place,
                                options.resolvedYear(place, now),
                            )
                        else null
                    value = WidgetSnapshot(identity, daily, ramadan)
                    val missingOrOld =
                        daily == null ||
                            daily.stale ||
                            (options.mode != "prayer" && (ramadan == null || ramadan.stale))
                    val first = requested.add(identity)
                    if (first && missingOrOld && !refreshing) enqueueWidgetRefresh(context, id)
                }
            val data = visibleWidgetSnapshot(loaded, identity)
            val palette = widgetPalette(options.effectiveAppearance(settings.appearance))
            WidgetContent(
                context,
                widgetId,
                options,
                place,
                settings,
                data,
                refreshing,
                state[WidgetKeys.error],
                now,
                palette,
            )
            LaunchedEffect(identity, version, data.daily) {
                if (place != null) {
                    val today = now.atZone(ZoneId.of(place.timezone)).toLocalDate()
                    val times =
                        data.daily
                            ?.days
                            .orEmpty()
                            .flatMap { d ->
                                displayNames.mapNotNull { d.instant(it) } +
                                    precautionWindows(d, place).flatMap { listOf(it.start, it.end) }
                            }
                            .filter { it > now }
                    scheduleWidgetBoundary(
                        context,
                        widgetId,
                        (times +
                                today
                                    .plusDays(1)
                                    .atStartOfDay(ZoneId.of(place.timezone))
                                    .toInstant())
                            .min(),
                    )
                }
            }
        }
    }
}

data class WidgetPalette(
    val background: ColorProvider,
    val surface: ColorProvider,
    val text: ColorProvider,
    val muted: ColorProvider,
    val accent: ColorProvider,
    val highlight: ColorProvider,
)

fun widgetPalette(appearance: Appearance): WidgetPalette {
    fun color(light: Long, dark: Long): ColorProvider =
        when (appearance) {
            Appearance.SYSTEM -> DayNightColorProvider(Color(light), Color(dark))
            Appearance.LIGHT -> ColorProvider(Color(light))
            else -> ColorProvider(Color(dark))
        }
    return WidgetPalette(
        if (appearance == Appearance.AMOLED) ColorProvider(Color.Black)
        else color(0xFFF3F9F6, 0xFF0D2026),
        color(0xFFE8F2EC, 0xFF183038),
        color(0xFF152E29, 0xFFF2F8F4),
        color(0xFF46645A, 0xFFB5CCC5),
        color(0xFF006B50, 0xFF70E2C3),
        color(0xFFD5EFE3, 0xFF163E34),
    )
}

@Composable
private fun WidgetContent(
    context: Context,
    widgetId: Int,
    options: WidgetOptions,
    p: Place?,
    s: Settings,
    data: WidgetSnapshot,
    refreshing: Boolean,
    error: String?,
    now: Instant,
    colors: WidgetPalette,
) {
    val size = LocalSize.current
    val prayerRowHeight = ((size.height.value - 124f) / 6f).coerceIn(36f, 56f).dp
    Column(
        GlanceModifier.fillMaxSize()
            .background(colors.background)
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .padding(12.dp)
    ) {
        if (p == null) {
            Text(
                "Z Adhaan",
                style =
                    TextStyle(color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(GlanceModifier.height(12.dp))
            Text(
                "Choose a place for your timetable",
                style = TextStyle(color = colors.muted, fontSize = 16.sp),
            )
            Button(
                "Set up widget",
                actionStartActivity(configIntent(context, widgetId)),
                modifier = GlanceModifier.padding(top = 12.dp),
            )
        } else {
            val year = options.resolvedYear(p, now)
            val today = now.atZone(ZoneId.of(p.timezone)).toLocalDate()
            val day = data.daily?.days?.find { it.date == today }
            val next = data.daily?.let { nextPrayer(it.days, now) }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    p.name.substringBefore(","),
                    GlanceModifier.defaultWeight()
                        .clickable(
                            actionStartActivity(openIntent(context, p.id, options.mode, year))
                        ),
                    maxLines = 1,
                    style =
                        TextStyle(
                            color = colors.text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                )
                WidgetIcon(
                    R.drawable.ic_widget_refresh,
                    "Refresh timetable",
                    colors.muted,
                    actionRunCallback<WidgetAction>(actionParametersOf(actionKey to "refresh")),
                )
                WidgetIcon(
                    R.drawable.ic_widget_settings,
                    "Widget settings",
                    colors.muted,
                    actionStartActivity(configIntent(context, widgetId)),
                )
            }
            // A single context line replaces the oversized next-prayer card.
            if (options.mode == "ramadan")
                Text(
                    "Ramadan $year",
                    GlanceModifier.padding(bottom = 8.dp),
                    style = TextStyle(color = colors.muted, fontSize = 15.sp),
                )
            else if (next != null)
                Text(
                    "Next ${next.name} · ${formatTime(next.at.atZone(ZoneId.of(p.timezone)).toLocalTime(),s.twelveHour)}",
                    GlanceModifier.padding(bottom = 8.dp),
                    maxLines = 2,
                    style = TextStyle(color = colors.accent, fontSize = 15.sp),
                )
            if (options.mode == "ramadan") {
                RamadanWidgetHeadings(p, colors)
                WidgetDivider(colors)
            }
            val latest = data.daily?.let { latestPrayer(it.days, now) }
            val restricted =
                day?.let { precautionWindows(it, p).any { w -> w.contains(now) } } ?: false
            LazyColumn(GlanceModifier.defaultWeight().fillMaxWidth()) {
                if (options.mode != "ramadan") {
                    if (day != null)
                        items(displayNames, itemId = { displayNames.indexOf(it).toLong() + 1 }) {
                            name ->
                            val active =
                                latest?.name == name &&
                                    latest.date == today &&
                                    !restricted &&
                                    !(name == "Fajr" &&
                                        now >= (day.instant("Sunrise") ?: Instant.MAX))
                            Column {
                                Row(
                                    GlanceModifier.fillMaxWidth()
                                        .height(prayerRowHeight)
                                        .background(
                                            if (active) colors.highlight else colors.background
                                        )
                                        .cornerRadius(8.dp)
                                        .padding(horizontal = 8.dp)
                                        .clickable(
                                            actionStartActivity(
                                                openIntent(
                                                    context,
                                                    p.id,
                                                    "prayer",
                                                    date = today.toString(),
                                                )
                                            )
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        name,
                                        GlanceModifier.defaultWeight(),
                                        style =
                                            TextStyle(
                                                color = if (active) colors.accent else colors.text,
                                                fontSize = 16.sp,
                                                fontWeight =
                                                    if (active) FontWeight.Bold
                                                    else FontWeight.Normal,
                                            ),
                                    )
                                    Text(
                                        formatTime(day.times[name], s.twelveHour),
                                        style =
                                            TextStyle(
                                                color = if (active) colors.accent else colors.text,
                                                fontSize = 18.sp,
                                                fontWeight =
                                                    if (active) FontWeight.Bold
                                                    else FontWeight.Normal,
                                            ),
                                    )
                                }
                                if (name != displayNames.last()) WidgetDivider(colors)
                            }
                        }
                    else
                        item(itemId = 10L) {
                            Text(
                                if (data.loading) "Loading saved prayer times…"
                                else if (refreshing) "Getting prayer times…"
                                else "No saved prayer times. Tap refresh.",
                                GlanceModifier.padding(vertical = 12.dp),
                                style = TextStyle(color = colors.muted, fontSize = 16.sp),
                            )
                        }
                }
                if (options.mode != "prayer") {
                    if (options.mode == "combined")
                        item(itemId = 20L) {
                            Column(GlanceModifier.padding(top = 14.dp)) {
                                Text(
                                    "Ramadan $year",
                                    GlanceModifier.padding(bottom = 6.dp),
                                    style = TextStyle(color = colors.muted, fontSize = 15.sp),
                                )
                                RamadanWidgetHeadings(p, colors)
                                WidgetDivider(colors)
                            }
                        }
                    val days = data.ramadan?.days.orEmpty()
                    if (days.isEmpty())
                        item(itemId = 21L) {
                            Text(
                                if (data.loading || refreshing) "Getting Ramadan timetable…"
                                else "No saved Ramadan table. Tap refresh.",
                                GlanceModifier.padding(vertical = 12.dp),
                                style = TextStyle(color = colors.muted, fontSize = 16.sp),
                            )
                        }
                    items(days, itemId = { it.date.toEpochDay() + 1000000 }) { d ->
                        val current = d.date == today
                        Column {
                            Row(
                                GlanceModifier.fillMaxWidth()
                                    .background(
                                        if (current) colors.highlight else colors.background
                                    )
                                    .cornerRadius(8.dp)
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .clickable(
                                        actionStartActivity(
                                            openIntent(
                                                context,
                                                p.id,
                                                "ramadan",
                                                year,
                                                d.date.toString(),
                                            )
                                        )
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${d.hijriDay.toString().padStart(2,'0')} · ${d.date.format(DateTimeFormatter.ofPattern("d MMM"))}${if(current) "\nToday" else ""}",
                                    GlanceModifier.defaultWeight(),
                                    maxLines = 3,
                                    style =
                                        TextStyle(
                                            color = if (current) colors.accent else colors.muted,
                                            fontSize = 15.sp,
                                            fontWeight =
                                                if (current) FontWeight.Bold else FontWeight.Normal,
                                        ),
                                )
                                Text(
                                    formatTime(
                                        d.times[if (p.sehriUsesImsak) "Imsak" else "Fajr"],
                                        s.twelveHour,
                                    ),
                                    GlanceModifier.defaultWeight(),
                                    maxLines = 2,
                                    style =
                                        TextStyle(
                                            color = if (current) colors.accent else colors.text,
                                            fontSize = if (size.width >= 280.dp) 18.sp else 16.sp,
                                            textAlign = TextAlign.End,
                                            fontWeight =
                                                if (current) FontWeight.Bold else FontWeight.Normal,
                                        ),
                                )
                                Text(
                                    formatTime(d.times["Maghrib"], s.twelveHour),
                                    GlanceModifier.defaultWeight(),
                                    maxLines = 2,
                                    style =
                                        TextStyle(
                                            color = if (current) colors.accent else colors.text,
                                            fontSize = if (size.width >= 280.dp) 18.sp else 16.sp,
                                            textAlign = TextAlign.End,
                                            fontWeight =
                                                if (current) FontWeight.Bold else FontWeight.Normal,
                                        ),
                                )
                            }
                            if (d != days.lastOrNull()) WidgetDivider(colors)
                        }
                    }
                }
            }
            if (
                size.height >= 260.dp &&
                    (error != null ||
                        refreshing ||
                        data.daily?.stale == true ||
                        data.ramadan?.stale == true)
            )
                Text(
                    when {
                        refreshing -> "Refreshing…"
                        error != null -> error
                        else -> "Saved timetable · tap refresh"
                    },
                    maxLines = 2,
                    style = TextStyle(color = colors.muted, fontSize = 14.sp),
                    modifier = GlanceModifier.padding(top = 4.dp),
                )
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (refreshing) "Updating…"
                    else if (
                        error != null || data.daily?.stale == true || data.ramadan?.stale == true
                    )
                        "Saved times"
                    else
                        when (options.mode) {
                            "ramadan" -> "Ramadan"
                            "combined" -> "Both tables"
                            else -> "Prayers"
                        },
                    GlanceModifier.defaultWeight()
                        .padding(vertical = 10.dp)
                        .clickable(
                            actionRunCallback<WidgetAction>(actionParametersOf(actionKey to "mode"))
                        ),
                    style = TextStyle(color = colors.muted, fontSize = 14.sp),
                )
                if (size.width >= 220.dp)
                    WidgetIcon(
                        R.drawable.ic_widget_previous,
                        "Previous place",
                        colors.muted,
                        actionRunCallback<WidgetAction>(
                            actionParametersOf(actionKey to "previous")
                        ),
                    )
                WidgetIcon(
                    R.drawable.ic_widget_next,
                    "Next place",
                    colors.muted,
                    actionRunCallback<WidgetAction>(actionParametersOf(actionKey to "next")),
                )
            }
        }
    }
}

@Composable
private fun RamadanWidgetHeadings(place: Place, colors: WidgetPalette) {
    Row(GlanceModifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
        Text(
            "Day / Date",
            GlanceModifier.defaultWeight(),
            maxLines = 2,
            style = TextStyle(color = colors.muted, fontSize = 14.sp),
        )
        Text(
            if (place.sehriUsesImsak) "Sehri · Imsak" else "Sehri · Fajr",
            GlanceModifier.defaultWeight(),
            maxLines = 2,
            style = TextStyle(color = colors.muted, fontSize = 14.sp, textAlign = TextAlign.End),
        )
        Text(
            "Iftar",
            GlanceModifier.defaultWeight(),
            style = TextStyle(color = colors.muted, fontSize = 14.sp, textAlign = TextAlign.End),
        )
    }
}

@Composable
private fun WidgetDivider(colors: WidgetPalette) {
    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(colors.surface)) {}
}

@Composable
private fun WidgetIcon(icon: Int, label: String, color: ColorProvider, action: Action) {
    Box(GlanceModifier.size(40.dp).clickable(action), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(icon),
            label,
            GlanceModifier.size(22.dp),
            colorFilter = ColorFilter.tint(color),
        )
    }
}

fun configIntent(context: Context, id: Int) =
    Intent(context, WidgetConfigActivity::class.java)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .setData(Uri.parse("zadhaan://widget/$id"))

fun openIntent(
    context: Context,
    place: String,
    mode: String,
    year: Int? = null,
    date: String? = null,
) =
    Intent(context, MainActivity::class.java)
        .putExtra("place", place)
        .putExtra("screen", if (mode == "ramadan") "ramadan" else "today")
        .putExtra("year", year ?: 0)
        .putExtra("date", date)
        .setData(Uri.parse("zadhaan://open/$place/$mode/${year ?: 0}/${date ?: "today"}"))

class WidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
        var options = widgetOptions(context, widgetId, state)
        val places = AppGraph.get(context).store.current().places
        when (parameters[actionKey]) {
            "mode" -> options = options.nextMode()
            "previous",
            "next" ->
                if (places.isNotEmpty()) {
                    val index = places.indexOfFirst { it.id == options.placeId }.coerceAtLeast(0)
                    val direction = if (parameters[actionKey] == "previous") -1 else 1
                    options =
                        options.copy(
                            placeId = places[(index + direction + places.size) % places.size].id
                        )
                }
            "refresh" -> {
                enqueueWidgetRefresh(context, glanceId, true)
                return
            }
        }
        saveWidgetOptions(context, glanceId, options)
    }
}

class PrayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PrayerWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        installRefreshWork(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { id ->
            androidx.work.WorkManager.getInstance(context).cancelUniqueWork("widget-data-$id")
            context.getSharedPreferences("widget-$id", Context.MODE_PRIVATE).edit().clear().apply()
            context
                .getSharedPreferences("widget-boundaries", Context.MODE_PRIVATE)
                .edit()
                .remove(id.toString())
                .apply()
        }
    }
}

object WidgetUpdates {
    suspend fun update(context: Context) {
        updateWidgetSnapshots(context)
    }
}

fun scheduleWidgetBoundary(context: Context, id: Int, next: Instant) {
    val prefs = context.getSharedPreferences("widget-boundaries", Context.MODE_PRIVATE)
    prefs.edit().putLong(id.toString(), next.toEpochMilli()).apply()
    val at =
        prefs.all.values
            .filterIsInstance<Long>()
            .filter { it > System.currentTimeMillis() }
            .minOrNull() ?: return
    val pending =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetBoundaryReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    val manager = context.getSystemService(AlarmManager::class.java)
    if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms())
        manager.setExact(AlarmManager.RTC, at, pending)
    else manager.set(AlarmManager.RTC, at, pending)
}

class WidgetBoundaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        enqueueRefresh(context)
    }
}
