package com.zsk.adhaan

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import java.time.LocalDate
import kotlinx.coroutines.launch

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id =
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        lifecycleScope.launch {
            val compact = NativeWidgets.isCompact(this@WidgetConfigActivity, id)
            val options = readWidgetOptions(this@WidgetConfigActivity, id)
            val graph = AppGraph.get(this@WidgetConfigActivity)
            setContent {
                val settings by
                    graph.store.flow.collectAsStateWithLifecycle(initialValue = Settings())
                val scope = rememberCoroutineScope()
                var place by remember { mutableStateOf(options.placeId) }
                var mode by remember { mutableStateOf(options.mode) }
                var year by remember { mutableIntStateOf(options.year) }
                var theme by remember { mutableStateOf(options.theme) }
                var background by remember { mutableStateOf(options.background) }
                var saving by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf<String?>(null) }
                AdhaanTheme(settings.appearance) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.safeDrawingPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                if (compact) "Your compact widget"
                                else "Your home-screen timetable",
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            if (settings.places.isEmpty()) {
                                Text("Add a place in Z Adhaan, then configure this widget.")
                                Button({
                                    startActivity(
                                        Intent(this@WidgetConfigActivity, MainActivity::class.java)
                                    )
                                }) {
                                    Text("Open Z Adhaan")
                                }
                            } else {
                                Choice(
                                    "Place",
                                    settings.places.find { it.id == place }?.name
                                        ?: "Choose a place",
                                    settings.places.map { it.id to it.name },
                                ) {
                                    place = it
                                }
                                Choice(
                                    if (compact) "Show" else "Tables",
                                    (if (compact)
                                        mapOf(
                                            "prayer" to "Next namaz",
                                            "ramadan" to "Today's Sehri & Iftar",
                                        )
                                    else
                                        mapOf(
                                            "prayer" to "Prayer times",
                                            "ramadan" to "Ramadan",
                                            "combined" to "Both tables",
                                        ))[mode] ?: mode,
                                    if (compact)
                                        listOf(
                                            "prayer" to "Next namaz",
                                            "ramadan" to "Today's Sehri & Iftar",
                                        )
                                    else
                                        listOf(
                                            "prayer" to "Prayer times",
                                            "ramadan" to "Ramadan",
                                            "combined" to "Both tables",
                                        ),
                                ) {
                                    mode = it
                                }
                                if (!compact && mode != "prayer")
                                    Choice(
                                        "Ramadan year",
                                        if (year == 0) "Current year for this place"
                                        else year.toString(),
                                        listOf("0" to "Current year for this place") +
                                            (LocalDate.now().year - 1..LocalDate.now().year + 10)
                                                .map { it.toString() to it.toString() },
                                    ) {
                                        year = it.toInt()
                                    }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "Background",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        SmallText(
                                            if (background) "Show a background behind the widget"
                                            else "Show your wallpaper behind the widget"
                                        )
                                    }
                                    Switch(
                                        checked = background,
                                        onCheckedChange = { background = it },
                                    )
                                }
                                if (!background)
                                    SmallText(
                                        "Text is light by default. Choose Light below for dark text on a light wallpaper."
                                    )
                                val themes =
                                    listOf(
                                        "app" to "Follow app theme",
                                        "light" to "Light",
                                        "dark" to "Dark",
                                        "amoled" to "AMOLED · true black",
                                    )
                                Choice(
                                    "Widget appearance",
                                    themes.find { it.first == theme }?.second ?: "Follow app theme",
                                    themes,
                                ) {
                                    theme = it
                                }
                                SmallText(
                                    "Clock format and Sehri cutoff follow your app and place settings. Saved times appear first; refresh runs in the background."
                                )
                                SmallText(
                                    if (compact)
                                        "A small glance at the next prayer or today's fasting times. Tap it to open the app."
                                    else
                                        "Resize for more rows. Tap the table label to switch modes, or the arrows to change place."
                                )
                                Button(
                                    onClick = {
                                        if (settings.places.none { it.id == place })
                                            error = "Choose a place"
                                        else
                                            scope.launch {
                                                saving = true
                                                try {
                                                    saveWidgetOptions(
                                                        this@WidgetConfigActivity,
                                                        id,
                                                        WidgetOptions(
                                                            place,
                                                            mode,
                                                            if (compact) 0 else year,
                                                            theme,
                                                            background,
                                                        ),
                                                    )
                                                    setResult(
                                                        RESULT_OK,
                                                        Intent()
                                                            .putExtra(
                                                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                                                id,
                                                            ),
                                                    )
                                                    finish()
                                                } catch (e: Exception) {
                                                    if (
                                                        e
                                                            is
                                                            kotlinx.coroutines.CancellationException
                                                    )
                                                        throw e
                                                    error =
                                                        "Could not save widget. Please try again."
                                                    saving = false
                                                }
                                            }
                                    },
                                    enabled = !saving,
                                ) {
                                    Text(if (saving) "Saving…" else "Save widget")
                                }
                                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
    }
}
