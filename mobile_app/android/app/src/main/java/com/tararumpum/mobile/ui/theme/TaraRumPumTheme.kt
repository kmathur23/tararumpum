package com.tararumpum.mobile.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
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
    primary = androidx.compose.ui.graphics.Color(0xFFFF9933),
    onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFFFE4C2),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF4E2600),
    secondary = androidx.compose.ui.graphics.Color(0xFF138808),
    onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFD5F2D2),
    tertiary = androidx.compose.ui.graphics.Color(0xFF1F3B73),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFDCE6FF),
    background = androidx.compose.ui.graphics.Color(0xFFFFFBF5),
    surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFF6F2EA),
    outline = androidx.compose.ui.graphics.Color(0xFFD8CFC2),
)

private val VacationDarkColors = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFFFC588),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF512400),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF7A3B00),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFFFDCC0),
    secondary = androidx.compose.ui.graphics.Color(0xFF9FDB97),
    onSecondary = androidx.compose.ui.graphics.Color(0xFF013A01),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF115E08),
    tertiary = androidx.compose.ui.graphics.Color(0xFFB6C7FF),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFF2B4A87),
    surface = androidx.compose.ui.graphics.Color(0xFF1D1A17),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF2E2A25),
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
    content: @Composable () -> Unit,
) {
    val dark = isSystemInDarkTheme()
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
