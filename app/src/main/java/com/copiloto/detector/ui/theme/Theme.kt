package com.copiloto.detector.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CopilotoDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnCyan,
    primaryContainer = CyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = EmeraldActive,
    onSecondary = NavyVoid,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = EmeraldActive,
    tertiary = AmberWarning,
    onTertiary = NavyVoid,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberWarning,
    background = NavyVoid,
    onBackground = IceWhite,
    surface = NavySurface,
    onSurface = IceWhite,
    surfaceVariant = NavySurfaceVariant,
    onSurfaceVariant = SlateSecondary,
    surfaceContainerHighest = NavySurfaceElevated,
    outline = NavyBorder,
    outlineVariant = NavyBorder,
    error = CrimsonError,
    onError = NavyVoid,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonError
)

private val CopilotoShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun CopilotoDetectorTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CopilotoDarkColorScheme,
        typography = CopilotoTypography,
        shapes = CopilotoShapes,
        content = content
    )
}
