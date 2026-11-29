package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PrismTrustColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = Color(0xFF00363A),
    primaryContainer = NeonCyanContainer,
    onPrimaryContainer = NeonCyanBright,
    secondary = EmeraldGreen,
    onSecondary = Color.Black,
    secondaryContainer = EmeraldGreenContainer,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = AmberWarning,
    background = DarkBg,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = DarkSurfaceBorder,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonErrorContainer
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PrismTrustColorScheme,
        typography = Typography,
        content = content
    )
}
