package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = OnTerracottaContainer,
    secondary = ChildATeal,
    onSecondary = Color.White,
    secondaryContainer = ChildATealContainer,
    onSecondaryContainer = ChildATealDark,
    tertiary = ChildBRose,
    onTertiary = Color.White,
    tertiaryContainer = ChildBRoseContainer,
    onTertiaryContainer = ChildBRoseDark,
    background = CreamLinen,
    onBackground = WarmCharcoal,
    surface = WarmWhite,
    onSurface = WarmCharcoal,
    surfaceVariant = SoftIvory,
    onSurfaceVariant = MutedUmber,
    outline = WarmBorder,
    outlineVariant = WarmBorder,
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRedContainer,
    onErrorContainer = AlertRed,
)

private val DarkColorScheme = darkColorScheme(
    primary = TerracottaSoft,
    onPrimary = Color(0xFF4F1D0E),
    primaryContainer = Color(0xFF6F2B16),
    onPrimaryContainer = TerracottaContainer,
    secondary = ChildATealSoft,
    onSecondary = Color(0xFF06353E),
    secondaryContainer = Color(0xFF154E5A),
    onSecondaryContainer = ChildATealContainer,
    tertiary = ChildBRoseSoft,
    onTertiary = Color(0xFF561830),
    tertiaryContainer = Color(0xFF7B2846),
    onTertiaryContainer = ChildBRoseContainer,
    background = DeepEspresso,
    onBackground = WarmSandText,
    surface = DarkSurface,
    onSurface = WarmSandText,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = MutedSandText,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KyUcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // Keep intentional warm keepsake palette across all Android versions
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
