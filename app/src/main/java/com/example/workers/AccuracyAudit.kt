package com.example.workers

import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.ExportConfig
import com.example.model.ExportMode
import com.example.model.ExportedFileInfo
import com.example.model.OutputFormat
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class ColumnTotalCheck(
    val column: String,
    val methodABigDecimal: BigDecimal,
    val methodBKahan: Double,
    val statsReportedSum: Double?,
    val maxDifference: Double,
    val passed: Boolean
)

data class AccuracyCheckItem(
    val id: String,
    val title: String,
    val passed: Boolean,
    val detail: String
)

data class AccuracyAuditReport(
    val sourceRows: Int,
    val resultRows: Int,
    val removedRows: Int,
    val accountedRemovedRows: Int,
    val columnChecks: List<ColumnTotalCheck>,
    val unmatchedSummaryNumbers: List<String>,
    val checks: List<AccuracyCheckItem>,
    val checkedAtMillis: Long = System.currentTimeMillis()
) {
    val allPassed: Boolean
        get() = checks.isNotEmpty() && checks.all { it.passed }

    val failedChecks: List<AccuracyCheckItem>
        get() = checks.filter { !it.passed }

    val isFinalVerified: Boolean
        get() = allPassed
}

/**
 * Pure-Kotlin accuracy verification gate (Part 8).
 * - Calculates key numeric totals independently by TWO methods:
 *   Method A: exact BigDecimal forward accumulation
 *   Method B: Kahan compensated Double summation in reverse order
 *   and cross-checks against ColumnStats.sum.
 * - Reconciles source row counts, result row counts, and removed-row accounting.
 * - Verifies every significant numeric figure inside the executive summary against code-computed values.
 * - Verifies generated export files exist, are non-empty, and CSV row counts match the cleaned dataset.
 * - Marks isFinalVerified = false if ANY check fails so unverified outputs are never marked Final.
 */
object AccuracyAudit {

    private val dropCountPatterns = listOf(
        Regex("""(\d{1,7})\s+(?:exact\s+|identical\s+|leftover\s+|duplicate\s+|empty\s+|blank\s+|invalid\s+|corrupt\s+|garbage\s+|total\s+)*(?:rows?|row\(s\))\s+(?:removed|dropped|deleted|cleaned)""", RegexOption.IGNORE_CASE),
        Regex("""(?:removed|dropped|deleted)\s+(\d{1,7})\s+(?:exact\s+|identical\s+|leftover\s+|duplicate\s+|empty\s+|blank\s+|invalid\s+|corrupt\s+|garbage\s+)*(?:rows?|row\(s\))""", RegexOption.IGNORE_CASE),
        Regex("""(\d{1,7})\s+(?:rows?|row\(s\))\s+(?:removed|dropped|deleted)""", RegexOption.IGNORE_CASE)
    )

    private val summaryNumberRegex = Regex(
        """(?<![A-Za-z0-9_])(-?\d{1,3}(?:,\d{3})*(?:\.\d+)?|-?\d+\.\d+|-?\d+)(\s*[KMBkmb])?(\s*%)?(?![A-Za-z0-9_])"""
    )

    private val trailingDateOrOrderRegex = Regex("""\b\d{4}[-/]\d{1,2}[-/]\d{1,2}\b|\b\d{1,2}[-/]\d{1,2}[-/]\d{2,4}\b""")

