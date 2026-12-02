package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = LightMyBubble,
    onPrimaryContainer = LightInk,
    secondary = EmeraldAccentLight,
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = Color(0xFFF0F2F5),
    onSurfaceVariant = LightMutedInk,
    outline = LightDivider,
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = Color(0xFF0B141A),
    primaryContainer = DarkMyBubble,
    onPrimaryContainer = DarkInk,
    secondary = EmeraldAccentLight,
    onSecondary = Color(0xFF0B141A),
    background = DarkSurface,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkHeaderSurface,
    onSurfaceVariant = DarkMutedInk,
    outline = DarkDivider,
)

object BartaTheme {
    val colors: BartaSemanticColors
        @Composable
        get() = LocalBartaColors.current
}

@Composable
fun BartaChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkBartaColors else LightBartaColors

    CompositionLocalProvider(LocalBartaColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BartaTypography,
            content = content,
        )
    }
}
