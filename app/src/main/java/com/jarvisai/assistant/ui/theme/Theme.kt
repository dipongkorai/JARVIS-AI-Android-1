package com.jarvisai.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object JarvisColors {
    val Obsidian = Color(0xFF03050C)
    val SurfaceDark = Color(0xFF0A0F1F)
    val CardDark = Color(0xCC0E162B)
    val CardBorder = Color(0xFF1E3256)
    val NeonCyan = Color(0xFF57D7FF)
    val ElectricPurple = Color(0xFF8B5CF6)
    val PlasmaGlow = Color(0xFF38BDF8)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val SuccessGreen = Color(0xFF22C55E)
    val WarningAmber = Color(0xFFF59E0B)
    val DangerRed = Color(0xFFEF4444)
}

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisColors.NeonCyan,
    onPrimary = JarvisColors.Obsidian,
    secondary = JarvisColors.ElectricPurple,
    onSecondary = Color.White,
    tertiary = JarvisColors.PlasmaGlow,
    background = JarvisColors.Obsidian,
    onBackground = JarvisColors.TextPrimary,
    surface = JarvisColors.SurfaceDark,
    onSurface = JarvisColors.TextPrimary,
    surfaceVariant = JarvisColors.CardDark,
    onSurfaceVariant = JarvisColors.TextSecondary,
    error = JarvisColors.DangerRed,
    outline = JarvisColors.CardBorder
)

private val JarvisTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = 0.8.sp,
        color = JarvisColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = 0.5.sp,
        color = JarvisColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.3.sp,
        color = JarvisColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = JarvisColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = JarvisColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.1.sp,
        color = JarvisColors.NeonCyan
    )
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        content = content
    )
}
