package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val NotoNastaliqUrduFontFamily = FontFamily(
    Font(R.font.noto_nastaliq_urdu, FontWeight.Normal),
    Font(R.font.noto_nastaliq_urdu, FontWeight.Medium),
    Font(R.font.noto_nastaliq_urdu, FontWeight.Bold)
)

fun buildStudioTypography(isUrdu: Boolean, fontScale: Float = 1.0f): Typography {
    val scale = fontScale.coerceIn(0.85f, 1.35f)
    val family = if (isUrdu) NotoNastaliqUrduFontFamily else PlusJakartaSansFontFamily
    val lineHeightBoost = if (isUrdu) 1.48f else 1.0f
    return Typography(
        displayLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = ((if (isUrdu) 28f else 31f) * scale).sp,
            lineHeight = (38f * lineHeightBoost * scale).sp,
            letterSpacing = if (isUrdu) 0.sp else (-0.5).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = ((if (isUrdu) 21f else 24f) * scale).sp,
            lineHeight = (30f * lineHeightBoost * scale).sp,
            letterSpacing = if (isUrdu) 0.sp else (-0.3).sp
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = ((if (isUrdu) 18f else 19.5f) * scale).sp,
            lineHeight = (26f * lineHeightBoost * scale).sp,
            letterSpacing = if (isUrdu) 0.sp else (-0.2).sp
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = ((if (isUrdu) 15f else 16f) * scale).sp,
            lineHeight = (22f * lineHeightBoost * scale).sp
        ),
        titleSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = ((if (isUrdu) 13.5f else 14f) * scale).sp,
            lineHeight = (19f * lineHeightBoost * scale).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = ((if (isUrdu) 14f else 15f) * scale).sp,
            lineHeight = (22f * lineHeightBoost * scale).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = ((if (isUrdu) 13f else 13.5f) * scale).sp,
            lineHeight = (19.5f * lineHeightBoost * scale).sp
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = ((if (isUrdu) 11.5f else 12.5f) * scale).sp,
            lineHeight = (17.5f * lineHeightBoost * scale).sp
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = ((if (isUrdu) 12.5f else 13.5f) * scale).sp,
            lineHeight = (19f * lineHeightBoost * scale).sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = ((if (isUrdu) 11f else 12f) * scale).sp,
            lineHeight = (16f * lineHeightBoost * scale).sp
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = ((if (isUrdu) 10f else 11f) * scale).sp,
            lineHeight = (14.5f * lineHeightBoost * scale).sp
        )
    )
}

// Default fallback typography
val Typography = buildStudioTypography(isUrdu = false, fontScale = 1.0f)
