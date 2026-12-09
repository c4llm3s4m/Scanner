package com.siam.perpradarscanner.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val PerpRadarDarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = LightText,
    secondary = CyanAbsorption,
    onSecondary = AppBackground,
    tertiary = GoldNeutral,
    background = AppBackground,
    onBackground = LightText,
    surface = DebugPanelBg,
    onSurface = LightText,
    surfaceVariant = CardBackground,
    onSurfaceVariant = GrayText,
    outline = ElevatedBorder,
    error = CoralNegative,
    onError = LightText
)

@Composable
fun PerpRadarScannerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PerpRadarDarkColorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = Typography,
        content = content
    )
}
