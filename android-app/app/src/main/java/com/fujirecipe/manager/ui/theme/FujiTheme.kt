package com.fujirecipe.manager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Section 4: High-contrast Black, Graphite, White, Light Gray, and Analog Film Amber/Orange accents
private val FujiDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFF9124),           // Vivid Analog Film Orange Accent
    onPrimary = Color(0xFF100C08),
    primaryContainer = Color(0xFF4A2E12),
    onPrimaryContainer = Color(0xFFFFDFC0),
    secondary = Color(0xFF8AB49B),         // Fujifilm Emerald / Reala Accent
    onSecondary = Color(0xFF0E1F16),
    secondaryContainer = Color(0xFF23382C),
    onSecondaryContainer = Color(0xFFC4E8D2),
    background = Color(0xFF060708),        // True Deep Camera Body Black
    onBackground = Color(0xFFF7F8FA),
    surface = Color(0xFF1A1D24),           // Higher-contrast Machined Graphite Surface
    onSurface = Color(0xFFF7F8FA),
    surfaceVariant = Color(0xFF2A2F3A),    // Distinct Graphite Dial Gray
    onSurfaceVariant = Color(0xFFC8CDD6),
    outline = Color(0xFF434A59),
    outlineVariant = Color(0xFF343A46),
    error = Color(0xFFFF6B6B)
)

private val FujiLightColorScheme = lightColorScheme(
    primary = Color(0xFFD96408),           // Vivid Film Orange Accent
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDEC4),
    onPrimaryContainer = Color(0xFF381900),
    secondary = Color(0xFF2B6348),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC8EBD7),
    onSecondaryContainer = Color(0xFF062114),
    background = Color(0xFFECEEF2),        // Noticeably darker backdrop so white cards pop
    onBackground = Color(0xFF101216),
    surface = Color(0xFFFFFFFF),           // Pure White Card Surface
    onSurface = Color(0xFF101216),
    surfaceVariant = Color(0xFFDDE1E8),    // Silver Top-Plate Gray
    onSurfaceVariant = Color(0xFF3E434D),
    outline = Color(0xFFB8BFC9),
    outlineVariant = Color(0xFFD0D5DE),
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
