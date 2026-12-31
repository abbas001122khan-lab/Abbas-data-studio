package com.example

import com.example.ai.DashboardImageMatcher
import com.example.ai.DashboardImageMetrics
import com.example.ai.RgbColor
import com.example.model.DashboardTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DashboardImageMatcherTest {

    @Test
    fun darkCanvasWithCyanAccentMatchesDarkTemplate() {
        val metrics = DashboardImageMetrics(
            isDark = true,
            canvasRgb = RgbColor(11, 17, 32),
            headerRgb = RgbColor(15, 23, 42),
            accentRgb = RgbColor(34, 211, 238)
        )
        val (template, confidence) = DashboardImageMatcher.scoreBestTemplate(metrics)
        assertTrue("Expected dark template, got ${template.id}", template.isDark)
        assertEquals(DashboardTemplate.MIDNIGHT_ANALYTICS, template)
        assertTrue("Expected high confidence >= 85, got $confidence", confidence >= 85)
    }

    @Test
    fun lightCanvasWithEmeraldAccentMatchesEmeraldTemplate() {
        val metrics = DashboardImageMetrics(
            isDark = false,
            canvasRgb = RgbColor(240, 249, 244),
            headerRgb = RgbColor(6, 95, 70),
            accentRgb = RgbColor(22, 163, 74)
        )
        val (template, confidence) = DashboardImageMatcher.scoreBestTemplate(metrics)
        assertEquals(DashboardTemplate.EXECUTIVE_EMERALD, template)
        assertTrue(confidence >= 85)
    }

    @Test
    fun lightCanvasWithTealPowerBiStyleMatchesPowerBi() {
        val metrics = DashboardImageMetrics(
            isDark = false,
            canvasRgb = RgbColor(243, 242, 241),
            headerRgb = RgbColor(37, 36, 35),
            accentRgb = RgbColor(1, 184, 170)
        )
        val (template, confidence) = DashboardImageMatcher.scoreBestTemplate(metrics)
        assertEquals(DashboardTemplate.POWER_BI, template)
        assertTrue(confidence >= 85)
    }

    @Test
    fun parsesStructuredAiJsonAndRejectsUnknownTemplateIds() {
        val validJson = """
            {
              "templateId": "CORPORATE_NAVY",
              "confidence": 88,
              "isDarkTheme": false,
              "detectedAccentHex": "#1E3A5F",
              "reasonEn": "Clean light executive boardroom layout matches closely.",
              "reasonUr": "صاف کارپوریٹ لے آؤٹ سے میچ کرتا ہے۔"
            }
        """.trimIndent()
        val parsed = DashboardImageMatcher.parseAiLayoutJson(validJson)
        assertNotNull(parsed)
        assertEquals(DashboardTemplate.CORPORATE_NAVY, parsed!!.template)
        assertEquals(88, parsed.confidence)
        assertTrue(parsed.usedAi)

        val badJson = """{"templateId":"NOT_A_REAL_TEMPLATE","confidence":99}"""
        assertNull(DashboardImageMatcher.parseAiLayoutJson(badJson))
    }

    @Test
    fun hexRgbParserHandlesSixAndEightDigitHex() {
        val rgb = DashboardImageMatcher.parseHexRgb("#01B8AA")
        assertEquals(RgbColor(1, 184, 170), rgb)
        val argb = DashboardImageMatcher.parseHexRgb("#FF22D3EE")
        assertEquals(RgbColor(34, 211, 238), argb)
        assertNull(DashboardImageMatcher.parseHexRgb("invalid"))
    }
}
