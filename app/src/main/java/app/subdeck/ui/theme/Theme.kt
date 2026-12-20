package app.subdeck.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    primary = Color(0xFF8AB4FF),
    onPrimary = Color(0xFF0B1A33),
    primaryContainer = Color(0xFF26324A),
    onPrimaryContainer = Color(0xFFD8E2FF),
    secondary = Color(0xFFFFC857),
    onSecondary = Color(0xFF2B1F00),
    secondaryContainer = Color(0xFF4A3B12),
    onSecondaryContainer = Color(0xFFFFE6A8),
    background = Color(0xFF111318),
    surface = Color(0xFF111318),
    surfaceVariant = Color(0xFF22262E),
    surfaceContainer = Color(0xFF1A1D23),
    surfaceContainerHigh = Color(0xFF22262E),
    surfaceContainerHighest = Color(0xFF2B2F38),
    surfaceContainerLow = Color(0xFF16181D),
    outline = Color(0xFF5A6070),
    outlineVariant = Color(0xFF353A45),
)

private val Light = lightColorScheme(
    primary = Color(0xFF2F5DB8),
    secondary = Color(0xFF8A6100),
    primaryContainer = Color(0xFFD8E2FF),
    secondaryContainer = Color(0xFFFFE6A8),
)

@Composable
fun SubDeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Typography(),
        content = content,
    )
}
