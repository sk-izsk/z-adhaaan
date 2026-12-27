package com.zsk.adhaan

import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val LightSwatch = Color(0xFFF0F6F3)
private val DarkSwatch = Color(0xFF09171D)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: Settings,
    onDismiss: () -> Unit,
    onChange: ((Settings) -> Settings) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismiss, sheetState = sheet) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Appearance & preferences", style = MaterialTheme.typography.titleLarge)
            Row(
                Modifier.padding(vertical = 6.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeSwatch(
                    "System",
                    Brush.linearGradient(.5f to LightSwatch, .5f to DarkSwatch),
                    Appearance.SYSTEM,
                    settings.appearance,
                    onChange,
                )
                ThemeSwatch(
                    "Light",
                    solid(LightSwatch),
                    Appearance.LIGHT,
                    settings.appearance,
                    onChange,
                )
                ThemeSwatch(
                    "Dark",
                    solid(DarkSwatch),
                    Appearance.DARK,
                    settings.appearance,
                    onChange,
                )
                ThemeSwatch(
                    "AMOLED, true black",
                    solid(Color.Black),
                    Appearance.AMOLED,
                    settings.appearance,
                    onChange,
                )
            }
            if (Build.VERSION.SDK_INT >= 31) {
                ToggleRow("Match wallpaper colours", settings.wallpaper) { on ->
                    onChange { it.copy(wallpaper = on) }
                }
                SmallText("Colours the app and its widgets from your wallpaper.")
            }
            ToggleRow("12-hour clock", settings.twelveHour) { on ->
                onChange { it.copy(twelveHour = on) }
            }
            ToggleRow("Notification vibration", settings.vibration) { on ->
                onChange { it.copy(vibration = on) }
            }
            SmallText(
                "Ad-free. Your places stay on this device. Calendar requests go to the chosen provider; city searches use Open-Meteo / GeoNames."
            )
            SmallText("Material Design icons, Google, Apache 2.0. Built with help from AI tools.")
            Button(
                { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } },
                Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 48.dp),
            ) {
                Text("Done")
            }
        }
    }
}

private fun solid(color: Color) = Brush.linearGradient(listOf(color, color))

@Composable
private fun RowScope.ThemeSwatch(
    title: String,
    fill: Brush,
    value: Appearance,
    selected: Appearance,
    onChange: ((Settings) -> Settings) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val on = value == selected
    Column(
        Modifier.weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .selectable(on, role = Role.RadioButton) { onChange { it.copy(appearance = value) } }
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .height(52.dp)
                .background(fill, RoundedCornerShape(14.dp))
                .border(
                    if (on) 3.dp else 1.dp,
                    if (on) colors.primary else colors.outline,
                    RoundedCornerShape(14.dp),
                )
        )
        Text(
            title,
            color = if (on) colors.primary else colors.onSurface,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}
