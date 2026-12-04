package com.zsk.adhaan

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

class ReminderScheduler(private val context: Context, private val graph: AppGraph) {
    companion object {
        private val mutex = Mutex()
    }

    private val manager = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences("schedules", Context.MODE_PRIVATE)

    fun exactAllowed() = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()

    private fun intent(key: String) =
        Intent(context, ReminderReceiver::class.java).setData(Uri.parse("zadhaan://reminder/$key"))

    suspend fun rebuild(freshCalendars: Boolean = false) = mutex.withLock {
        val s = graph.store.current()
        val now = Instant.now()
        val events = mutableListOf<ReminderEvent>()
        val failures = mutableListOf<String>()
        for (p in s.places.filter { it.reminders || it.sehriReminder || it.iftarReminder }) {
            try {
                val today = now.atZone(ZoneId.of(p.timezone)).toLocalDate()
                val data = graph.repository.around(p, today, freshCalendars)
                val extras =
                    if (YearMonth.from(today.plusDays(2)) != YearMonth.from(today))
                        graph.repository
                            .month(p, YearMonth.from(today.plusDays(2)), freshCalendars)
                            .days
                    else emptyList()
                events += reminderEvents(p, (data.days + extras).distinctBy { it.date }, now)
                if (data.stale) failures.add("${p.name}: using cached timetable")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                failures.add("${p.name}: ${e.message}")
            }
        }
        val old = JSONArray(prefs.getString("keys", "[]"))
        for (i in 0 until old.length()) {
            val pi =
                PendingIntent.getBroadcast(
                    context,
                    0,
                    intent(old.getString(i)),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                )
            if (pi != null) {
                manager.cancel(pi)
                pi.cancel()
            }
        }
        val keys = JSONArray()
        for (e in events) {
            val pending =
                PendingIntent.getBroadcast(
                    context,
                    0,
                    intent(e.key)
                        .putExtra("place", e.placeId)
                        .putExtra("title", e.title)
                        .putExtra("at", e.at.toEpochMilli())
                        .putExtra("eventAt", e.eventAt.toEpochMilli())
                        .putExtra(
                            "config",
                            s.places.first { it.id == e.placeId }.toJson().toString(),
                        ),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            if (exactAllowed())
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    e.at.toEpochMilli(),
                    pending,
                )
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.at.toEpochMilli(), pending)
            keys.put(e.key)
        }
        prefs
            .edit()
            .putString("keys", keys.toString())
            .putString(
                "status",
                if (events.isEmpty())
                    if (failures.isEmpty()) "No upcoming reminders enabled"
                    else failures.joinToString("\n")
                else
                    "${events.size} reminders scheduled${if(exactAllowed()) " precisely" else " approximately"}${if(failures.isNotEmpty()) "\n"+failures.joinToString("\n") else ""}",
            )
            .putLong("updated", System.currentTimeMillis())
            .apply()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        )
            return
        if (System.currentTimeMillis() - intent.getLongExtra("eventAt", 0) > 15 * 60000L) return
        val placeId = intent.getStringExtra("place") ?: return
        val title = intent.getStringExtra("title") ?: return
        // The last stored schedule authorizes this identity; edits cancel and rebuild pending
        // events.
        val manager = context.getSystemService(NotificationManager::class.java)
        val open =
            PendingIntent.getActivity(
                context,
                placeId.hashCode(),
                Intent(context, MainActivity::class.java)
                    .putExtra("place", placeId)
                    .setData(Uri.parse("zadhaan://place/$placeId")),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val result = goAsync()
        // Post directly via a short-lived executor; no network or calendar fetch is needed for
        // delivery.
        java.util.concurrent.Executors.newSingleThreadExecutor().also { executor ->
            executor.execute {
                try {
                    kotlinx.coroutines.runBlocking {
                        val s = AppGraph.get(context).store.current()
                        val p = s.places.find { it.id == placeId } ?: return@runBlocking
                        if (!p.reminders && !p.sehriReminder && !p.iftarReminder) return@runBlocking
                        if (p.toJson().toString() != intent.getStringExtra("config"))
                            return@runBlocking
                        val channel = if (s.vibration) "prayer-vibrate" else "prayer-no-vibrate"
                        manager.createNotificationChannel(
                            NotificationChannel(
                                    channel,
                                    if (s.vibration) "Prayer reminders · vibration"
                                    else "Prayer reminders · no vibration",
                                    NotificationManager.IMPORTANCE_HIGH,
                                )
                                .apply {
                                    description = "Prayer and fasting alerts; customize sound here."
                                    enableVibration(s.vibration)
                                }
                        )
                        val at =
                            Instant.ofEpochMilli(intent.getLongExtra("eventAt", 0))
                                .atZone(ZoneId.of(p.timezone))
                                .toLocalTime()
                        val n =
                            NotificationCompat.Builder(context, channel)
                                .setSmallIcon(R.drawable.ic_notification)
                                .setContentTitle("$title · ${p.name}")
                                .setContentText("At ${formatTime(at,s.twelveHour)} · ${p.timezone}")
                                .setContentIntent(open)
                                .setAutoCancel(true)
                                .setPriority(NotificationCompat.PRIORITY_HIGH)
                                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                                .setVibrate(
                                    if (s.vibration) longArrayOf(0, 200, 100, 200)
                                    else longArrayOf(0)
                                )
                                .build()
                        if (NotificationManagerCompat.from(context).areNotificationsEnabled())
                            manager.notify(intent.dataString, 0, n)
                    }
                } finally {
                    result.finish()
                    executor.shutdown()
                }
            }
        }
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        try {
            val graph = AppGraph.get(applicationContext)
            graph.scheduler.rebuild(inputData.getBoolean("fresh", false))
            val widgetManager = android.appwidget.AppWidgetManager.getInstance(applicationContext)
            widgetManager.installedProviders
                .filter { it.provider.packageName == applicationContext.packageName }
                .forEach { provider ->
                    val ids = widgetManager.getAppWidgetIds(provider.provider)
                    if (ids.isNotEmpty())
                        applicationContext.sendBroadcast(
                            Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                                .setComponent(provider.provider)
                                .putExtra(
                                    android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_IDS,
                                    ids,
                                )
                        )
                }
            Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.retry()
        }
}

class RecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action in
                setOf(
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
                )
        )
            enqueueRefresh(context)
    }
}

fun enqueueRefresh(context: Context, freshCalendars: Boolean = false) {
    WorkManager.getInstance(context)
        .enqueueUniqueWork(
            "calendar-rebuild",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInputData(workDataOf("fresh" to freshCalendars))
                .build(),
        )
}

fun installRefreshWork(context: Context) {
    WorkManager.getInstance(context)
        .enqueueUniquePeriodicWork(
            "calendar-maintenance",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(12, TimeUnit.HOURS).build(),
        )
    enqueueRefresh(context)
}
