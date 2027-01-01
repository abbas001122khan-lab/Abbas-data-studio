package com.example.workers

import com.example.model.AnalysisSummary
import com.example.model.ChartPoint
import com.example.model.ChartSpec
import com.example.model.ChartType
import com.example.model.ColumnStats
import com.example.model.ColumnType
import com.example.model.ConfidenceLevel
import com.example.model.DashboardData
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.ForecastPoint
import com.example.model.ForecastResult
import com.example.model.KpiCard
import com.example.model.RankedItem
import com.example.model.WarningSeverity
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.model.WorkerResult
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 4. ANALYSIS WORKER — Totals, top 10 per category, best/worst performer, trend direction.
 */
object AnalysisWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Analysis: started")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()
        val types = input.columnTypes.ifEmpty { ValueParsers.inferColumnTypes(input) }

        val numericCols = input.columns.filter {
            (types[it] == ColumnType.CURRENCY || types[it] == ColumnType.NUMBER) &&
                !ValueParsers.isIdentifierColumn(it)
        }
        val summableCols = numericCols.filter { !ValueParsers.isNonSummableColumn(it, types[it] ?: ColumnType.NUMBER) }
        val categoryCols = input.columns.filter {
            types[it] == ColumnType.TEXT && !ValueParsers.isIdentifierColumn(it)
        }
        val dateCols = input.columns.filter { types[it] == ColumnType.DATE }
        val domain = ValueParsers.detectDomain(input.columns)

        val totals = mutableMapOf<String, Double>()
        for (col in summableCols) {
            val cIdx = input.columns.indexOf(col)
            totals[col] = input.rows.sumOf { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) ?: 0.0 }
        }

        // Prefer summable currency column, then any summable numeric column, then fallback numeric
        val primaryNum = summableCols.firstOrNull { types[it] == ColumnType.CURRENCY }
            ?: summableCols.firstOrNull()
            ?: numericCols.firstOrNull()
        val primaryIsNonSummable = primaryNum != null && primaryNum !in summableCols
        val primaryCat = categoryCols.firstOrNull { col ->
            val idx = input.columns.indexOf(col)
            val distinct = input.rows.map { it.getOrNull(idx).orEmpty() }.toSet().size
            distinct in 2..80
        } ?: categoryCols.firstOrNull()
        val primaryDate = dateCols.firstOrNull()

        val topByCat = mutableMapOf<String, List<RankedItem>>()
        var bestPerformer = "—"
        var worstPerformer = "—"

        if (primaryNum != null) {
            val numIdx = input.columns.indexOf(primaryNum)
            for (cat in categoryCols.take(3)) {
                val catIdx = input.columns.indexOf(cat)
                val groupedSums = mutableMapOf<String, Double>()
                val groupedCounts = mutableMapOf<String, Int>()
                for (row in input.rows) {
                    val v = ValueParsers.parseNumber(row.getOrNull(numIdx).orEmpty()) ?: continue
                    val label = row.getOrNull(catIdx)?.trim().orEmpty().ifEmpty { "Unknown" }
                    groupedSums[label] = (groupedSums[label] ?: 0.0) + v
                    groupedCounts[label] = (groupedCounts[label] ?: 0) + 1
                }
                val grouped = if (primaryIsNonSummable) {
                    groupedSums.mapValues { (k, s) -> s / (groupedCounts[k] ?: 1) }
                } else {
                    groupedSums
                }
                val totalSum = grouped.values.sum().takeIf { abs(it) > 1e-9 } ?: 1.0
                val sorted = grouped.entries.sortedByDescending { it.value }
                topByCat[cat] = sorted.take(10).map { (lbl, value) ->
                    RankedItem(lbl, value, if (primaryIsNonSummable) 0.0 else (value / totalSum) * 100.0)
                }
                if (cat == primaryCat && sorted.isNotEmpty()) {
                    bestPerformer = "${sorted.first().key} (${ValueParsers.formatCompact(sorted.first().value)})"
                    worstPerformer = "${sorted.last().key} (${ValueParsers.formatCompact(sorted.last().value)})"
                }
            }
        }

        // Trend direction
        val trend = if (primaryNum != null && primaryDate != null && input.rows.size >= 4) {
            val dIdx = input.columns.indexOf(primaryDate)
            val nIdx = input.columns.indexOf(primaryNum)
            val ordered = input.rows.mapNotNull { row ->
                val iso = ValueParsers.parseDateToIso(row.getOrNull(dIdx).orEmpty()) ?: return@mapNotNull null
                val num = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty()) ?: return@mapNotNull null
                iso to num
            }.sortedBy { it.first }
            if (ordered.size >= 4) {
                val mid = ordered.size / 2
                val firstHalf = ordered.take(mid).map { it.second }.average()
                val secondHalf = ordered.drop(mid).map { it.second }.average()
                when {
                    abs(firstHalf) < 1e-9 -> if (secondHalf > 0) "Upward" else if (secondHalf < 0) "Downward" else "Stable"
                    secondHalf > firstHalf + abs(firstHalf) * 0.04 -> "Upward"
                    secondHalf < firstHalf - abs(firstHalf) * 0.04 -> "Downward"
                    else -> "Stable"
                }
            } else "Insufficient dates"
        } else "Flat / Unordered"

        val insights = mutableListOf<String>()
        if (primaryNum != null) {
            val niceName = ValueParsers.toTitleCase(primaryNum.replace('_', ' '))
            if (primaryIsNonSummable) {
                val nIdx = input.columns.indexOf(primaryNum)
                val vals = input.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(nIdx).orEmpty()) }
                val avgVal = if (vals.isNotEmpty()) vals.average() else 0.0
                insights.add("Average $niceName: ${ValueParsers.formatExact(avgVal)} (not summed)")
                changes.add(
                    DataChange(
                        worker = WorkerName.ANALYSIS,
                        type = "analysis_average",
                        description = if (isUrdu) "اوسط $primaryNum: ${ValueParsers.formatCompact(avgVal)} (جمع نہیں کیا گیا)" else "Calculated average $primaryNum: ${ValueParsers.formatCompact(avgVal)} (non-summable)",
                        descriptionEn = "Calculated average $primaryNum: ${ValueParsers.formatExact(avgVal)} (not summed)"
                    )
                )
            } else {
                val totalVal = totals[primaryNum] ?: 0.0
                insights.add("Total $niceName: ${ValueParsers.formatExact(totalVal)}")
                changes.add(
                    DataChange(
                        worker = WorkerName.ANALYSIS,
                        type = "analysis_total",
                        description = if (isUrdu) "کل ${primaryNum}: ${ValueParsers.formatCompact(totalVal)}" else "Calculated total $primaryNum: ${ValueParsers.formatCompact(totalVal)}",
                        descriptionEn = "Calculated total $primaryNum: ${ValueParsers.formatExact(totalVal)}"
                    )
                )
            }
        }
        if (bestPerformer != "—" && primaryCat != null) {
            insights.add("Top $primaryCat: $bestPerformer")
            changes.add(
                DataChange(
                    worker = WorkerName.ANALYSIS,
                    type = "analysis_top",
                    description = if (isUrdu) "سرفہرست $primaryCat: $bestPerformer" else "Identified top $primaryCat: $bestPerformer",
                    descriptionEn = "Top $primaryCat: $bestPerformer"
                )
            )
        }
        insights.add("Trend direction: $trend")

        val summary = AnalysisSummary(
            domain = domain,
            totals = totals,
            topItemsByCategory = topByCat,
            bestPerformer = bestPerformer,
            worstPerformer = worstPerformer,
            trendDirection = trend,
            primaryNumericColumn = primaryNum,
            primaryCategoryColumn = primaryCat,
            primaryDateColumn = primaryDate,
            insights = insights
        )
        logs.add("Analysis: completed (domain=$domain, trend=$trend)")
        return WorkerResult(input.deepCopy(), changes, logs, warnings, analysis = summary)
    }
}

