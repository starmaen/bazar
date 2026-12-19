package com.bazar.app.ui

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

val GreenPrimary = Color(0xFF1B5E20)
val GreenSecondary = Color(0xFF2E7D32)
val GreenLight = Color(0xFFA5D6A7)
val GreenPale = Color(0xFFE8F5E9)
val GreenBg = Color(0xFFF4F8F2)
val GoldAccent = Color(0xFFB8860B)
val RedAccent = Color(0xFFB3261E)

private val LightColors = lightColorScheme(
    primary = GreenPrimary,
    onPrimary = Color.White,
    primaryContainer = GreenLight,
    onPrimaryContainer = Color(0xFF0B3D0F),
    secondary = GreenSecondary,
    onSecondary = Color.White,
    secondaryContainer = GreenPale,
    onSecondaryContainer = Color(0xFF0B3D0F),
    tertiary = GoldAccent,
    background = GreenBg,
    onBackground = Color(0xFF15231A),
    surface = Color.White,
    onSurface = Color(0xFF15231A),
    surfaceVariant = GreenPale,
    onSurfaceVariant = Color(0xFF35503B),
    outline = Color(0xFF7A9A80),
    error = RedAccent,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF06240A),
    primaryContainer = GreenSecondary,
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF81C784),
    onSecondary = Color(0xFF06240A),
    secondaryContainer = Color(0xFF1B3B1F),
    onSecondaryContainer = Color(0xFFCDEFD0),
    tertiary = Color(0xFFE6C36A),
    background = Color(0xFF0E1710),
    onBackground = Color(0xFFE2EFE4),
    surface = Color(0xFF142018),
    onSurface = Color(0xFFE2EFE4),
    surfaceVariant = Color(0xFF1D2E21),
    onSurfaceVariant = Color(0xFFBFD4C3),
    outline = Color(0xFF8AA890),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun BazarTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
