package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.model.DashboardTemplate
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "DashboardImageMatcher"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val LOCAL_CONFIDENCE_THRESHOLD = 78

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class RgbColor(val r: Int, val g: Int, val b: Int) {
    fun luminance(): Double = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
    fun saturation(): Double {
        val maxC = max(r, max(g, b)).toDouble()
        val minC = min(r, min(g, b)).toDouble()
        return if (maxC == 0.0) 0.0 else (maxC - minC) / maxC
    }
    fun toHex(): String = String.format(Locale.ROOT, "#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

data class DashboardImageMetrics(
    val isDark: Boolean,
    val canvasRgb: RgbColor,
    val headerRgb: RgbColor,
    val accentRgb: RgbColor
)

data class DashboardImageMatchResult(
    val template: DashboardTemplate,
    val confidence: Int,
    val usedAi: Boolean,
    val summaryEn: String,
    val summaryUr: String,
    val extractedAccentHex: String = "",
    val isDarkDetected: Boolean = false,
    val aiFallbackNote: String = ""
)

sealed interface DashboardMatchUiState {
    data object Idle : DashboardMatchUiState
    data class Matching(val messageEn: String, val messageUr: String) : DashboardMatchUiState
    data class Matched(val result: DashboardImageMatchResult) : DashboardMatchUiState
    data class Error(val messageEn: String, val messageUr: String) : DashboardMatchUiState
}

/**
 * Converts an uploaded dashboard template screenshot/image into one of the app's
 * coded DashboardTemplate layouts filled strictly with REAL analyzed data.
 *
 * Strategy:
 * 1. Algorithmic Bitmap color/luminance match runs first (fast, offline, deterministic).
 * 2. If match confidence < LOCAL_CONFIDENCE_THRESHOLD (or custom style), calls Gemini
 *    via Firebase AI Logic (zero API key) with the resized image and structured JSON schema
 *    to pick the closest coded dashboard layout.
 * 3. If offline / AI fails, reports the fallback honestly and applies the best local match.
 *    Never fabricates fake KPI numbers or charts.
 */
object DashboardImageMatcher {

    private val layoutSchema = Schema.obj(
        properties = mapOf(
            "templateId" to Schema.enumeration(
                values = DashboardTemplate.entries.map { it.id },
                description = "Exact ID of the closest matching coded dashboard layout"
            ),
            "confidence" to Schema.integer(
                description = "Confidence score from 0 to 100"
            ),
            "isDarkTheme" to Schema.boolean(
                description = "Whether the uploaded dashboard image uses a dark canvas"
            ),
            "detectedAccentHex" to Schema.string(
                description = "Dominant accent color as #RRGGBB"
            ),
            "reasonEn" to Schema.string(
                description = "Short plain-language reason why this coded layout matches the image (1 sentence)"
            ),
            "reasonUr" to Schema.string(
                description = "Same short reason in natural Urdu (1 sentence)"
            )
        ),
        optionalProperties = listOf("detectedAccentHex", "reasonUr")
    )

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = layoutSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        buildModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        buildModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    fun parseHexRgb(hex: String): RgbColor? {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6 && clean.length != 8) return null
        val rgbHex = if (clean.length == 8) clean.substring(2) else clean
        return runCatching {
            RgbColor(
                r = rgbHex.substring(0, 2).toInt(16),
                g = rgbHex.substring(2, 4).toInt(16),
                b = rgbHex.substring(4, 6).toInt(16)
            )
        }.getOrNull()
    }

    /**
     * Pure-Kotlin template scorer (unit-testable without Android runtime).
     */
    fun scoreBestTemplate(metrics: DashboardImageMetrics): Pair<DashboardTemplate, Int> {
        var bestTemplate = DashboardTemplate.CORPORATE_NAVY
        var bestScore = -1.0

        for (t in DashboardTemplate.entries) {
            val canvas = parseHexRgb(t.canvasHex) ?: RgbColor(245, 245, 245)
            val header = parseHexRgb(t.headerBgHex) ?: RgbColor(30, 41, 59)
            val primary = parseHexRgb(t.primaryHex) ?: RgbColor(79, 70, 229)

            // Polarity (dark vs light) is the strongest visual signal (max 45 pts)
            val polarityScore = if (t.isDark == metrics.isDark) 45.0 else 5.0
            // Accent color closeness (max 35 pts)
            val accentDist = colorDistance(metrics.accentRgb, primary)
            val accentScore = (1.0 - (accentDist / 441.67)).coerceIn(0.0, 1.0) * 35.0
            // Canvas & header tone closeness (max 20 pts)
            val canvasDist = colorDistance(metrics.canvasRgb, canvas)
            val headerDist = colorDistance(metrics.headerRgb, header)
            val surfaceScore = (
                (1.0 - (canvasDist / 441.67)).coerceIn(0.0, 1.0) * 12.0 +
                    (1.0 - (headerDist / 441.67)).coerceIn(0.0, 1.0) * 8.0
                )

            val total = polarityScore + accentScore + surfaceScore
            if (total > bestScore) {
                bestScore = total
                bestTemplate = t
            }
        }
        return bestTemplate to bestScore.toInt().coerceIn(0, 100)
    }

    /**
     * Parses structured JSON returned by Gemini into a validated DashboardImageMatchResult.
     */
    fun parseAiLayoutJson(jsonString: String): DashboardImageMatchResult? {
        if (jsonString.isBlank()) return null
        return runCatching {
            val obj = JSONObject(jsonString)
            val id = obj.optString("templateId", "")
            val template = DashboardTemplate.fromNameOrNull(id) ?: return null
            val confidence = obj.optInt("confidence", 75).coerceIn(0, 100)
            val isDark = obj.optBoolean("isDarkTheme", template.isDark)
            val accent = obj.optString("detectedAccentHex", template.primaryHex)
            val reasonEn = obj.optString("reasonEn", "").ifBlank {
                "Adapted image layout into '${template.titleEn}' using your real analyzed data."
            }
            val reasonUr = obj.optString("reasonUr", "").ifBlank {
                "تصویر کا لے آؤٹ '${template.titleUr}' میں تبدیل کر دیا گیا — صرف آپ کا اصل ڈیٹا استعمال ہوا۔"
            }
            DashboardImageMatchResult(
                template = template,
                confidence = confidence,
                usedAi = true,
                summaryEn = reasonEn,
                summaryUr = reasonUr,
                extractedAccentHex = accent,
                isDarkDetected = isDark
            )
        }.getOrNull()
    }

    fun extractMetrics(bitmap: Bitmap): DashboardImageMetrics {
        val scaled = scaleDown(bitmap, 120)
        val w = scaled.width
        val h = scaled.height
        val headerMaxY = (h * 0.22f).toInt().coerceAtLeast(1)

        var bgR = 0L; var bgG = 0L; var bgB = 0L; var bgN = 0L
        var hdR = 0L; var hdG = 0L; var hdB = 0L; var hdN = 0L
        var acR = 0L; var acG = 0L; var acB = 0L; var acN = 0L

        val step = if (w * h > 4000) 2 else 1
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = scaled.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val c = RgbColor(r, g, b)
                val sat = c.saturation()
                val lum = c.luminance()

                if (y < headerMaxY) {
                    hdR += r; hdG += g; hdB += b; hdN++
                }
                if (sat < 0.22 || lum > 0.90 || lum < 0.14) {
                    bgR += r; bgG += g; bgB += b; bgN++
                } else if (sat >= 0.35 && lum in 0.18..0.85) {
                    acR += r; acG += g; acB += b; acN++
                }
                x += step
            }
            y += step
        }

        val canvasRgb = if (bgN > 0) RgbColor((bgR / bgN).toInt(), (bgG / bgN).toInt(), (bgB / bgN).toInt())
        else RgbColor(245, 245, 245)
        val headerRgb = if (hdN > 0) RgbColor((hdR / hdN).toInt(), (hdG / hdN).toInt(), (hdB / hdN).toInt())
        else canvasRgb
        val accentRgb = if (acN > 0) RgbColor((acR / acN).toInt(), (acG / acN).toInt(), (acB / acN).toInt())
        else headerRgb

        if (scaled !== bitmap) scaled.recycle()
        return DashboardImageMetrics(
            isDark = canvasRgb.luminance() < 0.42,
            canvasRgb = canvasRgb,
            headerRgb = headerRgb,
            accentRgb = accentRgb
        )
    }

    /**
     * Safely decodes an image URI picked via Android Photo Picker (zero storage permission).
     * Downsamples large photos to stay well under memory and Gemini 20MB inline payload limits.
     */
    fun decodeSafeBitmap(context: Context, uri: Uri, maxDim: Int = 1024): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null
            val finalBmp = scaleDown(raw, maxDim)
            if (finalBmp !== raw) raw.recycle()
            finalBmp
        }.getOrNull()
    }

    suspend fun matchDashboardImage(
        bitmap: Bitmap,
        allowAiFallback: Boolean = true,
        isUrdu: Boolean = false,
        onStatus: (en: String, ur: String) -> Unit = { _, _ -> }
    ): DashboardImageMatchResult = withContext(Dispatchers.Default) {
        onStatus(
            "Analyzing uploaded dashboard layout locally...",
            "اپلوڈ کردہ ڈیش بورڈ تصویر کا جائزہ لیا جا رہا ہے..."
        )
        val metrics = extractMetrics(bitmap)
        val (localTemplate, localConfidence) = scoreBestTemplate(metrics)

        if (localConfidence >= LOCAL_CONFIDENCE_THRESHOLD || !allowAiFallback) {
            val toneEn = if (metrics.isDark) "dark theme" else "light theme"
            val toneUr = if (metrics.isDark) "ڈارک تھیم" else "لائٹ تھیم"
            return@withContext DashboardImageMatchResult(
                template = localTemplate,
                confidence = localConfidence,
                usedAi = false,
                summaryEn = "Matched locally ($localConfidence% • $toneEn) to '${localTemplate.titleEn}' using your real analyzed data only.",
                summaryUr = "مقامی میچنگ ($localConfidence% • $toneUr) سے '${localTemplate.titleUr}' منتخب ہوا — صرف آپ کا اصل ڈیٹا شامل ہے۔",
                extractedAccentHex = metrics.accentRgb.toHex(),
                isDarkDetected = metrics.isDark
            )
        }

        // Mismatch or lower confidence -> call Gemini AI via Firebase AI Logic to select best coded layout
        onStatus(
            "Template style needs smarter matching — asking Gemini AI...",
            "لے آؤٹ کو بہتر میچ کرنے کے لیے جمنائی AI سے مشورہ جاری ہے..."
        )
        var fallbackNote = ""
        try {
            val aiResult = callGeminiLayoutMatcher(bitmap)
            if (aiResult != null) return@withContext aiResult
            fallbackNote = if (isUrdu) {
                "AI جواب خالی آیا — بہترین مقامی لے آؤٹ لاگو کیا گیا۔"
            } else {
                "AI returned empty layout; applied best local match."
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Gemini layout match timed out", e)
            fallbackNote = if (isUrdu) {
                "AI ٹائم آؤٹ — بہترین مقامی لے آؤٹ لاگو کیا گیا۔"
            } else {
                "AI request timed out; applied best local match."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini dashboard layout matching failed", e)
            fallbackNote = if (isUrdu) {
                "AI دستیاب نہیں (آف لائن یا محدود) — بہترین مقامی لے آؤٹ لاگو کیا گیا۔"
            } else {
                "AI unavailable (${e.localizedMessage?.take(60) ?: "offline"}); applied best local match."
            }
        }

        DashboardImageMatchResult(
            template = localTemplate,
            confidence = localConfidence,
            usedAi = false,
            summaryEn = "Applied '${localTemplate.titleEn}' ($localConfidence% local match) with real analyzed data only.",
            summaryUr = "'${localTemplate.titleUr}' ($localConfidence% مقامی میچ) لاگو کر دیا گیا — صرف اصل ڈیٹا شامل ہے۔",
            extractedAccentHex = metrics.accentRgb.toHex(),
            isDarkDetected = metrics.isDark,
            aiFallbackNote = fallbackNote
        )
    }

    private suspend fun callGeminiLayoutMatcher(bitmap: Bitmap): DashboardImageMatchResult? {
        val aiBitmap = scaleDown(bitmap, 1024)
        val templateGuide = DashboardTemplate.entries.joinToString("\n") { t ->
            "- ${t.id}: ${t.titleEn} (${if (t.isDark) "dark" else "light"}, primary=${t.primaryHex}, header=${t.headerBgHex}, bestFor=${t.bestForEn})"
        }
        val prompt = content {
            image(aiBitmap)
            text(
                """
                You are a BI dashboard layout matcher.
                Inspect the uploaded dashboard template image (colors, dark/light canvas, card hierarchy, charts, header style).
                Pick the SINGLE closest coded template from the allowed list below.
                Do NOT invent any data numbers. Return JSON matching the schema.
                Allowed templates:
                $templateGuide
                """.trimIndent()
            )
        }

        val jsonText = runWithFailover { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (aiBitmap !== bitmap) aiBitmap.recycle()
        return parseAiLayoutJson(jsonText)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFailover(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary Gemini model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(src.width, src.height)
        if (maxSide <= maxDim || maxSide <= 0) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun colorDistance(a: RgbColor, b: RgbColor): Double {
        val dr = (a.r - b.r).toDouble()
        val dg = (a.g - b.g).toDouble()
        val db = (a.b - b.b).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }
}