/**
 * 5. STATISTICS WORKER — mean, median, min, max, std dev, sum, count, growth %, period changes.
 */
object StatisticsWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Statistics: started")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()
        val types = input.columnTypes.ifEmpty { ValueParsers.inferColumnTypes(input) }

        val dateCol = input.columns.firstOrNull { types[it] == ColumnType.DATE }
        val dateIdx = dateCol?.let { input.columns.indexOf(it) } ?: -1

        val statsList = mutableListOf<ColumnStats>()
        for (col in input.columns) {
            val t = types[col]
            if (t != ColumnType.NUMBER && t != ColumnType.CURRENCY) continue
            if (ValueParsers.isIdentifierColumn(col)) continue
            val cIdx = input.columns.indexOf(col)
            val nums = input.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) }
            if (nums.isEmpty()) continue
            val isNonSummable = ValueParsers.isNonSummableColumn(col, t)
            val sorted = nums.sorted()
            val n = nums.size
            val sum = nums.sum()
            val mean = sum / n
            val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
            val variance = if (n > 1) nums.sumOf { (it - mean).pow(2) } / (n - 1) else 0.0
            val stdDev = sqrt(variance)

            // Growth % first vs last complete period (grouped by YYYY-MM if dates present; average for non-summables)
            var growth: Double? = null
            val periodChanges = mutableListOf<Double>()
            if (dateIdx >= 0) {
                val monthlySums = linkedMapOf<String, Double>()
                val monthlyCounts = linkedMapOf<String, Int>()
                input.rows.mapNotNull { row ->
                    val iso = ValueParsers.parseDateToIso(row.getOrNull(dateIdx).orEmpty()) ?: return@mapNotNull null
                    val v = ValueParsers.parseNumber(row.getOrNull(cIdx).orEmpty()) ?: return@mapNotNull null
                    iso.take(7) to v
                }.sortedBy { it.first }.forEach { (ym, v) ->
                    monthlySums[ym] = (monthlySums[ym] ?: 0.0) + v
                    monthlyCounts[ym] = (monthlyCounts[ym] ?: 0) + 1
                }
                val keys = monthlySums.keys.toMutableList()
                if (keys.size >= 3) {
                    val prevCounts = keys.dropLast(1).map { monthlyCounts[it] ?: 0 }.sorted()
                    val medianCnt = prevCounts[prevCounts.size / 2]
                    val lastCnt = monthlyCounts[keys.last()] ?: 0
                    if (medianCnt >= 2 && lastCnt < (medianCnt * 0.5)) {
                        keys.removeAt(keys.lastIndex)
                    }
                }
                val vals = keys.map { ym ->
                    val s = monthlySums[ym] ?: 0.0
                    if (isNonSummable) s / (monthlyCounts[ym] ?: 1) else s
                }
                if (vals.size >= 2) {
                    val first = vals.first()
                    val last = vals.last()
                    if (abs(first) > 1e-9) {
                        growth = ((last - first) / abs(first)) * 100.0
                    }
                    for (i in 1 until vals.size) {
                        periodChanges.add(vals[i] - vals[i - 1])
                    }
                }
            }

            statsList.add(
                ColumnStats(
                    column = col,
                    count = n,
                    sum = sum,
                    mean = mean,
                    median = median,
                    min = sorted.first(),
                    max = sorted.last(),
                    stdDev = stdDev,
                    growthPercent = growth,
                    periodChanges = periodChanges
                )
            )
        }

        if (statsList.isNotEmpty()) {
            changes.add(
                DataChange(
                    worker = WorkerName.STATISTICS,
                    type = "stats_computed",
                    description = if (isUrdu) "${statsList.size} عددی کالموں کے شماریاتی نتائج تیار ہوئے" else "Computed full statistics for ${statsList.size} numeric columns",
                    descriptionEn = "Computed mean, median, min, max, std dev, and growth for ${statsList.size} columns"
                )
            )
        }
        logs.add("Statistics: computed stats for ${statsList.size} columns")
        return WorkerResult(input.deepCopy(), changes, logs, warnings, stats = statsList)
    }
}

