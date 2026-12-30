package com.example.feature.allinone

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.DuplicateHandling
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.core.SpaceCaseHandling
import com.example.core.StudioMath
import com.example.feature.filestudio.FileStudioTemplate
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllInOneModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onUpdateOptions: (AllInOneOptions) -> Unit,
    onRunPipeline: () -> Unit,
    onExportDeliveryZipToUri: (Uri) -> Unit
) {
    val frame = state.activeProject?.workingFrame
    val hasData = frame != null && frame.columns.isNotEmpty() && frame.rows.isNotEmpty()
    val opts = state.allInOneOptions
    val res = state.allInOneResult
    val totalSteps = 4
    val step = state.activeStep.coerceIn(1, totalSteps)

    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportDeliveryZipToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Configure Pipeline",
            "Choose cleaning rules, report template, and which deliverables to bundle inside the final client delivery ZIP.",
            "Clean + Analyze + Dashboard XLSX + PDF + DOCX + Power BI + Scripts"
        )
        2 -> Triple(
            "Reconciliation After Cleaning",
            "Verify exact row counts, blank counts, and numeric totals before and after cleaning — zero silent drops.",
            "7 raw rows -> 6 cleaned rows, 1 blank kept, Sum = 2,000"
        )
        3 -> Triple(
            "Review KPIs & Analysis",
            "Confirm calculated KPIs and plain-language findings strictly derived in Kotlin code.",
            "Total = 2,000 · Mean = 400 · Median = 300"
        )
        else -> Triple(
            "Export Client Delivery ZIP",
            "Save the complete delivery package with README_DELIVERY.md reconciling every row and total.",
            "ClientProject_Delivery.zip"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "11. All-in-One",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = if (step == 1) hasData else true,
        nextLabel = when (step) {
            1 -> "Run Pipeline"
            totalSteps -> "Done"
            else -> "Next"
        },
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = {
            when (step) {
                1 -> onRunPipeline()
                totalSteps -> onExitHome()
                else -> onStepChange(step + 1)
            }
        },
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
                AioCard("Cleaning Rules") {
                    Text("Duplicates", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DuplicateHandling.entries.forEach { d ->
                            FilterChip(
                                selected = opts.cleaningPlan.duplicateHandling == d,
                                onClick = { onUpdateOptions(opts.copy(cleaningPlan = opts.cleaningPlan.copy(duplicateHandling = d))) },
                                label = { Text(d.label) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                    Text("Spaces & Casing", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SpaceCaseHandling.entries.forEach { s ->
                            FilterChip(
                                selected = opts.cleaningPlan.spaceCaseHandling == s,
                                onClick = { onUpdateOptions(opts.copy(cleaningPlan = opts.cleaningPlan.copy(spaceCaseHandling = s))) },
                                label = { Text(s.label) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                AioCard("Report Template & Branding") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FileStudioTemplate.entries.forEach { tpl ->
                            FilterChip(
                                selected = opts.reportTemplate == tpl,
                                onClick = { onUpdateOptions(opts.copy(reportTemplate = tpl)) },
                                label = { Text(tpl.label) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = opts.logoLabel,
                        onValueChange = { onUpdateOptions(opts.copy(logoLabel = it)) },
                        label = { Text("Client Logo / Brand Line (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AioCard("Include in Delivery ZIP") {
                    AioCheck("Dashboard XLSX (live formulas)", opts.includeDashboardXlsx) { onUpdateOptions(opts.copy(includeDashboardXlsx = it)) }
                    AioCheck("Executive PDF Report", opts.includePdf) { onUpdateOptions(opts.copy(includePdf = it)) }
                    AioCheck("Word Report (.docx, Urdu UTF-8)", opts.includeDocx) { onUpdateOptions(opts.copy(includeDocx = it)) }
                    AioCheck("Power BI Kit (CSVs + DAX + Theme)", opts.includePowerBiKit) { onUpdateOptions(opts.copy(includePowerBiKit = it)) }
                    AioCheck("Python & R Repro Scripts", opts.includeScripts) { onUpdateOptions(opts.copy(includeScripts = it)) }
                }

                Button(
                    onClick = onRunPipeline,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("aio_run_pipeline_btn")
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Running Pipeline…" else "Run All-in-One Pipeline")
                }
            }

            2 -> {
                if (res == null) {
                    EmptyDatasetBanner("Pipeline not run", "Tap Run Pipeline on Step 1.", "Go to Step 1") { onStepChange(1) }
                } else {
                    AioCard("Treatment Summary") {
                        Text(res.cleaningNote, style = MaterialTheme.typography.bodySmall)
                    }
                    AioCard("Row Counts & Totals Reconciliation") {
                        res.reconciliations.forEachIndexed { idx, row ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            Column(modifier = Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(row.stepName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${row.rowCount} rows × ${row.colCount} cols · ${row.blankCount} blank cell(s)",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    row.totalsLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTheme.colors.success
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                if (res == null) {
                    EmptyDatasetBanner("Pipeline not run", "Run Step 1 first.", "Go to Step 1") { onStepChange(1) }
                } else {
                    AioCard("Dashboard KPIs (${res.dashboardModel.kpis.size})") {
                        res.dashboardModel.kpis.forEach { kpi ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${kpi.spec.agg.label} · ${kpi.spec.column}", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    StudioMath.formatCleanNumber(kpi.value),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    res.analysisReport?.let { rep ->
                        AioCard("Key Findings (Calculated in Code)") {
                            rep.explanations.forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            4 -> {
                if (res == null) {
                    EmptyDatasetBanner("Pipeline not run", "Run Step 1 first.", "Go to Step 1") { onStepChange(1) }
                } else {
                    AioCard("Delivery Package Contents") {
                        Text("• 01_cleaned_data.csv (${res.cleanedFrame.rowCount} rows)", style = MaterialTheme.typography.bodySmall)
                        if (opts.includeDashboardXlsx) Text("• 02_dashboard_with_formulas.xlsx", style = MaterialTheme.typography.bodySmall)
                        if (opts.includePdf) Text("• 03_executive_report.pdf", style = MaterialTheme.typography.bodySmall)
                        if (opts.includeDocx) Text("• 04_executive_report.docx", style = MaterialTheme.typography.bodySmall)
                        if (opts.includePowerBiKit) Text("• 05_powerbi_kit/ (CSVs, DAX, theme, guide)", style = MaterialTheme.typography.bodySmall)
                        if (opts.includeScripts) Text("• 06_scripts/ (Python, R, instructions)", style = MaterialTheme.typography.bodySmall)
                        Text("• README_DELIVERY.md (reconciliation report)", style = MaterialTheme.typography.bodySmall)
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
                            val safe = res.projectName.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Project" }
                            zipLauncher.launch("${safe}_Delivery.zip")
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("aio_export_zip_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (state.isBusy) "Packaging ZIP…" else "Export Delivery ZIP")
                    }
                }
            }
        }
    }
}

@Composable
private fun AioCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun AioCheck(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
