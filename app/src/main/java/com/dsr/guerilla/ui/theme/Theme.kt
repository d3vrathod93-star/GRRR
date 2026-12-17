package com.dsr.guerilla.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NavyDeep = Color(0xFF070B14)
val NavySurface = Color(0xFF101828)
val NavyCard = Color(0xFF17223B)
val RoyalBlue = Color(0xFF2563EB)
val CyanAccent = Color(0xFF00E5FF)
val GoldAccent = Color(0xFFF5B700)
val AlertRed = Color(0xFFFF3B5C)
val SuccessGreen = Color(0xFF00E676)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val CockpitColorScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = NavyDeep,
    secondary = GoldAccent,
    onSecondary = NavyDeep,
    tertiary = RoyalBlue,
    background = NavyDeep,
    onBackground = TextPrimary,
    surface = NavySurface,
    onSurface = TextPrimary,
    surfaceVariant = NavyCard,
    onSurfaceVariant = TextSecondary,
    error = AlertRed
)

@Composable
fun DSRxGuerillaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CockpitColorScheme,
        content = content
    )
}
