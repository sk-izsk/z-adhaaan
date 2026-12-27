package com.zsk.adhaan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.*
import org.json.JSONObject

private val PlaceSaver =
    Saver<Place, String>({ it.toJson().toString() }, { placeFromJson(JSONObject(it)) })
private val offsetNames =
    listOf("Imsak", "Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Sunset", "Isha", "Midnight")
private val highLatitudes =
    listOf("1" to "Middle of night", "2" to "One seventh", "3" to "Angle based")

/** The text fields as typed, checked and combined with everything else in [draft]. */
private fun checkedPlace(draft: Place, name: String, lat: String, lon: String, tz: String): Place {
    if (draft.provider == Provider.MYQURAN)
        require(draft.myQuranId.isNotEmpty()) { "Search and choose a MyQuran city" }
    require(name.isNotBlank()) { "Enter a place name" }
    val latitude = lat.trim().toDoubleOrNull()
    val longitude = lon.trim().toDoubleOrNull()
    require(
        latitude != null &&
            longitude != null &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0
    ) {
        "Check latitude and longitude"
    }
    val zone = tz.trim()
    require(runCatching { ZoneId.of(zone) }.isSuccess) {
        "Check the timezone. It should look like Asia/Jakarta"
    }
    val offsets = draft.offsets.split(",").map { it.ifBlank { "0" } }
    require(offsets.size == 9 && offsets.all { it.trim().toIntOrNull() in -120..120 }) {
        "Enter nine adjustments between -120 and 120"
    }
    if (draft.provider == Provider.MYQURAN)
        require(zone in listOf("Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura")) {
            "Choose this Indonesian city's timezone"
        }
    return draft.copy(
        name = name.trim(),
        latitude = latitude,
        longitude = longitude,
        timezone = zone,
        offsets = offsets.joinToString(","),
    )
}

@Composable
fun PlaceEditor(original: Place?, dismiss: () -> Unit, save: (Place) -> Unit) {
    var draft by
        rememberSaveable(stateSaver = PlaceSaver) {
            mutableStateOf(
                original
                    ?: Place(
                        name = "",
                        latitude = 0.0,
                        longitude = 0.0,
                        timezone = "America/Toronto",
                    )
            )
        }
    var name by rememberSaveable { mutableStateOf(draft.name) }
    var lat by rememberSaveable { mutableStateOf(original?.latitude?.toString() ?: "") }
    var lon by rememberSaveable { mutableStateOf(original?.longitude?.toString() ?: "") }
    var tz by rememberSaveable { mutableStateOf(draft.timezone) }
    var chosen by rememberSaveable { mutableStateOf(original != null) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var methods by remember { mutableStateOf(calculationMethods) }
    LaunchedEffect(Unit) {
        runCatching { getJson("https://api.aladhan.com/v1/methods").getJSONObject("data") }
            .onSuccess { data ->
                methods =
                    data
                        .keys()
                        .asSequence()
                        .map { data.getJSONObject(it) }
                        .filter { it.getInt("id") != 99 }
                        .map { it.getInt("id") to it.getString("name") }
                        .sortedBy { it.first }
                        .toList()
            }
    }
    BackHandler(onBack = dismiss)
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        EditorBar(if (original == null) "Add a place" else "Place settings", dismiss)
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Prayer-time provider", style = MaterialTheme.typography.titleSmall)
            Segmented(Provider.entries.map { it.name to it.title }, draft.provider.name) {
                // The new provider needs its own city; reminders and other choices are kept.
                draft = draft.copy(provider = Provider.valueOf(it), myQuranId = "")
                chosen = original != null
                selectedQuery = null
            }
            if (draft.provider == Provider.MYQURAN)
                SmallText(
                    "Indonesia only. The service supplies fixed times; ISNA/Asr/custom calculation controls are unavailable. Ramadan dates use Android's calculated Umm al-Qura calendar."
                )
            CitySearch(
                query,
                draft.provider,
                selectedQuery,
                onQuery = {
                    query = it
                    selectedQuery = null
                },
            ) { p ->
                val coordinates = p.provider == Provider.ALADHAN
                draft = draft.copy(myQuranId = p.myQuranId)
                name = p.name
                lat = if (coordinates) p.latitude.toString() else ""
                lon = if (coordinates) p.longitude.toString() else ""
                tz = p.timezone
                chosen = true
                manual = !coordinates
                selectedQuery = query.trim()
            }
            if (draft.provider == Provider.ALADHAN)
                TextButton({ manual = !manual }) {
                    Text(if (manual) "Hide coordinates" else "Enter coordinates manually")
                }
            if (chosen || manual) {
                OutlinedTextField(
                    name,
                    { name = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Place name") },
                )
                if (manual || draft.provider == Provider.MYQURAN) {
                    if (draft.provider == Provider.MYQURAN)
                        SmallText(
                            "Confirm this city's IANA timezone and coordinates. MyQuran city search does not supply them; coordinates are used for Qibla previews."
                        )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            lat,
                            { lat = it },
                            Modifier.weight(1f),
                            label = { Text("Latitude") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            lon,
                            { lon = it },
                            Modifier.weight(1f),
                            label = { Text("Longitude") },
                            singleLine = true,
                        )
                    }
                    OutlinedTextField(
                        tz,
                        { tz = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("IANA timezone, e.g. Asia/Jakarta") },
                        singleLine = true,
                    )
                }
                if (draft.provider == Provider.ALADHAN) Calculation(draft, methods) { draft = it }
                Precautions(draft) { draft = it }
                ReminderEditor(draft) { draft = it }
            }
        }
        SaveBar("Save place", error) {
            try {
                save(checkedPlace(draft, name, lat, lon, tz))
            } catch (e: IllegalArgumentException) {
                error = e.message
            }
        }
    }
}

