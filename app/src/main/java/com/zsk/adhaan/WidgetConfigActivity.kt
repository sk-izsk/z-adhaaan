package com.zsk.adhaan

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.*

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
        enableEdgeToEdge(
            navigationBarStyle =
                SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                )
        )
        lifecycleScope.launch {
            val saved = readWidgetOptions(this@WidgetConfigActivity, id)
            val provider =
                AppWidgetManager.getInstance(this@WidgetConfigActivity)
                    .getAppWidgetInfo(id)
                    ?.provider
                    ?.className
            val preview =
                when (provider) {
                    CompactWidgetReceiver::class.java.name -> DpSize(150.dp, 80.dp)
                    SquareWidgetReceiver::class.java.name -> DpSize(158.dp, 164.dp)
                    WideWidgetReceiver::class.java.name -> DpSize(300.dp, 160.dp)
                    else -> null
                }
            val graph = AppGraph.get(this@WidgetConfigActivity)
            setContent {
                val settings =
                    graph.store.flow.collectAsStateWithLifecycle(initialValue = null).value
                        ?: return@setContent
                AdhaanTheme(settings) {
                    val light = MaterialTheme.colorScheme.background.luminance() > .5f
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).run {
                            isAppearanceLightStatusBars = light
                            isAppearanceLightNavigationBars = light
                        }
                    }
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        WidgetSettings(
                            saved,
                            settings,
                            graph.repository,
                            preview,
                            onCancel = { finish() },
                            onOpenApp = {
                                startActivity(
                                    Intent(this@WidgetConfigActivity, MainActivity::class.java)
                                )
                            },
                        ) {
                            saveWidgetOptions(this@WidgetConfigActivity, id, it)
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                            )
                            finish()
                        }
                    }
                }
            }
        }
    }
}

/** [preview] is the size to preview a compact widget at, and null for the timetables. */
@Composable
fun WidgetSettings(
    saved: WidgetOptions,
    settings: Settings,
    repository: PrayerRepository,
    preview: DpSize?,
    onCancel: () -> Unit,
    onOpenApp: () -> Unit,
    onSave: suspend (WidgetOptions) -> Unit,
) {
    val compact = preview != null
    var place by rememberSaveable { mutableStateOf(saved.placeId) }
    var mode by rememberSaveable { mutableStateOf(saved.mode) }
    var year by rememberSaveable { mutableIntStateOf(saved.year) }
    var theme by rememberSaveable { mutableStateOf(saved.theme) }
    var background by rememberSaveable { mutableStateOf(saved.background) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val options = WidgetOptions(place, mode, if (compact) 0 else year, theme, background)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        EditorBar(if (compact) "Your compact widget" else "Your home-screen timetable", onCancel)
        if (settings.places.isEmpty()) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(18.dp)) {
                Text("Add a place in Z Azan, then configure this widget.")
                Button(onOpenApp, Modifier.heightIn(min = 48.dp)) { Text("Open Z Azan") }
            }
            return@Column
        }
        if (preview != null) WidgetPreview(options, settings, repository, preview)
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Choice(
                "Place",
                settings.places.find { it.id == place }?.name ?: "Choose a place",
                settings.places.map { it.id to it.name },
            ) {
                place = it
            }
            SectionTitle(if (compact) "Show" else "Tables")
            Segmented(
                if (compact) listOf("prayer" to "Next namaz", "ramadan" to "Today's Sehri & Iftar")
                else
                    listOf(
                        "prayer" to "Prayer times",
                        "ramadan" to "Ramadan",
                        "combined" to "Both tables",
                    ),
                mode,
            ) {
                mode = it
            }
            if (!compact && mode != "prayer")
                Choice(
                    "Ramadan year",
                    if (year == 0) "Current year for this place" else year.toString(),
                    listOf("0" to "Current year for this place") +
                        (LocalDate.now().year - 1..LocalDate.now().year + 10).map {
                            it.toString() to it.toString()
                        },
                ) {
                    year = it.toInt()
                }
            SectionTitle("Widget appearance")
            Segmented(
                listOf("app" to "App", "light" to "Light", "dark" to "Dark", "amoled" to "AMOLED"),
                theme,
            ) {
                theme = it
            }
            ToggleRow("Background", background) { background = it }
            SmallText(
                if (background) "Show a background behind the widget."
                else
                    "Show your wallpaper behind the widget. Text is light by default. Choose Light above for dark text on a light wallpaper."
            )
            SmallText(
                "Clock format and Sehri cutoff follow your app and place settings. Saved times appear first; refresh runs in the background."
            )
            SmallText(
                if (compact)
                    "A small glance at the next prayer or today's fasting times. Tap it to open the app."
                else
                    "Resize for more rows. Tap the table label to switch modes, or the arrows to change place."
            )
        }
        SaveBar(if (saving) "Saving…" else "Save widget", error, enabled = !saving) {
            if (settings.places.none { it.id == place }) error = "Choose a place"
            else
                scope.launch {
                    saving = true
                    try {
                        onSave(options)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        error = "Could not save widget. Please try again."
                        saving = false
                    }
                }
        }
    }
}

/** The real widget with the saved times of the chosen place, over a stand-in wallpaper. */
@Composable
private fun WidgetPreview(
    options: WidgetOptions,
    settings: Settings,
    repository: PrayerRepository,
    size: DpSize,
) {
    val snapshot by
        produceState<NativeWidgetSnapshot?>(null, options, settings) {
            value = readCachedWidget(repository, options, settings, true, Instant.now())
        }
    Box(
        Modifier.fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp)
            .background(
                Brush.linearGradient(
                    if (options.theme == "light" && !options.background)
                        listOf(Color(0xFFBFD8D2), Color(0xFFE7D9BE))
                    else listOf(Color(0xFF2B4A5C), Color(0xFF6A5570))
                ),
                RoundedCornerShape(22.dp),
            )
            .padding(14.dp)
            .clearAndSetSemantics { contentDescription = "Widget preview" },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            ::UntouchableFrame,
            Modifier.size(size),
            update = { frame ->
                snapshot?.let {
                    frame.removeAllViews()
                    frame.addView(
                        NativeWidgetRenderer.build(
                                frame.context,
                                0,
                                it,
                                size.width.value.toInt(),
                                size.height.value.toInt(),
                            )
                            .apply(frame.context, frame)
                    )
                }
            },
        )
    }
}

/** Keeps taps on the preview from triggering the widget's own actions. */
private class UntouchableFrame(context: Context) : FrameLayout(context) {
    override fun onInterceptTouchEvent(event: MotionEvent) = true
}
