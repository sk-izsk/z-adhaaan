package com.zsk.adhaan

import android.R.color as system
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

private val Mint = Color(0xFF70E2C3)
private val Gold = Color(0xFFFFD18C)

/** Tertiary is reserved for the amber precaution windows. */
private fun darkColors(amoled: Boolean): ColorScheme {
    val background = if (amoled) Color.Black else Color(0xFF09171D)
    val surface = if (amoled) Color(0xFF101313) else Color(0xFF13272E)
    val raised = if (amoled) Color(0xFF1B2322) else Color(0xFF1D363E)
    val ink = Color(0xFFF0F6F4)
    return darkColorScheme(
        primary = Mint,
        onPrimary = Color(0xFF00382D),
        primaryContainer = Color(0xFF163E34),
        onPrimaryContainer = Mint,
        secondary = Gold,
        onSecondary = Color(0xFF3A2500),
        secondaryContainer = raised,
        onSecondaryContainer = ink,
        tertiary = Color(0xFFFFCB77),
        onTertiary = Color(0xFF3A2500),
        tertiaryContainer = Color(0xFF33291A),
        onTertiaryContainer = Color(0xFFFFCB77),
        background = background,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = raised,
        onSurfaceVariant = Color(0xFFADBFBF),
        surfaceTint = Mint,
        surfaceDim = background,
        surfaceBright = raised,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = raised,
        inverseSurface = ink,
        inverseOnSurface = Color(0xFF142A29),
        inversePrimary = Color(0xFF006B55),
        outline = Color(0xFF7C9494),
        outlineVariant = if (amoled) Color(0xFF232C2B) else Color(0xFF29414A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
    )
}

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF006B55),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD5EFE3),
        onPrimaryContainer = Color(0xFF00513F),
        secondary = Color(0xFF805500),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFDCEBE5),
        onSecondaryContainer = Color(0xFF142A29),
        tertiary = Color(0xFF7B3E00),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFEBC6),
        onTertiaryContainer = Color(0xFF7B3E00),
        background = Color(0xFFF0F6F3),
        onBackground = Color(0xFF142A29),
        surface = Color.White,
        onSurface = Color(0xFF142A29),
        surfaceVariant = Color(0xFFDCEBE5),
        onSurfaceVariant = Color(0xFF455C59),
        surfaceTint = Color(0xFF006B55),
        surfaceDim = Color(0xFFDCEBE5),
        surfaceBright = Color.White,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color.White,
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xFFDCEBE5),
        inverseSurface = Color(0xFF142A29),
        inverseOnSurface = Color(0xFFF0F6F3),
        inversePrimary = Mint,
        outline = Color(0xFF667C77),
        outlineVariant = Color(0xFFCBDAD5),
        error = Color(0xFFBA1A1A),
        onError = Color.White,
    )

// Digits of equal width keep columns of times aligned and stop the countdown shifting.
private fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

private val AppTypography =
    Typography().run {
        copy(
            displayMedium = displayMedium.tabular().copy(fontWeight = FontWeight.Light),
            headlineSmall = headlineSmall.tabular(),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = titleMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
            bodyLarge = bodyLarge.tabular(),
            bodyMedium = bodyMedium.tabular(),
            bodySmall = bodySmall.tabular(),
        )
    }

/** The wallpaper's main colour while the app follows it, otherwise null. */
val LocalWallpaperAccent = staticCompositionLocalOf<Color?> { null }

/** The system's wallpaper colours in the roles this app uses. Precautions stay amber. */
@RequiresApi(31)
private fun wallpaperColors(context: Context, dark: Boolean, amoled: Boolean): ColorScheme {
    val wall = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val own = if (dark) darkColors(amoled) else LightColors
    val background = if (amoled) Color.Black else if (dark) wall.surface else wall.surfaceContainer
    val surface =
        if (amoled) wall.surfaceContainerLow
        else if (dark) wall.surfaceContainer else wall.surfaceContainerLowest
    val raised = if (amoled) wall.surfaceContainer else wall.surfaceContainerHighest
    fun palette(day: Int, night: Int) = Color(context.getColor(if (dark) night else day))
    return wall.copy(
        // Straight from the palette: primary icons sit on these and must stay readable.
        primaryContainer = palette(system.system_accent1_100, system.system_accent1_700),
        onPrimaryContainer = palette(system.system_accent1_900, system.system_accent1_100),
        secondaryContainer = palette(system.system_accent2_100, system.system_accent2_700),
        onSecondaryContainer = palette(system.system_accent2_900, system.system_accent2_100),
        tertiary = own.tertiary,
        onTertiary = own.onTertiary,
        tertiaryContainer = own.tertiaryContainer,
        onTertiaryContainer = own.onTertiaryContainer,
        background = background,
        surface = surface,
        surfaceVariant = raised,
        surfaceContainerLowest = if (dark) background else surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = raised,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdhaanTheme(settings: Settings, content: @Composable () -> Unit) {
    val amoled = settings.appearance == Appearance.AMOLED
    val dark =
        when (settings.appearance) {
            Appearance.LIGHT -> false
            Appearance.SYSTEM -> isSystemInDarkTheme()
            else -> true
        }
    val context = LocalContext.current
    val wallpaper = settings.wallpaper && Build.VERSION.SDK_INT >= 31
    // The configuration changes along with the wallpaper colours.
    val configuration = LocalConfiguration.current
    val colors =
        remember(configuration, dark, amoled, wallpaper) {
            if (wallpaper) wallpaperColors(context, dark, amoled)
            else if (dark) darkColors(amoled) else LightColors
        }
    val accent = if (wallpaper) colorResource(system.system_accent1_500) else null
    CompositionLocalProvider(LocalWallpaperAccent provides accent) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            content = content,
        )
    }
}
