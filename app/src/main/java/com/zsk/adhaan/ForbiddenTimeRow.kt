package com.zsk.adhaan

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.ZoneId

@Composable
fun ForbiddenTimeRow(window: TimeWindow, timezone: String, twelveHour: Boolean, active: Boolean) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val accent = if (dark) Color(0xFFFFCB77) else Color(0xFF7B3E00)
    val background =
        if (dark) {
            if (active) Color(0xFF573313) else Color(0xFF332919)
        } else {
            if (active) Color(0xFFFFD694) else Color(0xFFFFEBC6)
        }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = background,
        border =
            BorderStroke(
                if (active) 2.dp else 1.dp,
                accent.copy(alpha = if (active) .9f else .45f),
            ),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.WarningAmber, null, tint = accent, modifier = Modifier.size(26.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (active) "Forbidden-time precaution · Active now"
                    else "Forbidden-time precaution",
                    color = accent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${formatTime(window.start.atZone(ZoneId.of(timezone)).toLocalTime(),twelveHour)} – ${formatTime(window.end.atZone(ZoneId.of(timezone)).toLocalTime(),twelveHour)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                )
                Text(window.label, color = accent, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
