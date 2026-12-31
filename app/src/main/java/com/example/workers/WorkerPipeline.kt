package com.example.workers

import com.example.ai.StepQaOutcome
import com.example.ai.StepQaResult
import com.example.model.AnalysisSummary
import com.example.model.ChartSpec
import com.example.model.ColumnStats
import com.example.model.DashboardData
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.ForecastResult
import com.example.model.PipelineOutput
import com.example.model.WorkerExecState
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.model.WorkerProgressItem
import com.example.model.WorkerResult
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object WorkerPipeline {

    suspend fun execute(
        input: DataFrame,
        selectedWorkers: Set<WorkerName>,
        options: WorkerOptions,
        isCancelled: () -> Boolean,
        onProgress: (percent: Float, items: List<WorkerProgressItem>, newLog: String) -> Unit,
        onVerifyStep: (suspend (worker: WorkerName, before: DataFrame, after: DataFrame, result: WorkerResult) -> StepQaOutcome)? = null
    ): PipelineOutput {
        val beforeCopy = input.deepCopy()
        var currentFrame = input.deepCopy()
        val allChanges = mutableListOf<DataChange>()
        val allWarnings = mutableListOf<DataWarning>()
        val allLogs = mutableListOf<String>()
        val stepQaResults = mutableListOf<StepQaResult>()
        val stepFrames = linkedMapOf<WorkerName, DataFrame>()
        var analysis: AnalysisSummary? = null
        var stats: List<ColumnStats> = emptyList()
        var charts: List<ChartSpec> = emptyList()
        var dashboard: DashboardData? = null
        var prediction: ForecastResult? = null

        val ordered = WorkerName.entries.toList()
        val progressState = ordered.map { w ->
            WorkerProgressItem(
                worker = w,
                state = if (w in selectedWorkers) WorkerExecState.PENDING else WorkerExecState.SKIPPED
            )
        }.toMutableList()

        val activeCount = selectedWorkers.size.coerceAtLeast(1)
        var completedCount = 0

        fun logStamp(msg: String): String {
            val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
            val line = "$time $msg"
            allLogs.add(line)
            return line
        }

        for ((idx, worker) in ordered.withIndex()) {
            if (isCancelled()) break
            if (worker !in selectedWorkers) continue

            val frameBeforeStep = currentFrame.deepCopy()
            progressState[idx] = progressState[idx].copy(state = WorkerExecState.RUNNING, summary = "running...")
            onProgress(completedCount.toFloat() / activeCount, progressState.toList(), logStamp("${worker.labelEn}: started"))
            delay(140) // smooth visible step animation on device

            val result = when (worker) {
                WorkerName.ENTRY -> EntryWorker.run(currentFrame, options)
                WorkerName.CLEANING -> CleaningWorker.run(currentFrame, options)
                WorkerName.FORMATTING -> FormattingWorker.run(currentFrame, options)
                WorkerName.ANALYSIS -> AnalysisWorker.run(currentFrame, options)
                WorkerName.STATISTICS -> StatisticsWorker.run(currentFrame, options)
                WorkerName.GRAPH -> GraphWorker.run(currentFrame, options)
                WorkerName.DASHBOARD -> DashboardWorker.run(currentFrame, options, analysis, stats, charts)
                WorkerName.PREDICTION -> PredictionWorker.run(currentFrame, options)
                WorkerName.CHECK -> CheckWorker.run(currentFrame, options)
            }

            currentFrame = result.output
            stepFrames[worker] = currentFrame.deepCopy()
            allChanges.addAll(result.changes)
            allWarnings.addAll(result.warnings)
            result.analysis?.let { analysis = it }
            if (result.stats.isNotEmpty()) stats = result.stats
            if (result.charts.isNotEmpty()) charts = result.charts
            result.dashboard?.let { dashboard = it }
            result.prediction?.let { prediction = it }

            val stepSummary = result.changes.firstOrNull()?.description ?: "Completed"
            val rowsBeforeStep = frameBeforeStep.rowCount
            val rowsAfterWorker = currentFrame.rowCount
            val baseChangesCount = result.changes.size
            val baseWarningsCount = result.warnings.size
            result.logs.forEach { logStamp(it) }

            var qaResult: StepQaResult? = null
            var qaFixCount = 0
            if (onVerifyStep != null && !isCancelled()) {
                progressState[idx] = progressState[idx].copy(
                    state = WorkerExecState.VERIFYING,
                    summary = stepSummary,
                    qaStatus = "AI checking & auto-fixing edited file...",
                    changesCount = baseChangesCount,
                    rowsBefore = rowsBeforeStep,
                    rowsAfter = rowsAfterWorker,
                    warningsCount = baseWarningsCount
                )
                onProgress(
                    (completedCount + 0.55f) / activeCount,
                    progressState.toList(),
                    logStamp("Gemini QA: inspecting & fixing ${worker.labelEn} output...")
                )
                val outcome = onVerifyStep(worker, frameBeforeStep, currentFrame, result)
                currentFrame = outcome.updatedFrame
                stepFrames[worker] = currentFrame.deepCopy()
                if (outcome.fixChanges.isNotEmpty()) {
                    qaFixCount = outcome.fixChanges.size
                    allChanges.addAll(outcome.fixChanges)
                    outcome.fixChanges.forEach { ch ->
                        logStamp("AI Auto-Fixed [${worker.labelEn}]: ${ch.descriptionEn}")
                    }
                }
                qaResult = outcome.qaResult
                stepQaResults.add(qaResult)
                val qaTag = if (qaResult.approved) "Approved" else "Flagged"
                logStamp("QA [${worker.labelEn}] (${qaResult.checkedBy}): ${qaResult.score}/100 $qaTag — ${qaResult.summary}")
            }

            completedCount++
            progressState[idx] = progressState[idx].copy(
                state = WorkerExecState.DONE,
                summary = stepSummary,
                qaStatus = qaResult?.summary.orEmpty(),
                qaApproved = qaResult?.approved,
                qaScore = qaResult?.score,
                qaCheckedBy = qaResult?.checkedBy.orEmpty(),
                qaFixesApplied = qaResult?.fixesApplied.orEmpty(),
                changesCount = baseChangesCount + qaFixCount,
                rowsBefore = rowsBeforeStep,
                rowsAfter = currentFrame.rowCount,
                warningsCount = baseWarningsCount
            )
            onProgress(completedCount.toFloat() / activeCount, progressState.toList(), logStamp("${worker.labelEn}: $stepSummary"))
        }

        return PipelineOutput(
            beforeFrame = beforeCopy,
            afterFrame = currentFrame,
            changes = allChanges,
            warnings = allWarnings,
            logs = allLogs,
            analysis = analysis,
            stats = stats,
            charts = charts,
            dashboard = dashboard,
            prediction = prediction,
            stepQaResults = stepQaResults,
            stepFrames = stepFrames.toMap()
        )
    }

    /**
     * Re-applies only a warning fix directly on a DataFrame copy.
     */
    fun applyWarningFix(frame: DataFrame, fixKey: String): Pair<DataFrame, DataChange?> {
        val rows = frame.rows.map { it.toMutableList() }
        if (fixKey.startsWith("abs_neg:")) {
            val colName = fixKey.removePrefix("abs_neg:")
            val cIdx = frame.columns.indexOf(colName)
            if (cIdx >= 0) {
                var fixed = 0
                for (r in rows) {
                    val v = ValueParsers.parseNumber(r[cIdx])
                    if (v != null && v < 0) {
                        val pos = -v
                        r[cIdx] = if (pos == Math.rint(pos)) pos.toLong().toString() else String.format(Locale.ROOT, "%.2f", pos)
                        fixed++
                    }
                }
                return frame.copy(rows = rows.map { it.toList() }) to DataChange(
                    worker = WorkerName.CLEANING,
                    type = "fix_negative",
                    description = "Converted $fixed negative values to positive in '$colName'",
                    descriptionEn = "Converted $fixed negative values to positive in '$colName'"
                )
            }
        }
        if (fixKey == "fix_nan" || fixKey == "clear_formula_errors") {
            var fixed = 0
            for (r in rows) {
                for (c in r.indices) {
                    if (ProblemFixer.isFormulaErrorToken(r[c])) {
                        r[c] = ""
                        fixed++
                    }
                }
            }
            return frame.copy(rows = rows.map { it.toList() }) to DataChange(
                worker = WorkerName.CHECK,
                type = "clear_formula_errors",
                description = "Cleared $fixed Excel error/NaN token(s) to blank (no fake 0 added)",
                descriptionEn = "Cleared $fixed Excel error/NaN token(s) to blank (no fake 0 added)"
            )
        }
        if (fixKey.startsWith("fill_median:")) {
            val colName = fixKey.removePrefix("fill_median:")
            val cIdx = frame.columns.indexOf(colName)
            if (cIdx >= 0) {
                val median = ProblemFixer.computeColumnMedian(frame, cIdx)
                if (median != null) {
                    val fillStr = if (median == Math.rint(median)) median.toLong().toString()
                    else String.format(Locale.ROOT, "%.2f", median)
                    var filled = 0
                    for (r in rows) {
                        if (r.getOrNull(cIdx).orEmpty().isBlank()) {
                            r[cIdx] = fillStr
                            filled++
                        }
                    }
                    if (filled > 0) {
                        return frame.copy(rows = rows.map { it.toList() }) to DataChange(
                            worker = WorkerName.CLEANING,
                            type = "user_fill_median",
                            description = "Filled $filled blank cell(s) in '$colName' with Median ($fillStr)",
                            descriptionEn = "Filled $filled blank cell(s) in '$colName' with Median ($fillStr)"
                        )
                    }
                }
            }
        }
        if (fixKey.startsWith("fill_mode:")) {
            val colName = fixKey.removePrefix("fill_mode:")
            val cIdx = frame.columns.indexOf(colName)
            if (cIdx >= 0) {
                val mode = ProblemFixer.computeColumnMode(frame, cIdx)
                if (mode != null) {
                    var filled = 0
                    for (r in rows) {
                        if (r.getOrNull(cIdx).orEmpty().isBlank()) {
                            r[cIdx] = mode
                            filled++
                        }
                    }
                    if (filled > 0) {
                        return frame.copy(rows = rows.map { it.toList() }) to DataChange(
                            worker = WorkerName.CLEANING,
                            type = "user_fill_mode",
                            description = "Filled $filled blank cell(s) in '$colName' with Mode ('$mode')",
                            descriptionEn = "Filled $filled blank cell(s) in '$colName' with Mode ('$mode')"
                        )
                    }
                }
            }
        }
        return frame to null
    }
}
