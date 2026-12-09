package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorElevatedHighest = androidx.compose.ui.graphics.Color(0xFF262E3F)

private val CinemaDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = OnElectricBlue,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueBright,
    secondary = ElectricBlueBright,
    onSecondary = CinemaBlack,
    secondaryContainer = CinemaElevated,
    onSecondaryContainer = CinemaWhite,
    tertiary = CinemaAmber,
    onTertiary = CinemaBlack,
    background = CinemaBlack,
    onBackground = CinemaWhite,
    surface = CinemaSurface,
    onSurface = CinemaWhite,
    surfaceVariant = CinemaCharcoal,
    onSurfaceVariant = CinemaTextSecondary,
    surfaceContainerLowest = CinemaBlack,
    surfaceContainerLow = CinemaSurface,
    surfaceContainer = CinemaCharcoal,
    surfaceContainerHigh = CinemaElevated,
    surfaceContainerHighest = ColorElevatedHighest,
    outline = CinemaOutline,
    outlineVariant = CinemaOutlineSubtle,
    error = CinemaDanger,
    onError = CinemaWhite
)

val CinemaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun V60CinemaProTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CinemaDarkColorScheme,
        typography = CinemaTypography,
        shapes = CinemaShapes,
        content = content
    )
}
