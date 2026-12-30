package com.example.feature.analysis

import com.example.core.StudioMath
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

data class StatMetricRow(
    val label: String,
    val value: String,
    val formula: String,
    val rowsUsed: String
)

data class PivotTableResult(
    val rowColumn: String,
    val colColumn: String,
    val valueColumn: String,
    val rowKeys: List<String>,
    val colKeys: List<String>,
    val cells: Map<Pair<String, String>, Double>,
    val rowTotals: Map<String, Double>,
    val colTotals: Map<String, Double>,
    val grandTotal: Double,
    val rowsUsed: Int,
    val skippedCount: Int
)

data class CorrelationResult(
    val colX: String,
    val colY: String,
    val r: Double,
    val strength: String,
    val pairedRows: Int,
    val excludedRows: Int,
    val formula: String
)

data class TrendForecastResult(
    val dateColumn: String,
    val valueColumn: String,
    val periodPoints: List<Pair<String, Double>>,
    val forecastPoints: List<Pair<String, Double>>,
    val slope: Double,
    val intercept: Double,
    val rSquared: Double,
    val excludedIncompletePeriod: String? = null,
    val warning: String? = null,
    val formula: String
)

data class AnalysisReport(
    val valueColumn: String,
    val categoryColumn: String?,
    val pivotColumn: String?,
    val dateColumn: String?,
    val secondMetricColumn: String?,
    val totalRows: Int,
    val validNumericRows: Int,
    val blankRows: Int,
    val excludedTextRows: Int,
    val isNonSummable: Boolean,
    val statsRows: List<StatMetricRow>,
    val groupByTotals: LinkedHashMap<String, Double>,
    val groupByCounts: Map<String, Int>,
    val pivot: PivotTableResult?,
    val correlation: CorrelationResult?,
    val trendForecast: TrendForecastResult?,
    val warnings: List<String>,
    val explanations: List<String>
)

/**
 * Pure deterministic calculation engine for Module 4: Analysis.
 * Every number is calculated in Kotlin with exact formula & rows-used disclosure.
 * Zero AI guessing; warns clearly when data is too small or incomplete.
 */
object AnalysisEngine {

