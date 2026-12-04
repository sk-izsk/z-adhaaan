package com.zsk.adhaan

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.glance.GlanceId
import androidx.glance.appwidget.*
import androidx.glance.appwidget.state.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.*
import java.time.*
import java.util.UUID
import kotlinx.coroutines.CancellationException

object WidgetKeys {
    val place = stringPreferencesKey("place")
    val mode = stringPreferencesKey("mode")
    val year = intPreferencesKey("year")
    val theme = stringPreferencesKey("theme")
    val version = longPreferencesKey("version")
    val refreshing = booleanPreferencesKey("refreshing")
    val request = stringPreferencesKey("request")
    val error = stringPreferencesKey("error")
}

fun widgetOptions(context: Context, id: Int, state: Preferences): WidgetOptions {
    val legacy = context.getSharedPreferences("widget-$id", Context.MODE_PRIVATE)
    return WidgetOptions(
        state[WidgetKeys.place] ?: legacy.getString("place", null),
        state[WidgetKeys.mode] ?: legacy.getString("mode", "prayer") ?: "prayer",
        state[WidgetKeys.year] ?: legacy.getInt("year", 0),
        state[WidgetKeys.theme] ?: "app",
    )
}

suspend fun saveWidgetOptions(context: Context, id: GlanceId, options: WidgetOptions) {
    val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
    updateAppWidgetState(context, id) { state ->
        val previous = widgetOptions(context, widgetId, state)
        val changedData = previous.copy(theme = options.theme) != options
        options.placeId?.let { state[WidgetKeys.place] = it }
        state[WidgetKeys.mode] = options.mode
        state[WidgetKeys.year] = options.year
        state[WidgetKeys.theme] = options.theme
        if (changedData) {
            state.remove(WidgetKeys.error)
            // Data changes invalidate old work; appearance changes preserve in-flight fetches.
            state[WidgetKeys.request] = UUID.randomUUID().toString()
            state[WidgetKeys.refreshing] = false
        }
        state[WidgetKeys.version] = (state[WidgetKeys.version] ?: 0L) + 1L
    }
    PrayerWidget().update(context, id)
}

suspend fun enqueueWidgetRefresh(context: Context, id: GlanceId, force: Boolean = false) {
    val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
    val token = UUID.randomUUID().toString()
    updateAppWidgetState(context, id) {
        it[WidgetKeys.request] = token
        it[WidgetKeys.refreshing] = true
        it.remove(WidgetKeys.error)
    }
    WorkManager.getInstance(context)
        .enqueueUniqueWork(
            "widget-data-$widgetId",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInputData(
                    workDataOf("widget" to widgetId, "request" to token, "force" to force)
                )
                .build(),
        )
    PrayerWidget().update(context, id)
}

class WidgetRefreshWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val widgetId = inputData.getInt("widget", -1)
        val token = inputData.getString("request") ?: return Result.failure()
        val id =
            try {
                GlanceAppWidgetManager(context).getGlanceIdBy(widgetId)
            } catch (e: IllegalArgumentException) {
                return Result.success()
            }
        suspend fun current() = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        if (current()[WidgetKeys.request] != token) return Result.success()
        val options = widgetOptions(context, widgetId, current())
        val graph = AppGraph.get(context)
        val p = graph.store.current().places.find { it.id == options.placeId }
        var error: String? = null
        suspend fun publish(done: Boolean) {
            var changed = false
            updateAppWidgetState(context, id) { state ->
                if (state[WidgetKeys.request] == token) {
                    state[WidgetKeys.version] = (state[WidgetKeys.version] ?: 0L) + 1L
                    state[WidgetKeys.refreshing] = !done
                    if (error != null) state[WidgetKeys.error] = error!!
                    else state.remove(WidgetKeys.error)
                    changed = true
                }
            }
            if (changed) PrayerWidget().update(context, id)
        }
        if (p == null) {
            error = "Choose a saved place"
            publish(true)
            return Result.success()
        }
        val now = Instant.now()
        val today = now.atZone(ZoneId.of(p.timezone)).toLocalDate()
        val failures = mutableListOf<String>()
        try {
            val daily = graph.repository.around(p, today, inputData.getBoolean("force", false))
            if (daily.stale) failures.add("Showing saved prayer times")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failures.add("Prayer refresh unavailable")
        }
        error = failures.firstOrNull()
        publish(false)
        if (options.mode != "prayer" && current()[WidgetKeys.request] == token)
            try {
                val ramadan =
                    graph.repository.ramadanAdjusted(
                        p,
                        options.resolvedYear(p, now),
                        inputData.getBoolean("force", false),
                    )
                if (ramadan.stale) failures.add("Showing saved Ramadan times")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failures.add("Ramadan refresh unavailable")
            }
        error = failures.joinToString(" · ").takeIf { it.isNotEmpty() }
        publish(true)
        // Notification scheduling runs separately and cannot block widget rendering.
        if (inputData.getBoolean("force", false)) enqueueRefresh(context)
        return Result.success()
    }
}

suspend fun updateWidgetSnapshots(context: Context) {
    val manager = GlanceAppWidgetManager(context)
    for (id in manager.getGlanceIds(PrayerWidget::class.java)) {
        updateAppWidgetState(context, id) {
            it[WidgetKeys.version] = (it[WidgetKeys.version] ?: 0L) + 1L
        }
        PrayerWidget().update(context, id)
    }
}

fun requestWidgetRender(context: Context) {
    val manager = android.appwidget.AppWidgetManager.getInstance(context)
    val component = android.content.ComponentName(context, PrayerWidgetReceiver::class.java)
    val ids = manager.getAppWidgetIds(component)
    if (ids.isNotEmpty())
        context.sendBroadcast(
            android.content
                .Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .setComponent(component)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        )
}
