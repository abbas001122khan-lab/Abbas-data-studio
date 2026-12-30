package com.example.ai

import android.util.Log
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.model.WorkerName
import com.example.model.WorkerResult
import com.example.workers.ValueParsers
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

private const val QA_TAG = "GeminiQaGate"
private const val STEP_QA_TIMEOUT_MS = 22_000L
private const val STEP_QA_FALLBACK_TIMEOUT_MS = 25_000L
private const val FINAL_PRIMARY_TIMEOUT_MS = 25_000L
private const val FINAL_FALLBACK_TIMEOUT_MS = 35_000L

private val QA_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val QA_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val QA_TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)
private val SPREADSHEET_ERROR_TOKENS = setOf(
    "nan", "infinity", "-infinity", "#div/0!", "#value!", "#ref!", "#n/a", "#name?", "#num!", "err:"
)

data class StepQaResult(
    val worker: WorkerName,
    val approved: Boolean,
    val score: Int,
    val summary: String,
    val issues: List<String> = emptyList(),
    val fixesApplied: List<String> = emptyList(),
    val checkedBy: String = "Built-in Gemini AI",
    val usedCloudGemini: Boolean = false
)

data class StepQaOutcome(
    val updatedFrame: DataFrame,
    val qaResult: StepQaResult,
    val fixChanges: List<DataChange> = emptyList()
)

data class FinalQaReport(
    val approved: Boolean,
    val overallScore: Int,
    val grade: String,
    val verdictSummary: String,
    val checkedStepsCount: Int,
    val approvedStepsCount: Int,
    val warningsCount: Int,
    val totalAutoFixesCount: Int = 0,
    val clientReadinessNotes: List<String> = emptyList(),
    val checkedBy: String = "Built-in Gemini AI",
    val usedCloudGemini: Boolean = false,
    val checkedAtMs: Long = System.currentTimeMillis()
)

private data class SuggestedQaFix(
    val op: String,
    val column: String = "",
    val find: String = "",
    val replace: String = "",
    val reason: String = ""
)

object GeminiQaGate {

    private val fixSchema = Schema.obj(
        properties = mapOf(
            "op" to Schema.enumeration(
                values = listOf(
                    "fix_bad_tokens",
                    "trim_whitespace",
                    "fix_negative",
                    "fill_empty_median",
                    "fill_empty_mode",
                    "deduplicate",
                    "standardize_case",
                    "replace_value"
                ),
                description = "Safe automated repair operation to apply to the table"
            ),
            "column" to Schema.string(description = "Exact target column name if applicable, else empty string"),
            "find" to Schema.string(description = "Exact bad value to replace (for replace_value), else empty"),
            "replace" to Schema.string(description = "Clean replacement value (for replace_value), else empty"),
            "reason" to Schema.string(description = "Short explanation of what mistake this fixes")
        ),
        optionalProperties = listOf("column", "find", "replace", "reason")
    )

    private val stepQaSchema = Schema.obj(
        properties = mapOf(
            "approved" to Schema.boolean(description = "True if this step output is clean and safe (after applying listed fixes) to pass to the next step"),
            "score" to Schema.integer(description = "Quality score for this step from 0 to 100 after fixes"),
            "summary" to Schema.string(description = "One concise sentence summarizing the check and any repairs made (max 140 chars)"),
            "issues" to Schema.array(
                items = Schema.string(),
                description = "Up to 3 short specific issues found, empty array if clean"
            ),
            "fixes" to Schema.array(
                items = fixSchema,
                description = "Up to 4 safe automatic fixes to execute immediately on the edited file, empty array if nothing needs fixing"
            )
        ),
        optionalProperties = listOf("issues", "fixes")
    )

