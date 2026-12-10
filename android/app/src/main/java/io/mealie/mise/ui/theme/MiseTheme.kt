package io.mealie.mise.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Mise Ceramic (Light) & Obsidian (Dark) + Signal Accents
val MisePersimmonLight = Color(0xFFE85D04)
val MisePersimmonDark = Color(0xFFFF7A2F)
val MiseCobaltLight = Color(0xFF2563EB)
val MiseCobaltDark = Color(0xFF60A5FA)
val MiseEmeraldLight = Color(0xFF059669)
val MiseEmeraldDark = Color(0xFF34D399)

enum class MiseAccent(val label: String, val light: Color, val dark: Color) {
    Persimmon("Persimmon", MisePersimmonLight, MisePersimmonDark),
    Cobalt("Cobalt", MiseCobaltLight, MiseCobaltDark),
    Emerald("Emerald", MiseEmeraldLight, MiseEmeraldDark),
}

@Composable
fun MiseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: MiseAccent = MiseAccent.Persimmon,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) {
        val primary = accent.dark
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF0B0D10),
            primaryContainer = primary.copy(alpha = 0.18f),
            onPrimaryContainer = primary,
            secondary = primary,
            onSecondary = Color(0xFF0B0D10),
            secondaryContainer = Color(0xFF1E242E),
            onSecondaryContainer = Color(0xFFF1F5F9),
            tertiary = Color(0xFF94A3B8),
            onTertiary = Color(0xFF0B0D10),
            tertiaryContainer = Color(0xFF1A2029),
            onTertiaryContainer = Color(0xFFE2E8F0),
            background = Color(0xFF0B0D10),
            onBackground = Color(0xFFF1F5F9),
            surface = Color(0xFF12151B),
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = Color(0xFF181C24),
            onSurfaceVariant = Color(0xFF94A3B8),
            surfaceContainerLowest = Color(0xFF0B0D10),
            surfaceContainerLow = Color(0xFF101318),
            surfaceContainer = Color(0xFF141820),
            surfaceContainerHigh = Color(0xFF1A1F29),
            surfaceContainerHighest = Color(0xFF222834),
            outline = Color(0x28FFFFFF),
            outlineVariant = Color(0x16FFFFFF),
        )
    } else {
        val primary = accent.light
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.12f),
            onPrimaryContainer = primary,
            secondary = primary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE8ECF2),
            onSecondaryContainer = Color(0xFF0F172A),
            tertiary = Color(0xFF475569),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFF1F5F9),
            onTertiaryContainer = Color(0xFF0F172A),
            background = Color(0xFFF5F6F8),
            onBackground = Color(0xFF0F172A),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF475569),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFAFBFD),
            surfaceContainer = Color(0xFFF4F6F9),
            surfaceContainerHigh = Color(0xFFECEFF4),
            surfaceContainerHighest = Color(0xFFE2E7EF),
            outline = Color(0x220F172A),
            outlineVariant = Color(0x140F172A),
        )
    }
    MaterialTheme(
        colorScheme = colors,
        content = content,
    )
}

/** Flat Swiss Utility 1dp-bordered surface matching Mise Web's aesthetic. */
@Composable
fun MiseCard(
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}
