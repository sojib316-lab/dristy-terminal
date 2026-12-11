package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DristyDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = NavyAbyss,
    primaryContainer = EmeraldDim,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = CyanAccent,
    onSecondary = NavyAbyss,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = AmberWarning,
    onTertiary = NavyAbyss,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = Color(0xFFFEF3C7),
    error = CoralDanger,
    onError = Color.White,
    errorContainer = CoralContainer,
    onErrorContainer = Color(0xFFFECACA),
    background = NavyAbyss,
    onBackground = SlateText,
    surface = NavyDeep,
    onSurface = SlateText,
    surfaceVariant = NavyCard,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = NavyAbyss,
    surfaceContainerLow = NavyDeep,
    surfaceContainer = NavyCard,
    surfaceContainerHigh = NavyElevated,
    surfaceContainerHighest = Color(0xFF1C2E52),
    outline = NavyBorder,
    outlineVariant = Color(0xFF192742)
)

private val DristyLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    background = LightBackground,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightMuted,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0)
)

val DristyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DristyTerminalTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DristyDarkColorScheme else DristyLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DristyTypography,
        shapes = DristyShapes,
        content = content
    )
}
