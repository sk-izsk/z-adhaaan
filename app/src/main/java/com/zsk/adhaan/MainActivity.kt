package com.zsk.adhaan

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // Counts links opened from widgets and notifications. Each one starts the screens afresh.
    private var link by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        link = savedInstanceState?.getInt("link") ?: 0
        installRefreshWork(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        setContent {
            key(link) {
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The launcher icon only brings the app back; it must not reset the open screen.
        if (intent.action == Intent.ACTION_MAIN) return
        setIntent(intent)
        link++
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("link", link)
    }
}

private const val TODAY = 0
private const val RAMADAN = 1
private const val QIBLA = 2
private const val PLACES = 3
private const val NEW_PLACE = ""

@Composable
fun AdhaanApp(
    graph: AppGraph,
    initialPlace: String?,
    initialScreen: String?,
    initialYear: Int? = null,
    initialDate: LocalDate? = null,
) {
    // Nothing is drawn until settings load, or the welcome screen and wrong theme would flash.
    val settings = graph.store.flow.collectAsStateWithLifecycle(initialValue = null).value ?: return
    val places = settings.places
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable {
        mutableIntStateOf(if (initialScreen == "ramadan") RAMADAN else TODAY)
    }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val count by rememberUpdatedState(places.size)
    val pager =
        rememberPagerState(places.indexOfFirst { it.id == initialPlace }.coerceAtLeast(0)) { count }
    val sky = remember(pager) { SkyBlend(pager) }
    sky.placeIds = places.map { it.id }
    sky.black = settings.appearance == Appearance.AMOLED

    AdhaanTheme(settings) {
        val timetable = tab <= RAMADAN && places.isNotEmpty()
        val onSky = editing == null && (tab == TODAY || (tab == RAMADAN && places.isEmpty()))
        SystemBars(onSky)
        NotificationPermissionOnboarding()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (editing != null)
                PlaceEditor(places.find { it.id == editing }, { editing = null }) { p ->
                    scope.launch {
                        graph.store.update { s ->
                            s.copy(
                                places =
                                    if (s.places.any { it.id == p.id })
                                        s.places.map { if (it.id == p.id) p else it }
                                    else s.places + p
                            )
                        }
                        graph.changed()
                    }
                    editing = null
                }
            else
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f)) {
                        if (timetable)
                            PlaceBar(places, pager, if (onSky) sky else null) {
                                showSettings = true
                            }
                        else if (!onSky)
                            TitleBar(if (tab == QIBLA) "Qibla" else "Places") {
                                showSettings = true
                            }
                        FadeIn(tab) {
                            when {
                                timetable ->
                                    HorizontalPager(
                                        pager,
                                        Modifier.fillMaxSize(),
                                        key = { places[it].id },
                                    ) { index ->
                                        if (tab == TODAY)
                                            TodayScreen(
                                                places[index],
                                                settings,
                                                graph.repository,
                                                sky,
                                                onRamadan = { tab = RAMADAN },
                                                onCalendarChanged = { graph.changed(true) },
                                                initialDate = initialDate,
                                            )
                                        else
                                            RamadanScreen(
                                                places[index],
                                                settings,
                                                graph.repository,
                                                initialYear,
                                                initialDate,
                                                onCalendarChanged = { graph.changed(true) },
                                            )
                                    }
                                tab == QIBLA -> QiblaScreen(places)
                                tab == PLACES ->
                                    PlacesScreen(
                                        settings,
                                        graph,
                                        onAdd = { editing = NEW_PLACE },
                                        onEdit = { editing = it.id },
                                    )
                                else -> Welcome({ showSettings = true }) { tab = PLACES }
                            }
                        }
                    }
                    BottomBar(tab) { tab = it }
                }
        }
        if (showSettings)
            SettingsSheet(settings, { showSettings = false }) { change ->
                scope.launch {
                    graph.store.update(change)
                    graph.changed()
                }
            }
    }
}

/** Dark status-bar icons on light screens; always white over the sky header. */
@Composable
private fun SystemBars(onSky: Boolean) {
    val view = LocalView.current
    val light = MaterialTheme.colorScheme.background.luminance() > .5f
    val navigation = MaterialTheme.colorScheme.surface.toArgb()
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = light && !onSky
        bars.isAppearanceLightNavigationBars = light
        @Suppress("DEPRECATION")
        window.navigationBarColor = navigation
    }
}

