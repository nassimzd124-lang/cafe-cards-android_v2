package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class CafeExtraColors(
    val backgroundGlow: Color,
    val cardBorder: Color,
    val goldPressed: Color,
    val statusGreen: Color,
    val statusAmber: Color,
    val statusBlue: Color,
    val isDark: Boolean
)

val LocalCafeColors = staticCompositionLocalOf {
    CafeExtraColors(
        backgroundGlow = DarkBackgroundGlow,
        cardBorder = DarkBorder,
        goldPressed = DarkGoldPressed,
        statusGreen = StatusGreen,
        statusAmber = StatusAmber,
        statusBlue = StatusBlue,
        isDark = true
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = DarkGold,
    onPrimary = DarkOnGold,
    primaryContainer = DarkGoldContainer,
    onPrimaryContainer = DarkGold,
    secondary = StatusGreen,
    onSecondary = DarkOnGold,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceVariant,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = StatusRed,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = LightGold,
    onPrimary = LightOnGold,
    primaryContainer = LightGoldContainer,
    onPrimaryContainer = LightGold,
    secondary = StatusGreen,
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceVariant,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = StatusRed,
    onError = Color.White
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AwraqAlMaqhaTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extras = if (darkTheme) {
        CafeExtraColors(
            backgroundGlow = DarkBackgroundGlow,
            cardBorder = DarkBorder,
            goldPressed = DarkGoldPressed,
            statusGreen = StatusGreen,
            statusAmber = StatusAmber,
            statusBlue = StatusBlue,
            isDark = true
        )
    } else {
        CafeExtraColors(
            backgroundGlow = LightBackgroundGlow,
            cardBorder = LightBorder,
            goldPressed = LightGoldPressed,
            statusGreen = StatusGreen,
            statusAmber = StatusAmber,
            statusBlue = StatusBlue,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalCafeColors provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
