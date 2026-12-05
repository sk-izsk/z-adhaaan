package com.zsk.adhaan

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Mint = Color(0xFF70E2C3)
val Gold = Color(0xFFFFD18C)

@Composable
fun AdhaanTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark =
        appearance == Appearance.DARK ||
            appearance == Appearance.AMOLED ||
            (appearance == Appearance.SYSTEM && isSystemInDarkTheme())
    val colors =
        if (dark)
            darkColorScheme(
                primary = Mint,
                onPrimary = Color(0xFF00382D),
                secondary = Gold,
                background =
                    if (appearance == Appearance.AMOLED) Color.Black else Color(0xFF09171D),
                surface =
                    if (appearance == Appearance.AMOLED) Color(0xFF101313) else Color(0xFF15272D),
                onSurface = Color(0xFFF0F6F4),
                onBackground = Color(0xFFF0F6F4),
                onSurfaceVariant = Color(0xFFADBFBF),
                surfaceVariant = Color(0xFF25363B),
                outline = Color(0xFF5F7879),
            )
        else
            lightColorScheme(
                primary = Color(0xFF006B55),
                onPrimary = Color.White,
                secondary = Color(0xFF805500),
                background = Color(0xFFF0F6F3),
                surface = Color(0xFFFAFFFC),
                onSurface = Color(0xFF142A29),
                onBackground = Color(0xFF142A29),
                onSurfaceVariant = Color(0xFF455C59),
                outline = Color(0xFF667C77),
            )
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
