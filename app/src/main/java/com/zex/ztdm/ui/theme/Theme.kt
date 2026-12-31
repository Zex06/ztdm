package com.zex.ztdm.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LightStatusWarning = Color(0xFF8A4F00)
val DarkStatusWarning = Color(0xFFF2BA54)

private val LightPalette = lightColorScheme(
    primary = Color(0xFF0B6B5F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6EEEA),
    onPrimaryContainer = Color(0xFF084B42),
    secondary = Color(0xFF3E5255),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7EFEF),
    onSecondaryContainer = Color(0xFF131718),
    background = Color(0xFFF5F7F7),
    onBackground = Color(0xFF131718),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF131718),
    surfaceVariant = Color(0xFFEAEFEF),
    onSurfaceVariant = Color(0xFF495457),
    outline = Color(0xFF606E72),
    outlineVariant = Color(0xFFD4DDDD),
    error = Color(0xFFB42318),
    onError = Color(0xFFFFFFFF)
)

private val DarkPalette = darkColorScheme(
    primary = Color(0xFF5AC8B8),
    onPrimary = Color(0xFF042C27),
    primaryContainer = Color(0xFF123C36),
    onPrimaryContainer = Color(0xFFCAEFE9),
    secondary = Color(0xFF9EB3B6),
    onSecondary = Color(0xFF142123),
    secondaryContainer = Color(0xFF212B2D),
    onSecondaryContainer = Color(0xFFE7ECEC),
    background = Color(0xFF101415),
    onBackground = Color(0xFFE7ECEC),
    surface = Color(0xFF171D1E),
    onSurface = Color(0xFFE7ECEC),
    surfaceVariant = Color(0xFF222B2C),
    onSurfaceVariant = Color(0xFF96A5A8),
    outline = Color(0xFF7B8E93),
    outlineVariant = Color(0xFF2C3638),
    error = Color(0xFFF29089),
    onError = Color(0xFF470D0A)
)

private val ZtdmTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private val ZtdmShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun ZtdmTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkPalette else LightPalette,
        typography = ZtdmTypography,
        shapes = ZtdmShapes,
        content = content
    )
}
