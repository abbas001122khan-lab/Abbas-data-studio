package com.example.feature.dashboard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.core.StudioMath
import com.example.feature.analysis.HorizontalBarChartCanvas
import com.example.feature.analysis.TrendForecastChartCanvas
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

private val SharePalette = listOf(
    Color(0xFF4F46E5),
    Color(0xFF0EA5E9),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFFEF4444),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899),
    Color(0xFF14B8A6)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onUpdateConfig: (DashboardConfig) -> Unit,
    onExportXlsxToUri: (Uri) -> Unit,
    onOpenTemplateImport: () -> Unit = {},
    onConfirmToResults: () -> Unit = {}
) {
    val frame = state.activeProject?.workingFrame
    val cols = frame?.columns.orEmpty()
    val hasData = frame != null && cols.isNotEmpty() && frame.rows.isNotEmpty()
    val config = state.dashboardConfig
    val model = state.dashboardModel
    val totalSteps = 5
    val step = state.activeStep.coerceIn(1, totalSteps)

    var newKpiCol by remember(cols) { mutableStateOf(cols.lastOrNull().orEmpty()) }
    var newKpiAgg by remember { mutableStateOf(KpiAgg.SUM) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) onExportXlsxToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Choose KPIs",
            "Build one or more executive KPI cards. Each KPI maps directly to a live Excel formula on export.",
            "Sum of Amount -> =SUM(Data!D2:D7)"
        )
        2 -> Triple(
            "Choose Charts",
            "Pick the category, date, and value columns, and check which charts to include on your dashboard.",
            "Bar by Region + Monthly Trend + Share Donut"
        )
        3 -> Triple(
            "Live Filters",
            "Select categories or months to slice the dashboard. Empty selection means all rows are included.",
            "Tap 'North' to inspect only North (Sum = 1,400)"
        )
        4 -> Triple(
            "Dashboard Preview",
            "Every KPI card and chart below uses live filtered calculations with exact row & blank disclosures.",
            "Showing X of Y total rows after active filters"
        )
        else -> Triple(
            "Export XLSX with Formulas",
            "Download a 2-sheet Excel workbook containing live formulas (=SUM, =AVERAGE, =MEDIAN, =SUMIF) and all filtered rows.",
            "Sheet 1: Dashboard (formulas) · Sheet 2: Data"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "5. Dashboard",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = if (step == 1) hasData && config.selectedKpis.isNotEmpty() else true,
        nextLabel = if (step == totalSteps) "Done" else "Next",
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = { if (step == totalSteps) onExitHome() else onStepChange(step + 1) },
        onExitHome = onExitHome
    ) {
        if (!hasData) {
            EmptyDatasetBanner(
                title = "No shared dataset loaded",
                message = "Import a file in Cleaning (Module 2) or enter rows in Data Entry (Module 1) first.",
                actionLabel = "Back to Home",
                onAction = onExitHome
            )
            return@ModuleStepScaffold
        }

        when (step) {
            1 -> {
                DashCard("Dashboard Title") {
                    OutlinedTextField(
                        value = config.title,
                        onValueChange = { onUpdateConfig(config.copy(title = it)) },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dashboard_title_input")
                    )
                    OutlinedButton(
                        onClick = onOpenTemplateImport,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dashboard_import_template_btn")
                    ) {
                        Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import Dashboard Template (.xlsx)")
                    }
                }

                DashCard("Add a KPI Card") {
                    Text("Column", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        cols.forEach { col ->
                            FilterChip(
                                selected = newKpiCol == col,
                                onClick = { newKpiCol = col },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                    Text("Aggregation", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        KpiAgg.entries.forEach { agg ->
                            FilterChip(
                                selected = newKpiAgg == agg,
                                onClick = { newKpiAgg = agg },
                                label = { Text(agg.label) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (newKpiCol.isNotBlank()) {
                                val spec = DashboardKpiSpec(newKpiCol, newKpiAgg)
                                if (spec !in config.selectedKpis) {
                                    onUpdateConfig(config.copy(selectedKpis = config.selectedKpis + spec))
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dashboard_add_kpi_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add KPI: ${newKpiAgg.label} of $newKpiCol")
                    }
                }

                DashCard("Selected KPIs (${config.selectedKpis.size})") {
                    if (config.selectedKpis.isEmpty()) {
                        Text(
                            "Add at least one KPI above to continue.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        config.selectedKpis.forEach { spec ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${spec.agg.label} of ${spec.column}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            onUpdateConfig(config.copy(selectedKpis = config.selectedKpis - spec))
                                        }
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove KPI")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                DashCard("Category Column (for Bar & Share charts)") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = config.categoryColumn == null,
                            onClick = { onUpdateConfig(config.copy(categoryColumn = null, filterCategoryValues = emptySet())) },
                            label = { Text("None") },
                            modifier = Modifier.height(48.dp)
                        )
                        cols.forEach { col ->
                            FilterChip(
                                selected = config.categoryColumn == col,
                                onClick = { onUpdateConfig(config.copy(categoryColumn = col, filterCategoryValues = emptySet())) },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                DashCard("Date Column (for Trend chart & Month filter)") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = config.dateColumn == null,
                            onClick = { onUpdateConfig(config.copy(dateColumn = null, filterMonths = emptySet())) },
                            label = { Text("None") },
                            modifier = Modifier.height(48.dp)
                        )
                        cols.forEach { col ->
                            FilterChip(
                                selected = config.dateColumn == col,
                                onClick = { onUpdateConfig(config.copy(dateColumn = col, filterMonths = emptySet())) },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                DashCard("Chart Value Column") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        cols.forEach { col ->
                            FilterChip(
                                selected = (config.chartValueColumn ?: config.selectedKpis.firstOrNull()?.column) == col,
                                onClick = { onUpdateConfig(config.copy(chartValueColumn = col)) },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                DashCard("Include Charts on Dashboard") {
                    ChartToggleRow("Category Bar Chart", config.includeBarChart) {
                        onUpdateConfig(config.copy(includeBarChart = it))
                    }
                    ChartToggleRow("Monthly Trend Chart", config.includeTrendChart) {
                        onUpdateConfig(config.copy(includeTrendChart = it))
                    }
                    ChartToggleRow("Category Share Donut", config.includeShareChart) {
                        onUpdateConfig(config.copy(includeShareChart = it))
                    }
                }
            }

            3 -> {
                val availCats = model?.availableCategories.orEmpty()
                val availMonths = model?.availableMonths.orEmpty()
                DashCard("Active Row Count") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.FilterList, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "${model?.filteredFrame?.rowCount ?: 0} of ${model?.totalSourceRows ?: 0} rows match filters",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }

                DashCard("Filter by ${config.categoryColumn ?: "Category"}") {
                    if (availCats.isEmpty()) {
                        Text(
                            "No category column selected. Pick one on Step 2 to enable category filtering.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = config.filterCategoryValues.isEmpty(),
                                onClick = { onUpdateConfig(config.copy(filterCategoryValues = emptySet())) },
                                label = { Text("All") },
                                modifier = Modifier.height(48.dp)
                            )
                            availCats.take(24).forEach { cat ->
                                val sel = cat in config.filterCategoryValues
                                FilterChip(
                                    selected = sel,
                                    onClick = {
                                        val next = config.filterCategoryValues.toMutableSet()
                                        if (!next.add(cat)) next.remove(cat)
                                        onUpdateConfig(config.copy(filterCategoryValues = next))
                                    },
                                    label = { Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.height(48.dp).testTag("dash_filter_cat_$cat")
                                )
                            }
                        }
                    }
                }

                DashCard("Filter by Month (${config.dateColumn ?: "Date"})") {
                    if (availMonths.isEmpty()) {
                        Text(
                            "No date column selected (or no valid dates found).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = config.filterMonths.isEmpty(),
                                onClick = { onUpdateConfig(config.copy(filterMonths = emptySet())) },
                                label = { Text("All Months") },
                                modifier = Modifier.height(48.dp)
                            )
                            availMonths.take(24).forEach { ym ->
                                val sel = ym in config.filterMonths
                                FilterChip(
                                    selected = sel,
                                    onClick = {
                                        val next = config.filterMonths.toMutableSet()
                                        if (!next.add(ym)) next.remove(ym)
                                        onUpdateConfig(config.copy(filterMonths = next))
                                    },
                                    label = { Text(ym) },
                                    modifier = Modifier.height(48.dp)
                                )
                            }
                        }
                    }
                }
            }

            4 -> {
                val m = model
                if (m == null) {
                    EmptyDatasetBanner("Dashboard empty", "Add KPIs on Step 1.", "Go to Step 1") { onStepChange(1) }
                } else {
                    // Header Banner
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(config.title.ifBlank { "Executive Dashboard" }, style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                "${m.filteredFrame.rowCount} of ${m.totalSourceRows} rows · ${m.kpis.size} live KPI(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }

                    // Individual KPI cards
                    m.kpis.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { kpi ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            "${kpi.spec.agg.label} · ${kpi.spec.column}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            StudioMath.formatCleanNumber(kpi.value),
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "n=${kpi.validCount} · blank=${kpi.blankCount}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "=${kpi.excelFormula}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioTheme.colors.success,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    if (config.includeBarChart && m.categorySeries.isNotEmpty()) {
                        DashCard("Category Breakdown (${config.categoryColumn})") {
                            HorizontalBarChartCanvas(
                                entries = m.categorySeries.entries.take(8).map { it.key to it.value },
                                barColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (config.includeShareChart && m.categorySeries.isNotEmpty()) {
                        DashCard("Category Share (${config.categoryColumn})") {
                            ShareDonutChart(m.categorySeries.entries.take(8).map { it.key to it.value })
                        }
                    }

                    if (config.includeTrendChart && m.monthlySeries.isNotEmpty()) {
                        DashCard("Monthly Trend (${config.dateColumn})") {
                            TrendForecastChartCanvas(
                                actualPoints = m.monthlySeries.entries.map { it.key to it.value },
                                forecastPoints = emptyList(),
                                lineColor = MaterialTheme.colorScheme.primary,
                                forecastColor = StudioTheme.colors.warning
                            )
                        }
                    }
                }
            }

            5 -> {
                val m = model
                DashCard("Workbook Contents") {
                    Text(
                        "Sheet 1 — Dashboard: ${m?.kpis?.size ?: 0} KPI cells with real Excel formulas (=SUM, =AVERAGE, =MEDIAN, =COUNT, =MIN, =MAX) plus SUMIF category breakdown.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Sheet 2 — Data: all ${m?.filteredFrame?.rowCount ?: 0} filtered rows with numeric cells stored as numbers so Excel formulas recalculate cleanly.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (state.lastExportSummary != null) {
                    Surface(
                        color = StudioTheme.colors.successContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StudioTheme.colors.success)
                            Text(state.lastExportSummary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Button(
                    onClick = {
                        val safeName = config.title.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Dashboard" }
                        exportLauncher.launch("${safeName}_with_formulas.xlsx")
                    },
                    enabled = m != null && !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dashboard_export_xlsx_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Exporting…" else "Export Dashboard (.xlsx with Formulas)")
                }

                OutlinedButton(
                    onClick = onConfirmToResults,
                    enabled = m != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dashboard_confirm_results_btn")
                ) {
                    Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Confirm & Send to Results (Module 12)")
                }
            }
        }
    }
}

@Composable
private fun DashCard(title: String, content: @Composable () -> Unit) {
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
private fun ChartToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ShareDonutChart(entries: List<Pair<String, Double>>) {
    val total = entries.sumOf { kotlin.math.abs(it.second) }.coerceAtLeast(1e-9)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Canvas(modifier = Modifier.size(120.dp)) {
            val stroke = 22.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            var start = -90f
            entries.forEachIndexed { idx, (_, value) ->
                val sweep = (kotlin.math.abs(value) / total * 360.0).toFloat()
                drawArc(
                    color = SharePalette[idx % SharePalette.size],
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke)
                )
                start += sweep
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            entries.forEachIndexed { idx, (label, value) ->
                val pct = (kotlin.math.abs(value) / total * 100.0).toInt()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(SharePalette[idx % SharePalette.size], RoundedCornerShape(3.dp))
                    )
                    Text(
                        label,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$pct%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}
