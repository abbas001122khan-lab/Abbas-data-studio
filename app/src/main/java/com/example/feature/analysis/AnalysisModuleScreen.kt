package com.example.feature.analysis

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.core.StudioMath
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalysisModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onSelectColumns: (
        valueCol: String,
        categoryCol: String?,
        pivotCol: String?,
        dateCol: String?,
        secondMetricCol: String?,
        forecastPeriods: Int
    ) -> Unit,
    onRunAnalysis: () -> Unit
) {
    val frame = state.activeProject?.workingFrame
    val cols = frame?.columns.orEmpty()
    val hasData = frame != null && cols.isNotEmpty() && frame.rows.isNotEmpty()
    val report = state.analysisReport
    val totalSteps = 5
    val step = state.activeStep.coerceIn(1, totalSteps)

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Choose Columns",
            "Pick the numeric column to analyze, plus optional category, pivot, date, and second metric columns.",
            "Value = Amount, Category = Region, Date = Date"
        )
        2 -> Triple(
            "Statistics, Group-By & Pivot",
            "Review every calculated number with its exact formula and rows used. Blank cells are never turned into 0.",
            "Sum = Σ xᵢ using 5 valid of 6 rows (1 blank excluded)"
        )
        3 -> Triple(
            "Correlation, Trend & Forecast",
            "Inspect Pearson correlation and monthly linear trend/forecast. Incomplete trailing months are excluded automatically.",
            "Forecast needs at least 3 dated periods (6+ recommended)"
        )
        4 -> Triple(
            "Charts",
            "Visual breakdown of your category totals and historical + projected trend calculated in Kotlin code.",
            "North = 1,400 vs South = 600"
        )
        else -> Triple(
            "Explanation & Warnings",
            "Plain-language summary generated deterministically from your real numbers — zero AI guessing.",
            "Review small-sample and blank-cell disclosures before sharing"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "4. Analysis",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = if (step == 1) hasData && state.analysisValueCol.isNotBlank() else true,
        nextLabel = when (step) {
            1 -> "Run Analysis"
            totalSteps -> "Done"
            else -> "Next"
        },
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = {
            when (step) {
                1 -> onRunAnalysis()
                totalSteps -> onExitHome()
                else -> onStepChange(step + 1)
            }
        },
        onExitHome = onExitHome
    ) {
        if (!hasData) {
            EmptyDatasetBanner(
                title = "No shared dataset loaded",
                message = "Import a CSV/XLSX in Cleaning (Module 2) or enter records in Data Entry (Module 1) first.",
                actionLabel = "Back to Home",
                onAction = onExitHome
            )
            return@ModuleStepScaffold
        }

        when (step) {
            1 -> {
                SectionCard("Main Numeric Value Column *") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        cols.forEach { col ->
                            FilterChip(
                                selected = state.analysisValueCol == col,
                                onClick = {
                                    onSelectColumns(
                                        col,
                                        state.analysisCategoryCol,
                                        state.analysisPivotCol,
                                        state.analysisDateCol,
                                        state.analysisSecondMetricCol,
                                        state.analysisForecastPeriods
                                    )
                                },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("analysis_val_col_$col")
                            )
                        }
                    }
                }

                SectionCard("Group-By Category Column (optional)") {
                    OptionalColumnChips(
                        columns = cols,
                        selected = state.analysisCategoryCol,
                        onSelect = { next ->
                            onSelectColumns(
                                state.analysisValueCol,
                                next,
                                if (next == state.analysisPivotCol) null else state.analysisPivotCol,
                                state.analysisDateCol,
                                state.analysisSecondMetricCol,
                                state.analysisForecastPeriods
                            )
                        }
                    )
                }

                SectionCard("Pivot Column (optional cross-tab)") {
                    OptionalColumnChips(
                        columns = cols.filter { it != state.analysisCategoryCol },
                        selected = state.analysisPivotCol,
                        onSelect = { next ->
                            onSelectColumns(
                                state.analysisValueCol,
                                state.analysisCategoryCol,
                                next,
                                state.analysisDateCol,
                                state.analysisSecondMetricCol,
                                state.analysisForecastPeriods
                            )
                        }
                    )
                }

                SectionCard("Date Column for Trend & Forecast (optional)") {
                    OptionalColumnChips(
                        columns = cols,
                        selected = state.analysisDateCol,
                        onSelect = { next ->
                            onSelectColumns(
                                state.analysisValueCol,
                                state.analysisCategoryCol,
                                state.analysisPivotCol,
                                next,
                                state.analysisSecondMetricCol,
                                state.analysisForecastPeriods
                            )
                        }
                    )
                }

                SectionCard("Second Metric for Correlation (optional)") {
                    OptionalColumnChips(
                        columns = cols.filter { it != state.analysisValueCol },
                        selected = state.analysisSecondMetricCol,
                        onSelect = { next ->
                            onSelectColumns(
                                state.analysisValueCol,
                                state.analysisCategoryCol,
                                state.analysisPivotCol,
                                state.analysisDateCol,
                                next,
                                state.analysisForecastPeriods
                            )
                        }
                    )
                }

                SectionCard("Forecast Horizon (months ahead)") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3, 6).forEach { h ->
                            FilterChip(
                                selected = state.analysisForecastPeriods == h,
                                onClick = {
                                    onSelectColumns(
                                        state.analysisValueCol,
                                        state.analysisCategoryCol,
                                        state.analysisPivotCol,
                                        state.analysisDateCol,
                                        state.analysisSecondMetricCol,
                                        h
                                    )
                                },
                                label = { Text("+$h mo") },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = onRunAnalysis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("analysis_run_button")
                ) {
                    Icon(Icons.Outlined.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Calculate Statistics & Charts")
                }
            }

            2 -> {
                if (report == null) {
                    EmptyDatasetBanner(
                        title = "Analysis not run yet",
                        message = "Tap Run Analysis on Step 1 to calculate statistics.",
                        actionLabel = "Run Analysis",
                        onAction = onRunAnalysis
                    )
                } else {
                    DisclosureBanner(report)
                    if (report.isNonSummable) {
                        WarningCard("'${report.valueColumn}' is treated as non-summable (unit price, rate, age, or ID). Sum is intentionally omitted.")
                    }
                    SectionCard("Descriptive Statistics · ${report.valueColumn}") {
                        report.statsRows.forEachIndexed { idx, row ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(row.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        row.value,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    "Formula: ${row.formula}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Rows used: ${row.rowsUsed}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (report.groupByTotals.isNotEmpty()) {
                        SectionCard("Group-By Totals · ${report.categoryColumn}") {
                            report.groupByTotals.forEach { (key, total) ->
                                val cnt = report.groupByCounts[key] ?: 0
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "$key (n=$cnt)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        StudioMath.formatCleanNumber(total),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }

                    report.pivot?.let { piv ->
                        SectionCard("Pivot Table · ${piv.rowColumn} × ${piv.colColumn}") {
                            Text(
                                "Rows used: ${piv.rowsUsed} (skipped ${piv.skippedCount} blank/non-numeric)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                // Header row
                                Row(modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer)) {
                                    PivotCell(piv.rowColumn, bold = true, width = 100)
                                    piv.colKeys.forEach { ck -> PivotCell(ck, bold = true, width = 88) }
                                    PivotCell("Total", bold = true, width = 92)
                                }
                                piv.rowKeys.forEach { rk ->
                                    Row {
                                        PivotCell(rk, bold = true, width = 100)
                                        piv.colKeys.forEach { ck ->
                                            val v = piv.cells[rk to ck] ?: 0.0
                                            PivotCell(if (v == 0.0) "—" else StudioMath.formatCleanNumber(v), width = 88)
                                        }
                                        PivotCell(StudioMath.formatCleanNumber(piv.rowTotals[rk] ?: 0.0), bold = true, width = 92)
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                }
                                // Grand Total row
                                Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    PivotCell("Grand Total", bold = true, width = 100)
                                    piv.colKeys.forEach { ck ->
                                        PivotCell(StudioMath.formatCleanNumber(piv.colTotals[ck] ?: 0.0), bold = true, width = 88)
                                    }
                                    PivotCell(StudioMath.formatCleanNumber(piv.grandTotal), bold = true, width = 92)
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                if (report == null) {
                    EmptyDatasetBanner("Run Analysis first", "Return to Step 1 and run the analysis.", "Go to Step 1") {
                        onStepChange(1)
                    }
                } else {
                    report.correlation?.let { corr ->
                        SectionCard("Pearson Correlation") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${corr.colX} vs ${corr.colY}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "r = ${String.format(Locale.ROOT, "%.3f", corr.r)}",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                "Strength: ${corr.strength} · ${corr.pairedRows} paired rows (${corr.excludedRows} excluded)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Formula: ${corr.formula}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } ?: SectionCard("Pearson Correlation") {
                        Text(
                            "No second numeric column selected (or fewer than 3 paired numeric rows). Pick one in Step 1 if needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    report.trendForecast?.let { tf ->
                        SectionCard("Monthly Trend & Linear Forecast") {
                            Text(
                                "Formula: ${tf.formula}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            tf.warning?.let { WarningCard(it) }
                            if (tf.excludedIncompletePeriod != null) {
                                Text(
                                    "Excluded incomplete trailing period: ${tf.excludedIncompletePeriod}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTheme.colors.warning
                                )
                            }
                            if (tf.periodPoints.isNotEmpty()) {
                                Text("Historical Periods", style = MaterialTheme.typography.labelMedium)
                                tf.periodPoints.forEach { (ym, v) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(ym, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            StudioMath.formatCleanNumber(v),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                    }
                                }
                            }
                            if (tf.forecastPoints.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                Text("Linear Projections (Indicative)", style = MaterialTheme.typography.labelMedium)
                                tf.forecastPoints.forEach { (lbl, v) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(lbl, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                        Text(
                                            StudioMath.formatCleanNumber(v),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    } ?: SectionCard("Monthly Trend & Forecast") {
                        Text(
                            "No Date column selected. Select a valid Date column on Step 1 to calculate trends and forecasts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            4 -> {
                if (report == null) {
                    EmptyDatasetBanner("Run Analysis first", "No chart data available yet.", "Go to Step 1") {
                        onStepChange(1)
                    }
                } else {
                    if (report.groupByTotals.isNotEmpty()) {
                        SectionCard("Category Breakdown · ${report.categoryColumn} (${report.valueColumn})") {
                            HorizontalBarChartCanvas(
                                entries = report.groupByTotals.entries.take(8).map { it.key to it.value },
                                barColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    report.trendForecast?.let { tf ->
                        if (tf.periodPoints.isNotEmpty()) {
                            SectionCard("Trend & Forecast Line Chart (${tf.dateColumn})") {
                                TrendForecastChartCanvas(
                                    actualPoints = tf.periodPoints,
                                    forecastPoints = tf.forecastPoints,
                                    lineColor = MaterialTheme.colorScheme.primary,
                                    forecastColor = StudioTheme.colors.warning
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    LegendDot(MaterialTheme.colorScheme.primary, "Actual (${tf.periodPoints.size})")
                                    if (tf.forecastPoints.isNotEmpty()) {
                                        LegendDot(StudioTheme.colors.warning, "Forecast (${tf.forecastPoints.size})")
                                    }
                                }
                            }
                        }
                    }
                    if (report.groupByTotals.isEmpty() && (report.trendForecast == null || report.trendForecast.periodPoints.isEmpty())) {
                        EmptyDatasetBanner(
                            title = "No chart series selected",
                            message = "Go back to Step 1 and pick a Category column or Date column to render charts.",
                            actionLabel = "Go to Step 1",
                            onAction = { onStepChange(1) }
                        )
                    }
                }
            }

            5 -> {
                if (report == null) {
                    EmptyDatasetBanner("Run Analysis first", "No summary available yet.", "Go to Step 1") {
                        onStepChange(1)
                    }
                } else {
                    DisclosureBanner(report)
                    if (report.warnings.isNotEmpty()) {
                        SectionCard("Data Quality & Reliability Warnings (${report.warnings.size})") {
                            report.warnings.forEach { w -> WarningCard(w) }
                        }
                    }
                    SectionCard("Plain-Language Findings (Calculated in Code)") {
                        report.explanations.forEach { line ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(vertical = 3.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Calculate,
                                    contentDescription = null,
                                    tint = StudioTheme.colors.success,
                                    modifier = Modifier.size(18.dp).padding(top = 2.dp)
                                )
                                Text(line, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionalColumnChips(
    columns: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("None") },
            modifier = Modifier.height(48.dp)
        )
        columns.forEach { col ->
            FilterChip(
                selected = selected == col,
                onClick = { onSelect(col) },
                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun DisclosureBanner(report: AnalysisReport) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                "${report.totalRows} total rows · ${report.validNumericRows} valid numeric · ${report.blankRows} blank excluded · ${report.excludedTextRows} text excluded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun WarningCard(text: String) {
    Surface(
        color = StudioTheme.colors.warningContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = "Warning",
                tint = StudioTheme.colors.warning,
                modifier = Modifier.size(18.dp)
            )
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun PivotCell(text: String, bold: Boolean = false, width: Int = 88) {
    Text(
        text = text,
        style = if (bold) MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
        else MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    )
}

@Composable
fun HorizontalBarChartCanvas(
    entries: List<Pair<String, Double>>,
    barColor: Color
) {
    val maxVal = entries.maxOfOrNull { kotlin.math.abs(it.second) }?.coerceAtLeast(1.0) ?: 1.0
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { (label, value) ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        StudioMath.formatCleanNumber(value),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
                val frac = (kotlin.math.abs(value) / maxVal).toFloat().coerceIn(0f, 1f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                ) {
                    val r = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(color = trackColor, size = size, cornerRadius = r)
                    drawRoundRect(
                        color = barColor,
                        size = Size(width = size.width * frac, height = size.height),
                        cornerRadius = r
                    )
                }
            }
        }
    }
}

@Composable
fun TrendForecastChartCanvas(
    actualPoints: List<Pair<String, Double>>,
    forecastPoints: List<Pair<String, Double>>,
    lineColor: Color,
    forecastColor: Color
) {
    val allPoints = actualPoints + forecastPoints
    val minY = allPoints.minOfOrNull { it.second } ?: 0.0
    val maxY = allPoints.maxOfOrNull { it.second } ?: 1.0
    val range = (maxY - minY).takeIf { it > 1e-9 } ?: 1.0
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            val padH = 16.dp.toPx()
            val padV = 14.dp.toPx()
            val chartW = (size.width - padH * 2).coerceAtLeast(1f)
            val chartH = (size.height - padV * 2).coerceAtLeast(1f)

            // Horizontal guide lines
            repeat(3) { i ->
                val y = padV + chartH * (i / 2f)
                drawLine(gridColor, Offset(padH, y), Offset(size.width - padH, y), strokeWidth = 1.dp.toPx())
            }

            fun xy(index: Int, value: Double): Offset {
                val xStep = if (allPoints.size <= 1) 0f else chartW / (allPoints.size - 1)
                val x = padH + index * xStep
                val norm = ((value - minY) / range).toFloat()
                val y = padV + chartH * (1f - norm)
                return Offset(x, y)
            }

            if (actualPoints.isNotEmpty()) {
                val path = Path()
                actualPoints.forEachIndexed { i, p ->
                    val pt = xy(i, p.second)
                    if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                drawPath(path, color = lineColor, style = Stroke(width = 3.dp.toPx()))
                actualPoints.forEachIndexed { i, p ->
                    drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = xy(i, p.second))
                }
            }

            if (forecastPoints.isNotEmpty() && actualPoints.isNotEmpty()) {
                val path = Path()
                val startIdx = actualPoints.lastIndex
                val startPt = xy(startIdx, actualPoints.last().second)
                path.moveTo(startPt.x, startPt.y)
                forecastPoints.forEachIndexed { i, p ->
                    val pt = xy(actualPoints.size + i, p.second)
                    path.lineTo(pt.x, pt.y)
                }
                drawPath(
                    path,
                    color = forecastColor,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                )
                forecastPoints.forEachIndexed { i, p ->
                    drawCircle(color = forecastColor, radius = 4.5.dp.toPx(), center = xy(actualPoints.size + i, p.second))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                allPoints.firstOrNull()?.first.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Range: ${StudioMath.formatCleanNumber(minY)} – ${StudioMath.formatCleanNumber(maxY)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                allPoints.lastOrNull()?.first.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, RoundedCornerShape(999.dp))
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