    fun runAnalysis(
        frame: DataFrame,
        valueCol: String,
        categoryCol: String? = null,
        pivotCol: String? = null,
        dateCol: String? = null,
        secondMetricCol: String? = null,
        forecastPeriods: Int = 3
    ): AnalysisReport {
        val vIdx = frame.columns.indexOf(valueCol)
        val warnings = mutableListOf<String>()
        if (frame.rows.isEmpty() || vIdx < 0) {
            return AnalysisReport(
                valueColumn = valueCol,
                categoryColumn = categoryCol,
                pivotColumn = pivotCol,
                dateColumn = dateCol,
                secondMetricColumn = secondMetricCol,
                totalRows = frame.rowCount,
                validNumericRows = 0,
                blankRows = 0,
                excludedTextRows = 0,
                isNonSummable = false,
                statsRows = emptyList(),
                groupByTotals = linkedMapOf(),
                groupByCounts = emptyMap(),
                pivot = null,
                correlation = null,
                trendForecast = null,
                warnings = listOf("No valid numeric values found for '$valueCol'."),
                explanations = listOf("Import or enter numeric data to run statistical analysis.")
            )
        }

        val nums = ArrayList<Double>()
        var blanks = 0
        var excludedText = 0
        for (row in frame.rows) {
            val raw = row.getOrNull(vIdx)?.trim().orEmpty()
            if (raw.isEmpty()) {
                blanks++
            } else {
                val n = StudioMath.parseNumeric(raw)
                if (n != null && n.isFinite()) nums.add(n) else excludedText++
            }
        }

        val types = ValueParsers.inferColumnTypes(frame)
        val isNonSummable = ValueParsers.isNonSummableColumn(valueCol, types[valueCol] ?: com.example.model.ColumnType.NUMBER)
        if (isNonSummable) {
            warnings.add("'$valueCol' looks like a rate, unit price, age, or ID — prefer Mean/Median instead of Sum.")
        }
        if (nums.size < 5) {
            warnings.add("Small sample size (n=${nums.size}). Averages, std dev, and correlations may be unstable.")
        }
        if (blanks > 0) {
            warnings.add("$blanks blank cell(s) in '$valueCol' were excluded from calculations (never treated as 0).")
        }
        if (excludedText > 0) {
            warnings.add("$excludedText non-numeric cell(s) in '$valueCol' were excluded from numeric stats.")
        }

        val n = nums.size
        val sum = nums.sum()
        val mean = if (n > 0) sum / n else 0.0
        val med = StudioMath.median(nums)
        val min = nums.minOrNull() ?: 0.0
        val max = nums.maxOrNull() ?: 0.0
        val stdPop = if (n > 0) sqrt(nums.sumOf { (it - mean).pow(2) } / n) else 0.0
        val stdSample = if (n >= 2) sqrt(nums.sumOf { (it - mean).pow(2) } / (n - 1)) else 0.0

        val usedDesc = "$n valid of ${frame.rowCount} rows ($blanks blank, $excludedText non-numeric excluded)"
        val statsRows = buildList {
            add(StatMetricRow("Count (valid)", n.toString(), "COUNT(numeric cells)", usedDesc))
            add(StatMetricRow("Blanks excluded", blanks.toString(), "COUNTBLANK($valueCol)", "All ${frame.rowCount} rows"))
            if (!isNonSummable) {
                add(StatMetricRow("Sum", StudioMath.formatCleanNumber(sum), "Σ xᵢ", usedDesc))
            }
            add(StatMetricRow("Mean (Average)", StudioMath.formatCleanNumber(mean), "Σ xᵢ / n", usedDesc))
            add(StatMetricRow("Median", StudioMath.formatCleanNumber(med), "Middle value of sorted x", usedDesc))
            add(StatMetricRow("Min", StudioMath.formatCleanNumber(min), "MIN(x)", usedDesc))
            add(StatMetricRow("Max", StudioMath.formatCleanNumber(max), "MAX(x)", usedDesc))
            add(StatMetricRow("Std Dev (sample)", StudioMath.formatCleanNumber(stdSample), "√[Σ(xᵢ - μ)² / (n - 1)]", if (n >= 2) usedDesc else "Needs n >= 2"))
            add(StatMetricRow("Std Dev (pop)", StudioMath.formatCleanNumber(stdPop), "√[Σ(xᵢ - μ)² / n]", usedDesc))
        }

        // Group-By
        val groupTotals = linkedMapOf<String, Double>()
        val groupCounts = mutableMapOf<String, Int>()
        if (!categoryCol.isNullOrBlank() && categoryCol in frame.columns) {
            val cIdx = frame.columns.indexOf(categoryCol)
            for (row in frame.rows) {
                val rawV = row.getOrNull(vIdx)?.trim().orEmpty()
                val v = StudioMath.parseNumeric(rawV) ?: continue
                val key = row.getOrNull(cIdx)?.trim().orEmpty().ifEmpty { "(Blank)" }
                groupTotals[key] = (groupTotals[key] ?: 0.0) + v
                groupCounts[key] = (groupCounts[key] ?: 0) + 1
            }
        }
        val sortedGroupTotals = LinkedHashMap(
            groupTotals.entries.sortedByDescending { it.value }.associate { it.key to it.value }
        )

        // Pivot Table
        val pivot = if (!categoryCol.isNullOrBlank() && !pivotCol.isNullOrBlank() &&
            categoryCol in frame.columns && pivotCol in frame.columns && categoryCol != pivotCol
        ) {
            buildPivot(frame, categoryCol, pivotCol, valueCol)
        } else null

        // Pearson Correlation
        val correlation = if (!secondMetricCol.isNullOrBlank() && secondMetricCol in frame.columns && secondMetricCol != valueCol) {
            computeCorrelation(frame, valueCol, secondMetricCol)
        } else null
        if (correlation != null && correlation.pairedRows < 6) {
            warnings.add("Correlation uses only ${correlation.pairedRows} paired rows — interpret cautiously.")
        }

        // Trend & Linear Forecast
        val trendForecast = if (!dateCol.isNullOrBlank() && dateCol in frame.columns) {
            computeTrendAndForecast(frame, dateCol, valueCol, forecastPeriods.coerceIn(1, 6), isNonSummable)
        } else null
        trendForecast?.warning?.let { warnings.add(it) }

        // Deterministic plain-language explanations (ZERO AI guessing)
        val explanations = buildList {
            if (!isNonSummable) {
                add("Across $n valid rows in '$valueCol', the total is ${StudioMath.formatCleanNumber(sum)}, average is ${StudioMath.formatCleanNumber(mean)}, and median is ${StudioMath.formatCleanNumber(med)}.")
            } else {
                add("Across $n valid rows in '$valueCol', the average is ${StudioMath.formatCleanNumber(mean)} and median is ${StudioMath.formatCleanNumber(med)} (not summed because it is a non-summable metric).")
            }
            if (blanks > 0 || excludedText > 0) {
                add("Treatment: $blanks blank cell(s) and $excludedText non-numeric cell(s) were excluded from math — no values were invented.")
            } else {
                add("Treatment: all ${frame.rowCount} rows had valid numeric values.")
            }
            sortedGroupTotals.entries.firstOrNull()?.let { top ->
                add("Highest '$categoryCol': ${top.key} (${StudioMath.formatCleanNumber(top.value)}, n=${groupCounts[top.key] ?: 0}).")
            }
            correlation?.let { c ->
                add("Correlation between '${c.colX}' and '${c.colY}': r = ${fmt2(c.r)} (${c.strength}, n=${c.pairedRows} paired rows).")
            }
            trendForecast?.let { tf ->
                if (tf.forecastPoints.isNotEmpty()) {
                    val next = tf.forecastPoints.first()
                    add("Trend over ${tf.periodPoints.size} completed periods (R² = ${fmt2(tf.rSquared)}): next period '${next.first}' linear projection = ${StudioMath.formatCleanNumber(next.second)}.")
                }
            }
        }

        return AnalysisReport(
            valueColumn = valueCol,
            categoryColumn = categoryCol,
            pivotColumn = pivotCol,
            dateColumn = dateCol,
            secondMetricColumn = secondMetricCol,
            totalRows = frame.rowCount,
            validNumericRows = n,
            blankRows = blanks,
            excludedTextRows = excludedText,
            isNonSummable = isNonSummable,
            statsRows = statsRows,
            groupByTotals = sortedGroupTotals,
            groupByCounts = groupCounts,
            pivot = pivot,
            correlation = correlation,
            trendForecast = trendForecast,
            warnings = warnings,
            explanations = explanations
        )
    }

