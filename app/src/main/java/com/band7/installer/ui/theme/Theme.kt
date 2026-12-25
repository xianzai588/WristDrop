package com.band7.installer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Cohesive HyperOS / Mi Fitness inspired minimalist palette:
// airy light canvas, pure-white borderless cards, crisp cobalt blue primary, single Xiaomi orange accent.
val BrandBlue = Color(0xFF2563EB)
val BrandBlueDark = Color(0xFF60A5FA)
val BrandBlueSoft = Color(0xFFEAF1FF)
val BrandBlueSoftDark = Color(0xFF172744)

val MiOrange = Color(0xFFFF6900)
val MiOrangeSoft = Color(0xFFFFF1E6)
val MiOrangeSoftDark = Color(0xFF3A2010)
val TealAccent = Color(0xFF0EA5E9)
val SuccessGreen = Color(0xFF10B981)
val SuccessGreenSoft = Color(0xFFE6F8F1)
val SuccessGreenSoftDark = Color(0xFF0F2D23)
val WarningAmber = Color(0xFFD97706)
val WarningAmberSoft = Color(0xFFFEF3E2)
val ErrorRed = Color(0xFFEF4444)
val ErrorRedSoft = Color(0xFFFEECEE)

val LightCanvas = Color(0xFFF2F4F8)
val LightCard = Color(0xFFFFFFFF)
val LightBorder = Color(0xFFE7EBF2)
val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF64748B)

val DarkCanvas = Color(0xFF0B0E14)
val DarkCard = Color(0xFF151B26)
val DarkBorder = Color(0xFF222B3B)
val DarkTextPrimary = Color(0xFFF1F5F9)
val DarkTextSecondary = Color(0xFF94A3B8)

private val Band7Typography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium
    )
)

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
        typography = Band7Typography,
        content = content
    )
}