    fun run(
        output: PipelineOutput,
        project: StudioProject? = null,
        narrativeOverride: String? = null,
        activeChanges: List<DataChange> = output.changes.filter { !it.reverted },
        exportedFiles: List<ExportedFileInfo> = emptyList(),
        exportConfig: ExportConfig? = null
    ): AccuracyAuditReport {
        val checks = mutableListOf<AccuracyCheckItem>()
        val sourceRows = output.beforeFrame.rowCount
        val resultRows = output.afterFrame.rowCount
        val removedRows = max(0, sourceRows - resultRows)
        val addedRows = max(0, resultRows - sourceRows)

        // 1. Row-count reconciliation & removed-row accounting
        val accountedRemoved = parseAccountedRemovedRows(activeChanges)
        val rowsOk = when {
            addedRows > 0 -> false
            removedRows == 0 -> true
            else -> accountedRemoved >= removedRows
        }
        val rowDetail = when {
            addedRows > 0 -> "Source $sourceRows rows vs Result $resultRows rows (+$addedRows unexpected rows added)."
            removedRows == 0 -> "Source $sourceRows rows = Result $resultRows rows (0 removed)."
            rowsOk -> "Source $sourceRows -> Result $resultRows ($removedRows removed, $accountedRemoved accounted in change log)."
            else -> "Source $sourceRows -> Result $resultRows ($removedRows removed, only $accountedRemoved accounted in change log)."
        }
        checks.add(
            AccuracyCheckItem(
                id = "row_reconciliation",
                title = "Row Count Reconciliation",
                passed = rowsOk,
                detail = rowDetail
            )
        )

        // 2. Dual-method column totals (Method A: BigDecimal forward, Method B: Kahan reverse, plus ColumnStats cross-check)
        val columnChecks = verifyColumnTotals(output.afterFrame, output.stats)
        val failedCols = columnChecks.filter { !it.passed }
        checks.add(
            AccuracyCheckItem(
                id = "dual_method_totals",
                title = "Dual-Method Column Totals",
                passed = failedCols.isEmpty(),
                detail = when {
                    columnChecks.isEmpty() -> "No numeric columns require total reconciliation."
                    failedCols.isEmpty() -> "All ${columnChecks.size} numeric column(s) matched across BigDecimal, Kahan & Stats."
                    else -> "Mismatch in ${failedCols.joinToString(", ") { "${it.column} (diff=${formatDiff(it.maxDifference)})" }}."
                }
            )
        )

        // 3. Summary number verification (every significant number in written narrative must match code-calculated facts)
        val narrative = narrativeOverride ?: project?.aiNarrative.orEmpty()
        val allowedValues = collectVerifiedNumbers(
            output = output,
            project = project,
            sourceRows = sourceRows,
            resultRows = resultRows,
            removedRows = removedRows,
            activeChangesCount = activeChanges.size,
            columnChecks = columnChecks
        )
        val unmatched = verifySummaryNumbers(narrative, allowedValues)
        checks.add(
            AccuracyCheckItem(
                id = "summary_numbers",
                title = "Summary Number Verification",
                passed = unmatched.isEmpty(),
                detail = if (unmatched.isEmpty()) {
                    if (narrative.isBlank()) "No narrative summary to verify yet."
                    else "All figures in the summary match code-calculated results."
                } else {
                    "Unmatched figure(s) in summary: ${unmatched.take(6).joinToString(", ")}"
                }
            )
        )

        // 4. Exported files integrity & row-count match (when exports exist)
        if (exportedFiles.isNotEmpty()) {
            val fileChecks = verifyExportedFiles(exportedFiles, output, exportConfig)
            checks.addAll(fileChecks)
        }

        return AccuracyAuditReport(
            sourceRows = sourceRows,
            resultRows = resultRows,
            removedRows = removedRows,
            accountedRemovedRows = accountedRemoved,
            columnChecks = columnChecks,
            unmatchedSummaryNumbers = unmatched,
            checks = checks
        )
    }

