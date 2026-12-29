package com.formotouch.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * High-contrast WCAG AAA dark accessibility color palette designed for low-vision users.
 */
object FormoColors {
    val PureBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF10151C)
    val SurfaceElevated = Color(0xFF1B2430)
    val HighContrastYellow = Color(0xFFFFD600)
    val ElectricCyan = Color(0xFF00E5FF)
    val GateGreen = Color(0xFF00E676)
    val GateYellow = Color(0xFFFFC400)
    val GateRed = Color(0xFFFF5252)
    val PureWhite = Color(0xFFFFFFFF)
    val MutedLight = Color(0xFFD0D8E2)
}

private val HighContrastDarkScheme = darkColorScheme(
    primary = FormoColors.HighContrastYellow,
    onPrimary = FormoColors.PureBlack,
    secondary = FormoColors.ElectricCyan,
    onSecondary = FormoColors.PureBlack,
    tertiary = FormoColors.GateGreen,
    onTertiary = FormoColors.PureBlack,
    error = FormoColors.GateRed,
    onError = FormoColors.PureBlack,
    background = FormoColors.PureBlack,
    onBackground = FormoColors.PureWhite,
    surface = FormoColors.SurfaceDark,
    onSurface = FormoColors.PureWhite,
    surfaceVariant = FormoColors.SurfaceElevated,
    onSurfaceVariant = FormoColors.MutedLight
)

private val AccessibleTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 24.sp
    ),
    labelLarge = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 22.sp
    )
)

@Composable
fun FormoTouchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HighContrastDarkScheme,
        typography = AccessibleTypography,
        content = content
    )
}
