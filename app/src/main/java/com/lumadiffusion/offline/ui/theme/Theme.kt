package com.lumadiffusion.offline.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object LumaColors {
    val PureWhite = Color(0xFFFFFFFF)
    val SoftSurface = Color(0xFFF8FAFC)
    val SubtleSurface = Color(0xFFF1F5F9)
    val HairlineBorder = Color(0xFFE2E8F0)

    // Primary sun-yellow button boxes & interactive surfaces
    val YellowPrimary = Color(0xFFFACC15)
    val YellowPressed = Color(0xFFEAB308)
    val YellowSoft = Color(0xFFFEF9C3)
    val YellowBubble = Color(0xFFFEF08A)

    // High-contrast ink on white and yellow surfaces
    val InkPrimary = Color(0xFF111827)
    val InkSecondary = Color(0xFF475569)
    val InkMuted = Color(0xFF64748B)

    // Semantic status accents
    val SuccessGreen = Color(0xFF16A34A)
    val WarningAmber = Color(0xFFD97706)
    val ErrorRed = Color(0xFFDC2626)
}

private val LumaLightColorScheme = lightColorScheme(
    primary = LumaColors.YellowPrimary,
    onPrimary = LumaColors.InkPrimary,
    primaryContainer = LumaColors.YellowSoft,
    onPrimaryContainer = LumaColors.InkPrimary,
    secondary = LumaColors.YellowBubble,
    onSecondary = LumaColors.InkPrimary,
    secondaryContainer = LumaColors.YellowSoft,
    onSecondaryContainer = LumaColors.InkPrimary,
    background = LumaColors.PureWhite,
    onBackground = LumaColors.InkPrimary,
    surface = LumaColors.PureWhite,
    onSurface = LumaColors.InkPrimary,
    surfaceVariant = LumaColors.SoftSurface,
    onSurfaceVariant = LumaColors.InkSecondary,
    surfaceContainerLowest = LumaColors.PureWhite,
    surfaceContainerLow = LumaColors.SoftSurface,
    surfaceContainer = LumaColors.SoftSurface,
    surfaceContainerHigh = LumaColors.SubtleSurface,
    outline = LumaColors.HairlineBorder,
    outlineVariant = LumaColors.HairlineBorder,
    error = LumaColors.ErrorRed,
    onError = LumaColors.PureWhite
)

private val LumaTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        color = LumaColors.InkPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = LumaColors.InkPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = LumaColors.InkPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = LumaColors.InkSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = LumaColors.InkPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = LumaColors.InkMuted
    )
)

@Composable
fun LumaGenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LumaLightColorScheme,
        typography = LumaTypography,
        content = content
    )
}
