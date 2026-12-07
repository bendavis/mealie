package io.mealie.mise.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Mise Ceramic (Light) & Obsidian (Dark) + Signal Persimmon
val MisePersimmonLight = Color(0xFFE85D04)
val MisePersimmonDark = Color(0xFFFF7A2F)

private val CeramicLightColors = lightColorScheme(
    primary = MisePersimmonLight,
    onPrimary = Color.White,
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0x1F0F172A),
)

private val ObsidianDarkColors = darkColorScheme(
    primary = MisePersimmonDark,
    onPrimary = Color(0xFF0B0D10),
    background = Color(0xFF0B0D10),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF13161C),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1B2028),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0x26FFFFFF),
)

@Composable
fun MiseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) ObsidianDarkColors else CeramicLightColors,
        content = content,
    )
}
