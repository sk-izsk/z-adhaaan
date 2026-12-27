package com.zsk.adhaan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// An equinox day, only to draw the curve before there is a place to calculate for.
private val SampleSun = SunTimes(375, 1100, listOf(290, 740, 935, 1100, 1185), emptyList())

/** First launch, shown while there are no places. */
@Composable
fun Welcome(onSettings: () -> Unit, onAdd: () -> Unit) {
    val sky = skyAt(null, 0).towards(LocalWallpaperAccent.current)
    val black = MaterialTheme.colorScheme.background == Color.Black
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (black) listOf(Color.Black, Color.Black) else listOf(sky.top, sky.bottom)
                    )
                )
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
        ) {
            Box(Modifier.align(Alignment.End).padding(6.dp)) {
                IconAction(Icons.Outlined.Settings, "Settings", onSettings)
            }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 56.dp)) {
                Text(
                    "Your day, in good time.",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(14.dp))
                Text("Add a place to see prayer times and Ramadan calendars. No account. No ads.")
                Spacer(Modifier.height(26.dp))
                Button(onAdd, Modifier.heightIn(min = 48.dp)) { Text("Add your first place") }
            }
            SunPath(
                SampleSun,
                330,
                Color(0xFFFFBF5E),
                { 1f },
                Modifier.fillMaxWidth().height(120.dp),
            )
        }
    }
}