    private fun buildPivot(
        frame: DataFrame,
        rowCol: String,
        colCol: String,
        valCol: String
    ): PivotTableResult {
        val rIdx = frame.columns.indexOf(rowCol)
        val cIdx = frame.columns.indexOf(colCol)
        val vIdx = frame.columns.indexOf(valCol)
        val cells = mutableMapOf<Pair<String, String>, Double>()
        val rowKeysSet = linkedSetOf<String>()
        val colKeysSet = linkedSetOf<String>()
        val rowTotals = linkedMapOf<String, Double>()
        val colTotals = linkedMapOf<String, Double>()
        var used = 0
        var skipped = 0
        var grand = 0.0

        for (row in frame.rows) {
            val v = StudioMath.parseNumeric(row.getOrNull(vIdx).orEmpty())
            if (v == null || !v.isFinite()) {
                skipped++
                continue
            }
            val rk = row.getOrNull(rIdx)?.trim().orEmpty().ifEmpty { "(Blank)" }
            val ck = row.getOrNull(cIdx)?.trim().orEmpty().ifEmpty { "(Blank)" }
            rowKeysSet.add(rk)
            colKeysSet.add(ck)
            cells[rk to ck] = (cells[rk to ck] ?: 0.0) + v
            rowTotals[rk] = (rowTotals[rk] ?: 0.0) + v
            colTotals[ck] = (colTotals[ck] ?: 0.0) + v
            grand += v
            used++
        }

        return PivotTableResult(
            rowColumn = rowCol,
            colColumn = colCol,
            valueColumn = valCol,
            rowKeys = rowKeysSet.toList().take(20),
            colKeys = colKeysSet.toList().sorted().take(12),
            cells = cells,
            rowTotals = rowTotals,
            colTotals = colTotals,
            grandTotal = grand,
            rowsUsed = used,
            skippedCount = skipped
        )
    }

