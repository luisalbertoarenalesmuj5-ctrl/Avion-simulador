package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CockpitColorScheme = darkColorScheme(
    primary = AvionicsCyan,
    onPrimary = SkyVoid,
    primaryContainer = AvionicsCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = SafeEmerald,
    onSecondary = SkyVoid,
    secondaryContainer = SafeEmeraldContainer,
    onSecondaryContainer = SafeEmerald,
    tertiary = CautionAmber,
    onTertiary = SkyVoid,
    tertiaryContainer = CautionAmberContainer,
    onTertiaryContainer = CautionAmber,
    error = StallCrimson,
    onError = TextPrimary,
    errorContainer = StallCrimsonContainer,
    onErrorContainer = StallCrimson,
    background = SkyVoid,
    onBackground = TextPrimary,
    surface = CockpitSlate,
    onSurface = TextPrimary,
    surfaceVariant = CockpitPanel,
    onSurfaceVariant = TextSecondary,
    outline = CockpitOutline,
    outlineVariant = CockpitPanelElevated
)

val AviationShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun AvionSimulatorTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CockpitColorScheme,
        typography = AviationTypography,
        shapes = AviationShapes,
        content = content
    )
}
