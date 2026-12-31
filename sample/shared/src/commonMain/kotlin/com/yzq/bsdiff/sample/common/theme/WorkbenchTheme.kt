package com.yzq.bsdiff.sample.common.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val ScaleLightScheme = lightColorScheme(
    primary = ScaleColors.Cobalt,
    onPrimary = Color.White,
    primaryContainer = ScaleColors.CobaltSoft,
    onPrimaryContainer = ScaleColors.CobaltOnSoft,
    secondary = ScaleColors.InkSecondary,
    onSecondary = Color.White,
    background = ScaleColors.Canvas,
    onBackground = ScaleColors.InkPrimary,
    surface = ScaleColors.Canvas,
    onSurface = ScaleColors.InkPrimary,
    surfaceVariant = ScaleColors.Trough,
    onSurfaceVariant = ScaleColors.InkSecondary,
    outline = ScaleColors.Hairline,
    inverseSurface = ScaleColors.InkPrimary,
    inverseOnSurface = Color.White,
    inversePrimary = ScaleColors.CobaltSoft,
    error = ScaleColors.Red,
    onError = Color.White,
    errorContainer = ScaleColors.RedSoft,
    onErrorContainer = ScaleColors.Red,
)

private val ScaleTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ScaleColors.InkPrimary,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = ScaleColors.InkPrimary,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ScaleColors.InkPrimary,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = ScaleColors.InkPrimary,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = ScaleColors.InkSecondary,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = ScaleColors.InkSecondary,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFamily = FontFamily.Monospace,
        color = ScaleColors.InkTick,
    ),
)

@Composable
fun WorkbenchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScaleLightScheme,
        typography = ScaleTypography,
        content = content,
    )
}