/**
 * 6. GRAPH WORKER — Auto chart selection (Line, Bar, Pie, Scatter), max 6 charts by impact.
 */
object GraphWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Graph: started")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()
        val types = input.columnTypes.ifEmpty { ValueParsers.inferColumnTypes(input) }

        val numericCols = input.columns.filter {
            (types[it] == ColumnType.CURRENCY || types[it] == ColumnType.NUMBER) &&
                !ValueParsers.isIdentifierColumn(it)
        }
        val categoryCols = input.columns.filter {
            types[it] == ColumnType.TEXT && !ValueParsers.isIdentifierColumn(it)
        }
        val dateCol = input.columns.firstOrNull { types[it] == ColumnType.DATE }
        val summableNumericCols = numericCols.filter {
            !ValueParsers.isNonSummableColumn(it, types[it] ?: ColumnType.NUMBER)
        }
        val primaryNum = summableNumericCols.firstOrNull { types[it] == ColumnType.CURRENCY }
            ?: summableNumericCols.firstOrNull()
            ?: numericCols.firstOrNull()
        val primaryIsNonSummable = primaryNum != null &&
            ValueParsers.isNonSummableColumn(primaryNum, types[primaryNum] ?: ColumnType.NUMBER)

        val charts = mutableListOf<ChartSpec>()

        // 1. Date + numeric -> Line chart (Average for non-summables, Sum for summables)
        if (dateCol != null && primaryNum != null) {
            val dIdx = input.columns.indexOf(dateCol)
            val nIdx = input.columns.indexOf(primaryNum)
            val groupedSum = sortedMapOf<String, Double>()
            val groupedCnt = sortedMapOf<String, Int>()
            for (row in input.rows) {
                val iso = ValueParsers.parseDateToIso(row.getOrNull(dIdx).orEmpty()) ?: continue
                val key = iso.take(7) // group by YYYY-MM
                val v = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty()) ?: continue
                groupedSum[key] = (groupedSum[key] ?: 0.0) + v
                groupedCnt[key] = (groupedCnt[key] ?: 0) + 1
            }
            if (groupedSum.size >= 2) {
                val pts = groupedSum.entries.take(18).mapIndexed { i, (ym, s) ->
                    val yVal = if (primaryIsNonSummable) s / (groupedCnt[ym] ?: 1) else s
                    ChartPoint(label = ym, x = i.toDouble(), y = yVal)
                }
                val titleMetric = ValueParsers.toTitleCase(primaryNum.replace('_', ' '))
                charts.add(
                    ChartSpec(
                        title = if (primaryIsNonSummable) "Avg $titleMetric Over Time" else "$titleMetric Over Time",
                        type = ChartType.LINE,
                        xLabel = ValueParsers.toTitleCase(dateCol.replace('_', ' ')),
                        yLabel = if (primaryIsNonSummable) "Avg $titleMetric" else titleMetric,
                        points = pts,
                        impactScore = 98
                    )
                )
            }
        }

        // 2. Category + numeric -> Bar charts (Average for non-summables, Sum for summables)
        if (primaryNum != null) {
            val nIdx = input.columns.indexOf(primaryNum)
            val titleMetric = ValueParsers.toTitleCase(primaryNum.replace('_', ' '))
            for (cat in categoryCols.take(2)) {
                val cIdx = input.columns.indexOf(cat)
                val groupedSum = mutableMapOf<String, Double>()
                val groupedCnt = mutableMapOf<String, Int>()
                for (row in input.rows) {
                    val lbl = row.getOrNull(cIdx)?.trim().orEmpty().ifEmpty { "Unknown" }
                    val v = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty()) ?: continue
                    groupedSum[lbl] = (groupedSum[lbl] ?: 0.0) + v
                    groupedCnt[lbl] = (groupedCnt[lbl] ?: 0) + 1
                }
                if (groupedSum.size in 2..120) {
                    val aggMap = groupedSum.mapValues { (k, s) ->
                        if (primaryIsNonSummable) s / (groupedCnt[k] ?: 1) else s
                    }
                    val top = aggMap.entries.sortedByDescending { it.value }.take(8)
                    charts.add(
                        ChartSpec(
                            title = if (primaryIsNonSummable) {
                                "Top ${ValueParsers.toTitleCase(cat.replace('_', ' '))} by Avg $titleMetric"
                            } else {
                                "Top ${ValueParsers.toTitleCase(cat.replace('_', ' '))} by $titleMetric"
                            },
                            type = ChartType.BAR,
                            xLabel = ValueParsers.toTitleCase(cat.replace('_', ' ')),
                            yLabel = if (primaryIsNonSummable) "Avg $titleMetric" else titleMetric,
                            points = top.mapIndexed { i, (k, v) -> ChartPoint(k, i.toDouble(), v) },
                            impactScore = 90
                        )
                    )
                }
            }
        }

        // 3. Single summable numeric parts -> Pie chart (keep full positive total via "Other" bucket so shares add up to 100%)
        val pieCat = categoryCols.firstOrNull { cat ->
            val idx = input.columns.indexOf(cat)
            val distinct = input.rows.map { it.getOrNull(idx).orEmpty() }.toSet().size
            distinct in 2..10
        } ?: categoryCols.firstOrNull()
        if (pieCat != null && primaryNum != null && !primaryIsNonSummable) {
            val cIdx = input.columns.indexOf(pieCat)
            val nIdx = input.columns.indexOf(primaryNum)
            val grouped = mutableMapOf<String, Double>()
            for (row in input.rows) {
                val lbl = row.getOrNull(cIdx)?.trim().orEmpty().ifEmpty { "Other" }
                val v = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty()) ?: continue
                if (v > 0.0) {
                    grouped[lbl] = (grouped[lbl] ?: 0.0) + v
                }
            }
            val sortedSlices = grouped.entries.sortedByDescending { it.value }
            val pieSlices = if (sortedSlices.size > 6) {
                val top5 = sortedSlices.take(5).map { it.key to it.value }
                val otherSum = sortedSlices.drop(5).sumOf { it.value }
                if (otherSum > 0.0) top5 + ("Other" to otherSum) else top5
            } else {
                sortedSlices.map { it.key to it.value }
            }
            if (pieSlices.size >= 2 && pieSlices.sumOf { it.second } > 0.0) {
                charts.add(
                    ChartSpec(
                        title = "Share by ${ValueParsers.toTitleCase(pieCat.replace('_', ' '))}",
                        type = ChartType.PIE,
                        xLabel = ValueParsers.toTitleCase(pieCat.replace('_', ' ')),
                        yLabel = ValueParsers.toTitleCase(primaryNum.replace('_', ' ')),
                        points = pieSlices.mapIndexed { i, (k, v) -> ChartPoint(k, i.toDouble(), v) },
                        impactScore = 82
                    )
                )
            }
        }

        // 4. Two numeric (non-ID) -> Scatter chart
        if (numericCols.size >= 2) {
            val xCol = numericCols[0]
            val yCol = numericCols[1]
            val xIdx = input.columns.indexOf(xCol)
            val yIdx = input.columns.indexOf(yCol)
            val pts = input.rows.take(80).mapIndexedNotNull { idx, row ->
                val xv = ValueParsers.parseNumber(row.getOrNull(xIdx).orEmpty()) ?: return@mapIndexedNotNull null
                val yv = ValueParsers.parseNumber(row.getOrNull(yIdx).orEmpty()) ?: return@mapIndexedNotNull null
                ChartPoint("#${idx + 1}", xv, yv)
            }
            if (pts.size >= 4) {
                charts.add(
                    ChartSpec(
                        title = "${ValueParsers.toTitleCase(xCol.replace('_', ' '))} vs ${ValueParsers.toTitleCase(yCol.replace('_', ' '))}",
                        type = ChartType.SCATTER,
                        xLabel = ValueParsers.toTitleCase(xCol.replace('_', ' ')),
                        yLabel = ValueParsers.toTitleCase(yCol.replace('_', ' ')),
                        points = pts,
                        impactScore = 70
                    )
                )
            }
        }

        val finalCharts = charts.sortedByDescending { it.impactScore }.take(6)
        finalCharts.forEach { ch ->
            changes.add(
                DataChange(
                    worker = WorkerName.GRAPH,
                    type = "chart_created",
                    description = if (isUrdu) "گراف تیار: ${ch.title}" else "Created ${ch.type.name.lowercase()} chart: ${ch.title}",
                    descriptionEn = "Created ${ch.type.name.lowercase()} chart: ${ch.title}"
                )
            )
        }
        logs.add("Graph: generated ${finalCharts.size} auto-selected charts")
        return WorkerResult(input.deepCopy(), changes, logs, warnings, charts = finalCharts)
    }
}

