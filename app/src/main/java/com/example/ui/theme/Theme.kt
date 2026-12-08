package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PentagramaDarkColorScheme = darkColorScheme(
    primary = AmberStudio,
    onPrimary = OnAmber,
    primaryContainer = AmberContainer,
    onPrimaryContainer = AmberGlow,
    secondary = BronzeSecondary,
    onSecondary = OnAmber,
    secondaryContainer = BronzeContainer,
    onSecondaryContainer = IvoryText,
    tertiary = StudioSuccess,
    onTertiary = OnAmber,
    background = CharcoalDeep,
    onBackground = IvoryText,
    surface = CharcoalSurface,
    onSurface = IvoryText,
    surfaceVariant = CharcoalElevated,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = CharcoalDeep,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalElevated,
    surfaceContainerHigh = CharcoalHigh,
    outline = SlateSubtle,
    outlineVariant = CharcoalBorder,
    error = StudioError,
    onError = CharcoalDeep,
    errorContainer = StudioErrorContainer,
    onErrorContainer = StudioError
)

private val PentagramaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PentagramaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PentagramaDarkColorScheme,
        typography = PentagramaTypography,
        shapes = PentagramaShapes,
        content = content
    )
}