/** Fades new content in when [state] changes, but not when the app first opens. */
@Composable
private fun FadeIn(state: Int, content: @Composable () -> Unit) {
    val opened = remember { booleanArrayOf(false) }
    val alpha = remember(state) { Animatable(if (opened[0]) 0f else 1f) }
    LaunchedEffect(alpha) {
        opened[0] = true
        alpha.animateTo(1f, tween(220))
    }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) {
        key(state) { content() }
    }
}

@Composable
private fun PlaceBar(
    places: List<Place>,
    pager: PagerState,
    sky: SkyBlend?,
    onSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    fun move(by: Int) {
        scope.launch {
            pager.animateScrollToPage((pager.currentPage + by + places.size) % places.size)
        }
    }
    val ink = if (sky == null) MaterialTheme.colorScheme.onBackground else Color.White
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(
            Modifier.fillMaxWidth()
                .drawBehind { if (sky != null) drawRect(sky.current().top) }
                .statusBarsPadding()
                .padding(horizontal = 6.dp)
                .heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(Icons.Outlined.ChevronLeft, "Previous place") { move(-1) }
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) {
                    stateDescription = "Place ${pager.currentPage + 1} of ${places.size}"
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    places.getOrNull(pager.currentPage)?.name.orEmpty(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (places.size in 2..10) PlaceDots(places.size, pager, ink)
                else if (places.size > 10)
                    Text(
                        "${pager.currentPage + 1} / ${places.size}",
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
            IconAction(Icons.Outlined.ChevronRight, "Next place") { move(1) }
            IconAction(Icons.Outlined.Settings, "Settings", onSettings)
        }
    }
}

@Composable
private fun PlaceDots(count: Int, pager: PagerState, color: Color) {
    Spacer(
        Modifier.size((count * 11 + 5).dp, 6.dp).drawBehind {
            val position = pager.currentPage + pager.currentPageOffsetFraction
            var x = 0f
            repeat(count) { i ->
                val near = (1 - abs(position - i)).coerceIn(0f, 1f)
                val width = 6.dp.toPx() + 10.dp.toPx() * near
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - x - width else x
                drawRoundRect(
                    color.copy(alpha = .4f + .6f * near),
                    Offset(left, 0f),
                    Size(width, size.height),
                    CornerRadius(size.height / 2),
                )
                x += width + 5.dp.toPx()
            }
        }
    )
}

@Composable
private fun TitleBar(title: String, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 6.dp)
            .heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        IconAction(Icons.Outlined.Settings, "Settings", onSettings)
    }
}

@Composable
private fun BottomBar(tab: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val position =
        animateFloatAsState(
            tab.toFloat(),
            MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "tab",
        )
    val tabs =
        remember<List<Pair<String, ImageVector>>> {
            listOf(
                "Today" to Icons.Outlined.WbSunny,
                "Ramadan" to Icons.Outlined.CalendarMonth,
                "Qibla" to Icons.Outlined.Explore,
                "Places" to Icons.Outlined.Place,
            )
        }
    Row(
        Modifier.fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding()
            .drawBehind {
                val item = size.width / tabs.size
                val pill = Size(60.dp.toPx(), 32.dp.toPx())
                val index =
                    if (layoutDirection == LayoutDirection.Rtl) tabs.lastIndex - position.value
                    else position.value
                drawRoundRect(
                    colors.secondaryContainer,
                    Offset(item * (index + .5f) - pill.width / 2, 8.dp.toPx()),
                    pill,
                    CornerRadius(pill.height / 2),
                )
            }
            .selectableGroup()
    ) {
        tabs.forEachIndexed { i, (title, icon) ->
            val on = tab == i
            Column(
                Modifier.weight(1f)
                    .selectable(on, role = Role.Tab) { onSelect(i) }
                    .padding(top = 8.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = if (on) colors.primary else colors.onSurfaceVariant)
                }
                Text(
                    title,
                    color = if (on) colors.onSurface else colors.onSurfaceVariant,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
