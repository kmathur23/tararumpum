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
    primary = androidx.compose.ui.graphics.Color(0xFFFF7A00),
    onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFFFD5AD),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF4A2200),
    secondary = androidx.compose.ui.graphics.Color(0xFF00983A),
    onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFCFF7D8),
    tertiary = androidx.compose.ui.graphics.Color(0xFF00A5CF),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFD8F5FF),
    background = androidx.compose.ui.graphics.Color(0xFFFFF8EE),
    surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFFFF0E1),
    outline = androidx.compose.ui.graphics.Color(0xFFE1C9AD),
)

private val VacationDarkColors = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFFFBE74),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF512400),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF8A4200),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFFFDCC0),
    secondary = androidx.compose.ui.graphics.Color(0xFF8EE6A2),
    onSecondary = androidx.compose.ui.graphics.Color(0xFF013A01),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF0D6E2D),
    tertiary = androidx.compose.ui.graphics.Color(0xFF97E8FF),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFF056680),
    surface = androidx.compose.ui.graphics.Color(0xFF1F1811),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF322519),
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
