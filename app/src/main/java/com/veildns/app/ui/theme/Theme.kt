package com.veildns.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val VeilDarkColorScheme = darkColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color(0xFF042218),
    primaryContainer = EmeraldSoftDark,
    onPrimaryContainer = EmeraldAccent,
    secondary = AmberAccent,
    onSecondary = Color(0xFF281A02),
    secondaryContainer = AmberSoftDark,
    onSecondaryContainer = AmberAccent,
    error = CoralError,
    onError = Color.White,
    errorContainer = CoralSoftDark,
    onErrorContainer = CoralError,
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurface,
    surfaceContainerLow = DarkContainer,
    surfaceContainer = DarkContainer,
    surfaceContainerHigh = DarkContainerHigh,
    surfaceContainerHighest = DarkContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutline,
)

private val VeilLightColorScheme = lightColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoftLight,
    onPrimaryContainer = Color(0xFF065F46),
    secondary = AmberAccent,
    onSecondary = Color.White,
    secondaryContainer = AmberSoftLight,
    onSecondaryContainer = Color(0xFF92400E),
    error = CoralError,
    onError = Color.White,
    errorContainer = CoralSoftLight,
    onErrorContainer = Color(0xFF991B1B),
    background = LightSurface,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightContainerHigh,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightContainer,
    surfaceContainerLow = LightContainer,
    surfaceContainer = LightContainer,
    surfaceContainerHigh = LightContainerHigh,
    surfaceContainerHighest = LightContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutline,
)

@Composable
fun VeilDnsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> VeilDarkColorScheme
        else -> VeilLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VeilDnsTypography,
        content = content,
    )
}