    fun verifyColumnTotals(
        frame: DataFrame,
        stats: List<com.example.model.ColumnStats>
    ): List<ColumnTotalCheck> {
        if (frame.columns.isEmpty() || frame.rows.isEmpty()) return emptyList()
        val statsByCol = stats.associateBy { it.column.trim().lowercase(Locale.ROOT) }
        val checks = mutableListOf<ColumnTotalCheck>()

        for (cIdx in frame.columns.indices) {
            val colName = frame.columns[cIdx]
            var numericCount = 0
            var nonEmptyCount = 0
            var sumA = BigDecimal.ZERO

            // Method A: exact BigDecimal forward accumulation
            for (rIdx in frame.rows.indices) {
                val raw = frame.rows[rIdx].getOrNull(cIdx)?.trim().orEmpty()
                if (raw.isEmpty()) continue
                nonEmptyCount++
                val num = ValueParsers.parseNumber(raw) ?: continue
                if (!num.isFinite()) continue
                numericCount++
                sumA = sumA.add(BigDecimal.valueOf(num))
            }

            if (numericCount == 0 || numericCount.toDouble() / max(1, nonEmptyCount) < 0.6) continue

            // Method B: compensated Kahan Double summation in reverse row order
            var sumB = 0.0
            var compensation = 0.0
            for (rIdx in frame.rows.lastIndex downTo 0) {
                val raw = frame.rows[rIdx].getOrNull(cIdx)?.trim().orEmpty()
                if (raw.isEmpty()) continue
                val num = ValueParsers.parseNumber(raw) ?: continue
                if (!num.isFinite()) continue
                val y = num - compensation
                val t = sumB + y
                compensation = (t - sumB) - y
                sumB = t
            }

            val sumADouble = sumA.toDouble()
            val tolAB = max(0.01, abs(sumADouble) * 1e-6)
            val diffAB = abs(sumADouble - sumB)

            val reported = statsByCol[colName.trim().lowercase(Locale.ROOT)]?.sum
            val diffStats = if (reported != null && reported.isFinite()) abs(sumADouble - reported) else 0.0
            val maxDiff = max(diffAB, diffStats)
            val passed = diffAB <= tolAB && (reported == null || diffStats <= max(0.05, abs(sumADouble) * 1e-4))

            checks.add(
                ColumnTotalCheck(
                    column = colName,
                    methodABigDecimal = sumA.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros(),
                    methodBKahan = sumB,
                    statsReportedSum = reported,
                    maxDifference = maxDiff,
                    passed = passed
                )
            )
        }
        return checks
    }

