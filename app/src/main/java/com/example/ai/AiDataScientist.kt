package com.example.ai

import android.util.Log
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.WarningSeverity
import com.example.model.WorkerName
import com.example.workers.ValueParsers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "AiDataScientist"

enum class FixActionType {
    STANDARDIZE_VALUE,
    FILL_MISSING,
    FIX_NEGATIVE_ABS,
    FIX_OUTLIER_MEDIAN,
    FIX_TYPO_NUMBERS,
    SET_CELL_VALUE,
    RENAME_COLUMN,
    TRIM_AND_CLEAN,
    DROP_EMPTY_COLUMNS,
    DROP_DUPLICATE_ROWS,
    DROP_ROWS_MATCHING,
    ADD_COMPUTED_COLUMN_NOTE
}

data class DetectedDataIssue(
    val severity: String,
    val column: String,
    val issueEn: String,
    val issueUr: String,
    val affectedRows: Int = 0
)

data class AutonomousFixAction(
    val action: FixActionType,
    val column: String = "",
    val findValue: String = "",
    val replaceValue: String = "",
    val rowIndex: Int = -1,
    val newColumnName: String = "",
    val strategy: String = "",
    val reasonEn: String = "",
    val reasonUr: String = ""
)

data class DataScientistReport(
    val domainDetected: String,
    val summaryEn: String,
    val summaryUr: String,
    val healthScoreBefore: Int,
    val healthScoreAfter: Int,
    val issuesFound: List<DetectedDataIssue>,
    val fixesProposed: List<AutonomousFixAction>,
    val fixesAppliedCount: Int,
    val cellsModifiedCount: Int,
    val insightsEn: List<String>,
    val insightsUr: List<String>,
    val usedCloudGemini: Boolean,
    val providerUsedLabel: String = "Local Data Science Engine"
)

data class DataScientistExecutionResult(
    val updatedFrame: DataFrame,
    val changes: List<DataChange>,
    val warnings: List<DataWarning>,
    val logs: List<String>,
    val report: DataScientistReport
)

/**
 * In-App Autonomous AI Data Scientist.
 *
 * Inspects the actual uploaded DataFrame (headers, column types, nulls, typos,
 * near-duplicate spelling variants, numeric outliers, OCR-like digit typos,
 * impossible negatives, and user instructions in English/Urdu), asks built-in
 * Gemini AI (via Firebase AI Logic, zero API key) for a structured JSON repair plan,
 * and safely executes EVERY verified fix directly on the working DataFrame inside
 * the app — with full per-fix undo tracking in DataChange.
 *
 * If offline or cloud AI fails, automatically runs a local heuristic Data Scientist
 * engine so autonomous inspection and repair ALWAYS work inside the app.
 */
object AiDataScientist {

