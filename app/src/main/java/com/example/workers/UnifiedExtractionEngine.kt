package com.example.workers

import android.util.Log
import com.example.model.DataFrame
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.Inflater
import kotlin.math.abs

private const val EXT_TAG = "UnifiedExtraction"

enum class UnifiedFileType(val wireName: String, val labelEn: String) {
    SPREADSHEET("spreadsheet", "Spreadsheet (Excel/CSV)"),
    DOCUMENT("document", "PDF Document"),
    TEXT("text", "Plain Text / Document")
}

enum class CellSemanticType(val label: String) {
    NUMERIC("Numeric"),
    CURRENCY("Currency"),
    PERCENT("Percent"),
    DATE("Date"),
    EMAIL("Email"),
    PHONE("Phone"),
    IDENTIFIER("ID"),
    CATEGORY("Category"),
    FREE_TEXT("Text"),
    EMPTY("Empty")
}

data class DetectedTableRange(
    val tableIndex: Int,
    val startRow: Int,
    val endRow: Int,
    val startCol: Int,
    val endCol: Int,
    val headerRow: Int,
    val rowCount: Int,
    val colCount: Int,
    val sampleHeaders: List<String>
)

data class ClassifiedColumnProfile(
    val columnName: String,
    val semanticType: CellSemanticType,
    val confidence: Double,
    val nonEmptyCount: Int,
    val uniqueCount: Int
)

data class ParsedPdfResult(
    val isDigital: Boolean,
    val pageCountEstimate: Int,
    val extractedText: String,
    val uncertainRegions: List<String> = emptyList(),
    val warning: String? = null
)

data class ExtractedKeyFields(
    val date: String? = null,
    val parties: List<String> = emptyList(),
    val amounts: List<String> = emptyList(),
    val identifiers: List<String> = emptyList()
)

data class ExtractedTableData(
    val headers: List<String>,
    val rows: List<List<String>>
)

data class ExtractedDocumentResult(
    val fileType: UnifiedFileType,
    val documentType: String,
    val rawText: String,
    val sheets: List<String>,
    val tables: List<ExtractedTableData>,
    val keyFields: ExtractedKeyFields,
    val summary: Map<String, String>,
    val anomalies: List<String>,
    val uncertainRegions: List<String>,
    val isValidated: Boolean,
    val validationIssues: List<String>,
    val usedCloudGemini: Boolean
)

data class ExtractionValidationResult(
    val isValid: Boolean,
    val issues: List<String>
)

data class SubtotalCleanupResult(
    val frame: DataFrame,
    val blankRowsRemoved: Int,
    val subtotalRowsRemoved: Int,
    val filledDownCells: Int
)

/**
 * Pure-Kotlin Unified Information Extraction Engine for Abbasi Data Studio.
 * Handles Excel/CSV spreadsheets, digital/scanned PDF documents, and plain text.
 *
 * Design mirrors a production ML extraction architecture:
 * - Deterministic pandas-style summaries (zero hallucination)
 * - Messy table boundary detection (density + gap scan)
 * - Merged-cell fill-down & subtotal/total row removal
 * - Contextual cell-type sequence classification
 * - Digital vs scanned PDF text-layer extraction (with honest [UNCERTAIN] marking)
 * - Strict-schema Gemini extraction + programmatic cross-check validator
 */
object UnifiedExtractionEngine {

    private val TOTAL_ROW_REGEX = Regex(
        "(?i)^\\s*(grand\\s*total|sub\\s*-?\\s*total|total|sum|overall\\s*total|net\\s*total|gross\\s*total)\\b.*$"
    )
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val PHONE_REGEX = Regex("^[+]?[0-9\\s()\\-]{7,18}$")
    private val CURRENCY_REGEX = Regex("(?i)^(\\$|€|£|rs\\.?|pkr|usd|eur|gbp|aed|sar|inr)\\s*-?[\\d,]+(\\.\\d+)?$|^-?[\\d,]+(\\.\\d+)?\\s*(\\$|€|£|usd|pkr|rs\\.?)$")
    private val PERCENT_REGEX = Regex("^-?\\d+(\\.\\d+)?\\s*%$")
    private val DATE_REGEX = Regex("^(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}|[A-Za-z]{3,9}\\s+\\d{1,2},?\\s+\\d{4})$")
    private val AMOUNT_IN_TEXT_REGEX = Regex("(?i)(?:\\$|€|£|USD|PKR|Rs\\.?)\\s*[\\d,]+(?:\\.\\d{1,2})?")
    private val DATE_IN_TEXT_REGEX = Regex("\\b(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{2,4})\\b")

