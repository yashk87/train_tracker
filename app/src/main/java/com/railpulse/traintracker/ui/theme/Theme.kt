package com.railpulse.traintracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val RailIndigo = Color(0xFF1A4B8C)
val RailTeal = Color(0xFF00796B)
val AvailableGreen = Color(0xFF1B873F)
val AvailableGreenContainer = Color(0xFFDFF6E6)
val RacAmber = Color(0xFFB45309)
val RacAmberContainer = Color(0xFFFEF3C7)
val WaitlistRed = Color(0xFFB91C1C)
val WaitlistRedContainer = Color(0xFFFEE2E2)

private val LightColors = lightColorScheme(
    primary = RailIndigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E6FA),
    onPrimaryContainer = Color(0xFF0A2548),
    secondary = RailTeal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCEAE5),
    onSecondaryContainer = Color(0xFF002924),
    background = Color(0xFFF7F9FC),
    surface = Color.White,
    surfaceVariant = Color(0xFFEBF0F7)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8BB8FF),
    onPrimary = Color(0xFF072B59),
    primaryContainer = Color(0xFF163D73),
    onPrimaryContainer = Color(0xFFD8E6FA),
    secondary = Color(0xFF66D1C2),
    onSecondary = Color(0xFF003730),
    secondaryContainer = Color(0xFF005047),
    onSecondaryContainer = Color(0xFFCCEAE5),
    background = Color(0xFF0F141B),
    surface = Color(0xFF161D26),
    surfaceVariant = Color(0xFF222B38)
)

@Composable
fun RailPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
