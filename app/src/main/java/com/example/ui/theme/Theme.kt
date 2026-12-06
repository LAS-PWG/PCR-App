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
    primary = UtilityCobalt,
    onPrimary = Color.White,
    primaryContainer = UtilityCobaltContainer,
    onPrimaryContainer = OnUtilityCobaltContainer,
    secondary = SafetyAmber,
    onSecondary = Color.White,
    secondaryContainer = SafetyAmberContainer,
    onSecondaryContainer = OnSafetyAmberContainer,
    tertiary = GridTeal,
    onTertiary = Color.White,
    tertiaryContainer = GridTealContainer,
    onTertiaryContainer = OnGridTealContainer,
    error = SignalCrimson,
    onError = Color.White,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = OnSignalCrimsonContainer,
    background = DraftingPaperBg,
    onBackground = InkPrimary,
    surface = DraftingSurface,
    onSurface = InkPrimary,
    surfaceVariant = DraftingSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = DraftingOutline,
    outlineVariant = DraftingOutlineVariant
)

private val DarkColorScheme = darkColorScheme(
    primary = CobaltLightForDark,
    onPrimary = UtilityCobaltDark,
    primaryContainer = CobaltContainerForDark,
    onPrimaryContainer = Color.White,
    secondary = AmberLightForDark,
    onSecondary = OnSafetyAmberContainer,
    secondaryContainer = AmberContainerForDark,
    onSecondaryContainer = SafetyAmberContainer,
    tertiary = TealLightForDark,
    onTertiary = OnGridTealContainer,
    tertiaryContainer = TealContainerForDark,
    onTertiaryContainer = GridTealContainer,
    error = CrimsonLightForDark,
    onError = OnSignalCrimsonContainer,
    errorContainer = CrimsonContainerForDark,
    onErrorContainer = SignalCrimsonContainer,
    background = NightSlateBg,
    onBackground = NightInkPrimary,
    surface = NightSlateSurface,
    onSurface = NightInkPrimary,
    surfaceVariant = NightSlateSurfaceVariant,
    onSurfaceVariant = NightInkSecondary,
    outline = NightOutline,
    outlineVariant = NightOutlineVariant
)

val PoleReportShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PoleReportTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PoleReportTypography,
        shapes = PoleReportShapes,
        content = content
    )
}