    private val extractionSchema = Schema.obj(
        properties = mapOf(
            "file_type" to Schema.enumeration(listOf("spreadsheet", "document", "text")),
            "document_type" to Schema.string(description = "Detected document type e.g. invoice, sales_report, ledger, statement"),
            "key_date" to Schema.string(description = "Primary date appearing in the source, or empty string if missing"),
            "parties" to Schema.array(Schema.string(), description = "Companies, clients, or people named in source"),
            "amounts" to Schema.array(Schema.string(), description = "Exact monetary amounts appearing in source"),
            "identifiers" to Schema.array(Schema.string(), description = "Invoice numbers, order IDs, reference codes"),
            "anomalies" to Schema.array(Schema.string(), description = "Any mismatches, missing values, or suspicious figures"),
            "uncertain_regions" to Schema.array(Schema.string(), description = "Any unreadable or [UNCERTAIN] sections"),
            "summary_note" to Schema.string(description = "Concise factual summary using ONLY numbers present in source")
        ),
        optionalProperties = listOf("key_date", "parties", "amounts", "identifiers", "anomalies", "uncertain_regions")
    )

    private val extractionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = extractionSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    /** 1. File type detection */
    fun detectFileType(fileNameOrPath: String): UnifiedFileType {
        val ext = fileNameOrPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "xlsx", "xlsm", "xls", "csv", "tsv" -> UnifiedFileType.SPREADSHEET
            "pdf" -> UnifiedFileType.DOCUMENT
            else -> UnifiedFileType.TEXT
        }
    }

    /** 2. Messy table boundary detection (inspired by MoteML read-sheet) */
    fun detectTables(rawRows: List<List<String>>): List<DetectedTableRange> {
        if (rawRows.isEmpty()) return emptyList()
        val maxCols = rawRows.maxOfOrNull { it.size } ?: 0
        if (maxCols == 0) return emptyList()

        val rowDensities = rawRows.map { row ->
            val nonBlank = row.count { it.trim().isNotEmpty() }
            nonBlank
        }

        val tables = mutableListOf<DetectedTableRange>()
        var r = 0
        while (r < rawRows.size) {
            // Skip sparse banner/title/blank rows (require >= 2 populated cells unless single-column sheet)
            val minNeeded = if (maxCols == 1) 1 else 2
            if (rowDensities[r] < minNeeded) {
                r++
                continue
            }
            val start = r
            var end = r
            while (end + 1 < rawRows.size && rowDensities[end + 1] > 0) {
                end++
            }
            val blockRows = rawRows.subList(start, end + 1)
            val nonEmptyCols = (0 until maxCols).filter { c ->
                blockRows.any { it.getOrNull(c)?.trim().orEmpty().isNotEmpty() }
            }
            if (nonEmptyCols.isNotEmpty() && blockRows.size >= 2) {
                val startCol = nonEmptyCols.first()
                val endCol = nonEmptyCols.last()
                val headerIdx = pickHeaderRowIndex(blockRows, startCol, endCol)
                val headers = (startCol..endCol).map { c ->
                    blockRows[headerIdx].getOrNull(c)?.trim().orEmpty().ifBlank { "Column_${c + 1}" }
                }
                tables.add(
                    DetectedTableRange(
                        tableIndex = tables.size + 1,
                        startRow = start + headerIdx,
                        endRow = end,
                        startCol = startCol,
                        endCol = endCol,
                        headerRow = start + headerIdx,
                        rowCount = (blockRows.size - headerIdx - 1).coerceAtLeast(0),
                        colCount = endCol - startCol + 1,
                        sampleHeaders = headers
                    )
                )
            }
            r = end + 1
        }
        return tables
    }

    private fun pickHeaderRowIndex(blockRows: List<List<String>>, startCol: Int, endCol: Int): Int {
        // Choose first row in top 3 rows with highest ratio of non-numeric text labels
        var bestIdx = 0
        var bestScore = -1.0
        for (idx in 0 until minOf(3, blockRows.size)) {
            val row = blockRows[idx]
            val cells = (startCol..endCol).map { row.getOrNull(it)?.trim().orEmpty() }
            val nonEmpty = cells.count { it.isNotEmpty() }
            val textCells = cells.count { it.isNotEmpty() && ValueParsers.parseNumber(it) == null }
            val score = nonEmpty * 1.0 + textCells * 1.5
            if (score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }
        return bestIdx
    }

    /** 3. Remove blank rows, detect/exclude subtotal & total rows, and safely fill down merged leading categories */
    fun cleanSpreadsheetStructure(frame: DataFrame, fillDownMergedFirstCol: Boolean = true): SubtotalCleanupResult {
        if (frame.columns.isEmpty() || frame.rows.isEmpty()) {
            return SubtotalCleanupResult(frame, 0, 0, 0)
        }
        var blanks = 0
        var subtotals = 0
        var filled = 0
        val keptRows = mutableListOf<MutableList<String>>()

        for (row in frame.rows) {
            val normalized = frame.columns.indices.map { c -> row.getOrNull(c)?.trim().orEmpty() }.toMutableList()
            if (normalized.all { it.isEmpty() }) {
                blanks++
                continue
            }
            val firstNonEmpty = normalized.firstOrNull { it.isNotEmpty() }.orEmpty()
            val secondText = normalized.getOrNull(1).orEmpty()
            if (TOTAL_ROW_REGEX.matches(firstNonEmpty) || TOTAL_ROW_REGEX.matches(secondText)) {
                subtotals++
                continue
            }
            keptRows.add(normalized)
        }

        // Fill-down merged cells ONLY for the first text/category column when subsequent columns have data
        if (fillDownMergedFirstCol && keptRows.size >= 3 && frame.columns.size >= 2) {
            val firstColValues = keptRows.map { it[0] }
            val numericCount = firstColValues.count { it.isNotEmpty() && ValueParsers.parseNumber(it) != null }
            val blankRatio = firstColValues.count { it.isEmpty() }.toDouble() / keptRows.size
            val looksMergedCategory = numericCount < firstColValues.count { it.isNotEmpty() } * 0.3 && blankRatio in 0.05..0.65
            if (looksMergedCategory) {
                var lastSeen = ""
                for (row in keptRows) {
                    if (row[0].isNotEmpty()) {
                        lastSeen = row[0]
                    } else if (lastSeen.isNotEmpty() && row.drop(1).any { it.isNotEmpty() }) {
                        row[0] = lastSeen
                        filled++
                    }
                }
            }
        }

        return SubtotalCleanupResult(
            frame = frame.copy(rows = keptRows),
            blankRowsRemoved = blanks,
            subtotalRowsRemoved = subtotals,
            filledDownCells = filled
        )
    }

    /** 4. Contextual cell-type classifier (LightGBM+CRF-inspired column scoring) */
    fun classifyColumns(frame: DataFrame): List<ClassifiedColumnProfile> {
        return frame.columns.mapIndexed { cIdx, colName ->
            val values = frame.rows.map { it.getOrNull(cIdx)?.trim().orEmpty() }
            val nonEmpty = values.filter { it.isNotEmpty() }
            if (nonEmpty.isEmpty()) {
                return@mapIndexed ClassifiedColumnProfile(colName, CellSemanticType.EMPTY, 1.0, 0, 0)
            }
            val n = nonEmpty.size.toDouble()
            val nameLower = colName.lowercase(Locale.ROOT)

            val currencyScore = nonEmpty.count { CURRENCY_REGEX.matches(it) } / n +
                if (listOf("price", "revenue", "sales", "cost", "amount", "salary", "profit").any { it in nameLower }) 0.25 else 0.0
            val percentScore = nonEmpty.count { PERCENT_REGEX.matches(it) } / n +
                if (listOf("pct", "percent", "rate", "margin", "ratio").any { it in nameLower }) 0.2 else 0.0
            val emailScore = nonEmpty.count { EMAIL_REGEX.matches(it) } / n
            val phoneScore = nonEmpty.count { PHONE_REGEX.matches(it) } / n +
                if (listOf("phone", "mobile", "tel", "contact").any { it in nameLower }) 0.2 else 0.0
            val dateScore = nonEmpty.count { DATE_REGEX.matches(it) || ValueParsers.parseDateToIso(it) != null } / n +
                if (listOf("date", "time", "month", "year", "day").any { it in nameLower }) 0.2 else 0.0
            val numericScore = nonEmpty.count { ValueParsers.parseNumber(it) != null } / n
            val uniqueRatio = nonEmpty.toSet().size / n
            val idScore = if (uniqueRatio >= 0.9 && listOf("id", "code", "sku", "order", "ref", "invoice").any { it in nameLower }) 0.92 else 0.0
            val catScore = if (uniqueRatio <= 0.35 && numericScore < 0.5) 0.85 else if (nonEmpty.toSet().size <= 12 && numericScore < 0.4) 0.72 else 0.0

            val ranked = listOf(
                CellSemanticType.EMAIL to emailScore,
                CellSemanticType.PHONE to phoneScore,
                CellSemanticType.PERCENT to percentScore,
                CellSemanticType.CURRENCY to currencyScore,
                CellSemanticType.DATE to dateScore,
                CellSemanticType.IDENTIFIER to idScore,
                CellSemanticType.NUMERIC to numericScore,
                CellSemanticType.CATEGORY to catScore,
                CellSemanticType.FREE_TEXT to 0.4
            ).maxByOrNull { it.second } ?: (CellSemanticType.FREE_TEXT to 0.4)

            val finalType = if (ranked.first == CellSemanticType.CURRENCY && numericScore < 0.5) CellSemanticType.FREE_TEXT else ranked.first
            ClassifiedColumnProfile(
                columnName = colName,
                semanticType = finalType,
                confidence = ranked.second.coerceIn(0.0, 1.0),
                nonEmptyCount = nonEmpty.size,
                uniqueCount = nonEmpty.toSet().size
            )
        }
    }

    /** 5. Pure deterministic spreadsheet summary (pandas-equivalent, zero hallucination) */
    fun extractDeterministicSummary(frame: DataFrame): Map<String, String> {
        val out = linkedMapOf<String, String>()
        out["rows"] = frame.rowCount.toString()
        out["columns"] = frame.colCount.toString()
        frame.columns.forEachIndexed { cIdx, col ->
            val nums = frame.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) }
            if (nums.size >= (frame.rowCount * 0.5).coerceAtLeast(1.0)) {
                val sum = nums.sum()
                val avg = sum / nums.size
                val sorted = nums.sorted()
                val median = sorted[sorted.size / 2]
                if (!ValueParsers.isNonSummableColumn(col)) {
                    out["$col.sum"] = ValueParsers.formatExact(sum)
                }
                out["$col.mean"] = ValueParsers.formatExact(avg)
                out["$col.median"] = ValueParsers.formatExact(median)
                out["$col.min"] = ValueParsers.formatExact(sorted.first())
                out["$col.max"] = ValueParsers.formatExact(sorted.last())
            }
        }
        return out
    }

    /** 6. Lightweight pure-Kotlin PDF digital vs scanned/encrypted text-layer parser */
    fun parsePdf(file: File): ParsedPdfResult {
        if (!file.exists() || file.length() == 0L) {
            return ParsedPdfResult(
                isDigital = false,
                pageCountEstimate = 0,
                extractedText = "",
                uncertainRegions = listOf("[UNCERTAIN] Empty or missing PDF file."),
                warning = "PDF file is empty or missing."
            )
        }
        return try {
            val bytes = file.readBytes()
            val latin = String(bytes, Charsets.ISO_8859_1)
            val pageCount = Regex("/Type\\s*/Page\\b").findAll(latin).count().coerceAtLeast(1)

            // Detect encrypted / password-protected PDFs before attempting text extraction
            if (Regex("/Encrypt\\s+(\\d+\\s+\\d+\\s+R|<<)").containsMatchIn(latin)) {
                return ParsedPdfResult(
                    isDigital = false,
                    pageCountEstimate = pageCount,
                    extractedText = "[UNCERTAIN] Encrypted or password-protected PDF detected — cannot read text without decrypting first.",
                    uncertainRegions = listOf("[UNCERTAIN] Encrypted PDF requires unlocking before import."),
                    warning = "Encrypted/password-protected PDF detected."
                )
            }

            val extracted = StringBuilder()
            // Inspect raw and FlateDecode-compressed streams for PDF BT..ET text blocks
            val streamRegex = Regex("stream\\r?\\n([\\s\\S]*?)\\r?\\nendstream")
            for (match in streamRegex.findAll(latin)) {
                val rawChunk = match.groupValues[1].toByteArray(Charsets.ISO_8859_1)
                val decoded = tryInflate(rawChunk) ?: rawChunk
                val textStream = String(decoded, Charsets.ISO_8859_1)
                if (textStream.contains("BT") && textStream.contains("ET")) {
                    extractTextOperators(textStream, extracted)
                }
            }
            // Also check uncompressed direct content
            if (extracted.isBlank() && latin.contains("BT") && latin.contains("ET")) {
                extractTextOperators(latin, extracted)
            }

            val clean = extracted.toString()
                .replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), " ")
                .replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()

            if (clean.length >= 25) {
                ParsedPdfResult(
                    isDigital = true,
                    pageCountEstimate = pageCount,
                    extractedText = clean
                )
            } else {
                ParsedPdfResult(
                    isDigital = false,
                    pageCountEstimate = pageCount,
                    extractedText = "[UNCERTAIN] Scanned/image-only PDF detected ($pageCount page(s), no embedded text layer).",
                    uncertainRegions = listOf("[UNCERTAIN] Image-only scanned PDF requires OCR / Vision review."),
                    warning = "Scanned PDF detected — no digital text layer found."
                )
            }
        } catch (e: Exception) {
            Log.e(EXT_TAG, "PDF parsing failed: ${e.message}", e)
            ParsedPdfResult(
                isDigital = false,
                pageCountEstimate = 0,
                extractedText = "[UNCERTAIN] Corrupt or encrypted PDF stream.",
                uncertainRegions = listOf("[UNCERTAIN] ${e.message ?: "Unreadable PDF"}"),
                warning = "Could not parse PDF: ${e.message}"
            )
        }
    }

    private fun tryInflate(data: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(data)
            val bos = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    bos.write(buf, 0, n)
                }
            }
            inflater.end()
            if (bos.size() > 0) bos.toByteArray() else null
        }.getOrNull()
    }

    private fun extractTextOperators(stream: String, out: StringBuilder) {
        // Extract literal strings inside (...) followed by Tj or [...] TJ
        val literalRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")
        val blockRegex = Regex("BT([\\s\\S]*?)ET")
        for (block in blockRegex.findAll(stream)) {
            val content = block.groupValues[1]
            var appended = false
            for (m in literalRegex.findAll(content)) {
                val token = m.groupValues[1]
                    .replace("\\n", "\n")
                    .replace("\\r", " ")
                    .replace("\\t", " ")
                    .replace("\\(", "(")
                    .replace("\\)", ")")
                    .replace("\\\\", "\\")
                if (token.isNotBlank()) {
                    out.append(token).append(' ')
                    appended = true
                }
            }
            if (appended) out.append('\n')
        }
    }

    /** 7. Programmatic extraction validator (NEVER trust LLM output blindly!) */
    fun validateExtraction(doc: ExtractedDocumentResult): ExtractionValidationResult {
        val issues = mutableListOf<String>()

        if (doc.fileType == UnifiedFileType.SPREADSHEET) {
            doc.tables.forEachIndexed { idx, t ->
                val expectedCols = t.headers.size
                val mismatched = t.rows.count { it.size != expectedCols }
                if (mismatched > 0) {
                    issues.add("Table ${idx + 1} has $mismatched row(s) with mismatched column counts.")
                }
            }
            // Cross-check extracted sum against recomputed values when table exists
            val mainTable = doc.tables.firstOrNull()
            if (mainTable != null) {
                mainTable.headers.forEachIndexed { cIdx, col ->
                    val reportedSum = doc.summary["$col.sum"]?.let { ValueParsers.parseNumber(it) }
                    if (reportedSum != null) {
                        val recomputed = mainTable.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) }.sum()
                        val tolerance = abs(recomputed) * 0.01 + 0.05
                        if (abs(reportedSum - recomputed) > tolerance) {
                            issues.add("Sum mismatch on '$col': reported=$reportedSum vs recomputed=$recomputed.")
                        }
                    }
                }
            }
        }

        // Verify amounts contain valid digits
        doc.keyFields.amounts.forEach { amt ->
            if (ValueParsers.parseNumber(amt) == null) {
                issues.add("Invalid monetary amount format: '$amt'.")
            }
        }

        if (doc.uncertainRegions.isNotEmpty()) {
            issues.add("${doc.uncertainRegions.size} region(s) marked [UNCERTAIN] — manual verification advised.")
        }

        val criticalFail = issues.any { it.startsWith("Sum mismatch") || it.startsWith("Invalid monetary") }
        return ExtractionValidationResult(isValid = !criticalFail, issues = issues)
    }

    /** 8. Unified Extraction Entry Point (Excel/CSV, PDF, or Text) with optional strict-JSON Gemini pass */
    suspend fun processTextOrDocument(
        fileName: String,
        rawText: String,
        useCloudGemini: Boolean
    ): ExtractedDocumentResult {
        val fileType = detectFileType(fileName)
        val localAmounts = AMOUNT_IN_TEXT_REGEX.findAll(rawText).map { it.value.trim() }.distinct().take(20).toList()
        val localDates = DATE_IN_TEXT_REGEX.findAll(rawText).map { it.value.trim() }.distinct().toList()
        val uncertain = if (rawText.contains("[UNCERTAIN]")) {
            listOf("Document contains [UNCERTAIN] regions requiring visual/OCR review.")
        } else emptyList()

        var docType = if (fileType == UnifiedFileType.DOCUMENT) "document" else "plain_text"
        var parties = emptyList<String>()
        var amounts = localAmounts
        var identifiers = emptyList<String>()
        var keyDate = localDates.firstOrNull()
        var anomalies = emptyList<String>()
        var uncertainAll = uncertain
        var summaryMap = linkedMapOf("char_count" to rawText.length.toString())
        var usedCloud = false

        if (useCloudGemini && rawText.isNotBlank()) {
            val prompt = """
You are a document information extraction specialist. Given parsed content, extract ONLY facts that actually appear in the source.
Rules:
- Missing field -> empty string or empty array.
- Never invent or infer values.
- Mark unreadable regions as "[UNCERTAIN]".

FILE TYPE: ${fileType.wireName}
FILE NAME: $fileName
PARSED CONTENT:
${rawText.take(12000)}
""".trimIndent()
            try {
                val jsonText = withTimeout(22_000L) {
                    val buf = StringBuilder()
                    extractionModel.generateContentStream(prompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    buf.toString().trim()
                }
                if (jsonText.isNotBlank()) {
                    val json = JSONObject(jsonText)
                    usedCloud = true
                    docType = json.optString("document_type", docType).ifBlank { docType }
                    keyDate = json.optString("key_date").takeIf { it.isNotBlank() } ?: keyDate
                    parties = json.optJSONArray("parties").toStringList()
                    val llmAmounts = json.optJSONArray("amounts").toStringList()
                    if (llmAmounts.isNotEmpty()) amounts = llmAmounts
                    identifiers = json.optJSONArray("identifiers").toStringList()
                    anomalies = json.optJSONArray("anomalies").toStringList()
                    val llmUncertain = json.optJSONArray("uncertain_regions").toStringList()
                    if (llmUncertain.isNotEmpty()) uncertainAll = (uncertainAll + llmUncertain).distinct()
                    val note = json.optString("summary_note")
                    if (note.isNotBlank()) summaryMap["note"] = note
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(EXT_TAG, "Gemini extraction timed out; using deterministic parse", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(EXT_TAG, "Gemini extraction failed; using deterministic parse", e)
            }
        }

        val initial = ExtractedDocumentResult(
            fileType = fileType,
            documentType = docType,
            rawText = rawText,
            sheets = emptyList(),
            tables = emptyList(),
            keyFields = ExtractedKeyFields(
                date = keyDate,
                parties = parties,
                amounts = amounts,
                identifiers = identifiers
            ),
            summary = summaryMap,
            anomalies = anomalies,
            uncertainRegions = uncertainAll,
            isValidated = true,
            validationIssues = emptyList(),
            usedCloudGemini = usedCloud
        )
        val validation = validateExtraction(initial)
        return initial.copy(
            isValidated = validation.isValid,
            validationIssues = validation.issues
        )
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { i -> optString(i).takeIf { it.isNotBlank() } }
    }
}
