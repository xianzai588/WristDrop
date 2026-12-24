package com.band7.installer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// HyperOS / Mi Fitness inspired palette: airy off-white canvas, crisp azure accent, clean obsidian dark mode
val BrandBlue = Color(0xFF1677FF)
val BrandBlueDark = Color(0xFF4C9AFF)
val BrandBlueSoft = Color(0xFFEAF3FF)
val BrandBlueSoftDark = Color(0xFF162B4D)

val TealAccent = Color(0xFF00B5AD)
val SuccessGreen = Color(0xFF16A34A)
val SuccessGreenSoft = Color(0xFFE8F8EE)
val WarningAmber = Color(0xFFD97706)
val ErrorRed = Color(0xFFEF4444)
val ErrorRedSoft = Color(0xFFFEECEC)

val LightCanvas = Color(0xFFF3F5F9)
val LightCard = Color(0xFFFFFFFF)
val LightBorder = Color(0xFFE5EAF0)
val LightTextPrimary = Color(0xFF111827)
val LightTextSecondary = Color(0xFF6B7280)

val DarkCanvas = Color(0xFF0B0F14)
val DarkCard = Color(0xFF151B24)
val DarkBorder = Color(0xFF232C3B)
val DarkTextPrimary = Color(0xFFF3F4F6)
val DarkTextSecondary = Color(0xFF9CA3AF)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueSoft,
    onPrimaryContainer = Color(0xFF003A8C),
    secondary = TealAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6F8F7),
    onSecondaryContainer = Color(0xFF004744),
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightCard,
    onSurface = LightTextPrimary,
    surfaceVariant = Color(0xFFEDF1F7),
    onSurfaceVariant = LightTextSecondary,
    outlineVariant = LightBorder,
    error = ErrorRed,
    errorContainer = ErrorRedSoft,
    onErrorContainer = Color(0xFF991B1B)
)

private val DarkColors = darkColorScheme(
    primary = BrandBlueDark,
    onPrimary = Color(0xFF00214D),
    primaryContainer = BrandBlueSoftDark,
    onPrimaryContainer = Color(0xFFCCE2FF),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF003733),
    secondaryContainer = Color(0xFF123836),
    onSecondaryContainer = Color(0xFFCCFBF1),
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkCard,
    onSurface = DarkTextPrimary,
    surfaceVariant = Color(0xFF1E2633),
    onSurfaceVariant = DarkTextSecondary,
    outlineVariant = DarkBorder,
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF3F1D21),
    onErrorContainer = Color(0xFFFECACA)
)

@Composable
fun Band7InstallerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
