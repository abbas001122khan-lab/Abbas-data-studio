package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.i18n.AppLanguage
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsFor

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSuccess,
    onSecondary = Color.White,
    secondaryContainer = LightSuccessContainer,
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = LightWarning,
    onTertiary = Color(0xFF111827),
    tertiaryContainer = LightWarningContainer,
    onTertiaryContainer = Color(0xFF78350F),
    error = LightDanger,
    onError = Color.White,
    errorContainer = LightDangerContainer,
    onErrorContainer = Color(0xFF7F1D1D),
    background = LightBackground,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightMuted,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Color(0xFF0F172A),
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSuccess,
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = DarkSuccessContainer,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = DarkWarning,
    onTertiary = Color(0xFF0F172A),
    tertiaryContainer = DarkWarningContainer,
    onTertiaryContainer = Color(0xFFFDE68A),
    error = DarkDanger,
    onError = Color(0xFF0F172A),
    errorContainer = DarkDangerContainer,
    onErrorContainer = Color(0xFFFECACA),
    background = DarkBackground,
    onBackground = DarkText,
    surface = DarkSurface,
    onSurface = DarkText,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkMuted,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

data class StudioExtendedColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val muted: Color,
    val isDark: Boolean
)

val LocalStudioColors = staticCompositionLocalOf {
    StudioExtendedColors(
        success = LightSuccess,
        successContainer = LightSuccessContainer,
        warning = LightWarning,
        warningContainer = LightWarningContainer,
        muted = LightMuted,
        isDark = false
    )
}

object StudioTheme {
    val colors: StudioExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalStudioColors.current

    val strings: AppStrings
        @Composable
        @ReadOnlyComposable
        get() = LocalAppStrings.current
}

@Composable
fun AbbasDataStudioTheme(
    darkTheme: Boolean = false,
    language: AppLanguage = AppLanguage.EN,
    fontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val isUrdu = language == AppLanguage.UR
    val layoutDirection = if (isUrdu) LayoutDirection.Rtl else LayoutDirection.Ltr
    val typography = buildStudioTypography(isUrdu, fontScale)
    val extendedColors = if (darkTheme) {
        StudioExtendedColors(
            success = DarkSuccess,
            successContainer = DarkSuccessContainer,
            warning = DarkWarning,
            warningContainer = DarkWarningContainer,
            muted = DarkMuted,
            isDark = true
        )
    } else {
        StudioExtendedColors(
            success = LightSuccess,
            successContainer = LightSuccessContainer,
            warning = LightWarning,
            warningContainer = LightWarningContainer,
            muted = LightMuted,
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAppStrings provides stringsFor(language),
        LocalStudioColors provides extendedColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = StudioShapes,
            content = content
        )
    }
}
