package com.zsk.adhaan

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.*
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import java.time.*
import kotlinx.coroutines.CancellationException

private val actionKey = ActionParameters.Key<String>("action")

class PrayerWidget : GlanceAppWidget() {
    override val sizeMode =
        SizeMode.Responsive(
            setOf(
                androidx.compose.ui.unit.DpSize(180.dp, 180.dp),
                androidx.compose.ui.unit.DpSize(300.dp, 240.dp),
                androidx.compose.ui.unit.DpSize(300.dp, 420.dp),
            )
        )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val prefs = context.getSharedPreferences("widget-$widgetId", Context.MODE_PRIVATE)
        val graph = AppGraph.get(context)
        val settings = graph.store.current()
        val place = settings.places.find { it.id == prefs.getString("place", null) }
        val mode = prefs.getString("mode", "prayer") ?: "prayer"
        val year = prefs.getInt("year", LocalDate.now().year)
        var daily: CalendarData? = null
        var ramadan: CalendarData? = null
        var error: String? = null
        val now = Instant.now()
        if (place != null)
            try {
                val today = now.atZone(ZoneId.of(place.timezone)).toLocalDate()
                daily = graph.repository.around(place, today)
                if (mode != "prayer") ramadan = graph.repository.ramadanAdjusted(place, year)
                val next = nextPrayer(daily.days, now)?.at
                val midnight = today.plusDays(1).atStartOfDay(ZoneId.of(place.timezone)).toInstant()
                val boundaries =
                    daily.days
                        .flatMap { d ->
                            displayNames.mapNotNull { n -> d.instant(n) } +
                                precautionWindows(d, place).flatMap { listOf(it.start, it.end) }
                        }
                        .filter { it > now }
                scheduleWidgetBoundary(
                    context,
                    widgetId,
                    (listOfNotNull(next, midnight) + boundaries).min(),
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = e.message
            }
        provideContent {
            val size = LocalSize.current
            val dark = prefs.getBoolean("dark", true)
            val background = if (dark) Color.Black else Color(0xF2F3FAF6)
            val foreground = if (dark) Color(0xFFF0F8F4) else Color(0xFF142A29)
            val accent = if (dark) Color(0xFF70E2C3) else Color(0xFF006B55)
            Column(
                GlanceModifier.fillMaxSize()
                    .background(background)
                    .appWidgetBackground()
                    .padding(12.dp)
                    .cornerRadius(24.dp)
            ) {
                if (place == null) {
                    Text(
                        "Z Adhaan",
                        style =
                            TextStyle(
                                color = ColorProvider(foreground),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                    )
                    Text(
                        "Tap to choose a saved place",
                        style = TextStyle(color = ColorProvider(foreground)),
                        modifier = GlanceModifier.padding(vertical = 12.dp),
                    )
                    Button("Configure", actionStartActivity(configIntent(context, widgetId)))
                } else {
                    Row(
                        GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            place.name,
                            modifier =
                                GlanceModifier.defaultWeight()
                                    .clickable(
                                        actionStartActivity(
                                            openIntent(context, place.id, mode, year)
                                        )
                                    ),
                            maxLines = 1,
                            style =
                                TextStyle(
                                    color = ColorProvider(foreground),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                        )
                        Text(
                            "‹",
                            modifier =
                                GlanceModifier.padding(10.dp)
                                    .clickable(
                                        actionRunCallback<WidgetAction>(
                                            actionParametersOf(actionKey to "previous")
                                        )
                                    ),
                            style = TextStyle(color = ColorProvider(accent), fontSize = 22.sp),
                        )
                        Text(
                            "›",
                            modifier =
                                GlanceModifier.padding(10.dp)
                                    .clickable(
                                        actionRunCallback<WidgetAction>(
                                            actionParametersOf(actionKey to "next")
                                        )
                                    ),
                            style = TextStyle(color = ColorProvider(accent), fontSize = 22.sp),
                        )
                    }
                    val today = now.atZone(ZoneId.of(place.timezone)).toLocalDate()
                    val day = daily?.days?.find { it.date == today }
                    val next = daily?.let { nextPrayer(it.days, now) }
                    Text(
                        next?.let {
                            "Next ${it.name} · ${formatTime(it.at.atZone(ZoneId.of(place.timezone)).toLocalTime(),settings.twelveHour)}"
                        } ?: "Prayer time unavailable",
                        style = TextStyle(color = ColorProvider(accent), fontSize = 13.sp),
                    )
                    Row(
                        GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (mode == "prayer") "Prayers"
                            else if (mode == "ramadan") "Ramadan $year" else "Prayers + Ramadan",
                            style = TextStyle(color = ColorProvider(foreground), fontSize = 12.sp),
                            modifier =
                                GlanceModifier.defaultWeight()
                                    .padding(vertical = 8.dp)
                                    .clickable(
                                        actionRunCallback<WidgetAction>(
                                            actionParametersOf(actionKey to "mode")
                                        )
                                    ),
                        )
                        Text(
                            "Refresh",
                            style = TextStyle(color = ColorProvider(accent), fontSize = 12.sp),
                            modifier =
                                GlanceModifier.padding(8.dp)
                                    .clickable(
                                        actionRunCallback<WidgetAction>(
                                            actionParametersOf(actionKey to "refresh")
                                        )
                                    ),
                        )
                        Text(
                            "Edit",
                            style = TextStyle(color = ColorProvider(accent), fontSize = 12.sp),
                            modifier =
                                GlanceModifier.padding(8.dp)
                                    .clickable(
                                        actionStartActivity(configIntent(context, widgetId))
                                    ),
                        )
                    }
                    val latest = daily?.let { latestPrayer(it.days, now) }
                    val restricted =
                        day?.let { precautionWindows(it, place).any { w -> w.contains(now) } }
                            ?: false
                    val rows =
                        buildList<WidgetRow> {
                            if (mode != "ramadan") {
                                if (day != null)
                                    displayNames.forEach { name ->
                                        add(
                                            WidgetRow(
                                                "p-$name",
                                                name,
                                                formatTime(day.times[name], settings.twelveHour),
                                                latest?.name == name &&
                                                    latest.date == today &&
                                                    !restricted &&
                                                    !(name == "Fajr" &&
                                                        now >=
                                                            (day.instant("Sunrise")
                                                                ?: Instant.MAX)),
                                            )
                                        )
                                    }
                                else add(WidgetRow("missing", "No cached timetable", "", false))
                            }
                            if (mode != "prayer") {
                                add(WidgetRow("heading", "Ramadan $year", "Sehri / Iftar", false))
                                ramadan?.days?.forEach { d ->
                                    val isToday = d.date == today
                                    add(
                                        WidgetRow(
                                            "r-${d.date}",
                                            "${if(isToday) "Today · " else ""}${d.hijriDay} · ${d.date.monthValue}/${d.date.dayOfMonth}",
                                            "${formatTime(d.times[if(place.sehriUsesImsak) "Imsak" else "Fajr"],settings.twelveHour)} / ${formatTime(d.times["Maghrib"],settings.twelveHour)}",
                                            isToday,
                                            d.date.toString(),
                                        )
                                    )
                                }
                            }
                        }
                    LazyColumn(GlanceModifier.defaultWeight().fillMaxWidth()) {
                        items(rows, itemId = { it.id.hashCode().toLong() }) { row ->
                            Row(
                                GlanceModifier.fillMaxWidth()
                                    .padding(vertical = 7.dp)
                                    .clickable(
                                        actionStartActivity(
                                            openIntent(
                                                context,
                                                place.id,
                                                if (row.id.startsWith("r-") || row.id == "heading")
                                                    "ramadan"
                                                else "prayer",
                                                year,
                                                row.date,
                                            )
                                        )
                                    )
                            ) {
                                Text(
                                    row.label,
                                    GlanceModifier.defaultWeight(),
                                    style =
                                        TextStyle(
                                            color =
                                                ColorProvider(
                                                    if (row.highlight) accent else foreground
                                                ),
                                            fontSize = if (size.width < 250.dp) 11.sp else 13.sp,
                                            fontWeight =
                                                if (row.highlight) FontWeight.Bold
                                                else FontWeight.Normal,
                                        ),
                                )
                                Text(
                                    row.value,
                                    style =
                                        TextStyle(
                                            color =
                                                ColorProvider(
                                                    if (row.highlight) accent else foreground
                                                ),
                                            fontSize = if (size.width < 250.dp) 11.sp else 13.sp,
                                        ),
                                )
                            }
                        }
                    }
                    val footer =
                        error
                            ?: if (daily?.stale == true || ramadan?.stale == true)
                                "Cached · refresh failed"
                            else "${place.provider.name.lowercase()} · ${place.timezone}"
                    Text(
                        footer,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(foreground), fontSize = 10.sp),
                        modifier = GlanceModifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

data class WidgetRow(
    val id: String,
    val label: String,
    val value: String,
    val highlight: Boolean,
    val date: String? = null,
)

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
        val id = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val prefs = context.getSharedPreferences("widget-$id", Context.MODE_PRIVATE)
        val graph = AppGraph.get(context)
        val places = graph.store.current().places
        when (parameters[actionKey]) {
            "previous",
            "next" ->
                if (places.isNotEmpty()) {
                    val index =
                        places
                            .indexOfFirst { it.id == prefs.getString("place", null) }
                            .coerceAtLeast(0)
                    val offset = if (parameters[actionKey] == "next") 1 else -1
                    prefs
                        .edit()
                        .putString("place", places[(index + offset + places.size) % places.size].id)
                        .apply()
                }
            "mode" -> {
                val modes = listOf("prayer", "ramadan", "combined")
                prefs
                    .edit()
                    .putString(
                        "mode",
                        modes[(modes.indexOf(prefs.getString("mode", "prayer")) + 1) % modes.size],
                    )
                    .apply()
            }
            "refresh" -> {
                val p = places.find { it.id == prefs.getString("place", null) }
                if (p != null)
                    runCatching {
                        graph.repository.around(p, LocalDate.now(ZoneId.of(p.timezone)), true)
                        if (prefs.getString("mode", "prayer") != "prayer")
                            graph.repository.ramadanAdjusted(
                                p,
                                prefs.getInt("year", LocalDate.now().year),
                                true,
                            )
                    }
            }
        }
        if (parameters[actionKey] == "refresh") enqueueRefresh(context)
        PrayerWidget().update(context, glanceId)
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
        PrayerWidget().updateAll(context)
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
