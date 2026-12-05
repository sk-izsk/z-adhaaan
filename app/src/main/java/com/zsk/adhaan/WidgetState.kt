package com.zsk.adhaan

import android.content.*
import android.os.Build
import androidx.datastore.preferences.core.*
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.*
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val migrationMutex = Mutex()

fun widgetPreferences(context: Context, id: Int) =
    context.getSharedPreferences("widget-$id", Context.MODE_PRIVATE)

suspend fun readWidgetOptions(context: Context, id: Int): WidgetOptions = migrationMutex.withLock {
    val prefs = widgetPreferences(context, id)
    if (!prefs.getBoolean("native-migrated", false)) {
        // Preserve selections saved by older Glance builds; normal rendering never uses Glance.
        val old =
            withTimeoutOrNull(1000) {
                try {
                    getAppWidgetState(
                        context,
                        PreferencesGlanceStateDefinition,
                        GlanceAppWidgetManager(context).getGlanceIdBy(id),
                    )
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    null
                }
            }
        if (old != null)
            prefs
                .edit()
                .apply {
                    old[stringPreferencesKey("place")]?.let { putString("place", it) }
                    old[stringPreferencesKey("mode")]?.let { putString("mode", it) }
                    old[intPreferencesKey("year")]?.let { putInt("year", it) }
                    old[stringPreferencesKey("theme")]?.let { putString("theme", it) }
                    putBoolean("native-migrated", true)
                }
                .commit()
    }
    WidgetOptions(
        prefs.getString("place", null),
        prefs.getString("mode", "prayer") ?: "prayer",
        prefs.getInt("year", 0),
        prefs.getString("theme", "app") ?: "app",
        prefs.getBoolean("background", true),
    )
}

suspend fun saveWidgetOptions(context: Context, id: Int, options: WidgetOptions) {
    withContext(Dispatchers.IO) {
        widgetPreferences(context, id)
            .edit()
            .putString("place", options.placeId)
            .putString("mode", options.mode)
            .putInt("year", options.year)
            .putString("theme", options.theme)
            .putBoolean("background", options.background)
            .putBoolean("native-migrated", true)
            .putString("native-request", UUID.randomUUID().toString())
            .putLong("native-started", 0)
            .remove("native-error")
            .commit()
    }
    NativeWidgets.render(context, id)
}

suspend fun enqueueWidgetRefresh(context: Context, id: Int, force: Boolean = false) {
    val prefs = widgetPreferences(context, id)
    if (
        !force &&
            refreshRequestActive(prefs.getLong("native-started", 0), System.currentTimeMillis())
    )
        return
    val token = UUID.randomUUID().toString()
    prefs
        .edit()
        .putString("native-request", token)
        .putLong("native-started", System.currentTimeMillis())
        .remove("native-error")
        .apply()
    val builder =
        OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setInputData(workDataOf("widget" to id, "request" to token, "force" to force))
    if (Build.VERSION.SDK_INT >= 31)
        builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
    WorkManager.getInstance(context)
        .enqueueUniqueWork("widget-data-$id", ExistingWorkPolicy.REPLACE, builder.build())
}

class WidgetRefreshWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val id = inputData.getInt("widget", -1)
        val token = inputData.getString("request") ?: return Result.failure()
        val prefs = widgetPreferences(context, id)
        if (prefs.getString("native-request", null) != token || !NativeWidgets.exists(context, id))
            return Result.success()
        var error: String? = null
        try {
            withTimeout(40000) {
                val options = readWidgetOptions(context, id)
                val graph = AppGraph.get(context)
                val p =
                    graph.store.current().places.find { it.id == options.placeId }
                        ?: return@withTimeout
                val today = Instant.now().atZone(ZoneId.of(p.timezone)).toLocalDate()
                val daily = graph.repository.around(p, today, inputData.getBoolean("force", false))
                if (daily.stale) error = "Saved prayer times · tap refresh"
                if (prefs.getString("native-request", null) == token)
                    NativeWidgets.render(context, id, false)
                // The compact fasting widget never downloads an annual Ramadan calendar.
                if (
                    !NativeWidgets.isCompact(context, id) &&
                        options.mode != "prayer" &&
                        prefs.getString("native-request", null) == token
                ) {
                    val ramadan =
                        graph.repository.ramadanAdjusted(
                            p,
                            options.resolvedYear(p, Instant.now()),
                            inputData.getBoolean("force", false),
                        )
                    if (ramadan.stale) error = "Saved Ramadan times · tap refresh"
                }
            }
        } catch (e: TimeoutCancellationException) {
            error = "Refresh timed out · tap refresh"
        } catch (e: CancellationException) {
            error = "Refresh interrupted · tap refresh"
            throw e
        } catch (e: Exception) {
            error = "Refresh unavailable · tap refresh"
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (prefs.getString("native-request", null) == token) {
                    prefs.edit().putLong("native-started", 0).apply()
                    if (error == null) prefs.edit().remove("native-error").apply()
                    else prefs.edit().putString("native-error", error).apply()
                    NativeWidgets.render(context, id, false)
                }
            }
        }
        if (inputData.getBoolean("force", false)) enqueueRefresh(context)
        return Result.success()
    }
}

suspend fun updateWidgetSnapshots(context: Context) {
    for (id in NativeWidgets.ids(context)) NativeWidgets.render(context, id)
}

fun requestWidgetRender(context: Context) {
    val manager = android.appwidget.AppWidgetManager.getInstance(context)
    for (provider in NativeWidgets.providers) {
        val component = android.content.ComponentName(context, provider)
        val ids = manager.getAppWidgetIds(component)
        if (ids.isNotEmpty())
            context.sendBroadcast(
                android.content
                    .Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setComponent(component)
                    .addFlags(android.content.Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
    }
}