    internal fun parseAccountedRemovedRows(changes: List<DataChange>): Int {
        var total = 0
        for (chg in changes) {
            if (chg.reverted) continue
            val text = chg.descriptionEn.ifBlank { chg.description }
            val lower = text.lowercase(Locale.ROOT)
            val typeLower = chg.type.lowercase(Locale.ROOT)
            val isRowRemoval = typeLower.contains("duplicate") ||
                typeLower.contains("dedup") ||
                typeLower.contains("drop_row") ||
                typeLower.contains("remove_row") ||
                typeLower.contains("empty_row") ||
                lower.contains("row removed") ||
                lower.contains("rows removed") ||
                lower.contains("row(s) removed") ||
                (lower.contains("removed") && lower.contains("row")) ||
                (lower.contains("dropped") && lower.contains("row")) ||
                (lower.contains("deleted") && lower.contains("row"))
            if (!isRowRemoval) continue

            var matchedAny = false
            for (regex in dropCountPatterns) {
                val m = regex.find(text)
                if (m != null) {
                    val n = m.groupValues[1].toIntOrNull()
                    if (n != null && n > 0) {
                        total += n
                        matchedAny = true
                        break
                    }
                }
            }
            if (!matchedAny) {
                val firstNum = Regex("""\b(\d{1,7})\b""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                if (firstNum != null && firstNum > 0 &&
                    (typeLower.contains("duplicate") || typeLower.contains("drop") || typeLower.contains("remove") || typeLower == "ai_step_autofix")
                ) {
                    total += firstNum
                }
            }
        }
        return total
    }

    internal fun verifySummaryNumbers(
        narrative: String,
        allowedValues: Set<Double>
    ): List<String> {
        if (narrative.isBlank()) return emptyList()
        val scrubbed = trailingDateOrOrderRegex.replace(narrative, " ")
        val unmatched = mutableListOf<String>()

        for (match in summaryNumberRegex.findAll(scrubbed)) {
            val rawNum = match.groupValues[1]
            val suffix = match.groupValues[2].trim().uppercase(Locale.ROOT)
            val isPercent = match.groupValues[3].isNotBlank()
            val cleaned = rawNum.replace(",", "")
            val parsed = cleaned.toDoubleOrNull() ?: continue
            val absVal = abs(parsed)

            // Ignore trivial single-digit prose counters / list markers (e.g., "1.", "2 steps", "3 regions")
            if (suffix.isEmpty() && !isPercent && !rawNum.contains(".") && absVal < 10.0) continue
            // Ignore plausible calendar years
            if (suffix.isEmpty() && !isPercent && !rawNum.contains(".") && absVal in 1900.0..2100.0) continue

            val multiplier = when (suffix) {
                "K" -> 1_000.0
                "M" -> 1_000_000.0
                "B" -> 1_000_000_000.0
                else -> 1.0
            }
            val scaled = parsed * multiplier
            val tol = when {
                suffix.isNotEmpty() -> max(0.05 * multiplier, abs(scaled) * 0.02)
                isPercent -> max(0.25, absVal * 0.02)
                rawNum.contains(".") -> max(0.25, abs(scaled) * 0.015)
                else -> max(1.0, abs(scaled) * 0.01)
            }

            val matchesDirect = allowedValues.any { candidate -> abs(candidate - scaled) <= tol }
            val matchesAbs = allowedValues.any { candidate -> abs(abs(candidate) - abs(scaled)) <= tol }
            val matchesPercentRatio = isPercent && allowedValues.any { candidate ->
                candidate in -1.0..1.0 && abs((candidate * 100.0) - parsed) <= max(0.25, absVal * 0.02)
            }
            if (!matchesDirect && !matchesAbs && !matchesPercentRatio) {
                unmatched.add(match.value.trim())
            }
        }
        return unmatched.distinct()
    }

    private fun collectVerifiedNumbers(
        output: PipelineOutput,
        project: StudioProject?,
        sourceRows: Int,
        resultRows: Int,
        removedRows: Int,
        activeChangesCount: Int,
        columnChecks: List<ColumnTotalCheck>
    ): Set<Double> {
        val values = mutableSetOf<Double>()
        fun add(v: Double?) {
            if (v != null && v.isFinite()) values.add(v)
        }

        add(sourceRows.toDouble())
        add(resultRows.toDouble())
        add(removedRows.toDouble())
        add(output.afterFrame.colCount.toDouble())
        add(output.beforeFrame.colCount.toDouble())
        add(activeChangesCount.toDouble())
        add(output.changes.size.toDouble())
        add(output.warnings.size.toDouble())
        add(project?.qualityScore?.toDouble())
        add(output.finalQaReport?.overallScore?.toDouble())
        add(output.stats.size.toDouble())
        add(output.charts.size.toDouble())

        columnChecks.forEach { c ->
            add(c.methodABigDecimal.toDouble())
            add(c.methodBKahan)
        }

        output.stats.forEach { s ->
            add(s.count.toDouble())
            add(s.sum)
            add(s.mean)
            add(s.median)
            add(s.min)
            add(s.max)
            add(s.stdDev)
            add(s.growthPercent)
            s.periodChanges.forEach(::add)
        }

        output.analysis?.let { a ->
            a.totals.values.forEach(::add)
            a.topItemsByCategory.values.flatten().forEach {
                add(it.value)
                add(it.sharePercent)
            }
        }

        output.dashboard?.kpis?.forEach { kpi ->
            val clean = kpi.value.trim()
            summaryNumberRegex.findAll(clean).forEach { m ->
                val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return@forEach
                val mult = when (m.groupValues[2].trim().uppercase(Locale.ROOT)) {
                    "K" -> 1_000.0
                    "M" -> 1_000_000.0
                    "B" -> 1_000_000_000.0
                    else -> 1.0
                }
                add(n * mult)
            }
        }

        output.prediction?.let { p ->
            add(p.rSquared)
            add(p.rSquared * 100.0)
            p.forecasts.forEach { (_, v) -> add(v) }
            p.series.forEach { pt ->
                add(pt.actual)
                add(pt.predicted)
                add(pt.movingAvg3)
                add(pt.movingAvg6)
            }
        }

        output.charts.forEach { c ->
            c.points.forEach { pt ->
                add(pt.x)
                add(pt.y)
            }
        }

        // Also allow derived row/missing percentage ratios
        if (sourceRows > 0) {
            add((resultRows.toDouble() / sourceRows.toDouble()) * 100.0)
            add((removedRows.toDouble() / sourceRows.toDouble()) * 100.0)
        }
        return values
    }

    private fun verifyExportedFiles(
        files: List<ExportedFileInfo>,
        output: PipelineOutput,
        config: ExportConfig?
    ): List<AccuracyCheckItem> {
        val checks = mutableListOf<AccuracyCheckItem>()
        val missingOrEmpty = files.filter { info ->
            val f = File(info.filePath)
            !f.exists() || f.length() <= 0L
        }
        checks.add(
            AccuracyCheckItem(
                id = "export_file_integrity",
                title = "Export File Integrity",
                passed = missingOrEmpty.isEmpty(),
                detail = if (missingOrEmpty.isEmpty()) {
                    "All ${files.size} exported file(s) exist and are non-empty."
                } else {
                    "Missing or empty file(s): ${missingOrEmpty.joinToString(", ") { it.fileName }}"
                }
            )
        )

        // Verify CSV data row count matches cleaned result frame (in combined mode or complete CSV pairs)
        val shouldCheckCsvRows = config == null || config.mode == ExportMode.COMBINED_SINGLE
        if (shouldCheckCsvRows) {
            val csvDataFiles = files.filter {
                it.format == OutputFormat.CSV &&
                    (!it.stepLabel.contains("Chart", ignoreCase = true)) &&
                    (!it.fileName.contains("Analysis_Summary", ignoreCase = true))
            }
            for (csvInfo in csvDataFiles) {
                val f = File(csvInfo.filePath)
                if (!f.exists()) continue
                val dataRows = countCsvDataRows(f)
                val expected = output.afterFrame.rowCount
                val matched = dataRows == expected
                checks.add(
                    AccuracyCheckItem(
                        id = "csv_row_match_${csvInfo.fileName}",
                        title = "CSV Row Match (${csvInfo.fileName})",
                        passed = matched,
                        detail = if (matched) {
                            "Matched exactly: $dataRows data rows in CSV = $expected result rows."
                        } else {
                            "Mismatch: CSV has $dataRows data rows vs $expected result rows."
                        }
                    )
                )
            }
        }
        return checks
    }

    internal fun countCsvDataRows(file: File): Int {
        var inQuotes = false
        var lineCount = 0
        var hasContentOnLine = false
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            val buf = CharArray(8192)
            while (true) {
                val n = reader.read(buf)
                if (n <= 0) break
                for (i in 0 until n) {
                    val ch = buf[i]
                    when {
                        ch == '"' -> {
                            inQuotes = !inQuotes
                            hasContentOnLine = true
                        }
                        ch == '\n' && !inQuotes -> {
                            if (hasContentOnLine) lineCount++
                            hasContentOnLine = false
                        }
                        ch == '\r' && !inQuotes -> {
                            // Ignore CR; LF will finish the row
                        }
                        !ch.isWhitespace() -> hasContentOnLine = true
                    }
                }
            }
        }
        if (hasContentOnLine) lineCount++
        // Subtract header row
        return max(0, lineCount - 1)
    }

    private fun formatDiff(diff: Double): String =
        if (diff == 0.0) "0" else String.format(Locale.ROOT, "%.4f", diff)
}
