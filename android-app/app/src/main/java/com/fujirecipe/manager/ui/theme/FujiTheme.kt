package com.fujirecipe.manager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Section 4: Black, Graphite, White, Light Gray, and Analog Film Amber/Copper accents
private val FujiDarkColorScheme = darkColorScheme(
    primary = Color(0xFFE59849),           // Analog 35mm Film Amber Accent
    onPrimary = Color(0xFF141210),
    primaryContainer = Color(0xFF3E2C1B),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondary = Color(0xFF8AB49B),         // Fujifilm Emerald / Reala Accent
    onSecondary = Color(0xFF0E1F16),
    secondaryContainer = Color(0xFF23382C),
    onSecondaryContainer = Color(0xFFC4E8D2),
    background = Color(0xFF0D0E10),        // Deep Camera Body Black
    onBackground = Color(0xFFF2F2F4),
    surface = Color(0xFF181A1E),           // Machined Graphite Surface
    onSurface = Color(0xFFF2F2F4),
    surfaceVariant = Color(0xFF25282E),    // Graphite Dial Gray
    onSurfaceVariant = Color(0xFFBDC1C8),
    error = Color(0xFFFF6B6B)
)

private val FujiLightColorScheme = lightColorScheme(
    primary = Color(0xFFB8621B),           // Analog Film Copper Accent
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF381900),
    secondary = Color(0xFF2B6348),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC8EBD7),
    onSecondaryContainer = Color(0xFF062114),
    background = Color(0xFFF6F6F8),        // Clean Light Gray
    onBackground = Color(0xFF121316),
    surface = Color(0xFFFFFFFF),           // Pure White Card Surface
    onSurface = Color(0xFF121316),
    surfaceVariant = Color(0xFFE8E9EE),    // Silver Top-Plate Gray
    onSurfaceVariant = Color(0xFF494D55),
    error = Color(0xFFC62828)
)

@Composable
fun FujiRecipeTheme(
    themeMode: String = "DARK",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "LIGHT" -> false
        "SYSTEM" -> isSystemInDarkTheme()
        else -> true
    }
    val colorScheme = if (darkTheme) FujiDarkColorScheme else FujiLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
