package com.skydivephone.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SkyBg = Color(0xFF0B0E14)
val SkySurface = Color(0xFF131926)
val SkySurfaceElevated = Color(0xFF1A2233)
val SkyBorder = Color(0xFF26334D)
val SkyAccent = Color(0xFF4DA3FF)
val SkyAccentSoft = Color(0xFF8CC5FF)
val SkyPearl = Color(0xFFF2F7FF)
val SkyMuted = Color(0xFF8FA3BF)
val SkyDanger = Color(0xFFFF5D6C)
val SkySuccess = Color(0xFF34D399)
val SkyWarning = Color(0xFFFBBF24)

private val SkyDarkColors = darkColorScheme(
    primary = SkyAccent,
    onPrimary = SkyBg,
    secondary = SkyAccentSoft,
    background = SkyBg,
    onBackground = SkyPearl,
    surface = SkySurface,
    onSurface = SkyPearl,
    surfaceVariant = SkySurfaceElevated,
    onSurfaceVariant = SkyMuted,
    outline = SkyBorder,
    error = SkyDanger
)

@Composable
fun SkyDiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkyDarkColors,
        content = content
    )
}
