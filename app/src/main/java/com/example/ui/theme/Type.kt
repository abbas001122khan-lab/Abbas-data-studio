package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val NotoNastaliqUrduFontFamily = FontFamily(
    Font(R.font.noto_nastaliq_urdu, FontWeight.Normal),
    Font(R.font.noto_nastaliq_urdu, FontWeight.Medium),
    Font(R.font.noto_nastaliq_urdu, FontWeight.Bold)
)

fun buildStudioTypography(isUrdu: Boolean): Typography {
    val family = if (isUrdu) NotoNastaliqUrduFontFamily else InterFontFamily
    val lineHeightBoost = if (isUrdu) 1.45f else 1.0f
    return Typography(
        displayLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = if (isUrdu) 28.sp else 32.sp,
            lineHeight = (38 * lineHeightBoost).sp,
            letterSpacing = if (isUrdu) 0.sp else (-0.5).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = if (isUrdu) 21.sp else 24.sp,
            lineHeight = (30 * lineHeightBoost).sp,
            letterSpacing = if (isUrdu) 0.sp else (-0.25).sp
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isUrdu) 18.sp else 20.sp,
            lineHeight = (26 * lineHeightBoost).sp
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isUrdu) 15.sp else 16.sp,
            lineHeight = (22 * lineHeightBoost).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = if (isUrdu) 14.sp else 15.sp,
            lineHeight = (22 * lineHeightBoost).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = if (isUrdu) 13.sp else 13.5.sp,
            lineHeight = (19 * lineHeightBoost).sp
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isUrdu) 13.sp else 14.sp,
            lineHeight = (20 * lineHeightBoost).sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = if (isUrdu) 11.sp else 12.sp,
            lineHeight = (16 * lineHeightBoost).sp
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = if (isUrdu) 10.sp else 11.sp,
            lineHeight = (14 * lineHeightBoost).sp
        )
    )
}

// Default fallback typography
val Typography = buildStudioTypography(isUrdu = false)
