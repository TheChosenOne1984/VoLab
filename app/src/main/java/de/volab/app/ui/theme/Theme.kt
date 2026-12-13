package de.volab.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Friendly, high-contrast palette (all text/background pairs meet WCAG AA).
private val Teal = Color(0xFF1F6B5B)
private val TealLight = Color(0xFF9FD8C6)
private val Sun = Color(0xFFFFC94D)
private val Coral = Color(0xFFB4442D)

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8F0E2),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF7A5900),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6A8),
    onSecondaryContainer = Color(0xFF261A00),
    tertiary = Color(0xFF3F5AA8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDBE1FF),
    onTertiaryContainer = Color(0xFF001550),
    error = Coral,
    errorContainer = Color(0xFFFFDAD3),
    onErrorContainer = Color(0xFF3D0600),
    background = Color(0xFFFDF8F2),
    onBackground = Color(0xFF1D1B18),
    surface = Color(0xFFFDF8F2),
    onSurface = Color(0xFF1D1B18),
    surfaceVariant = Color(0xFFE6E2D9),
    onSurfaceVariant = Color(0xFF48463F),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F2EA),
    surfaceContainer = Color(0xFFF2ECE4),
    surfaceContainerHigh = Color(0xFFECE6DE),
    surfaceContainerHighest = Color(0xFFE6E1D9),
    outline = Color(0xFF79766E),
)

private val DarkColors = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005143),
    onPrimaryContainer = Color(0xFFC8F0E2),
    secondary = Sun,
    onSecondary = Color(0xFF402D00),
    secondaryContainer = Color(0xFF5C4200),
    onSecondaryContainer = Color(0xFFFFE6A8),
    tertiary = Color(0xFFB4C5FF),
    onTertiary = Color(0xFF0E2A78),
    error = Color(0xFFFFB4A6),
    background = Color(0xFF151412),
    onBackground = Color(0xFFE8E2DA),
    surface = Color(0xFF151412),
    onSurface = Color(0xFFE8E2DA),
    surfaceVariant = Color(0xFF48463F),
    onSurfaceVariant = Color(0xFFCAC6BC),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun VoLabTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // Dynamic colour is intentionally not used: a stable, tested high-contrast palette is
    // easier for children and guarantees contrast.
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        shapes = AppShapes,
        content = content,
    )
}
