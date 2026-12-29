package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Light Mode — exact palette specification
val LightBackground = Color(0xFFFAFAFA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF3F4F6)
val LightPrimary = Color(0xFF4F46E5)
val LightPrimaryContainer = Color(0xFFE0E7FF)
val LightOnPrimaryContainer = Color(0xFF1E1B4B)
val LightSuccess = Color(0xFF10B981)
val LightSuccessContainer = Color(0xFFD1FAE5)
val LightWarning = Color(0xFFF59E0B)
val LightWarningContainer = Color(0xFFFEF3C7)
val LightDanger = Color(0xFFEF4444)
val LightDangerContainer = Color(0xFFFEE2E2)
val LightText = Color(0xFF111827)
val LightMuted = Color(0xFF6B7280)
val LightOutline = Color(0xFFE5E7EB)

// Dark Mode — exact palette specification
val DarkBackground = Color(0xFF0F172A)
val DarkSurface = Color(0xFF1E293B)
val DarkSurfaceVariant = Color(0xFF283548)
val DarkPrimary = Color(0xFF818CF8)
val DarkPrimaryContainer = Color(0xFF312E81)
val DarkOnPrimaryContainer = Color(0xFFE0E7FF)
val DarkSuccess = Color(0xFF34D399)
val DarkSuccessContainer = Color(0xFF064E3B)
val DarkWarning = Color(0xFFFBBF24)
val DarkWarningContainer = Color(0xFF78350F)
val DarkDanger = Color(0xFFF87171)
val DarkDangerContainer = Color(0xFF7F1D1D)
val DarkText = Color(0xFFF1F5F9)
val DarkMuted = Color(0xFF94A3B8)
val DarkOutline = Color(0xFF334155)

// Professional Chart Palettes (Light & Dark variants)
val ChartPaletteIndigo = listOf(
    Color(0xFF4F46E5),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFF06B6D4),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899),
    Color(0xFFEF4444),
    Color(0xFF14B8A6)
)

val ChartPaletteEmerald = listOf(
    Color(0xFF059669),
    Color(0xFF0EA5E9),
    Color(0xFF6366F1),
    Color(0xFFF59E0B),
    Color(0xFF14B8A6),
    Color(0xFF84CC16),
    Color(0xFFEC4899),
    Color(0xFF64748B)
)

val ChartPaletteOcean = listOf(
    Color(0xFF0284C7),
    Color(0xFF2563EB),
    Color(0xFF0D9488),
    Color(0xFF7C3AED),
    Color(0xFFF97316),
    Color(0xFF22C55E),
    Color(0xFFE11D48),
    Color(0xFF64748B)
)

val ChartPaletteWarm = listOf(
    Color(0xFFD97706),
    Color(0xFFEA580C),
    Color(0xFFDC2626),
    Color(0xFF4F46E5),
    Color(0xFF059669),
    Color(0xFF9333EA),
    Color(0xFF0891B2),
    Color(0xFF65A30D)
)

enum class ChartPaletteChoice(val label: String, val colors: List<Color>) {
    INDIGO("Indigo Studio", ChartPaletteIndigo),
    EMERALD("Emerald Clean", ChartPaletteEmerald),
    OCEAN("Ocean Pro", ChartPaletteOcean),
    WARM("Sunset Warm", ChartPaletteWarm)
}
