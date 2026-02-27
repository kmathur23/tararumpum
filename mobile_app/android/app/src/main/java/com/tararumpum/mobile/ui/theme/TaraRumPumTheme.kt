package com.tararumpum.mobile.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val VacationLightColors = lightColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFE76F00),
    onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFFFD7AE),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF472100),
    secondary = androidx.compose.ui.graphics.Color(0xFF0B9D78),
    onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFD3F5EA),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF002117),
    tertiary = androidx.compose.ui.graphics.Color(0xFF2E90C8),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFD8EFFC),
    onTertiaryContainer = androidx.compose.ui.graphics.Color(0xFF001F2D),
    background = androidx.compose.ui.graphics.Color(0xFFF7F1E7),
    onBackground = androidx.compose.ui.graphics.Color(0xFF231A14),
    surface = androidx.compose.ui.graphics.Color(0xFFFCF6EE),
    onSurface = androidx.compose.ui.graphics.Color(0xFF231A14),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFEAD9C4),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF5E5043),
    outline = androidx.compose.ui.graphics.Color(0xFFB9A796),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFFD4C0AB),
)

private val VacationDarkColors = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFFFB36B),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF4A2200),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF6A3A12),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFFFDCC0),
    secondary = androidx.compose.ui.graphics.Color(0xFF63E3C1),
    onSecondary = androidx.compose.ui.graphics.Color(0xFF00382B),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF143B40),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFCFFBF0),
    tertiary = androidx.compose.ui.graphics.Color(0xFF7BC8FF),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFF133C5A),
    onTertiaryContainer = androidx.compose.ui.graphics.Color(0xFFD7EEFF),
    background = androidx.compose.ui.graphics.Color(0xFF0F1724),
    onBackground = androidx.compose.ui.graphics.Color(0xFFF4E7D8),
    surface = androidx.compose.ui.graphics.Color(0xFF172233),
    onSurface = androidx.compose.ui.graphics.Color(0xFFF4E7D8),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF223348),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFD3C5B5),
    outline = androidx.compose.ui.graphics.Color(0xFF7D8BA0),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF31465D),
)

private fun appTypography(scale: Float): Typography =
    Typography(
        headlineSmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = (26f * scale).sp,
            lineHeight = (32f * scale).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = (22f * scale).sp,
            lineHeight = (28f * scale).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = (17f * scale).sp,
            lineHeight = (23f * scale).sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = (14f * scale).sp,
            lineHeight = (20f * scale).sp,
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = (12f * scale).sp,
            lineHeight = (16f * scale).sp,
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = (14f * scale).sp,
            lineHeight = (20f * scale).sp,
        ),
    )

private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun TaraRumPumTheme(
    dynamicColor: Boolean = false,
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = darkTheme
    val context = LocalContext.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    val textScale = when {
        widthDp < 360 -> 0.92f
        widthDp >= 600 -> 1.14f
        widthDp >= 410 -> 1.04f
        else -> 1f
    }
    val typography = appTypography(textScale)
    val colors = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) VacationDarkColors else VacationLightColors
    }
    MaterialTheme(
        colorScheme = colors,
        typography = typography,
        shapes = AppShapes,
        content = content,
    )
}