    suspend fun analyzeAndAutoFix(
        frame: DataFrame,
        fileName: String,
        instructions: String,
        isUrdu: Boolean,
        useCloudGemini: Boolean = true,
        customOnlyCommand: Boolean = false,
        settings: AppSettings = AppSettings(),
        requestedMode: AiProviderMode = AiProviderMode.AUTO
    ): DataScientistExecutionResult {
        if (frame.columns.isEmpty() || frame.rows.isEmpty()) {
            val emptyReport = DataScientistReport(
                domainDetected = "Empty",
                summaryEn = "The uploaded file has no data rows to analyze.",
                summaryUr = "اپ لوڈ کی گئی فائل میں تجزیے کے لیے کوئی ڈیٹا موجود نہیں ہے۔",
                healthScoreBefore = 0,
                healthScoreAfter = 0,
                issuesFound = emptyList(),
                fixesProposed = emptyList(),
                fixesAppliedCount = 0,
                cellsModifiedCount = 0,
                insightsEn = emptyList(),
                insightsUr = emptyList(),
                usedCloudGemini = false,
                providerUsedLabel = "Local Data Science Engine"
            )
            return DataScientistExecutionResult(frame, emptyList(), emptyList(), emptyList(), emptyReport)
        }

        val scoreBefore = ValueParsers.buildDataSummary(frame).qualityScore
        val snapshot = buildCompactDatasetSnapshot(frame, fileName, instructions)

        var cloudPlan: ParsedAiPlan? = null
        var usedCloud = false
        var providerLabel = "Local Data Science Engine"

        if (useCloudGemini) {
            try {
                val prompt = buildScientistPrompt(snapshot, instructions, customOnlyCommand)
                val cloudRes = AiService.generateStructuredJsonForProvider(prompt, settings, requestedMode)
                if (cloudRes != null && cloudRes.json.isNotBlank()) {
                    cloudPlan = parseAiPlanJson(cloudRes.json)
                    if (cloudPlan != null) {
                        usedCloud = true
                        providerLabel = cloudRes.providerLabel
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Cloud AI Data Scientist timed out; using local heuristic engine", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cloud AI Data Scientist unavailable; falling back to local engine", e)
            }
        }

        val lowerInst = instructions.trim().lowercase(Locale.ROOT)
        val allowImputeMissing = lowerInst.isNotBlank() && listOf("fill", "impute", "median", "mode", "missing", "blank", "بھر", "خالی").any { it in lowerInst }
        val allowFlipNegative = lowerInst.isNotBlank() && listOf("negative", "minus", "positive", "abs", "منفی", "مثبت").any { it in lowerInst }
        val allowReplaceOutliers = lowerInst.isNotBlank() && listOf("outlier", "cap", "replace extreme", "آؤٹ لائیر").any { it in lowerInst }

        // Local heuristic diagnostics always catch deterministic structural issues too
        val localIssuesAndFixes = if (customOnlyCommand && cloudPlan != null) {
            LocalDiagnostics(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        } else {
            runLocalDiagnostics(
                frame = frame,
                allowImputeMissing = allowImputeMissing,
                allowFlipNegative = allowFlipNegative,
                allowReplaceOutliers = allowReplaceOutliers
            )
        }

        val guardedCloudFixes = cloudPlan?.fixes.orEmpty().filter { fix ->
            val colValues = if (fix.column.isNotBlank()) {
                val idx = frame.columns.indexOfFirst { it.equals(fix.column.trim(), ignoreCase = true) }
                if (idx >= 0) frame.rows.map { it.getOrNull(idx).orEmpty().trim() } else emptyList()
            } else emptyList()
            val isIdCol = fix.column.isNotBlank() && ValueParsers.isIdentifierColumn(fix.column, colValues.take(60))
            when (fix.action) {
                FixActionType.FIX_NEGATIVE_ABS -> allowFlipNegative
                FixActionType.FIX_OUTLIER_MEDIAN -> allowReplaceOutliers
                FixActionType.FILL_MISSING -> allowImputeMissing && !isIdCol
                FixActionType.FIX_TYPO_NUMBERS -> !isIdCol
                FixActionType.STANDARDIZE_VALUE -> !isIdCol
                else -> true
            }
        }

        val combinedIssues = mergeIssues(cloudPlan?.issues.orEmpty(), localIssuesAndFixes.issues)
        val combinedFixes = mergeFixes(guardedCloudFixes, localIssuesAndFixes.fixes)

        val exec = applyAutonomousFixes(
            input = frame,
            fixes = combinedFixes,
            isUrdu = isUrdu
        )

        val scoreAfter = ValueParsers.buildDataSummary(exec.updatedFrame).qualityScore
            .coerceAtLeast(if (exec.cellsModifiedCount > 0) scoreBefore else scoreBefore)

        val domain = cloudPlan?.domainDetected?.ifBlank { null }
            ?: ValueParsers.buildDataSummary(exec.updatedFrame).domain

        val summaryEn = when {
            cloudPlan != null && cloudPlan.summaryEn.isNotBlank() ->
                "${cloudPlan.summaryEn}\nApplied ${exec.changes.size} fix step(s) modifying ${exec.cellsModifiedCount} cell(s)/row(s). Quality: $scoreBefore to $scoreAfter."
            exec.changes.isNotEmpty() ->
                "AI Data Scientist scanned ${frame.rowCount} rows × ${frame.colCount} columns, found ${combinedIssues.size} issue(s), and safely fixed ${exec.cellsModifiedCount} cell(s)/row(s). Quality: $scoreBefore to $scoreAfter."
            combinedIssues.isNotEmpty() ->
                "AI Data Scientist inspected ${frame.rowCount} rows × ${frame.colCount} columns and flagged ${combinedIssues.size} item(s) for review without altering your numbers."
            else ->
                "AI Data Scientist inspected ${frame.rowCount} rows × ${frame.colCount} columns. Your dataset looks clean and consistent (Quality: $scoreAfter/100)."
        }

        val summaryUr = when {
            cloudPlan != null && cloudPlan.summaryUr.isNotBlank() ->
                "${cloudPlan.summaryUr}\nکل ${exec.changes.size} اصلاحات کے ذریعے ${exec.cellsModifiedCount} سیلز/قطاریں محفوظ طریقے سے درست کی گئیں۔ کوالٹی اسکور: $scoreBefore سے $scoreAfter"
            exec.changes.isNotEmpty() ->
                "AI ڈیٹا سائنٹسٹ نے ${frame.rowCount} قطاروں اور ${frame.colCount} کالمز کا جائزہ لیا، ${combinedIssues.size} مسائل پکڑے اور ${exec.cellsModifiedCount} سیلز/قطاریں محفوظ طریقے سے درست کر دیں۔ کوالٹی: $scoreBefore سے $scoreAfter"
            combinedIssues.isNotEmpty() ->
                "AI ڈیٹا سائنٹسٹ نے ${frame.rowCount} قطاروں اور ${frame.colCount} کالمز کا جائزہ لیا اور ${combinedIssues.size} احتیاطی مسائل نشان زد کیے (ڈیٹا میں کوئی اندازہ شامل نہیں کیا گیا)۔"
            else ->
                "AI ڈیٹا سائنٹسٹ نے ${frame.rowCount} قطاروں اور ${frame.colCount} کالمز کا جائزہ لیا — ڈیٹا صاف اور درست ہے (کوالٹی: $scoreAfter/100)۔"
        }

        val report = DataScientistReport(
            domainDetected = domain,
            summaryEn = summaryEn,
            summaryUr = summaryUr,
            healthScoreBefore = scoreBefore,
            healthScoreAfter = scoreAfter,
            issuesFound = combinedIssues,
            fixesProposed = combinedFixes,
            fixesAppliedCount = exec.changes.size,
            cellsModifiedCount = exec.cellsModifiedCount,
            insightsEn = (cloudPlan?.insightsEn.orEmpty() + localIssuesAndFixes.insightsEn).distinct().take(6),
            insightsUr = (cloudPlan?.insightsUr.orEmpty() + localIssuesAndFixes.insightsUr).distinct().take(6),
            usedCloudGemini = usedCloud,
            providerUsedLabel = providerLabel
        )

        val logs = buildList {
            add("AI Data Scientist ($providerLabel): inspected ${frame.rowCount} rows × ${frame.colCount} cols")
            add("AI Data Scientist: detected ${combinedIssues.size} issue(s), applied ${exec.changes.size} autonomous fix step(s) ($scoreBefore to $scoreAfter)")
            addAll(exec.logs)
        }

        val appliedCols = exec.changes.map { it.after + it.descriptionEn }.joinToString("|").lowercase(Locale.ROOT)
        val unappliedWarnings = localIssuesAndFixes.reviewWarnings.filterNot { w ->
            val keyCol = w.fixKey.substringAfter(':', "").lowercase(Locale.ROOT)
            when {
                w.fixKey.startsWith("fill_") && allowImputeMissing -> keyCol.isNotEmpty() && keyCol in appliedCols
                w.fixKey.startsWith("abs_neg:") && allowFlipNegative -> keyCol.isNotEmpty() && keyCol in appliedCols
                else -> false
            }
        }
        val extraHighWarnings = if (exec.changes.isEmpty()) {
            combinedIssues
                .filter { it.severity == "HIGH" }
                .take(4)
                .map {
                    DataWarning(
                        worker = WorkerName.CHECK,
                        severity = WarningSeverity.HIGH,
                        message = "[AI Data Scientist] ${if (isUrdu) it.issueUr.ifBlank { it.issueEn } else it.issueEn}",
                        fixable = false
                    )
                }
        } else emptyList()
        val warnings = (unappliedWarnings + extraHighWarnings).distinctBy { it.message }.take(8)

        return DataScientistExecutionResult(
            updatedFrame = exec.updatedFrame,
            changes = exec.changes,
            warnings = warnings,
            logs = logs,
            report = report
        )
    }

    /**
     * Executes a validated list of autonomous fixes directly on a DataFrame copy.
     * Every change is reversible inside ReviewScreen because it is recorded as a DataChange.
     */
    fun applyAutonomousFixes(
        input: DataFrame,
        fixes: List<AutonomousFixAction>,
        isUrdu: Boolean = false
    ): FixExecutionOutput {
        var cols = input.columns.toMutableList()
        var rows = input.rows.map { it.toMutableList() }.toMutableList()
        val changes = mutableListOf<DataChange>()
        val logs = mutableListOf<String>()
        var totalCellsModified = 0

        fun findColIdx(name: String): Int {
            if (name.isBlank()) return -1
            val exact = cols.indexOfFirst { it.equals(name.trim(), ignoreCase = true) }
            if (exact >= 0) return exact
            return cols.indexOfFirst { it.contains(name.trim(), ignoreCase = true) }
        }

        fun ensureRowWidths() {
            val target = cols.size
            for (r in rows) {
                while (r.size < target) r.add("")
                while (r.size > target) r.removeAt(r.lastIndex)
            }
        }

        for (fix in fixes) {
            when (fix.action) {
                FixActionType.STANDARDIZE_VALUE -> {
                    val cIdx = findColIdx(fix.column)
                    if (cIdx < 0 || fix.findValue.isBlank() || fix.replaceValue.isBlank()) continue
                    if (fix.findValue.equals(fix.replaceValue, ignoreCase = false)) continue
                    var count = 0
                    for (r in rows) {
                        val cur = r.getOrNull(cIdx).orEmpty().trim()
                        if (cur.equals(fix.findValue.trim(), ignoreCase = true) && cur != fix.replaceValue) {
                            r[cIdx] = fix.replaceValue
                            count++
                        }
                    }
                    if (count > 0) {
                        totalCellsModified += count
                        val descEn = "[AI Data Scientist] Unified $count value(s) '${fix.findValue}' to '${fix.replaceValue}' in '${cols[cIdx]}'"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] کالم '${cols[cIdx]}' میں $count جگہ '${fix.findValue}' کو '${fix.replaceValue}' کر دیا"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_standardize",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn,
                                before = fix.findValue,
                                after = fix.replaceValue
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.FILL_MISSING -> {
                    val cIdx = findColIdx(fix.column)
                    if (cIdx < 0) continue
                    val colValues = rows.map { it.getOrNull(cIdx).orEmpty().trim() }
                    val nonMissing = colValues.filter { !isMissingToken(it) }
                    if (nonMissing.isEmpty()) continue

                    val strat = fix.strategy.uppercase(Locale.ROOT)
                    val colLower = cols[cIdx].lowercase(Locale.ROOT)
                    val isSensitiveNonZeroCol = listOf(
                        "price", "revenue", "sales", "amount", "salary", "cost", "total", "rate",
                        "profit", "margin", "tax", "date", "time", "id", "phone", "email", "age",
                        "score", "rating", "percent"
                    ).any { colLower.contains(it) }
                    if (strat == "ZERO" && isSensitiveNonZeroCol) {
                        logs.add("AI Data Scientist: skipped fake ZERO fill on '${cols[cIdx]}' (needs verified math or user approval)")
                        continue
                    }
                    val numericVals = nonMissing.mapNotNull { ValueParsers.parseNumber(it) }
                    val replacement = when {
                        fix.replaceValue.isNotBlank() && strat.isBlank() -> fix.replaceValue
                        strat == "MEDIAN" && numericVals.isNotEmpty() -> formatCleanNumber(medianOf(numericVals))
                        strat == "MEAN" && numericVals.isNotEmpty() -> formatCleanNumber(numericVals.average())
                        strat == "ZERO" -> "0"
                        strat == "MODE" -> modeOf(nonMissing)
                        strat == "UNKNOWN" -> "Unknown"
                        fix.replaceValue.isNotBlank() -> fix.replaceValue
                        numericVals.size >= nonMissing.size * 0.6 -> formatCleanNumber(medianOf(numericVals))
                        else -> modeOf(nonMissing)
                    }

                    var count = 0
                    var lastSeen = replacement
                    for (r in rows) {
                        val cur = r.getOrNull(cIdx).orEmpty().trim()
                        if (isMissingToken(cur)) {
                            val valToUse = if (strat == "FORWARD_FILL") lastSeen else replacement
                            r[cIdx] = valToUse
                            count++
                        } else {
                            lastSeen = cur
                        }
                    }
                    if (count > 0) {
                        totalCellsModified += count
                        val label = if (strat == "FORWARD_FILL") "forward-fill" else replacement
                        val descEn = "[AI Data Scientist] Filled $count missing cell(s) in '${cols[cIdx]}' with '$label'"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] کالم '${cols[cIdx]}' کے $count خالی سیلز کو '$label' سے پُر کر دیا"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_fill_missing",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn,
                                before = "blank/N/A",
                                after = label
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.FIX_TYPO_NUMBERS -> {
                    val cIdx = findColIdx(fix.column)
                    if (cIdx < 0) continue
                    var count = 0
                    for (r in rows) {
                        val cur = r.getOrNull(cIdx).orEmpty().trim()
                        if (cur.isEmpty()) continue
                        val repaired = repairNumericTypo(cur)
                        if (repaired != null && repaired != cur) {
                            r[cIdx] = repaired
                            count++
                        }
                    }
                    if (count > 0) {
                        totalCellsModified += count
                        val descEn = "[AI Data Scientist] Repaired $count malformed/typo number(s) in '${cols[cIdx]}'"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] کالم '${cols[cIdx]}' میں $count غلط نمبرز کو درست کر دیا"
                        changes.add(
                            DataChange(
                                worker = WorkerName.FORMATTING,
                                type = "ai_scientist_typo_num",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.FIX_NEGATIVE_ABS -> {
                    val cIdx = findColIdx(fix.column)
                    if (cIdx < 0) continue
                    var count = 0
                    for (r in rows) {
                        val num = ValueParsers.parseNumber(r.getOrNull(cIdx).orEmpty())
                        if (num != null && num < 0) {
                            r[cIdx] = formatCleanNumber(-num)
                            count++
                        }
                    }
                    if (count > 0) {
                        totalCellsModified += count
                        val descEn = "[AI Data Scientist] Corrected $count impossible negative value(s) in '${cols[cIdx]}' to positive"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] کالم '${cols[cIdx]}' کی $count منفی قدروں کو مثبت کر دیا"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_fix_neg",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.FIX_OUTLIER_MEDIAN -> {
                    val cIdx = findColIdx(fix.column)
                    if (cIdx < 0) continue
                    val nums = rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) }
                    if (nums.size < 8) continue
                    val sorted = nums.sorted()
                    val q1 = sorted[(sorted.size * 0.25).toInt()]
                    val q3 = sorted[((sorted.size * 0.75).toInt()).coerceAtMost(sorted.lastIndex)]
                    val iqr = q3 - q1
                    if (iqr <= 0.0) continue
                    val med = medianOf(sorted)
                    val lower = q1 - 3.0 * iqr
                    val upper = q3 + 3.0 * iqr
                    var count = 0
                    for (r in rows) {
                        val v = ValueParsers.parseNumber(r.getOrNull(cIdx).orEmpty())
                        if (v != null && (v < lower || v > upper)) {
                            r[cIdx] = formatCleanNumber(med)
                            count++
                        }
                    }
                    if (count > 0) {
                        totalCellsModified += count
                        val medStr = formatCleanNumber(med)
                        val descEn = "[AI Data Scientist] Replaced $count extreme outlier(s) in '${cols[cIdx]}' with median ($medStr)"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] کالم '${cols[cIdx]}' کی $count غیر معمولی قدروں کو میڈین ($medStr) سے درست کیا"
                        changes.add(
                            DataChange(
                                worker = WorkerName.STATISTICS,
                                type = "ai_scientist_outlier",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn,
                                after = medStr
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.SET_CELL_VALUE -> {
                    val cIdx = findColIdx(fix.column)
                    val rIdx = fix.rowIndex
                    if (cIdx < 0 || rIdx !in rows.indices) continue
                    val oldVal = rows[rIdx].getOrNull(cIdx).orEmpty()
                    if (oldVal != fix.replaceValue) {
                        rows[rIdx][cIdx] = fix.replaceValue
                        totalCellsModified++
                        val descEn = "[AI Data Scientist] Row ${rIdx + 1} '${cols[cIdx]}': '$oldVal' to '${fix.replaceValue}'" +
                            if (fix.reasonEn.isNotBlank()) " (${fix.reasonEn})" else ""
                        val descUr = "[AI ڈیٹا سائنٹسٹ] قطار ${rIdx + 1} '${cols[cIdx]}': '$oldVal' سے '${fix.replaceValue}'"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_cell",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn,
                                before = oldVal,
                                after = fix.replaceValue
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.RENAME_COLUMN -> {
                    val cIdx = findColIdx(fix.column)
                    val newName = ValueParsers.normalizeHeader(fix.newColumnName.ifBlank { fix.replaceValue }, cIdx.coerceAtLeast(0))
                    if (cIdx < 0 || newName.isBlank() || newName == cols[cIdx]) continue
                    if (cols.any { it.equals(newName, ignoreCase = true) }) continue
                    val oldName = cols[cIdx]
                    cols[cIdx] = newName
                    totalCellsModified++
                    val descEn = "[AI Data Scientist] Renamed column '$oldName' to '$newName'"
                    val descUr = "[AI ڈیٹا سائنٹسٹ] کالم '$oldName' کا نام '$newName' رکھ دیا"
                    changes.add(
                        DataChange(
                            worker = WorkerName.ENTRY,
                            type = "ai_scientist_rename",
                            description = if (isUrdu) descUr else descEn,
                            descriptionEn = descEn,
                            before = oldName,
                            after = newName
                        )
                    )
                    logs.add(descEn)
                }

                FixActionType.TRIM_AND_CLEAN -> {
                    val targetCols = if (fix.column.isNotBlank()) {
                        listOfNotNull(findColIdx(fix.column).takeIf { it >= 0 })
                    } else cols.indices.toList()
                    var count = 0
                    for (r in rows) {
                        for (cIdx in targetCols) {
                            val orig = r.getOrNull(cIdx).orEmpty()
                            val cleaned = orig.replace(Regex("[\\u00A0\\t\\r\\n]+"), " ")
                                .replace(Regex(" {2,}"), " ")
                                .trim()
                            if (cleaned != orig) {
                                r[cIdx] = cleaned
                                count++
                            }
                        }
                    }
                    if (count > 0) {
                        totalCellsModified += count
                        val descEn = "[AI Data Scientist] Cleaned whitespace & invisible characters in $count cell(s)"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] $count سیلز سے فالتو اسپیس اور خراب حروف صاف کیے"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_trim",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.DROP_EMPTY_COLUMNS -> {
                    val keepIndices = cols.indices.filter { cIdx ->
                        rows.any { !isMissingToken(it.getOrNull(cIdx).orEmpty()) }
                    }
                    val dropped = cols.size - keepIndices.size
                    if (dropped > 0 && keepIndices.isNotEmpty()) {
                        val droppedNames = cols.indices.filter { it !in keepIndices }.map { cols[it] }
                        cols = keepIndices.map { cols[it] }.toMutableList()
                        rows = rows.map { r -> keepIndices.map { r.getOrNull(it).orEmpty() }.toMutableList() }.toMutableList()
                        totalCellsModified += dropped * rows.size.coerceAtLeast(1)
                        val descEn = "[AI Data Scientist] Removed $dropped empty column(s): ${droppedNames.joinToString(", ")}"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] $dropped مکمل خالی کالم ہٹا دیے: ${droppedNames.joinToString(", ")}"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_drop_col",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.DROP_DUPLICATE_ROWS -> {
                    val seen = HashSet<String>()
                    val unique = mutableListOf<MutableList<String>>()
                    for (r in rows) {
                        val key = r.joinToString("\u0001") { it.trim().lowercase(Locale.ROOT) }
                        if (seen.add(key)) unique.add(r)
                    }
                    val removed = rows.size - unique.size
                    if (removed > 0) {
                        rows = unique
                        totalCellsModified += removed
                        val descEn = "[AI Data Scientist] Removed $removed duplicate row(s)"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] $removed ڈپلیکیٹ قطاریں ہٹا دیں"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_remove_duplicates",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.DROP_ROWS_MATCHING -> {
                    val cIdx = findColIdx(fix.column)
                    if (cIdx < 0 || fix.findValue.isBlank()) continue
                    val beforeSize = rows.size
                    rows = rows.filterNot {
                        it.getOrNull(cIdx).orEmpty().trim().equals(fix.findValue.trim(), ignoreCase = true)
                    }.toMutableList()
                    val removed = beforeSize - rows.size
                    if (removed > 0) {
                        totalCellsModified += removed
                        val descEn = "[AI Data Scientist] Removed $removed row(s) where '${cols[cIdx]}' = '${fix.findValue}'"
                        val descUr = "[AI ڈیٹا سائنٹسٹ] وہ $removed قطاریں ہٹا دیں جہاں '${cols[cIdx]}' = '${fix.findValue}'"
                        changes.add(
                            DataChange(
                                worker = WorkerName.CLEANING,
                                type = "ai_scientist_drop_rows",
                                description = if (isUrdu) descUr else descEn,
                                descriptionEn = descEn
                            )
                        )
                        logs.add(descEn)
                    }
                }

                FixActionType.ADD_COMPUTED_COLUMN_NOTE -> Unit
            }
            ensureRowWidths()
        }

        val tempFrame = input.copy(
            columns = cols.toList(),
            rows = rows.map { it.toList() }
        )
        val outFrame = tempFrame.copy(columnTypes = ValueParsers.inferColumnTypes(tempFrame))
        return FixExecutionOutput(outFrame, changes, logs, totalCellsModified)
    }

    data class FixExecutionOutput(
        val updatedFrame: DataFrame,
        val changes: List<DataChange>,
        val logs: List<String>,
        val cellsModifiedCount: Int
    )

    // --- Local Heuristic Data Scientist (always works offline too!) ---

    private data class LocalDiagnostics(
        val issues: List<DetectedDataIssue>,
        val fixes: List<AutonomousFixAction>,
        val reviewWarnings: List<DataWarning>,
        val insightsEn: List<String>,
        val insightsUr: List<String>
    )

    private fun runLocalDiagnostics(
        frame: DataFrame,
        allowImputeMissing: Boolean = false,
        allowFlipNegative: Boolean = false,
        allowReplaceOutliers: Boolean = false
    ): LocalDiagnostics {
        val issues = mutableListOf<DetectedDataIssue>()
        val fixes = mutableListOf<AutonomousFixAction>()
        val reviewWarnings = mutableListOf<DataWarning>()
        val insightsEn = mutableListOf<String>()
        val insightsUr = mutableListOf<String>()

        // 1. Always trim stray spaces & invisible chars
        var straySpaces = 0
        for (r in frame.rows) {
            for (v in r) {
                if (v != v.trim() || v.contains("  ") || v.contains('\u00A0')) straySpaces++
            }
        }
        if (straySpaces > 0) {
            issues.add(
                DetectedDataIssue(
                    severity = "LOW",
                    column = "All",
                    issueEn = "$straySpaces cell(s) contain extra spaces or hidden characters.",
                    issueUr = "$straySpaces سیلز میں فالتو اسپیس یا چھپے ہوئے حروف ہیں۔",
                    affectedRows = straySpaces
                )
            )
            fixes.add(FixActionType.TRIM_AND_CLEAN.let { AutonomousFixAction(it, reasonEn = "Remove stray whitespace") })
        }

        // 2. Empty columns
        val emptyCols = frame.columns.indices.filter { cIdx ->
            frame.rows.all { isMissingToken(it.getOrNull(cIdx).orEmpty()) }
        }
        if (emptyCols.isNotEmpty() && emptyCols.size < frame.colCount) {
            issues.add(
                DetectedDataIssue(
                    severity = "MEDIUM",
                    column = emptyCols.joinToString(", ") { frame.columns[it] },
                    issueEn = "${emptyCols.size} completely empty column(s) found.",
                    issueUr = "${emptyCols.size} مکمل طور پر خالی کالم ملے۔",
                    affectedRows = frame.rowCount
                )
            )
            fixes.add(AutonomousFixAction(FixActionType.DROP_EMPTY_COLUMNS, reasonEn = "Drop empty columns"))
        }

        // 3. Duplicate rows
        val uniqueKeys = frame.rows.map { r -> r.joinToString("\u0001") { it.trim().lowercase(Locale.ROOT) } }.toSet()
        val dupCount = frame.rowCount - uniqueKeys.size
        if (dupCount > 0) {
            issues.add(
                DetectedDataIssue(
                    severity = "HIGH",
                    column = "Rows",
                    issueEn = "$dupCount duplicate row(s) detected.",
                    issueUr = "$dupCount ڈپلیکیٹ قطاریں ملی ہیں۔",
                    affectedRows = dupCount
                )
            )
            fixes.add(AutonomousFixAction(FixActionType.DROP_DUPLICATE_ROWS, reasonEn = "Deduplicate identical rows"))
        }

        // 4. Per-column analysis: OCR numeric typos, missing values (flagged unless approved), negatives (flagged), category typos, outliers (flagged)
        val negativeAllowedHints = listOf("profit", "loss", "delta", "change", "diff", "balance", "growth", "temp", "return", "variance", "net", "margin", "discount")
        val skipFuzzyNameHints = listOf("email", "mail", "url", "link", "http", "phone", "mobile", "address", "date", "time", "name", "customer", "client", "employee", "student")

        frame.columns.forEachIndexed { cIdx, colName ->
            val colValues = frame.rows.map { it.getOrNull(cIdx).orEmpty().trim() }
            val nonMissing = colValues.filter { !isMissingToken(it) }
            val missingCount = colValues.size - nonMissing.size
            if (nonMissing.isEmpty()) return@forEachIndexed

            val colLower = colName.lowercase(Locale.ROOT)
            val isIdCol = ValueParsers.isIdentifierColumn(colName, nonMissing.take(60))
            val isDateCol = nonMissing.count { ValueParsers.parseDateToIso(it) != null } >= (nonMissing.size * 0.6)
            val numericVals = nonMissing.mapNotNull { ValueParsers.parseNumber(it) }
            val isNumericCol = !isIdCol && !isDateCol && numericVals.size >= (nonMissing.size * 0.65).coerceAtLeast(1.0)

            // Safe OCR numeric typo repair ONLY on non-identifier columns with substantial numeric content
            if (!isIdCol && !isDateCol) {
                val typoCount = nonMissing.count { val rep = repairNumericTypo(it); rep != null && rep != it }
                val numericIncludingTypos = nonMissing.count { ValueParsers.parseNumber(it) != null || repairNumericTypo(it) != null }
                if (typoCount > 0 && numericIncludingTypos >= nonMissing.size * 0.5) {
                    issues.add(
                        DetectedDataIssue(
                            severity = "HIGH",
                            column = colName,
                            issueEn = "$typoCount malformed number(s) (e.g., letters like O/l inside digits).",
                            issueUr = "$typoCount غلط فارمیٹ شدہ نمبرز ملے۔",
                            affectedRows = typoCount
                        )
                    )
                    fixes.add(AutonomousFixAction(FixActionType.FIX_TYPO_NUMBERS, column = colName))
                }
            }

            // Missing values: flag safely for review unless user explicitly requested imputation
            if (missingCount > 0 && !isIdCol && !isDateCol && missingCount <= (frame.rowCount * 0.4).toInt().coerceAtLeast(1)) {
                val strategy = if (isNumericCol) "MEDIAN" else "MODE"
                issues.add(
                    DetectedDataIssue(
                        severity = "MEDIUM",
                        column = colName,
                        issueEn = "$missingCount missing cell(s) in '$colName' (kept honest; tap Fix to fill $strategy).",
                        issueUr = "کالم '$colName' میں $missingCount خالی سیلز ہیں (حقیقی رکھے گئے؛ چاہیں تو $strategy بھریں)۔",
                        affectedRows = missingCount
                    )
                )
                if (allowImputeMissing) {
                    fixes.add(
                        AutonomousFixAction(
                            action = FixActionType.FILL_MISSING,
                            column = colName,
                            strategy = strategy,
                            reasonEn = "Impute missing values using $strategy as requested"
                        )
                    )
                } else {
                    reviewWarnings.add(
                        DataWarning(
                            worker = WorkerName.CLEANING,
                            severity = WarningSeverity.MEDIUM,
                            message = "$missingCount blank cell(s) in '$colName' kept blank (no guessing).",
                            fixable = true,
                            fixKey = if (isNumericCol) "fill_median:$colName" else "fill_mode:$colName"
                        )
                    )
                }
            }

            // Negatives: NEVER blindly flip signs unless user explicitly commands it! Flag clearly for review.
            val allowNegative = negativeAllowedHints.any { colLower.contains(it) }
            if (isNumericCol && !allowNegative && numericVals.isNotEmpty()) {
                val negCount = numericVals.count { it < 0 }
                if (negCount > 0 && listOf("price", "cost", "qty", "quantity", "amount", "sales", "revenue", "age", "salary", "count", "total", "units").any { colLower.contains(it) }) {
                    issues.add(
                        DetectedDataIssue(
                            severity = "HIGH",
                            column = colName,
                            issueEn = "$negCount negative value(s) in '$colName' (could be refunds/returns or typos — preserved unless approved).",
                            issueUr = "کالم '$colName' میں $negCount منفی قدریں ملیں (واپسی/ریفنڈ ہو سکتی ہیں، اس لیے محفوظ رکھی گئیں)۔",
                            affectedRows = negCount
                        )
                    )
                    if (allowFlipNegative) {
                        fixes.add(AutonomousFixAction(FixActionType.FIX_NEGATIVE_ABS, column = colName))
                    } else {
                        reviewWarnings.add(
                            DataWarning(
                                worker = WorkerName.CLEANING,
                                severity = WarningSeverity.HIGH,
                                message = "$negCount negative value(s) in '$colName' preserved (approve 'Make Positive' only if not refunds).",
                                fixable = true,
                                fixKey = "abs_neg:$colName"
                            )
                        )
                    }
                }
            }

            // Extreme IQR outliers: flag for review, NEVER blindly overwrite real high-value records with median
            if (isNumericCol && numericVals.size >= 10) {
                val sorted = numericVals.sorted()
                val q1 = sorted[(sorted.size * 0.25).toInt()]
                val q3 = sorted[((sorted.size * 0.75).toInt()).coerceAtMost(sorted.lastIndex)]
                val iqr = q3 - q1
                if (iqr > 0) {
                    val lower = q1 - 3.0 * iqr
                    val upper = q3 + 3.0 * iqr
                    val outliers = numericVals.filter { it < lower || it > upper }
                    if (outliers.isNotEmpty() && outliers.size <= (numericVals.size * 0.1).toInt().coerceAtLeast(1)) {
                        issues.add(
                            DetectedDataIssue(
                                severity = "MEDIUM",
                                column = colName,
                                issueEn = "${outliers.size} extreme high/low value(s) detected in '$colName' (preserved for accuracy).",
                                issueUr = "کالم '$colName' میں ${outliers.size} غیر معمولی قدریں ملیں (درستگی کے لیے محفوظ رکھی گئیں)۔",
                                affectedRows = outliers.size
                            )
                        )
                        val med = abs(medianOf(sorted)).coerceAtLeast(1.0)
                        if (allowReplaceOutliers && outliers.any { abs(it) > med * 10 }) {
                            fixes.add(AutonomousFixAction(FixActionType.FIX_OUTLIER_MEDIAN, column = colName))
                        }
                    }
                }
            }

            // Safe fuzzy category normalization (never touch IDs, dates, emails, names, or alphanumeric codes with digits)
            val skipFuzzyCol = isIdCol || isDateCol || skipFuzzyNameHints.any { colLower.contains(it) }
            if (!isNumericCol && !skipFuzzyCol) {
                val freq = nonMissing.groupingBy { it }.eachCount()
                if (freq.size in 2..40) {
                    val sortedByFreq = freq.entries.sortedByDescending { it.value }
                    val canonicals = mutableListOf<Pair<String, Int>>()
                    for ((candidate, cnt) in sortedByFreq) {
                        val cLower = candidate.lowercase(Locale.ROOT)
                        val hasDigits = candidate.any { it.isDigit() }
                        val match = canonicals.firstOrNull { (canon, canonCnt) ->
                            val canonLower = canon.lowercase(Locale.ROOT)
                            when {
                                canonLower == cLower -> true
                                hasDigits || canon.any { it.isDigit() } -> false
                                cLower.length >= 5 && canonLower.length >= 5 &&
                                    canonCnt >= maxOf(3, cnt * 3) &&
                                    levenshtein(canonLower, cLower) <= 1 -> true
                                else -> false
                            }
                        }?.first
                        if (match != null && match != candidate) {
                            issues.add(
                                DetectedDataIssue(
                                    severity = "MEDIUM",
                                    column = colName,
                                    issueEn = "Inconsistent spelling '$candidate' ($cnt×) should match '$match'.",
                                    issueUr = "کالم '$colName' میں ہجے کا فرق: '$candidate' کو '$match' ہونا چاہیے۔",
                                    affectedRows = cnt
                                )
                            )
                            fixes.add(
                                AutonomousFixAction(
                                    action = FixActionType.STANDARDIZE_VALUE,
                                    column = colName,
                                    findValue = candidate,
                                    replaceValue = match,
                                    reasonEn = "Merge spelling variant"
                                )
                            )
                        } else {
                            canonicals.add(candidate to cnt)
                        }
                    }
                }
            }
        }

        // Useful statistical insight (sample std dev with n - 1)
        frame.columns.forEachIndexed { cIdx, colName ->
            val vals = frame.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) }
            if (vals.size >= 5) {
                val mean = vals.average()
                val sd = sqrt(vals.sumOf { (it - mean) * (it - mean) } / (vals.size - 1))
                val cv = if (abs(mean) > 1e-6) (sd / abs(mean)) * 100.0 else 0.0
                if (cv > 75.0 && insightsEn.size < 3) {
                    insightsEn.add("High variability in '$colName' (CV=${String.format(Locale.ROOT, "%.0f%%", cv)}): consider segmenting by top categories.")
                    insightsUr.add("کالم '$colName' میں قدروں کا اتار چڑھاؤ زیادہ ہے (${String.format(Locale.ROOT, "%.0f%%", cv)})۔")
                }
            }
        }

        return LocalDiagnostics(issues, fixes, reviewWarnings, insightsEn, insightsUr)
    }

    // --- Dataset Snapshot & Gemini Prompt ---

    private fun buildCompactDatasetSnapshot(
        frame: DataFrame,
        fileName: String,
        instructions: String
    ): String = buildString {
        appendLine("FILE: $fileName")
        appendLine("SHAPE: ${frame.rowCount} rows x ${frame.colCount} columns")
        if (instructions.isNotBlank()) {
            appendLine("CLIENT_INSTRUCTIONS: $instructions")
        }
        appendLine("COLUMNS_PROFILE:")
        frame.columns.forEachIndexed { idx, col ->
            val vals = frame.rows.map { it.getOrNull(idx).orEmpty().trim() }
            val missing = vals.count { isMissingToken(it) }
            val nonMissing = vals.filter { !isMissingToken(it) }
            val freqMap = nonMissing.groupingBy { it }.eachCount()
            val distinctCount = freqMap.size
            val freq = freqMap.entries.sortedByDescending { it.value }
                .take(12)
                .joinToString(", ") { "'${it.key}'(${it.value})" }
            val nums = nonMissing.mapNotNull { ValueParsers.parseNumber(it) }
            val numSummary = if (nums.size >= nonMissing.size * 0.6 && nums.isNotEmpty()) {
                "min=${formatCleanNumber(nums.min())}, median=${formatCleanNumber(medianOf(nums))}, max=${formatCleanNumber(nums.max())}, negatives=${nums.count { it < 0 }}"
            } else "categorical/text"
            appendLine("  - $col | missing=$missing | unique=$distinctCount | $numSummary | top=[$freq]")
        }
        appendLine("SAMPLE_ROWS (first 25, 0-indexed):")
        appendLine("  HEADER: ${frame.columns.joinToString(" | ")}")
        frame.rows.take(25).forEachIndexed { rIdx, row ->
            appendLine("  [$rIdx] ${row.joinToString(" | ")}")
        }
    }

    private fun buildScientistPrompt(
        snapshot: String,
        instructions: String,
        customOnlyCommand: Boolean
    ): String {
        val modeNote = if (customOnlyCommand) {
            "CRITICAL: Execute ONLY the changes requested in CLIENT_INSTRUCTIONS below. Do not apply unrelated edits unless directly needed for that instruction."
        } else {
            "Inspect the entire dataset like a Senior Data Scientist. Report issues honestly, and propose ONLY deterministic, verifiable fixes: inconsistent spelling/abbreviations/case variants (e.g., 'lhr' vs 'Lahore', 'KHI' vs 'Karachi'), OCR malformed numbers, messy column names (e.g. 'Unnamed: 0', 'col1'), duplicate rows, and empty columns. NEVER silently flip negative values, overwrite high-value outliers, or invent missing numeric/date/ID values unless explicitly requested in CLIENT_INSTRUCTIONS."
        }
        return """
You are an autonomous Senior Data Scientist embedded inside a mobile Android data studio app.
You DO NOT give advice to visit another website. Instead, YOU output a strict JSON repair plan that our app executes directly on the dataset rows and columns right now!

$modeNote

STRICT ACCURACY & INTEGRITY RULES (MANDATORY):
1. NEVER invent fake numbers, fake zeros, or fabricated values. Never replace blank financial/price/revenue/date/ID cells with "0" or guessed MEDIAN/MODE unless explicitly ordered in CLIENT_INSTRUCTIONS.
2. Treat Excel/Sheets/LibreOffice formula errors (#ERROR!, #REF!, #DIV/0!, #VALUE!, #NAME?, #N/A, #NUM!, #SPILL!, #CALC!, Err:5xx, NaN, Infinity) as invalid errors to be cleared/flagged — NEVER turned into 0.
3. NEVER silently flip negative values (`FIX_NEGATIVE_ABS`) or replace valid extreme/high-value transactions (`FIX_OUTLIER_MEDIAN`) unless explicitly ordered in CLIENT_INSTRUCTIONS — report them in "issues" for human review instead!
4. Prefer verifiable deterministic repairs: STANDARDIZE_VALUE (typos, casing, abbreviations — never merge product codes/numbers or short unrelated words), TRIM_AND_CLEAN, FIX_TYPO_NUMBERS (OCR O->0, l->1 on non-ID numeric columns), DROP_DUPLICATE_ROWS, and DROP_EMPTY_COLUMNS.
5. In "summaryEn"/"summaryUr" and "insightsEn"/"insightsUr", quote ONLY numbers that actually appear in DATASET SNAPSHOT. Never claim causation or strong ML predictions when sample size is small (< 30 rows).
6. Never drop valid non-duplicate rows unless explicitly asked in CLIENT_INSTRUCTIONS.

ALLOWED action values for "autonomousFixes":
- "STANDARDIZE_VALUE" (fields: column, findValue, replaceValue)
- "FILL_MISSING" (ONLY when explicitly asked; fields: column, strategy="MEDIAN"|"MEAN"|"MODE"|"FORWARD_FILL"|"UNKNOWN", optional replaceValue)
- "FIX_TYPO_NUMBERS" (fields: column)
- "FIX_NEGATIVE_ABS" (ONLY when explicitly asked; fields: column)
- "FIX_OUTLIER_MEDIAN" (ONLY when explicitly asked; fields: column)
- "SET_CELL_VALUE" (fields: column, rowIndex (0-based), replaceValue)
- "RENAME_COLUMN" (fields: column, newColumnName)
- "TRIM_AND_CLEAN" (fields: optional column)
- "DROP_EMPTY_COLUMNS"
- "DROP_DUPLICATE_ROWS"
- "DROP_ROWS_MATCHING" (fields: column, findValue)

Return STRICT valid JSON only (no markdown fences, no extra commentary):
{
  "domainDetected": "short domain name",
  "summaryEn": "concise 1-2 sentence summary in English of what you found and fixed",
  "summaryUr": "concise 1-2 sentence summary in clear Urdu of what you found and fixed",
  "issues": [
    {"severity": "HIGH|MEDIUM|LOW", "column": "col", "issueEn": "...", "issueUr": "...", "affectedRows": 0}
  ],
  "autonomousFixes": [
    {"action": "STANDARDIZE_VALUE", "column": "City", "findValue": "lhr", "replaceValue": "Lahore", "rowIndex": -1, "newColumnName": "", "strategy": "", "reasonEn": "...", "reasonUr": "..."}
  ],
  "insightsEn": ["short data scientist finding 1", "finding 2"],
  "insightsUr": ["اہم نتیجہ 1", "اہم نتیجہ 2"]
}

User instruction: ${instructions.ifBlank { "Automatically clean, repair, standardize, and optimize this dataset." }}

DATASET SNAPSHOT:
$snapshot
""".trimIndent()
    }

    private data class ParsedAiPlan(
        val domainDetected: String,
        val summaryEn: String,
        val summaryUr: String,
        val issues: List<DetectedDataIssue>,
        val fixes: List<AutonomousFixAction>,
        val insightsEn: List<String>,
        val insightsUr: List<String>
    )

    private fun parseAiPlanJson(raw: String): ParsedAiPlan? {
        return runCatching {
            val cleaned = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = JSONObject(cleaned.substring(start, end + 1))

            val issuesArr = obj.optJSONArray("issues") ?: JSONArray()
            val issues = buildList {
                for (i in 0 until issuesArr.length()) {
                    val item = issuesArr.optJSONObject(i) ?: continue
                    add(
                        DetectedDataIssue(
                            severity = item.optString("severity", "MEDIUM").uppercase(Locale.ROOT),
                            column = item.optString("column", ""),
                            issueEn = item.optString("issueEn", ""),
                            issueUr = item.optString("issueUr", ""),
                            affectedRows = item.optInt("affectedRows", 0)
                        )
                    )
                }
            }

            val fixesArr = obj.optJSONArray("autonomousFixes") ?: JSONArray()
            val fixes = buildList {
                for (i in 0 until fixesArr.length()) {
                    val item = fixesArr.optJSONObject(i) ?: continue
                    val actionStr = item.optString("action", "").uppercase(Locale.ROOT)
                    val action = runCatching { FixActionType.valueOf(actionStr) }.getOrNull() ?: continue
                    add(
                        AutonomousFixAction(
                            action = action,
                            column = item.optString("column", ""),
                            findValue = item.optString("findValue", ""),
                            replaceValue = item.optString("replaceValue", ""),
                            rowIndex = item.optInt("rowIndex", -1),
                            newColumnName = item.optString("newColumnName", ""),
                            strategy = item.optString("strategy", ""),
                            reasonEn = item.optString("reasonEn", ""),
                            reasonUr = item.optString("reasonUr", "")
                        )
                    )
                }
            }

            val insightsEn = parseStringArray(obj.optJSONArray("insightsEn"))
            val insightsUr = parseStringArray(obj.optJSONArray("insightsUr"))

            ParsedAiPlan(
                domainDetected = obj.optString("domainDetected", ""),
                summaryEn = obj.optString("summaryEn", ""),
                summaryUr = obj.optString("summaryUr", ""),
                issues = issues,
                fixes = fixes,
                insightsEn = insightsEn,
                insightsUr = insightsUr
            )
        }.onFailure { e ->
            Log.w(TAG, "Failed to parse AI Data Scientist JSON", e)
        }.getOrNull()
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) add(s)
            }
        }
    }

    private fun mergeIssues(primary: List<DetectedDataIssue>, secondary: List<DetectedDataIssue>): List<DetectedDataIssue> {
        val seen = HashSet<String>()
        return (primary + secondary).filter { item ->
            val key = "${item.column.lowercase(Locale.ROOT)}:${item.issueEn.take(28).lowercase(Locale.ROOT)}"
            seen.add(key)
        }
    }

    private fun mergeFixes(primary: List<AutonomousFixAction>, secondary: List<AutonomousFixAction>): List<AutonomousFixAction> {
        val seen = HashSet<String>()
        return (primary + secondary).filter { f ->
            val key = "${f.action.name}:${f.column.lowercase(Locale.ROOT)}:${f.findValue.lowercase(Locale.ROOT)}:${f.rowIndex}"
            seen.add(key)
        }
    }

    // --- Pure helper utilities ---

    private fun isMissingToken(value: String): Boolean {
        val v = value.trim().lowercase(Locale.ROOT)
        return v.isEmpty() || v in setOf("na", "n/a", "null", "none", "nan", "-", "--", "nil", "missing", "?", "undefined")
    }

    private fun repairNumericTypo(raw: String): String? {
        val stripped = raw.replace(Regex("(?i)^(rs\\.?|pkr|usd|eur|gbp|\\$|€|£)\\s*"), "").trim()
        if (stripped.isEmpty()) return null
        // Must contain at least one digit and only digit/typo letters (O/o/l/I) + commas/dots
        if (!stripped.any { it.isDigit() }) return null
        if (!Regex("^[0-9OoIl,._\\s-]+$").matches(stripped)) return null
        val fixed = stripped
            .replace('O', '0')
            .replace('o', '0')
            .replace('l', '1')
            .replace('I', '1')
            .replace(",", "")
            .replace(" ", "")
        return if (fixed.toDoubleOrNull() != null) fixed else null
    }

    private fun medianOf(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }

    private fun modeOf(values: List<String>): String =
        values.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: ""

    private fun formatCleanNumber(v: Double): String =
        ValueParsers.formatPlainNumber(v, maxDecimals = 6)

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