/**
 * 7. DASHBOARD WORKER — 4 key KPI cards (Total, Average, Top, Growth), 2-3 charts, top-10 summary table.
 */
object DashboardWorker {
    fun run(
        input: DataFrame,
        options: WorkerOptions,
        analysis: AnalysisSummary?,
        stats: List<ColumnStats>,
        charts: List<ChartSpec>
    ): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Dashboard: started")
        val primaryStat = stats.firstOrNull { it.column == analysis?.primaryNumericColumn } ?: stats.firstOrNull()
        val primaryIsNonSummable = primaryStat != null && ValueParsers.isNonSummableColumn(
            primaryStat.column,
            input.columnTypes[primaryStat.column] ?: ColumnType.NUMBER
        )

        val kpis = listOf(
            KpiCard(
                title = if (primaryIsNonSummable) "Records" else "Total",
                value = if (primaryIsNonSummable) {
                    ValueParsers.formatExact(primaryStat?.count?.toDouble() ?: input.rowCount.toDouble())
                } else {
                    primaryStat?.let { ValueParsers.formatCompact(it.sum) } ?: input.rowCount.toString()
                },
                subtitle = primaryStat?.column ?: "Records"
            ),
            KpiCard(
                title = "Average",
                value = primaryStat?.let { ValueParsers.formatCompact(it.mean) } ?: "—",
                subtitle = primaryStat?.let { "Median ${ValueParsers.formatCompact(it.median)}" } ?: "No numeric col"
            ),
            KpiCard(
                title = "Top Item",
                value = analysis?.bestPerformer?.substringBefore(" (") ?: "—",
                subtitle = analysis?.primaryCategoryColumn ?: "Category"
            ),
            KpiCard(
                title = if (primaryStat?.growthPercent != null) "Growth" else "Spread",
                value = primaryStat?.growthPercent?.let {
                    String.format(Locale.ROOT, "%+.1f%%", it)
                } ?: primaryStat?.let {
                    "${ValueParsers.formatCompact(it.min)} – ${ValueParsers.formatCompact(it.max)}"
                } ?: (analysis?.trendDirection ?: "Stable"),
                subtitle = if (primaryStat?.growthPercent != null) "First vs Last" else "Min – Max Range",
                isPositive = (primaryStat?.growthPercent ?: 0.0) >= 0.0
            )
        )

