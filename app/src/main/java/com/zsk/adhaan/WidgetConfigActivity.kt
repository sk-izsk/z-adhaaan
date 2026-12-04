package com.zsk.adhaan

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
        val graph = AppGraph.get(this)
        val prefs = getSharedPreferences("widget-$id", MODE_PRIVATE)
        setContent {
            val s by graph.store.flow.collectAsStateWithLifecycle(initialValue = Settings())
            val scope = rememberCoroutineScope()
            var place by remember { mutableStateOf(prefs.getString("place", null)) }
            var mode by remember { mutableStateOf(prefs.getString("mode", "prayer") ?: "prayer") }
            var year by remember { mutableIntStateOf(prefs.getInt("year", LocalDate.now().year)) }
            var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
            var error by remember { mutableStateOf<String?>(null) }
            AdhaanTheme(s.appearance) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            "Your home-screen timetable",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        if (s.places.isEmpty()) {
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
                                s.places.find { it.id == place }?.name ?: "Choose a place",
                                s.places.map { it.id to it.name },
                            ) {
                                place = it
                            }
                            Choice(
                                "Tables",
                                mapOf(
                                    "prayer" to "Prayer times",
                                    "ramadan" to "Ramadan",
                                    "combined" to "Both tables",
                                )[mode] ?: mode,
                                listOf(
                                    "prayer" to "Prayer times",
                                    "ramadan" to "Ramadan",
                                    "combined" to "Both tables",
                                ),
                            ) {
                                mode = it
                            }
                            if (mode != "prayer")
                                Choice(
                                    "Ramadan year",
                                    year.toString(),
                                    (LocalDate.now().year - 1..LocalDate.now().year + 10).map {
                                        it.toString() to it.toString()
                                    },
                                ) {
                                    year = it.toInt()
                                }
                            ToggleRow("AMOLED black background", dark) { dark = it }
                            SmallText(
                                "Resize the widget to reveal more rows. Scroll vertically; tap the heading to switch tables. Each widget keeps its own settings."
                            )
                            Button({
                                if (place == null) error = "Choose a place"
                                else
                                    scope.launch {
                                        prefs
                                            .edit()
                                            .putString("place", place)
                                            .putString("mode", mode)
                                            .putInt("year", year)
                                            .putBoolean("dark", dark)
                                            .apply()
                                        PrayerWidget()
                                            .update(
                                                this@WidgetConfigActivity,
                                                GlanceAppWidgetManager(this@WidgetConfigActivity)
                                                    .getGlanceIdBy(id),
                                            )
                                        setResult(
                                            RESULT_OK,
                                            Intent()
                                                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                                        )
                                        finish()
                                    }
                            }) {
                                Text("Save widget")
                            }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}
