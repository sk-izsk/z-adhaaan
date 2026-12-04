package com.zsk.adhaan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installRefreshWork(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        setContent {
            AdhaanApp(
                AppGraph.get(this),
                intent.getStringExtra("place"),
                intent.getStringExtra("screen"),
                intent.getIntExtra("year", 0).takeIf { it in 1900..2100 },
                intent.getStringExtra("date")?.let {
                    runCatching { LocalDate.parse(it) }.getOrNull()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdhaanApp(
    graph: AppGraph,
    initialPlace: String?,
    initialScreen: String?,
    initialYear: Int? = null,
    initialDate: LocalDate? = null,
) {
    val settings by graph.store.flow.collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(if (initialScreen == "ramadan") 1 else 0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPagerState { settings.places.size }
    val place = settings.places.getOrNull(pager.currentPage)
    LaunchedEffect(initialPlace, settings.places.map { it.id }) {
        val index = settings.places.indexOfFirst { it.id == initialPlace }
        if (index >= 0 && pager.currentPage != index) pager.scrollToPage(index)
    }
    AdhaanTheme(settings.appearance) {
        val view = LocalView.current
        val background = MaterialTheme.colorScheme.background
        SideEffect {
            val activity = view.context as? android.app.Activity
            if (activity != null) {
                val bars = WindowCompat.getInsetsController(activity.window, view)
                val light = background.luminance() > .5f
                bars.isAppearanceLightStatusBars = light
                bars.isAppearanceLightNavigationBars = light
                @Suppress("DEPRECATION")
                activity.window.navigationBarColor = background.toArgb()
            }
        }
        NotificationPermissionOnboarding()
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Z Adhaan", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "A quieter moment",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconAction(Icons.Outlined.Settings, "Settings") { showSettings = true }
                    },
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        ),
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    listOf(
                            "Today" to Icons.Outlined.WbSunny,
                            "Ramadan" to Icons.Outlined.CalendarMonth,
                            "Qibla" to Icons.Outlined.Explore,
                            "Places" to Icons.Outlined.Place,
                        )
                        .forEachIndexed { i, (title, icon) ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = { tab = i },
                                icon = { Icon(icon, title) },
                                label = { Text(title) },
                            )
                        }
                }
            },
        ) { inset ->
            val backdrop =
                if (settings.appearance == Appearance.AMOLED)
                    Brush.verticalGradient(
                        listOf(
                            androidx.compose.ui.graphics.Color.Black,
                            androidx.compose.ui.graphics.Color.Black,
                        )
                    )
                else
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = .08f),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background,
                        )
                    )
            Column(Modifier.padding(inset).fillMaxSize().background(backdrop)) {
                if (tab < 2 && settings.places.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        IconAction(Icons.Outlined.ChevronLeft, "Previous place") {
                            scope.launch {
                                pager.animateScrollToPage(
                                    (pager.currentPage - 1 + settings.places.size) %
                                        settings.places.size
                                )
                            }
                        }
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        ) {
                            Text(place?.name ?: "", style = MaterialTheme.typography.titleMedium)
                            SmallText(
                                "${pager.currentPage+1} / ${settings.places.size} · Swipe to change place"
                            )
                        }
                        IconAction(Icons.Outlined.ChevronRight, "Next place") {
                            scope.launch {
                                pager.animateScrollToPage(
                                    (pager.currentPage + 1) % settings.places.size
                                )
                            }
                        }
                    }
                    HorizontalPager(
                        pager,
                        modifier = Modifier.weight(1f),
                        key = { settings.places[it].id },
                    ) { index ->
                        val p = settings.places[index]
                        if (tab == 0)
                            TodayScreen(
                                p,
                                settings,
                                graph.repository,
                                onRamadan = { tab = 1 },
                                onCalendarChanged = { graph.changed(true) },
                                initialDate = initialDate,
                            )
                        else
                            RamadanScreen(
                                p,
                                settings,
                                graph.repository,
                                initialYear,
                                initialDate,
                                onCalendarChanged = { graph.changed(true) },
                            )
                    }
                } else
                    when (tab) {
                        2 -> QiblaScreen(settings.places)
                        3 -> PlacesScreen(settings, graph)
                        else ->
                            Column(
                                Modifier.fillMaxSize().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Outlined.NightsStay,
                                    null,
                                    Modifier.size(64.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.height(24.dp))
                                Text(
                                    "Your day, in good time.",
                                    style = MaterialTheme.typography.headlineLarge,
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "Add a place to see prayer times and Ramadan calendars. No account. No ads."
                                )
                                Spacer(Modifier.height(24.dp))
                                Button({ tab = 3 }) { Text("Add your first place") }
                            }
                    }
            }
        }
        if (showSettings)
            SettingsDialog(settings, { showSettings = false }) { updated ->
                scope.launch {
                    graph.store.update { updated }
                    graph.changed()
                }
            }
    }
}

@Composable
fun SettingsDialog(settings: Settings, onDismiss: () -> Unit, onChange: (Settings) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Appearance & preferences") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(
                    "Theme",
                    when (settings.appearance) {
                        Appearance.AMOLED -> "AMOLED · true black"
                        else ->
                            settings.appearance.name.lowercase().replaceFirstChar { it.uppercase() }
                    },
                    Appearance.entries.map {
                        it.name to
                            if (it == Appearance.AMOLED) "AMOLED · true black"
                            else it.name.lowercase().replaceFirstChar { c -> c.uppercase() }
                    },
                ) {
                    onChange(settings.copy(appearance = Appearance.valueOf(it)))
                }
                ToggleRow("12-hour clock", settings.twelveHour) {
                    onChange(settings.copy(twelveHour = it))
                }
                ToggleRow("Notification vibration", settings.vibration) {
                    onChange(settings.copy(vibration = it))
                }
                SmallText(
                    "Ad-free. Your places stay on this device. Calendar requests go to the chosen provider; city searches use Open-Meteo / GeoNames."
                )
                SmallText(
                    "Material Design icons · Google · Apache 2.0. Built with help from AI tools."
                )
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done") } },
    )
}
