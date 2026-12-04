package com.zsk.adhaan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.URLEncoder
import java.time.ZoneId
import kotlinx.coroutines.*

@Composable
fun PlacesScreen(settings: Settings, graph: AppGraph) {
    var editing by remember { mutableStateOf<Place?>(null) }
    var adding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var remove by remember { mutableStateOf<Place?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            SectionTitle("Your places")
            SmallText("Each place keeps its own provider, calendar and reminders.")
        }
        item {
            FilledTonalButton({ adding = true }, Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Add a place")
            }
        }
        items(settings.places, key = { it.id }) { p ->
            GlassCard {
                Text(p.name, style = MaterialTheme.typography.titleLarge)
                SmallText(p.timezone)
                SmallText(p.provider.title)
                Row {
                    TextButton({ editing = p }) { Text("Edit") }
                    IconAction(Icons.Outlined.KeyboardArrowUp, "Move ${p.name} up") {
                        scope.launch {
                            graph.store.update { s ->
                                val list = s.places.toMutableList()
                                val i = list.indexOfFirst { it.id == p.id }
                                if (i > 0) java.util.Collections.swap(list, i, i - 1)
                                s.copy(places = list)
                            }
                        }
                    }
                    IconAction(Icons.Outlined.DeleteOutline, "Remove ${p.name}") { remove = p }
                }
            }
        }
        item {
            SmallText(
                "City search: GeoNames via Open-Meteo · CC BY 4.0. For a precise origin you can enter coordinates manually. MyQuran supports Indonesian cities only."
            )
        }
    }
    if (adding || editing != null)
        PlaceEditor(
            editing,
            {
                adding = false
                editing = null
            },
        ) { p ->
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
            adding = false
            editing = null
        }
    remove?.let { p ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("Remove ${p.name}?") },
            text = { Text("Its reminder schedules will also be removed.") },
            confirmButton = {
                TextButton({
                    scope.launch {
                        graph.store.update {
                            it.copy(places = it.places.filterNot { a -> a.id == p.id })
                        }
                        graph.changed()
                    }
                    remove = null
                }) {
                    Text("Remove")
                }
            },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun PlaceEditor(original: Place?, dismiss: () -> Unit, save: (Place) -> Unit) {
    var draft by remember { mutableStateOf(original) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var provider by remember { mutableStateOf(original?.provider ?: Provider.ALADHAN) }
    var manual by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(original?.name ?: "") }
    var lat by remember { mutableStateOf(original?.latitude?.toString() ?: "") }
    var lon by remember { mutableStateOf(original?.longitude?.toString() ?: "") }
    var tz by remember { mutableStateOf(original?.timezone ?: "America/Toronto") }
    var methods by remember {
        mutableStateOf(
            listOf(
                2 to "ISNA",
                3 to "Muslim World League",
                5 to "Egyptian",
                4 to "Umm Al-Qura",
                1 to "Karachi",
            )
        )
    }
    val scope = rememberCoroutineScope()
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
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (original == null) "Add a place" else "Place settings") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Choice(
                    "Prayer-time provider",
                    provider.title,
                    Provider.entries.map { it.name to it.title },
                ) {
                    provider = Provider.valueOf(it)
                    draft = null
                    results = emptyList()
                }
                if (provider == Provider.MYQURAN)
                    SmallText(
                        "Indonesia only. The service supplies fixed times; ISNA/Asr/custom calculation controls are unavailable. Ramadan dates use Android's calculated Umm al-Qura calendar."
                    )
                OutlinedTextField(
                    query,
                    { query = it },
                    label = { Text("Search city") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        scope.launch {
                            searching = true
                            error = null
                            results = emptyList()
                            try {
                                require(query.trim().length >= 2) {
                                    "Enter at least two characters"
                                }
                                val encoded = URLEncoder.encode(query.trim(), "UTF-8")
                                if (provider == Provider.ALADHAN) {
                                    val a =
                                        getJson(
                                                "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=8&language=en&format=json"
                                            )
                                            .optJSONArray("results")
                                    results =
                                        if (a == null) emptyList()
                                        else
                                            (0 until a.length()).map { i ->
                                                val j = a.getJSONObject(i)
                                                Place(
                                                    name =
                                                        listOf(
                                                                j.getString("name"),
                                                                j.optString("admin1"),
                                                                j.optString("country"),
                                                            )
                                                            .filter { it.isNotBlank() }
                                                            .distinct()
                                                            .joinToString(", "),
                                                    latitude = j.getDouble("latitude"),
                                                    longitude = j.getDouble("longitude"),
                                                    timezone = j.getString("timezone"),
                                                )
                                            }
                                } else {
                                    val a =
                                        getJson(
                                                "https://api.myquran.com/v2/sholat/kota/cari/$encoded"
                                            )
                                            .optJSONArray("data")
                                    results =
                                        if (a == null) emptyList()
                                        else
                                            (0 until a.length()).map { i ->
                                                val j = a.getJSONObject(i)
                                                Place(
                                                    name = j.getString("lokasi"),
                                                    latitude = 0.0,
                                                    longitude = 0.0,
                                                    timezone = "Asia/Jakarta",
                                                    provider = Provider.MYQURAN,
                                                    myQuranId = j.getString("id"),
                                                )
                                            }
                                }
                                if (results.isEmpty())
                                    error = "No matching cities. Try another spelling."
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                error = e.message ?: "City search failed"
                            } finally {
                                searching = false
                            }
                        }
                    },
                    enabled = !searching,
                ) {
                    Text(if (searching) "Searching…" else "Search")
                }
                results.forEach { p ->
                    TextButton({
                        draft = if (original == null) p else p.copy(id = original.id)
                        name = p.name
                        lat = if (p.provider == Provider.MYQURAN) "" else p.latitude.toString()
                        lon = if (p.provider == Provider.MYQURAN) "" else p.longitude.toString()
                        tz = p.timezone
                        results = emptyList()
                        manual = p.provider == Provider.MYQURAN
                    }) {
                        Text(p.name)
                    }
                }
                if (provider == Provider.ALADHAN)
                    TextButton({ manual = !manual }) {
                        Text(if (manual) "Hide coordinates" else "Enter coordinates manually")
                    }
                if (draft != null || manual || original != null) {
                    OutlinedTextField(
                        name,
                        { name = it },
                        label = { Text("Place name") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (manual || provider == Provider.MYQURAN) {
                        if (provider == Provider.MYQURAN)
                            SmallText(
                                "Confirm this city's IANA timezone and coordinates. MyQuran city search does not supply them; coordinates are used for Qibla previews."
                            )
                        OutlinedTextField(
                            lat,
                            { lat = it },
                            label = { Text("Latitude") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            lon,
                            { lon = it },
                            label = { Text("Longitude") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            tz,
                            { tz = it },
                            label = { Text("IANA timezone, e.g. Asia/Jakarta") },
                            singleLine = true,
                        )
                    }
                    val p =
                        draft ?: Place(name = name, latitude = 0.0, longitude = 0.0, timezone = tz)
                    if (provider == Provider.ALADHAN) {
                        Choice(
                            "Calculation method",
                            methods.find { it.first == p.method }?.second ?: "Method ${p.method}",
                            methods.map { it.first.toString() to it.second },
                        ) {
                            draft = p.copy(method = it.toInt())
                        }
                        Choice(
                            "Asr calculation",
                            if (p.school == 0) "Standard" else "Hanafi",
                            listOf("0" to "Standard · Shafi / Maliki / Hanbali", "1" to "Hanafi"),
                        ) {
                            draft = p.copy(school = it.toInt())
                        }
                        Choice(
                            "High latitudes",
                            mapOf(1 to "Middle of night", 2 to "One seventh", 3 to "Angle based")[
                                p.highLatitude] ?: "Angle based",
                            listOf(
                                "1" to "Middle of night",
                                "2" to "One seventh",
                                "3" to "Angle based",
                            ),
                        ) {
                            draft = p.copy(highLatitude = it.toInt())
                        }
                        OutlinedTextField(
                            p.offsets,
                            { draft = p.copy(offsets = it) },
                            label = { Text("Minute adjustments · 9 comma-separated values") },
                            supportingText = {
                                Text(
                                    "Imsak, Fajr, Sunrise, Dhuhr, Asr, Maghrib, Sunset, Isha, Midnight"
                                )
                            },
                        )
                    }
                    Text(
                        "Forbidden-time precaution windows",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    SmallText(
                        "Editable reminders around solar events; these minute defaults are estimates, not a religious ruling. Dhuhr is used as a noon proxy."
                    )
                    NumberSetting("After sunrise (minutes)", p.sunriseMinutes, 0..30) {
                        draft = p.copy(sunriseMinutes = it)
                    }
                    NumberSetting("Before Dhuhr (minutes)", p.noonMinutes, 0..20) {
                        draft = p.copy(noonMinutes = it)
                    }
                    NumberSetting("Before sunset (minutes)", p.sunsetMinutes, 0..30) {
                        draft = p.copy(sunsetMinutes = it)
                    }
                    NumberSetting("Ramadan date shift (days)", p.ramadanShift, -2..2) {
                        draft = p.copy(ramadanShift = it)
                    }
                    ReminderEditor(p) { draft = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                try {
                    val latitude = lat.toDouble()
                    val longitude = lon.toDouble()
                    require(name.isNotBlank()) { "Enter a place name" }
                    require(latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                        "Check latitude and longitude"
                    }
                    ZoneId.of(tz.trim())
                    val p =
                        draft
                            ?: Place(
                                name = name,
                                latitude = latitude,
                                longitude = longitude,
                                timezone = tz.trim(),
                            )
                    require(
                        p.offsets.split(",").size == 9 &&
                            p.offsets.split(",").all { it.trim().toIntOrNull() in -120..120 }
                    ) {
                        "Enter nine adjustments between -120 and 120"
                    }
                    if (provider == Provider.MYQURAN) {
                        require(p.myQuranId.isNotEmpty()) { "Search and choose a MyQuran city" }
                        require(
                            tz.trim() in listOf("Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura")
                        ) {
                            "Choose this Indonesian city's timezone"
                        }
                    }
                    save(
                        p.copy(
                            name = name.trim(),
                            latitude = latitude,
                            longitude = longitude,
                            timezone = tz.trim(),
                            provider = provider,
                        )
                    )
                } catch (e: Exception) {
                    error = e.message ?: "Check place details"
                }
            }) {
                Text("Save place")
            }
        },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } },
    )
}
