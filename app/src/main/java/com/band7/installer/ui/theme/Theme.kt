package com.band7.installer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.band7.installer.R

// Real bundled fonts (Inter v4.1 + JetBrains Mono, SIL OFL)
val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

val MonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium)
)

// Quiet industrial palette: warm neutral paper/graphite surfaces, charcoal ink,
// single restrained Xiaomi signal orange accent. Zero generic SaaS blue.
val SignalOrange = Color(0xFFF25C05)
val SignalOrangeDark = Color(0xFFFF6A1A)
val SignalOrangeSoft = Color(0xFFFFF2EA)
val SignalOrangeSoftDark = Color(0xFF2E1A0E)

val StatusGreen = Color(0xFF16A34A)
val StatusGreenDark = Color(0xFF4ADE80)
val StatusGreenSoft = Color(0xFFECFDF3)
val StatusGreenSoftDark = Color(0xFF12261B)

val WarningAmber = Color(0xFFB45309)
val WarningAmberDark = Color(0xFFFBBF24)
val ErrorRed = Color(0xFFDC2626)
val ErrorRedDark = Color(0xFFF87171)
val ErrorRedSoft = Color(0xFFFEF2F2)
val ErrorRedSoftDark = Color(0xFF2E1517)

// Back-compat aliases referenced by existing screens
val BrandBlue = SignalOrange
val MiOrange = SignalOrange
val MiOrangeSoft = SignalOrangeSoft
val MiOrangeSoftDark = SignalOrangeSoftDark
val SuccessGreen = StatusGreen
val SuccessGreenSoft = StatusGreenSoft
val SuccessGreenSoftDark = StatusGreenSoftDark

private val LightColors = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEBEBEF),
    onPrimaryContainer = Color(0xFF18181B),
    secondary = SignalOrange,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = SignalOrangeSoft,
    onSecondaryContainer = Color(0xFF9A3412),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF141414),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141414),
    surfaceVariant = Color(0xFFEEEEF1),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFD4D4D8),
    outlineVariant = Color(0xFFE6E6EA),
    error = ErrorRed,
    onError = Color(0xFFFFFFFF),
    errorContainer = ErrorRedSoft,
    onErrorContainer = Color(0xFF991B1B)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF4F4F5),
    onPrimary = Color(0xFF111113),
    primaryContainer = Color(0xFF262629),
    onPrimaryContainer = Color(0xFFF4F4F5),
    secondary = SignalOrangeDark,
    onSecondary = Color(0xFF1A0900),
    secondaryContainer = SignalOrangeSoftDark,
    onSecondaryContainer = Color(0xFFFDBA74),
    background = Color(0xFF0C0C0D),
    onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF171719),
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF232326),
    onSurfaceVariant = Color(0xFF98989F),
    outline = Color(0xFF3F3F46),
    outlineVariant = Color(0xFF27272A),
    error = ErrorRedDark,
    onError = Color(0xFF1C0A0A),
    errorContainer = ErrorRedSoftDark,
    onErrorContainer = Color(0xFFFECACA)
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.35).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.15).sp
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.1.sp
    )
)

@Composable
fun Band7InstallerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
