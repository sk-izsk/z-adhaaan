package com.zsk.adhaan

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.work.WorkManager
import java.time.Instant
import kotlinx.coroutines.*

open class NativeWidgetProvider : AppWidgetProvider() {
    private fun update(context: Context, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8000) {
                    coroutineScope {
                        ids.map { id ->
                                async { NativeWidgets.render(context.applicationContext, id) }
                            }
                            .awaitAll()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle,
    ) {
        update(context, intArrayOf(id))
    }

    override fun onEnabled(context: Context) {
        installRefreshWork(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { id ->
            WorkManager.getInstance(context).cancelUniqueWork("widget-data-$id")
            widgetPreferences(context, id).edit().clear().apply()
            context
                .getSharedPreferences("widget-boundaries", Context.MODE_PRIVATE)
                .edit()
                .remove(id.toString())
                .apply()
        }
    }
}

class PrayerWidgetReceiver : NativeWidgetProvider()

class CompactWidgetReceiver : NativeWidgetProvider()

class SquareWidgetReceiver : NativeWidgetProvider()

class WideWidgetReceiver : NativeWidgetProvider()

class LargeWidgetReceiver : NativeWidgetProvider()

class TallWidgetReceiver : NativeWidgetProvider()

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("widget", -1)
        if (!NativeWidgets.exists(context, id)) return
        val action = intent.getStringExtra("action") ?: return
        if (action == "refresh")
            Toast.makeText(context, "Refreshing times in background", Toast.LENGTH_SHORT).show()
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8000) {
                    var options = readWidgetOptions(context, id)
                    when (action) {
                        "refresh" -> {
                            enqueueWidgetRefresh(context, id, true)
                            NativeWidgets.render(context, id, false)
                            return@withTimeoutOrNull
                        }
                        "mode" ->
                            options =
                                if (NativeWidgets.isCompact(context, id))
                                    options.copy(
                                        mode = if (options.mode == "prayer") "ramadan" else "prayer"
                                    )
                                else options.nextMode()
                        "previous",
                        "next" -> {
                            val places = AppGraph.get(context).store.current().places
                            if (places.isNotEmpty()) {
                                val index =
                                    places
                                        .indexOfFirst { it.id == options.placeId }
                                        .coerceAtLeast(0)
                                val offset = if (action == "previous") -1 else 1
                                options =
                                    options.copy(
                                        placeId =
                                            places[(index + offset + places.size) % places.size].id
                                    )
                            }
                        }
                        else -> return@withTimeoutOrNull
                    }
                    saveWidgetOptions(context, id, options)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class WidgetTableService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Factory(
            applicationContext,
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1),
            intent.getIntExtra("width", 250),
            intent.getIntExtra("height", 300),
        )

    private class Factory(val context: Context, val id: Int, val width: Int, val height: Int) :
        RemoteViewsFactory {
        var snapshot: NativeWidgetSnapshot? = null
        var rows: List<WidgetTableRow> = emptyList()

        override fun onCreate() {
            onDataSetChanged()
        }

        override fun onDataSetChanged() {
            runBlocking(Dispatchers.IO) {
                snapshot =
                    try {
                        withTimeoutOrNull(2000) { NativeWidgets.cached(context, id) }
                    } catch (e: Exception) {
                        null
                    }
                rows = snapshot?.let { nativeWidgetRows(it) } ?: emptyList()
            }
        }

        override fun onDestroy() {
            snapshot = null
            rows = emptyList()
        }

        override fun getCount() = rows.size

        override fun getViewAt(position: Int): RemoteViews? {
            val s = snapshot ?: return null
            val row = rows.getOrNull(position) ?: return null
            return NativeWidgetRenderer.row(context, row, s, width, height)
        }

        override fun getLoadingView() =
            RemoteViews(context.packageName, com.zsk.adhaan.R.layout.widget_row).apply {
                setTextViewText(com.zsk.adhaan.R.id.row_label, "—")
                setViewVisibility(com.zsk.adhaan.R.id.row_middle, android.view.View.GONE)
                setViewVisibility(com.zsk.adhaan.R.id.row_value, android.view.View.GONE)
            }

        override fun getViewTypeCount() = 1

        override fun getItemId(position: Int) = rows.getOrNull(position)?.id ?: position.toLong()

        override fun hasStableIds() = true
    }
}

// Without exact-alarm access, a plain inexact alarm may run hours late; this caps the delay.
private const val BOUNDARY_WINDOW = 10 * 60_000L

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
    try {
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms())
            manager.setExact(AlarmManager.RTC, at, pending)
        else manager.setWindow(AlarmManager.RTC, at, BOUNDARY_WINDOW, pending)
    } catch (e: SecurityException) {
        manager.setWindow(AlarmManager.RTC, at, BOUNDARY_WINDOW, pending)
    }
}

class WidgetBoundaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        requestWidgetRender(context)
    }
}
