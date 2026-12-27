package com.zsk.adhaan

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.ZoneId

/** A slim line between the prayers that grows into a card while the window is active. */
@Composable
fun ForbiddenTimeRow(window: TimeWindow, timezone: String, twelveHour: Boolean, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    val zone = ZoneId.of(timezone)
    val range =
        listOf(window.start, window.end).joinToString(" to ") {
            formatTime(it.atZone(zone).toLocalTime(), twelveHour)
        }
    Surface(
        Modifier.fillMaxWidth().animateContentSize().semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(14.dp),
        color = if (active) colors.tertiaryContainer else Color.Transparent,
        contentColor = if (active) colors.onTertiaryContainer else colors.tertiary,
        border = if (active) BorderStroke(1.5.dp, colors.tertiary) else null,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = if (active) 9.dp else 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.WarningAmber, null, Modifier.size(if (active) 22.dp else 16.dp))
            }
            if (active)
                Column {
                    Text(
                        "Forbidden-time precaution, active now",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "${window.label}, $range",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            else {
                Text(
                    window.label,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(range, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
