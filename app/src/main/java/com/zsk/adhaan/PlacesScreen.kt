package com.zsk.adhaan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun PlacesScreen(
    settings: Settings,
    graph: AppGraph,
    onAdd: () -> Unit,
    onEdit: (Place) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var remove by remember { mutableStateOf<Place?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(settings.places, key = { _, p -> p.id }, contentType = { _, _ -> "place" }) {
            i,
            p ->
            PlaceCard(
                p,
                first = i == 0,
                onEdit = { onEdit(p) },
                onMoveUp = {
                    scope.launch {
                        graph.store.update { s ->
                            val list = s.places.toMutableList()
                            val at = list.indexOfFirst { it.id == p.id }
                            if (at > 0) java.util.Collections.swap(list, at, at - 1)
                            s.copy(places = list)
                        }
                    }
                },
                onRemove = { remove = p },
                Modifier.animateItem(),
            )
        }
        item(key = "add", contentType = "add") {
            Button(onAdd, Modifier.animateItem().fillMaxWidth().heightIn(min = 50.dp)) {
                Icon(Icons.Outlined.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Add a place")
            }
        }
        item(key = "notes", contentType = "notes") {
            SmallText(
                "Each place keeps its own provider, calendar and reminders. City search: GeoNames via Open-Meteo, CC BY 4.0. For a precise origin you can enter coordinates manually. MyQuran supports Indonesian cities only.",
                Modifier.animateItem().padding(horizontal = 10.dp),
            )
        }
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
private fun PlaceCard(
    p: Place,
    first: Boolean,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    val reminding = p.reminders || p.sehriReminder || p.iftarReminder
    AppCard(modifier) {
        Text(p.name, style = MaterialTheme.typography.titleMedium)
        SmallText(p.timezone)
        SmallText(p.provider.title)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onEdit) { Text("Edit") }
            Spacer(Modifier.width(12.dp))
            Icon(
                if (reminding) Icons.Outlined.NotificationsActive
                else Icons.Outlined.NotificationsOff,
                null,
                Modifier.size(16.dp),
                tint =
                    if (reminding) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SmallText(
                if (reminding) "Reminders on" else "Reminders off",
                Modifier.weight(1f).padding(start = 6.dp),
            )
            IconButton(onMoveUp, enabled = !first) {
                Icon(Icons.Outlined.KeyboardArrowUp, "Move ${p.name} up")
            }
            IconAction(Icons.Outlined.DeleteOutline, "Remove ${p.name}", onRemove)
        }
    }
}
