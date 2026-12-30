package com.example.feature.ocr

import android.util.Log
import com.example.data.parsers.XlsxParser
import com.example.model.DataFrame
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.Locale

private const val TAG = "ImagePdfToExcelEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_INLINE_BYTES = 20L * 1024L * 1024L // 20 MB Firebase AI Logic limit

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class FlaggedCell(
    val rowIndex: Int, // 0-based
    val colIndex: Int, // 0-based
    val reason: String
)

data class OcrExtractionResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val flaggedCells: List<FlaggedCell>,
    val notes: String,
    val modelUsed: String
) {
    fun toDataFrame(sheetName: String = "ExtractedData"): DataFrame =
        DataFrame(columns, rows, sheetName)
}

/**
 * Module 9: Image/PDF to Excel engine powered by Gemini via Firebase AI Logic.
 * - Requires explicit user consent before sending any file bytes to Gemini.
 * - Never uses API keys or mock fallback data.
 * - Streams structured JSON using Schema.obj + split-timeout failover.
 */
object ImagePdfToExcelEngine {

    private val tableSchema = Schema.obj(
        properties = mapOf(
            "columns" to Schema.array(
                items = Schema.string(),
                description = "Exact header names in left-to-right column order"
            ),
            "rows" to Schema.array(
                items = Schema.array(items = Schema.string()),
                description = "Extracted table rows matching the columns order verbatim"
            ),
            "flagged" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "row" to Schema.integer(description = "0-based row index"),
                        "col" to Schema.integer(description = "0-based column index"),
                        "reason" to Schema.string(description = "Why this cell is uncertain or blurry")
                    )
                ),
                description = "Cells that are blurry, handwritten, ambiguous, or need human verification"
            ),
            "notes" to Schema.string(description = "Brief note about document layout, Urdu text, or excluded non-table text")
        ),
        optionalProperties = listOf("flagged", "notes")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = tableSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        // gemini-4-hydrogen rejects ThinkingLevel.MINIMAL with HTTP 400; use LOW.
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    /**
     * Calls Gemini via Firebase AI Logic ONLY when [userConsentGranted] is true.
     * Throws clear plain-language errors on missing consent, oversized media, timeouts, or server failures.
     */
    suspend fun extractTableWithGemini(
        fileBytes: ByteArray,
        mimeType: String,
        userConsentGranted: Boolean
    ): OcrExtractionResult {
        require(userConsentGranted) {
            "Permission required: approve sending this file to Gemini AI before extraction."
        }
        require(fileBytes.isNotEmpty()) {
            "The selected file is empty (0 bytes)."
        }
        require(fileBytes.size.toLong() <= MAX_INLINE_BYTES) {
            "File is larger than 20 MB (${fileBytes.size / (1024 * 1024)} MB). Compress or split the PDF/image and retry."
        }

        val promptText = """
Extract the tabular data from this document accurately without inventing, guessing, or modifying any value.
Rules:
- Preserve exact numbers, currency symbols, dates, leading zeros, IDs, and Urdu/English text.
- Leave unreadable or empty cells blank ("") instead of inventing values, and add them to "flagged" with a short reason.
- Keep every row aligned strictly to the "columns" header count.
- Return raw JSON matching the provided schema.
        """.trimIndent()

        val promptContent = content {
            inlineData(fileBytes, mimeType)
            text(promptText)
        }

        suspend fun streamFrom(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            return buffer.toString()
        }

        var usedModel = "gemini-4-hydrogen"
        val jsonRaw = try {
            withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to flash-lite", e)
            usedModel = "gemini-3.5-flash-lite"
            withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Non-transient Gemini extraction failure", e)
                throw e
            }
            Log.w(TAG, "Primary model transient error; falling back to flash-lite", e)
            usedModel = "gemini-3.5-flash-lite"
            withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel) }
        }

        if (jsonRaw.isBlank()) {
            error("Gemini returned an empty response. Try a clearer image or smaller PDF page.")
        }
        return parseExtractionJson(jsonRaw, usedModel)
    }

    /**
     * Pure-Kotlin Moshi JSON parser (no regex or markdown code-fence stripping).
     * Works identically on Android and JVM unit tests.
     * Also auto-flags cells containing "?" markers or ragged row widths.
     */
    @Suppress("UNCHECKED_CAST")
    fun parseExtractionJson(jsonString: String, modelUsed: String = "gemini-4-hydrogen"): OcrExtractionResult {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val adapter = moshi.adapter<Map<String, Any?>>(mapType)
        val obj = adapter.fromJson(jsonString) ?: error("Invalid JSON response from extraction.")

        val columns = (obj["columns"] as? List<*>)?.map { it?.toString()?.trim().orEmpty() }
            ?: error("Missing 'columns' array in extraction response.")
        val colCount = columns.size

        val rawRows = (obj["rows"] as? List<*>) ?: emptyList<Any?>()
        val rows = mutableListOf<List<String>>()
        val flags = mutableListOf<FlaggedCell>()

        rawRows.forEachIndexed { r, item ->
            val rList = (item as? List<*>) ?: emptyList<Any?>()
            val padded = MutableList(colCount) { c ->
                if (c < rList.size) rList[c]?.toString()?.trim().orEmpty() else ""
            }
            if (rList.size != colCount && colCount > 0) {
                flags.add(FlaggedCell(r, (colCount - 1).coerceAtLeast(0), "Row column count (${rList.size}) differed from header ($colCount)"))
            }
            padded.forEachIndexed { c, cell ->
                if (cell.contains("[?]") || cell == "?") {
                    flags.add(FlaggedCell(r, c, "Marked uncertain by extraction"))
                }
            }
            rows.add(padded)
        }

        (obj["flagged"] as? List<*>)?.forEach { item ->
            val f = item as? Map<*, *> ?: return@forEach
            val ri = (f["row"] as? Number)?.toInt() ?: -1
            val ci = (f["col"] as? Number)?.toInt() ?: -1
            val reason = f["reason"]?.toString()?.ifBlank { null } ?: "Needs verification"
            if (ri in rows.indices && ci in columns.indices) {
                if (flags.none { it.rowIndex == ri && it.colIndex == ci }) {
                    flags.add(FlaggedCell(ri, ci, reason))
                }
            }
        }

        return OcrExtractionResult(
            columns = columns,
            rows = rows,
            flaggedCells = flags.sortedWith(compareBy({ it.rowIndex }, { it.colIndex })),
            notes = obj["notes"]?.toString().orEmpty(),
            modelUsed = modelUsed
        )
    }

    fun exportExtractedToXlsx(outputFile: File, result: OcrExtractionResult, sheetName: String = "ExtractedData") {
        val frame = result.toDataFrame(sheetName)
        XlsxParser.writeWorkbook(outputFile, listOf(sheetName to frame))
    }
}
