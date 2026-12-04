package com.zsk.adhaan

import android.Manifest
import android.app.AlarmManager
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

@Composable
fun ReminderEditor(p: Place, change: (Place) -> Unit) {
    Text("Advance reminders", style = MaterialTheme.typography.titleMedium)
    SmallText(
        "Enable only the places you want alerts for. Swiping to another place won't change alerts. Fajr/Sehri and Maghrib/Iftar alerts at the same moment are combined."
    )
    ToggleRow("Prayer reminders", p.reminders) { change(p.copy(reminders = it)) }
    if (p.reminders) {
        NumberSetting("Minutes before prayer", p.prayerMinutes, 0..60) {
            change(p.copy(prayerMinutes = it))
        }
        prayerNames.forEach { name ->
            ToggleRow(name, name in p.enabledPrayers) { enabled ->
                change(
                    p.copy(
                        enabledPrayers =
                            if (enabled) p.enabledPrayers + name else p.enabledPrayers - name
                    )
                )
            }
        }
    }
    ToggleRow("Before Sehri cutoff", p.sehriReminder) { change(p.copy(sehriReminder = it)) }
    if (p.sehriReminder) {
        Choice(
            "Sehri reminder based on",
            if (p.sehriUsesImsak) "Provider Imsak" else "Fajr",
            listOf("fajr" to "Fajr", "imsak" to "Provider Imsak · precautionary"),
        ) {
            change(p.copy(sehriUsesImsak = it == "imsak"))
        }
        NumberSetting("Minutes before Sehri cutoff", p.sehriMinutes, 0..90) {
            change(p.copy(sehriMinutes = it))
        }
    }
    ToggleRow("Before Iftar", p.iftarReminder) { change(p.copy(iftarReminder = it)) }
    if (p.iftarReminder)
        NumberSetting("Minutes before Iftar", p.iftarMinutes, 0..60) {
            change(p.copy(iftarMinutes = it))
        }
    ReminderPermissions()
}

@Composable
fun ReminderPermissions() {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            version++
            enqueueRefresh(context)
        }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    version++
                    enqueueRefresh(context)
                }
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val enabled =
        remember(version) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val exact =
        remember(version) {
            Build.VERSION.SDK_INT < 31 ||
                context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        }
    SmallText(
        "Notifications: ${if(enabled) "allowed" else "not allowed"} · Timing: ${if(exact) "precise" else "approximate"}"
    )
    if (!enabled)
        TextButton({
            if (
                Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED &&
                    (!context
                        .getSharedPreferences("permission-prompts", Context.MODE_PRIVATE)
                        .getBoolean("notification-onboarding-shown", false) ||
                        (context as? android.app.Activity)?.let {
                            androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                                it,
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        } == true)
            )
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
        }) {
            Text("Allow notifications")
        }
    if (!exact && Build.VERSION.SDK_INT >= 31)
        TextButton({
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${context.packageName}"),
                )
            )
        }) {
            Text("Allow precise reminders")
        }
    TextButton({
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }) {
        Text("Notification sound & vibration")
    }
    SmallText(
        context
            .getSharedPreferences("schedules", Context.MODE_PRIVATE)
            .getString("status", "Save your place to schedule reminders") ?: ""
    )
}

@Composable
fun NotificationPermissionOnboarding() {
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences("permission-prompts", Context.MODE_PRIVATE)
    }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) enqueueRefresh(context)
        }
    LaunchedEffect(Unit) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED &&
                !preferences.getBoolean("notification-onboarding-shown", false)
        ) {
            preferences.edit().putBoolean("notification-onboarding-shown", true).apply()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