        val summaryCat = analysis?.primaryCategoryColumn
        val topItems = summaryCat?.let { analysis.topItemsByCategory[it] } ?: emptyList()
        val tableCols = if (topItems.isNotEmpty() && summaryCat != null) {
            val catTitle = ValueParsers.toTitleCase(summaryCat.replace('_', ' '))
            if (primaryIsNonSummable) {
                val metricTitle = primaryStat?.column?.let { ValueParsers.toTitleCase(it.replace('_', ' ')) } ?: "Value"
                listOf(catTitle, "Avg $metricTitle")
            } else {
                listOf(catTitle, "Total", "Share %")
            }
        } else {
            input.columns.take(4)
        }
        val tableRows = if (topItems.isNotEmpty()) {
            topItems.take(10).map {
                if (primaryIsNonSummable) {
                    listOf(it.label, ValueParsers.formatExact(it.value))
                } else {
                    listOf(it.label, ValueParsers.formatExact(it.value), String.format(Locale.ROOT, "%.1f%%", it.sharePercent))
                }
            }
        } else {
            input.rows.take(10).map { r -> r.take(4) }
        }

        val dashboard = DashboardData(
            kpis = kpis,
            featuredChartIds = charts.take(3).map { it.id },
            summaryTableColumns = tableCols,
            summaryTableRows = tableRows
        )