@Composable
fun EditorBar(title: String, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.Outlined.Close, "Cancel", onCancel)
        Text(
            title,
            Modifier.padding(start = 6.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

/** Always in reach, with the reason next to the button when something cannot be saved. */
@Composable
fun SaveBar(label: String, error: String?, enabled: Boolean = true, onSave: () -> Unit) {
    HorizontalDivider()
    Column(
        Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        if (error != null)
            Text(
                error,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        Button(onSave, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = enabled) {
            Text(label)
        }
    }
}

@Composable
private fun CitySearch(
    query: String,
    provider: Provider,
    selectedQuery: String?,
    onQuery: (String) -> Unit,
    onSelect: (Place) -> Unit,
) {
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query, provider, selectedQuery) {
        results = emptyList()
        message = null
        searching = false
        val term = query.trim()
        if (term.length < 2 || term == selectedQuery) return@LaunchedEffect
        delay(350)
        searching = true
        try {
            results = searchPlaces(term, provider)
            if (results.isEmpty()) message = "No matching places. Try another spelling."
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            message = e.message ?: "Place suggestions unavailable. Check your connection."
        } finally {
            searching = false
        }
    }
    Column {
        OutlinedTextField(
            query,
            onQuery,
            Modifier.fillMaxWidth(),
            label = { Text("Search city") },
            supportingText = { Text("Type at least 2 letters for suggestions") },
            singleLine = true,
        )
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { SmallText(it) }
        results.forEach { p ->
            TextButton({ onSelect(p) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Place, null, Modifier.size(20.dp))
                Text(p.name, Modifier.weight(1f).padding(start = 12.dp))
            }
        }
    }
}

@Composable
private fun Calculation(p: Place, methods: List<Pair<Int, String>>, change: (Place) -> Unit) {
    SectionTitle("Calculation")
    Choice(
        "Calculation method",
        methodName(p.method, methods),
        methods.map { it.first.toString() to it.second },
    ) {
        change(p.copy(method = it.toInt()))
    }
    Segmented(
        listOf("0" to "Standard Asr (Shafi, Maliki, Hanbali)", "1" to "Hanafi Asr"),
        p.school.toString(),
    ) {
        change(p.copy(school = it.toInt()))
    }
    Choice(
        "High latitudes",
        highLatitudes.find { it.first == p.highLatitude.toString() }?.second ?: "Angle based",
        highLatitudes,
    ) {
        change(p.copy(highLatitude = it.toInt()))
    }
    Text("Minute adjustments", style = MaterialTheme.typography.titleSmall)
    // Stored as one comma-separated string, so only digits and a minus sign are accepted.
    val values = p.offsets.split(",").let { v -> List(9) { v.getOrElse(it) { "0" } } }
    offsetNames.chunked(3).forEachIndexed { row, names ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            names.forEachIndexed { column, title ->
                val index = row * 3 + column
                OutlinedTextField(
                    values[index],
                    { typed ->
                        val value = typed.filter { it in '0'..'9' || it == '-' }.take(4)
                        change(
                            p.copy(
                                offsets =
                                    values
                                        .mapIndexed { i, old -> if (i == index) value else old }
                                        .joinToString(",")
                            )
                        )
                    },
                    Modifier.weight(1f),
                    label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                )
            }
        }
    }
}

@Composable
private fun Precautions(p: Place, change: (Place) -> Unit) {
    SectionTitle("Forbidden-time precaution windows")
    SmallText(
        "Editable reminders around solar events; these minute defaults are estimates, not a religious ruling. Dhuhr is used as a noon proxy."
    )
    NumberSetting("After sunrise", p.sunriseMinutes, 0..30) { change(p.copy(sunriseMinutes = it)) }
    NumberSetting("Before Dhuhr", p.noonMinutes, 0..20) { change(p.copy(noonMinutes = it)) }
    NumberSetting("Before sunset", p.sunsetMinutes, 0..30) { change(p.copy(sunsetMinutes = it)) }
    NumberSetting("Ramadan date shift", p.ramadanShift, -2..2, "days") {
        change(p.copy(ramadanShift = it))
    }
}