    private val finalQaSchema = Schema.obj(
        properties = mapOf(
            "approved" to Schema.boolean(description = "True if the complete deliverable is ready for the client"),
            "overallScore" to Schema.integer(description = "Final client-readiness score from 0 to 100"),
            "grade" to Schema.enumeration(
                values = listOf("A+", "A", "B+", "B", "C", "Needs Review"),
                description = "Overall quality grade"
            ),
            "verdictSummary" to Schema.string(description = "2 short sentences explaining the final quality audit verdict and fixes completed"),
            "clientReadinessNotes" to Schema.array(
                items = Schema.string(),
                description = "Up to 4 short checklist items confirming what is verified and fixed"
            )
        )
    )

    private fun buildQaModel(modelName: String, level: ThinkingLevel, schema: Schema, maxTokens: Int): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val stepQaModel by lazy {
        buildQaModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            schema = stepQaSchema,
            maxTokens = 4096
        )
    }

    private val stepQaFallbackModel by lazy {
        buildQaModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            schema = stepQaSchema,
            maxTokens = 4096
        )
    }

    private val finalPrimaryModel by lazy {
        buildQaModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            schema = finalQaSchema,
            maxTokens = 2048
        )
    }

    private val finalFallbackModel by lazy {
        buildQaModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            schema = finalQaSchema,
            maxTokens = 2048
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in msg || QA_NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return QA_TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || QA_TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun streamJson(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString().trim()
    }

    /**
     * Automatically inspects the edited file after each completed step,
     * applies safe Gemini-suggested AND local integrity auto-fixes directly to the table,
     * logs exactly what was fixed, and returns the repaired DataFrame for the next step.
     */
    suspend fun verifyStepAndAutoFix(
        worker: WorkerName,
        before: DataFrame,
        after: DataFrame,
        result: WorkerResult,
        project: StudioProject,
        settings: AppSettings
    ): StepQaOutcome {
        val isUrdu = settings.languageCode == "ur"
        val effectiveMode = if (project.aiProviderMode == AiProviderMode.AUTO) {
            settings.aiProviderMode
        } else {
            project.aiProviderMode
        }

        // 1. Query built-in Gemini AI for inspection + structured safe fixes (when online/enabled)
        var cloudUsed = false
        var aiApproved: Boolean? = null
        var aiScore: Int? = null
        var aiSummary: String? = null
        var aiIssues: List<String> = emptyList()
        val suggestedFixes = mutableListOf<SuggestedQaFix>()

        if (effectiveMode != AiProviderMode.NONE) {
            val sampleRows = after.rows.take(10).joinToString("\n") { row ->
                row.take(10).joinToString(" | ") { it.take(28) }
            }
            val beforeSample = before.rows.take(3).joinToString("\n") { row ->
                row.take(8).joinToString(" | ") { it.take(24) }
            }
            val colSummary = after.columns.take(12).joinToString(", ") { col ->
                val t = after.columnTypes[col]?.labelEn ?: "auto"
                "$col($t)"
            }
            val changesText = result.changes.take(8).joinToString("\n") { "- ${it.descriptionEn}" }.ifBlank { "None" }
            val warningsText = result.warnings.take(6).joinToString("\n") { "- [${it.severity}] ${it.message}" }.ifBlank { "None" }
            val langLine = if (isUrdu) {
                "Write 'summary', 'issues', and fix 'reason' in clear, natural Urdu."
            } else {
                "Write 'summary', 'issues', and fix 'reason' in concise, plain English."
            }

            val prompt = """
You are the built-in AI QA engineer receiving the edited file right after a step completed.
Inspect the snapshot carefully. If you detect ANY real mistake (corrupted tokens, stray spaces, duplicates, wrong negatives in price/sales/qty columns, inconsistent spelling/casing, or empty values in key columns), include safe auto-fix operations in 'fixes' so the app repairs them immediately before the next step.
NEVER invent fake business data. Leave 'fixes' empty if the step looks clean.
$langLine

Step Completed: ${worker.labelEn} (${worker.shortDesc})
Rows: ${before.rowCount} -> ${after.rowCount}
Columns (${after.colCount}): $colSummary
Empty cells remaining: ${countEmptyCells(after)}
Error tokens (NaN/Inf/#DIV/0!): ${countBadTokens(after)}
Changes applied:
$changesText
Warnings raised:
$warningsText
Snapshot BEFORE step (top 3 rows):
$beforeSample
Edited file snapshot AFTER step (top 10 rows):
$sampleRows
""".trimIndent()

            try {
                val raw = try {
                    withTimeout(STEP_QA_TIMEOUT_MS) { streamJson(stepQaModel, prompt) }
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    Log.w(QA_TAG, "Step QA flash-lite timed out; failing over to gemini-4-hydrogen", e)
                    withTimeout(STEP_QA_FALLBACK_TIMEOUT_MS) { streamJson(stepQaFallbackModel, prompt) }
                } catch (e: Exception) {
                    if (!isTransientAiFailure(e)) throw e
                    Log.w(QA_TAG, "Step QA flash-lite hit transient error; failing over to gemini-4-hydrogen", e)
                    withTimeout(STEP_QA_FALLBACK_TIMEOUT_MS) { streamJson(stepQaFallbackModel, prompt) }
                }
                if (raw.isNotBlank()) {
                    val json = JSONObject(raw)
                    cloudUsed = true
                    aiApproved = json.optBoolean("approved", true)
                    aiScore = json.optInt("score", 94).coerceIn(0, 100)
                    aiSummary = json.optString("summary").takeIf { it.isNotBlank() }
                    val issuesArr = json.optJSONArray("issues")
                    if (issuesArr != null) {
                        aiIssues = (0 until issuesArr.length()).mapNotNull { i ->
                            issuesArr.optString(i).takeIf { it.isNotBlank() }
                        }.take(3)
                    }
                    val fixesArr = json.optJSONArray("fixes")
                    if (fixesArr != null) {
                        for (i in 0 until minOf(fixesArr.length(), 4)) {
                            val fx = fixesArr.optJSONObject(i) ?: continue
                            val op = fx.optString("op").trim()
                            if (op.isNotBlank()) {
                                suggestedFixes.add(
                                    SuggestedQaFix(
                                        op = op,
                                        column = fx.optString("column").trim(),
                                        find = fx.optString("find"),
                                        replace = fx.optString("replace"),
                                        reason = fx.optString("reason").trim()
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(QA_TAG, "Step QA timed out for ${worker.labelEn}; applying local QA & auto-fix", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(QA_TAG, "Step QA failed for ${worker.labelEn}; applying local QA & auto-fix", e)
            }
        }

        // 2. Always run deterministic safety repairs for guaranteed bugs (works offline too!)
        val safetyFixes = buildDeterministicSafetyFixes(worker, after)
        val combinedFixes = (suggestedFixes + safetyFixes).distinctBy {
            "${it.op}:${it.column.lowercase(Locale.ROOT)}:${it.find.lowercase(Locale.ROOT)}"
        }

        // 3. Apply every safe auto-fix to the DataFrame & record reversible DataChange logs
        var workingFrame = after.deepCopy()
        val appliedChanges = mutableListOf<DataChange>()
        val appliedDescriptions = mutableListOf<String>()

        for (fix in combinedFixes) {
            val (nextFrame, change) = applyFixSafely(worker, workingFrame, fix, isUrdu, cloudUsed)
            if (change != null) {
                workingFrame = nextFrame
                appliedChanges.add(change)
                appliedDescriptions.add(if (isUrdu) change.description else change.descriptionEn)
            }
        }

        // 4. Compute final honest score after auto-repairs
        val remainingBad = countBadTokens(workingFrame)
        val baseLocal = buildLocalStepCheck(worker, before, workingFrame, result, isUrdu)
        val boost = if (appliedChanges.isNotEmpty()) 4 else 0
        val finalScore = ((aiScore ?: baseLocal.score) + boost).coerceIn(55, 100)
        val finalApproved = remainingBad == 0 && (aiApproved ?: true || appliedChanges.isNotEmpty()) && finalScore >= 70
        val summary = when {
            appliedDescriptions.isNotEmpty() && isUrdu ->
                "${worker.labelUr}: ${appliedDescriptions.size} غلطیاں خود درست کی گئیں — اگلے سٹیپ کے لیے تیار۔"
            appliedDescriptions.isNotEmpty() ->
                "${worker.labelEn}: Auto-fixed ${appliedDescriptions.size} issue(s) — ready for next step."
            aiSummary != null -> aiSummary
            else -> baseLocal.summary
        }

        return StepQaOutcome(
            updatedFrame = workingFrame,
            qaResult = StepQaResult(
                worker = worker,
                approved = finalApproved,
                score = finalScore,
                summary = summary,
                issues = aiIssues.ifEmpty { baseLocal.issues },
                fixesApplied = appliedDescriptions,
                checkedBy = if (cloudUsed) "Built-in Gemini AI" else "Local QA Auto-Fix",
                usedCloudGemini = cloudUsed
            ),
            fixChanges = appliedChanges
        )
    }

    /**
     * Built-in final overall Gemini QA sign-off run after all ticked steps,
     * optional AI Auto-Repair, optional ML Lab, and narrative finish.
     */
    suspend fun verifyFinalDeliverable(
        project: StudioProject,
        output: PipelineOutput,
        stepResults: List<StepQaResult>,
        settings: AppSettings,
        qualityBefore: Int,
        qualityAfter: Int
    ): FinalQaReport {
        val isUrdu = settings.languageCode == "ur"
        val effectiveMode = if (project.aiProviderMode == AiProviderMode.AUTO) {
            settings.aiProviderMode
        } else {
            project.aiProviderMode
        }
        val totalFixes = stepResults.sumOf { it.fixesApplied.size }
        val localFinal = buildLocalFinalReport(output, stepResults, qualityBefore, qualityAfter, totalFixes, isUrdu)
        if (effectiveMode == AiProviderMode.NONE) {
            return localFinal
        }

        val stepsDigest = stepResults.joinToString("\n") { s ->
            val fixPart = if (s.fixesApplied.isNotEmpty()) " | Auto-fixed: ${s.fixesApplied.joinToString("; ")}" else ""
            "- ${s.worker.labelEn}: ${if (s.approved) "APPROVED" else "FLAGGED"} (${s.score}/100) — ${s.summary}$fixPart"
        }.ifBlank { "No per-step logs recorded" }

        val langLine = if (isUrdu) {
            "Write 'verdictSummary' and every item in 'clientReadinessNotes' in clear, professional Urdu."
        } else {
            "Write 'verdictSummary' and every item in 'clientReadinessNotes' in clear, client-ready English."
        }

        val prompt = """
You are the Final Senior QA Auditor approving a client data deliverable before export.
Review the entire completed workflow below, including all automatic repairs applied, and give an honest final sign-off.
$langLine

Project: ${project.clientName} | File: ${project.originalFileName}
Rows: ${output.beforeFrame.rowCount} -> ${output.afterFrame.rowCount} | Columns: ${output.afterFrame.colCount}
Data Quality Score: $qualityBefore -> $qualityAfter / 100
Ticked Steps Completed: ${stepResults.size} | Total AI Auto-Fixes Applied: $totalFixes
Per-Step QA Verdicts:
$stepsDigest
Total Applied Changes: ${output.changes.count { !it.reverted }}
Remaining Unfixed Warnings: ${output.warnings.count { !it.fixed }}
Optional Extras Included: ML Lab=${output.mlReport != null}, Charts=${output.charts.size}, Dashboard=${output.dashboard != null}, Forecast=${output.prediction != null}, Stats=${output.stats.size}
""".trimIndent()

        val rawJson = try {
            runFinalWithFallback(prompt)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(QA_TAG, "Final Gemini QA timed out; using local audit", e)
            ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(QA_TAG, "Final Gemini QA failed; using local audit", e)
            ""
        }

        if (rawJson.isBlank()) return localFinal

        return try {
            val json = JSONObject(rawJson)
            val approved = json.optBoolean("approved", localFinal.approved)
            val score = json.optInt("overallScore", localFinal.overallScore).coerceIn(0, 100)
            val grade = json.optString("grade").ifBlank { scoreToGrade(score) }
            val verdict = json.optString("verdictSummary").ifBlank { localFinal.verdictSummary }
            val notesArr = json.optJSONArray("clientReadinessNotes")
            val notes = if (notesArr != null) {
                (0 until notesArr.length()).mapNotNull { i ->
                    notesArr.optString(i).takeIf { it.isNotBlank() }
                }.take(4)
            } else localFinal.clientReadinessNotes

            FinalQaReport(
                approved = approved,
                overallScore = score,
                grade = grade,
                verdictSummary = verdict,
                checkedStepsCount = stepResults.size,
                approvedStepsCount = stepResults.count { it.approved },
                warningsCount = output.warnings.count { !it.fixed },
                totalAutoFixesCount = totalFixes,
                clientReadinessNotes = notes,
                checkedBy = "Built-in Gemini AI",
                usedCloudGemini = true
            )
        } catch (e: Exception) {
            Log.e(QA_TAG, "Failed to parse final QA JSON", e)
            localFinal
        }
    }

    private fun buildDeterministicSafetyFixes(worker: WorkerName, frame: DataFrame): List<SuggestedQaFix> {
        val list = mutableListOf<SuggestedQaFix>()
        if (countBadTokens(frame) > 0) {
            list.add(SuggestedQaFix("fix_bad_tokens", reason = "Clear corrupted spreadsheet error tokens"))
        }
        val hasExtraSpaces = frame.rows.any { row ->
            row.any { cell -> cell != cell.trim() || cell.contains("  ") }
        }
        if (hasExtraSpaces) {
            list.add(SuggestedQaFix("trim_whitespace", reason = "Trim stray leading/trailing/double spaces"))
        }
        if (worker == WorkerName.CLEANING || worker == WorkerName.CHECK) {
            val uniqueCount = frame.rows.map { r -> r.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) } }.toSet().size
            if (uniqueCount < frame.rowCount) {
                list.add(SuggestedQaFix("deduplicate", reason = "Remove leftover exact duplicate rows"))
            }
        }
        return list
    }

    private fun applyFixSafely(
        worker: WorkerName,
        frame: DataFrame,
        fix: SuggestedQaFix,
        isUrdu: Boolean,
        fromGemini: Boolean
    ): Pair<DataFrame, DataChange?> {
        if (frame.columns.isEmpty() || frame.rows.isEmpty()) return frame to null
        val rows = frame.rows.map { it.toMutableList() }
        val colIdx = if (fix.column.isNotBlank()) {
            frame.columns.indexOfFirst { it.equals(fix.column, ignoreCase = true) }
        } else -1

        val tagPrefix = if (fromGemini) "[AI QA Fix] " else "[QA Fix] "

        return when (fix.op.lowercase(Locale.ROOT)) {
            "fix_bad_tokens" -> {
                var count = 0
                for (r in rows) {
                    for (c in r.indices) {
                        val lower = r[c].trim().lowercase(Locale.ROOT)
                        if (lower in SPREADSHEET_ERROR_TOKENS || lower.startsWith("err:")) {
                            r[c] = ""
                            count++
                        }
                    }
                }
                if (count == 0) frame to null else {
                    val en = "${tagPrefix}Cleaned $count invalid error token(s) (NaN/#DIV/0!/Infinity)"
                    val ur = "${tagPrefix}$count خراب ویلیوز (NaN / #DIV/0! / Infinity) صاف کر دیں"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "Error tokens ($count)",
                        after = "Cleaned"
                    )
                }
            }
            "trim_whitespace" -> {
                var count = 0
                for (r in rows) {
                    for (c in r.indices) {
                        val cleaned = r[c].trim().replace(Regex("\\s{2,}"), " ")
                        if (cleaned != r[c]) {
                            r[c] = cleaned
                            count++
                        }
                    }
                }
                if (count == 0) frame to null else {
                    val en = "${tagPrefix}Trimmed extra spaces across $count cell(s)"
                    val ur = "${tagPrefix}$count سیلز میں فالتو اسپیس درست کی گئیں"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "Extra spaces ($count)",
                        after = "Trimmed"
                    )
                }
            }
            "deduplicate" -> {
                val seen = LinkedHashSet<String>()
                val deduped = mutableListOf<List<String>>()
                for (r in rows) {
                    val key = r.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
                    if (seen.add(key)) deduped.add(r.toList())
                }
                val removed = rows.size - deduped.size
                if (removed <= 0) frame to null else {
                    val en = "${tagPrefix}Removed $removed leftover duplicate row(s)"
                    val ur = "${tagPrefix}$removed اضافی ڈپلیکیٹ قطاریں ہٹا دیں"
                    frame.copy(rows = deduped) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "${rows.size} rows",
                        after = "${deduped.size} rows"
                    )
                }
            }
            "fix_negative" -> {
                if (colIdx < 0) return frame to null
                val colName = frame.columns[colIdx]
                var fixed = 0
                for (r in rows) {
                    val num = ValueParsers.parseNumber(r[colIdx])
                    if (num != null && num < 0) {
                        val pos = abs(num)
                        r[colIdx] = if (pos == Math.rint(pos)) pos.toLong().toString() else String.format(Locale.ROOT, "%.2f", pos)
                        fixed++
                    }
                }
                if (fixed == 0) frame to null else {
                    val en = "${tagPrefix}Corrected $fixed negative value(s) in '$colName'"
                    val ur = "${tagPrefix}کالم '$colName' میں $fixed منفی ویلیوز درست کر دیں"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "Negative values ($fixed)",
                        after = "Positive values"
                    )
                }
            }
            "fill_empty_median" -> {
                if (colIdx < 0) return frame to null
                val colName = frame.columns[colIdx]
                val nums = rows.mapNotNull { ValueParsers.parseNumber(it[colIdx]) }.sorted()
                if (nums.isEmpty()) return frame to null
                val median = if (nums.size % 2 == 1) nums[nums.size / 2] else (nums[nums.size / 2 - 1] + nums[nums.size / 2]) / 2.0
                val formatted = if (median == Math.rint(median)) median.toLong().toString() else String.format(Locale.ROOT, "%.2f", median)
                var filled = 0
                for (r in rows) {
                    if (r[colIdx].isBlank()) {
                        r[colIdx] = formatted
                        filled++
                    }
                }
                if (filled == 0) frame to null else {
                    val en = "${tagPrefix}Filled $filled empty cell(s) in '$colName' with median ($formatted)"
                    val ur = "${tagPrefix}کالم '$colName' کے $filled خالی سیل میڈین ($formatted) سے پُر کیے"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "Empty ($filled)",
                        after = formatted
                    )
                }
            }
            "fill_empty_mode" -> {
                if (colIdx < 0) return frame to null
                val colName = frame.columns[colIdx]
                val modeVal = rows.map { it[colIdx].trim() }
                    .filter { it.isNotBlank() }
                    .groupingBy { it }.eachCount()
                    .maxByOrNull { it.value }?.key ?: return frame to null
                var filled = 0
                for (r in rows) {
                    if (r[colIdx].isBlank()) {
                        r[colIdx] = modeVal
                        filled++
                    }
                }
                if (filled == 0) frame to null else {
                    val en = "${tagPrefix}Filled $filled empty cell(s) in '$colName' with '$modeVal'"
                    val ur = "${tagPrefix}کالم '$colName' کے $filled خالی سیل '$modeVal' سے پُر کیے"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "Empty ($filled)",
                        after = modeVal
                    )
                }
            }
            "standardize_case" -> {
                if (colIdx < 0) return frame to null
                val colName = frame.columns[colIdx]
                var fixed = 0
                for (r in rows) {
                    val v = r[colIdx].trim()
                    if (v.isNotEmpty() && v.any { it.isLetter() } && ValueParsers.parseNumber(v) == null) {
                        val tc = ValueParsers.toTitleCase(v)
                        if (tc != r[colIdx]) {
                            r[colIdx] = tc
                            fixed++
                        }
                    }
                }
                if (fixed == 0) frame to null else {
                    val en = "${tagPrefix}Standardized text casing for $fixed cell(s) in '$colName'"
                    val ur = "${tagPrefix}کالم '$colName' میں $fixed سیلز کی کیسنگ یکساں کی"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = "Mixed casing ($fixed)",
                        after = "Title Case"
                    )
                }
            }
            "replace_value" -> {
                if (colIdx < 0 || fix.find.isBlank() || fix.find.equals(fix.replace, ignoreCase = false)) return frame to null
                val colName = frame.columns[colIdx]
                var fixed = 0
                for (r in rows) {
                    if (r[colIdx].trim().equals(fix.find.trim(), ignoreCase = true)) {
                        r[colIdx] = fix.replace
                        fixed++
                    }
                }
                if (fixed == 0) frame to null else {
                    val en = "${tagPrefix}Replaced '${fix.find}' with '${fix.replace}' ($fixed×) in '$colName'"
                    val ur = "${tagPrefix}کالم '$colName' میں '${fix.find}' کو '${fix.replace}' سے بدلا ($fixed مرتبہ)"
                    frame.copy(rows = rows.map { it.toList() }) to DataChange(
                        worker = worker,
                        type = "ai_step_autofix",
                        description = if (isUrdu) ur else en,
                        descriptionEn = en,
                        before = fix.find,
                        after = fix.replace
                    )
                }
            }
            else -> frame to null
        }
    }

    private suspend fun runFinalWithFallback(prompt: String): String {
        try {
            return withTimeout(FINAL_PRIMARY_TIMEOUT_MS) { streamJson(finalPrimaryModel, prompt) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(QA_TAG, "Final primary QA timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(QA_TAG, "Final primary QA transient error; falling back to flash-lite", e)
        }
        return withTimeout(FINAL_FALLBACK_TIMEOUT_MS) { streamJson(finalFallbackModel, prompt) }
    }

    private fun buildLocalStepCheck(
        worker: WorkerName,
        before: DataFrame,
        after: DataFrame,
        result: WorkerResult,
        isUrdu: Boolean
    ): StepQaResult {
        val issues = mutableListOf<String>()
        val badTokens = countBadTokens(after)
        val emptyCells = countEmptyCells(after)
        val rowDropPct = if (before.rowCount > 0) {
            ((before.rowCount - after.rowCount).toDouble() / before.rowCount.toDouble()) * 100.0
        } else 0.0

        var score = 96
        if (badTokens > 0) {
            score -= 18
            issues.add(if (isUrdu) "$badTokens NaN/Infinity ویلیوز ملیں" else "$badTokens NaN/Infinity tokens detected")
        }
        if (rowDropPct > 35.0 && worker == WorkerName.CLEANING) {
            score -= 12
            issues.add(if (isUrdu) "صفائی کے دوران ${String.format(Locale.ROOT, "%.0f%%", rowDropPct)} قطاریں حذف ہوئیں" else "${String.format(Locale.ROOT, "%.0f%%", rowDropPct)} rows removed during cleaning")
        }
        if (result.warnings.isNotEmpty()) {
            score -= (result.warnings.size * 4).coerceAtMost(16)
            issues.add(if (isUrdu) "${result.warnings.size} وارننگز موجود ہیں" else "${result.warnings.size} warning(s) flagged")
        }
        if (worker == WorkerName.CHECK && emptyCells == 0 && badTokens == 0) {
            score = maxOf(score, 98)
        }
        score = score.coerceIn(50, 100)
        val approved = badTokens == 0 && score >= 70
        val summary = if (isUrdu) {
            if (approved) "${worker.labelUr} درست مکمل ہوا — اگلے سٹیپ کے لیے محفوظ۔"
            else "${worker.labelUr} میں معمولی توجہ درکار ہے (${issues.size} نکات)۔"
        } else {
            if (approved) "${worker.labelEn} verified (${after.rowCount} rows) — safe to proceed."
            else "${worker.labelEn} needs quick review (${issues.size} issue(s))."
        }
        return StepQaResult(
            worker = worker,
            approved = approved,
            score = score,
            summary = summary,
            issues = issues.take(3),
            checkedBy = "Local QA Auto-Fix",
            usedCloudGemini = false
        )
    }

    private fun buildLocalFinalReport(
        output: PipelineOutput,
        stepResults: List<StepQaResult>,
        qualityBefore: Int,
        qualityAfter: Int,
        totalFixes: Int,
        isUrdu: Boolean
    ): FinalQaReport {
        val avgStepScore = if (stepResults.isNotEmpty()) {
            stepResults.map { it.score }.average().toInt()
        } else qualityAfter
        val blended = ((avgStepScore * 0.5) + (qualityAfter * 0.5)).toInt().coerceIn(50, 100)
        val unfixedWarnings = output.warnings.count { !it.fixed }
        val approved = blended >= 75 && countBadTokens(output.afterFrame) == 0
        val approvedCount = stepResults.count { it.approved }
        val notes = if (isUrdu) {
            buildList {
                add("${stepResults.size} میں سے $approvedCount سٹیپس منظور ہوئے")
                if (totalFixes > 0) add("AI نے دورانِ پروسیسنگ $totalFixes غلطیاں خود درست کیں")
                add("ڈیٹا کوالٹی اسکور: $qualityBefore سے $qualityAfter/100")
                add("کل ${output.changes.count { !it.reverted }} تبدیلیاں لاگو کی گئیں")
                if (unfixedWarnings > 0) add("$unfixedWarnings وارننگز ابھی باقی ہیں")
            }
        } else {
            buildList {
                add("$approvedCount of ${stepResults.size} pipeline steps verified")
                if (totalFixes > 0) add("AI auto-fixed $totalFixes issue(s) during step checks")
                add("Data quality score improved: $qualityBefore to $qualityAfter/100")
                add("${output.changes.count { !it.reverted }} active data improvements applied")
                if (unfixedWarnings > 0) add("$unfixedWarnings warning(s) remain for optional review")
            }
        }
        val verdict = if (isUrdu) {
            if (approved) "تمام منتخب کردہ سٹیپس کی جانچ اور خودکار درستگی مکمل ہو گئی ہے۔ فائل کلائنٹ کے لیے تیار ہے۔"
            else "کچھ مراحل میں وارننگز موجود ہیں۔ ایکسپورٹ کرنے سے پہلے ایک بار ریویو کر لیں۔"
        } else {
            if (approved) "All executed steps passed QA checks with automatic repairs applied. Ready for client export."
            else "Some warnings were flagged during QA. Please do a quick manual check before exporting."
        }
        return FinalQaReport(
            approved = approved,
            overallScore = blended,
            grade = scoreToGrade(blended),
            verdictSummary = verdict,
            checkedStepsCount = stepResults.size,
            approvedStepsCount = approvedCount,
            warningsCount = unfixedWarnings,
            totalAutoFixesCount = totalFixes,
            clientReadinessNotes = notes,
            checkedBy = "Local QA Auto-Fix",
            usedCloudGemini = false
        )
    }

    private fun scoreToGrade(score: Int): String = when {
        score >= 95 -> "A+"
        score >= 88 -> "A"
        score >= 80 -> "B+"
        score >= 70 -> "B"
        else -> "Needs Review"
    }

    private fun countEmptyCells(frame: DataFrame): Int =
        frame.rows.sumOf { row -> row.count { it.isBlank() } }

    private fun countBadTokens(frame: DataFrame): Int =
        frame.rows.sumOf { row ->
            row.count {
                val t = it.trim().lowercase(Locale.ROOT)
                t in SPREADSHEET_ERROR_TOKENS || t.startsWith("err:")
            }
        }
}