        val changes = listOf(
            DataChange(
                worker = WorkerName.DASHBOARD,
                type = "dashboard_built",
                description = if (isUrdu) "ڈیش بورڈ تیار (4 KPI، ${dashboard.featuredChartIds.size} گراف، ٹاپ 10 ٹیبل)" else "Built executive dashboard (4 KPIs, ${dashboard.featuredChartIds.size} charts, top-10 table)",
                descriptionEn = "Built executive dashboard (4 KPIs, ${dashboard.featuredChartIds.size} charts, top-10 table)"
            )
        )
        logs.add("Dashboard: completed")
        return WorkerResult(input.deepCopy(), changes, logs, emptyList(), dashboard = dashboard)
    }
}

/**
 * 8. PREDICTION WORKER — Pure math linear regression + 3- & 6-period moving average.
 * Requires 1 date + 1 numeric, >= 6 data points. Zero ML library.
 */
object PredictionWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Prediction: started")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()
        val types = input.columnTypes.ifEmpty { ValueParsers.inferColumnTypes(input) }

        val dateCol = input.columns.firstOrNull { types[it] == ColumnType.DATE }
        val numCol = input.columns.firstOrNull { types[it] == ColumnType.CURRENCY && !ValueParsers.isIdentifierColumn(it) }
            ?: input.columns.firstOrNull { types[it] == ColumnType.NUMBER && !ValueParsers.isIdentifierColumn(it) }

        if (dateCol == null || numCol == null) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.PREDICTION,
                    severity = WarningSeverity.INFO,
                    message = "Prediction skipped: requires at least 1 date column and 1 numeric column."
                )
            )
            logs.add("Prediction: skipped (missing date or numeric column)")
            return WorkerResult(input.deepCopy(), changes, logs, warnings)
        }

        val dIdx = input.columns.indexOf(dateCol)
        val nIdx = input.columns.indexOf(numCol)

        // Group by period (YYYY-MM) if >= 6 distinct months, else keep sorted daily points
        val monthlySum = sortedMapOf<String, Double>()
        val monthlyCnt = sortedMapOf<String, Int>()
        val isNonSummableTarget = ValueParsers.isNonSummableColumn(numCol, types[numCol] ?: ColumnType.NUMBER)
        val rawPairs = input.rows.mapNotNull { row ->
            val iso = ValueParsers.parseDateToIso(row.getOrNull(dIdx).orEmpty()) ?: return@mapNotNull null
            val v = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty()) ?: return@mapNotNull null
            iso to v
        }.sortedBy { it.first }

        rawPairs.forEach { (iso, v) ->
            val ym = iso.take(7)
            monthlySum[ym] = (monthlySum[ym] ?: 0.0) + v
            monthlyCnt[ym] = (monthlyCnt[ym] ?: 0) + 1
        }

        // Exclude incomplete trailing month when it has markedly fewer observations than prior months
        val monthlyKeys = monthlySum.keys.toList()
        if (monthlyKeys.size >= 7) {
            val priorCounts = monthlyKeys.dropLast(1).map { monthlyCnt[it] ?: 0 }.sorted()
            val medianPrior = priorCounts[priorCounts.size / 2]
            val lastKey = monthlyKeys.last()
            val lastCount = monthlyCnt[lastKey] ?: 0
            if (medianPrior >= 2 && lastCount <= medianPrior * 0.5) {
                monthlySum.remove(lastKey)
                monthlyCnt.remove(lastKey)
                warnings.add(
                    DataWarning(
                        worker = WorkerName.PREDICTION,
                        severity = WarningSeverity.INFO,
                        message = "Excluded incomplete trailing period '$lastKey' ($lastCount row(s) vs median $medianPrior)."
                    )
                )
            }
        }

        val points: List<Pair<String, Double>> = if (monthlySum.size >= 6) {
            monthlySum.entries.map { (ym, s) ->
                ym to (if (isNonSummableTarget) s / (monthlyCnt[ym] ?: 1) else s)
            }
        } else {
            val daily = sortedMapOf<String, Double>()
            val dailyCnt = sortedMapOf<String, Int>()
            rawPairs.forEach { (iso, v) ->
                daily[iso] = (daily[iso] ?: 0.0) + v
                dailyCnt[iso] = (dailyCnt[iso] ?: 0) + 1
            }
            if (daily.size >= 6) {
                daily.entries.map { (d, s) -> d to (if (isNonSummableTarget) s / (dailyCnt[d] ?: 1) else s) }
            } else rawPairs
        }

        if (points.size < 6) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.PREDICTION,
                    severity = WarningSeverity.INFO,
                    message = "Prediction needs at least 6 completed time points (found ${points.size})."
                )
            )
            logs.add("Prediction: skipped (only ${points.size} points)")
            return WorkerResult(input.deepCopy(), changes, logs, warnings)
        }

        // Hand-written ordinary least squares linear regression
        val xs = points.indices.map { it.toDouble() }
        val ys = points.map { it.second }
        val hasNegatives = ys.any { it < 0.0 }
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

        // Unclipped honest R² (negative R² means the trend line fits worse than the flat mean)
        val ssTot = ys.sumOf { (it - meanY).pow(2) }
        val ssRes = ys.indices.sumOf { i ->
            val pred = slope * xs[i] + intercept
            (ys[i] - pred).pow(2)
        }
        val r2 = if (ssTot > 1e-12) 1.0 - (ssRes / ssTot) else 0.0
        val confidence = when {
            r2 >= 0.7 -> ConfidenceLevel.HIGH
            r2 >= 0.35 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }
        if (confidence == ConfidenceLevel.LOW) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.PREDICTION,
                    severity = WarningSeverity.MEDIUM,
                    message = "Low forecast reliability (R² = ${String.format(Locale.ROOT, "%.2f", r2)}). Treat projections with caution."
                )
            )
        }

        // Series with 3-period and 6-period moving averages
        val series = mutableListOf<ForecastPoint>()
        for (i in points.indices) {
            val ma3 = if (i >= 2) ys.subList(i - 2, i + 1).average() else null
            val ma6 = if (i >= 5) ys.subList(i - 5, i + 1).average() else null
            series.add(
                ForecastPoint(
                    periodLabel = points[i].first,
                    actual = ys[i],
                    predicted = slope * i + intercept,
                    movingAvg3 = ma3,
                    movingAvg6 = ma6
                )
            )
        }

        // Forecast next 1-3 periods without silently clamping valid negative trends
        val forecastList = mutableListOf<Pair<String, Double>>()
        val periods = options.forecastPeriods.coerceIn(1, 3)
        for (k in 1..periods) {
            val futureX = points.size - 1 + k
            val label = "Forecast +$k"
            val rawPred = slope * futureX + intercept
            val value = if (!hasNegatives && rawPred < 0.0) {
                if (k == 1) {
                    warnings.add(
                        DataWarning(
                            worker = WorkerName.PREDICTION,
                            severity = WarningSeverity.INFO,
                            message = "Downward linear trend crosses zero; showing honest extrapolated value."
                        )
                    )
                }
                rawPred
            } else rawPred
            forecastList.add(label to value)
            series.add(
                ForecastPoint(
                    periodLabel = "+$k",
                    actual = null,
                    predicted = value
                )
            )
        }

        val result = ForecastResult(
            dateColumn = dateCol,
            valueColumn = numCol,
            slope = slope,
            intercept = intercept,
            rSquared = r2,
            confidence = confidence,
            series = series,
            forecasts = forecastList
        )

        changes.add(
            DataChange(
                worker = WorkerName.PREDICTION,
                type = "forecast_generated",
                description = if (isUrdu) "اگلے $periods ادوار کی پیشگوئی (اعتماد: ${confidence.label}, R²=${String.format(Locale.ROOT, "%.2f", r2)})" else "Forecasted next $periods periods (${confidence.label} confidence, R²=${String.format(Locale.ROOT, "%.2f", r2)})",
                descriptionEn = "Forecasted next $periods periods using linear regression (${confidence.label} confidence, R²=${String.format(Locale.ROOT, "%.2f", r2)})"
            )
        )
        logs.add("Prediction: forecasted $periods periods (R²=${String.format(Locale.ROOT, "%.2f", r2)}, ${confidence.label})")
        return WorkerResult(input.deepCopy(), changes, logs, warnings, prediction = result)
    }
}

