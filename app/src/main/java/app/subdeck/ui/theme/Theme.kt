package app.subdeck.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «Студийная» тема: графитовый фон, один тёплый акцент (янтарь), спокойные серые.
 * Всегда тёмная — как у видеоредакторов, чтобы не слепить рядом с кадром.
 */
private val Studio = darkColorScheme(
    primary = Color(0xFFFFB547),
    onPrimary = Color(0xFF2A1A00),
    primaryContainer = Color(0xFF3D2C0E),
    onPrimaryContainer = Color(0xFFFFDDA8),
    secondary = Color(0xFF8FB3FF),
    onSecondary = Color(0xFF0B1A33),
    secondaryContainer = Color(0xFF22304A),
    onSecondaryContainer = Color(0xFFD6E2FF),
    tertiary = Color(0xFF7EE0C3),
    onTertiary = Color(0xFF00382B),
    background = Color(0xFF0E0F12),
    onBackground = Color(0xFFE8E9EC),
    surface = Color(0xFF0E0F12),
    onSurface = Color(0xFFE8E9EC),
    surfaceVariant = Color(0xFF22262C),
    onSurfaceVariant = Color(0xFF9AA0AA),
    surfaceContainerLowest = Color(0xFF09090B),
    surfaceContainerLow = Color(0xFF131519),
    surfaceContainer = Color(0xFF181B20),
    surfaceContainerHigh = Color(0xFF1F2329),
    surfaceContainerHighest = Color(0xFF282C33),
    surfaceBright = Color(0xFF30353D),
    inverseSurface = Color(0xFFE8E9EC),
    inverseOnSurface = Color(0xFF181B20),
    inversePrimary = Color(0xFF8A5A00),
    outline = Color(0xFF4A505A),
    outlineVariant = Color(0xFF2A2E35),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3A0000),
    scrim = Color(0xFF000000),
)

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val base = Typography()
private val StudioTypography = base.copy(
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = base.labelSmall.copy(letterSpacing = 0.3.sp),
)

/** Моноширинные стили для таймкодов. */
object Mono {
    val large = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 17.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    val medium = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, letterSpacing = 0.sp)
    val small = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 0.sp)
}

/** Цвета вне ролей M3: предупреждения CPS. */
object StudioColors {
    val warn = Color(0xFFFFC857)
    val bad = Color(0xFFFF6B6B)
}

@Composable
fun SubDeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Studio,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content,
    )
}