    fun computeCorrelation(frame: DataFrame, colX: String, colY: String): CorrelationResult? {
        val xIdx = frame.columns.indexOf(colX)
        val yIdx = frame.columns.indexOf(colY)
        if (xIdx < 0 || yIdx < 0) return null
        val pairs = ArrayList<Pair<Double, Double>>()
        var excluded = 0
        for (row in frame.rows) {
            val x = StudioMath.parseNumeric(row.getOrNull(xIdx).orEmpty())
            val y = StudioMath.parseNumeric(row.getOrNull(yIdx).orEmpty())
            if (x != null && y != null && x.isFinite() && y.isFinite()) {
                pairs.add(x to y)
            } else {
                excluded++
            }
        }
        if (pairs.size < 3) return null
        val meanX = pairs.map { it.first }.average()
        val meanY = pairs.map { it.second }.average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for ((x, y) in pairs) {
            val dx = x - meanX
            val dy = y - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val denom = sqrt(denX * denY)
        if (denom <= 1e-12) return null
        val r = (num / denom).coerceIn(-1.0, 1.0)
        val absR = abs(r)
        val strength = when {
            absR >= 0.75 -> "Strong"
            absR >= 0.45 -> "Moderate"
            absR >= 0.2 -> "Weak"
            else -> "Very weak / none"
        }
        return CorrelationResult(
            colX = colX,
            colY = colY,
            r = r,
            strength = strength,
            pairedRows = pairs.size,
            excludedRows = excluded,
            formula = "r = Σ(x-x̄)(y-ȳ) / √[Σ(x-x̄)²·Σ(y-ȳ)²]"
        )
    }

    fun computeTrendAndForecast(
        frame: DataFrame,
        dateCol: String,
        valueCol: String,
        forecastPeriods: Int,
        aggregateMean: Boolean
    ): TrendForecastResult {
        val dIdx = frame.columns.indexOf(dateCol)
        val vIdx = frame.columns.indexOf(valueCol)
        val monthlySums = sortedMapOf<String, Double>()
        val monthlyCounts = sortedMapOf<String, Int>()
        for (row in frame.rows) {
            val iso = StudioMath.parseDateIso(row.getOrNull(dIdx).orEmpty()) ?: continue
            val v = StudioMath.parseNumeric(row.getOrNull(vIdx).orEmpty()) ?: continue
            val ym = iso.take(7)
            monthlySums[ym] = (monthlySums[ym] ?: 0.0) + v
            monthlyCounts[ym] = (monthlyCounts[ym] ?: 0) + 1
        }

        // Check incomplete trailing period if >= 7 months
        var excludedPeriod: String? = null
        val keys = monthlySums.keys.toList()
        if (keys.size >= 7) {
            val prior = keys.dropLast(1).map { monthlyCounts[it] ?: 0 }.sorted()
            val medPrior = prior[prior.size / 2]
            val lastKey = keys.last()
            val lastCnt = monthlyCounts[lastKey] ?: 0
            if (medPrior >= 2 && lastCnt <= medPrior * 0.5) {
                monthlySums.remove(lastKey)
                monthlyCounts.remove(lastKey)
                excludedPeriod = lastKey
            }
        }

        val points = monthlySums.entries.map { (ym, s) ->
            ym to (if (aggregateMean) s / (monthlyCounts[ym] ?: 1) else s)
        }

        if (points.size < 3) {
            return TrendForecastResult(
                dateColumn = dateCol,
                valueColumn = valueCol,
                periodPoints = points,
                forecastPoints = emptyList(),
                slope = 0.0,
                intercept = 0.0,
                rSquared = 0.0,
                excludedIncompletePeriod = excludedPeriod,
                warning = "Need at least 3 dated periods to calculate trend and forecast (found ${points.size}).",
                formula = "y = m·t + b (Ordinary Least Squares)"
            )
        }

        val xs = points.indices.map { it.toDouble() }
        val ys = points.map { it.second }
        val meanX = xs.average()
        val meanY = ys.average()
        var sxx = 0.0
        var sxy = 0.0
        for (i in points.indices) {
            val dx = xs[i] - meanX
            sxx += dx * dx
            sxy += dx * (ys[i] - meanY)
        }
        val slope = if (abs(sxx) > 1e-12) sxy / sxx else 0.0
        val intercept = meanY - slope * meanX
        val ssTot = ys.sumOf { (it - meanY).pow(2) }
        val ssRes = ys.indices.sumOf { i -> (ys[i] - (slope * xs[i] + intercept)).pow(2) }
        val r2 = if (ssTot > 1e-12) 1.0 - (ssRes / ssTot) else 0.0

        val warning = when {
            points.size < 6 -> "Only ${points.size} completed periods — forecast is indicative only (recommended: 6+ periods)."
            r2 < 0.35 -> "Low linear fit (R² = ${fmt2(r2)}) — treat forecast with caution."
            excludedPeriod != null -> "Excluded incomplete trailing period '$excludedPeriod' from trend & forecast."
            else -> null
        }

        val forecasts = (1..forecastPeriods).map { k ->
            val xFut = points.size - 1 + k
            "Forecast +$k" to (slope * xFut + intercept)
        }

        return TrendForecastResult(
            dateColumn = dateCol,
            valueColumn = valueCol,
            periodPoints = points,
            forecastPoints = forecasts,
            slope = slope,
            intercept = intercept,
            rSquared = r2,
            excludedIncompletePeriod = excludedPeriod,
            warning = warning,
            formula = "y = ${fmt2(slope)}·t + ${fmt2(intercept)} (R² = ${fmt2(r2)})"
        )
    }

    private fun fmt2(v: Double): String = String.format(Locale.ROOT, "%.2f", v)
}
