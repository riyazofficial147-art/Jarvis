package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val JarvisDarkColorScheme = darkColorScheme(
    primary = ArcCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = ArcCyanDim,
    onPrimaryContainer = ArcCyanGlow,
    secondary = StarkGold,
    onSecondary = ObsidianVoid,
    secondaryContainer = StarkGoldDim,
    onSecondaryContainer = StarkGold,
    tertiary = TelemetryEmerald,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = IceWhite,
    surface = DeepHudSurface,
    onSurface = IceWhite,
    surfaceVariant = ElevatedHudPanel,
    onSurfaceVariant = HudSlateText,
    outline = HudBorderCyan,
    outlineVariant = HudCardHighlight,
    error = AlertCrimson,
    onError = IceWhite
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun JarvisHudTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