/**
 * 9. CHECK WORKER — Verifies no NaN/Infinity, consistent row widths, no 100% empty columns.
 */
object CheckWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Check: started integrity verification")
        val warnings = mutableListOf<DataWarning>()
        val changes = mutableListOf<DataChange>()

        var nanCount = 0
        var unevenRows = 0
        val expectedCols = input.colCount

        for (row in input.rows) {
            if (row.size != expectedCols) unevenRows++
            for (cell in row) {
                if (ProblemFixer.isFormulaErrorToken(cell)) {
                    nanCount++
                }
            }
        }
        val emptyCols = input.columns.indices.filter { cIdx ->
            input.rows.all { it.getOrNull(cIdx).isNullOrBlank() }
        }.map { input.columns[it] }

        if (nanCount > 0) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.CHECK,
                    severity = WarningSeverity.HIGH,
                    message = "Detected $nanCount Excel error / NaN token(s) in output table.",
                    fixable = true,
                    fixKey = "clear_formula_errors"
                )
            )
        }
        if (unevenRows > 0) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.CHECK,
                    severity = WarningSeverity.MEDIUM,
                    message = "Detected $unevenRows row(s) with inconsistent column count."
                )
            )
        }
        if (emptyCols.isNotEmpty()) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.CHECK,
                    severity = WarningSeverity.LOW,
                    message = "100% empty column(s): ${emptyCols.joinToString(", ")}"
                )
            )
        }
        if (input.colCount == 0 || input.rowCount == 0) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.CHECK,
                    severity = WarningSeverity.HIGH,
                    message = "Result table is empty."
                )
            )
        }

        val statusMsg = if (warnings.isEmpty()) "All integrity checks passed" else "Integrity check flagged ${warnings.size} warning(s)"
        changes.add(
            DataChange(
                worker = WorkerName.CHECK,
                type = "integrity_check",
                description = if (isUrdu) {
                    if (warnings.isEmpty()) "تمام کوالٹی چیکس کامیاب رہے" else "کوالٹی چیک میں ${warnings.size} انتباہ ملے"
                } else statusMsg,
                descriptionEn = statusMsg
            )
        )
        logs.add("Check: $statusMsg")
        return WorkerResult(input.deepCopy(), changes, logs, warnings)
    }
}
