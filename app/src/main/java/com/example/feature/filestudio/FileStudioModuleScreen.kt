package com.example.feature.filestudio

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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileStudioModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onUpdateOptions: (FileStudioOptions) -> Unit,
    onExportToUri: (Uri) -> Unit
) {
    val frame = state.activeProject?.workingFrame
    val hasData = frame != null && frame.columns.isNotEmpty() && frame.rows.isNotEmpty()
    val opts = state.fileStudioOptions
    val preview = state.fileStudioPreview
    val totalSteps = 4
    val step = state.activeStep.coerceIn(1, totalSteps)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(opts.format.mimeType)
    ) { uri ->
        if (uri != null) onExportToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Choose Content",
            "Check ONLY what you want inside the exported file. Leave Dashboard/Charts unchecked for a pure data-only PDF.",
            "Check 'Full Data Table' only -> zero dashboard pages"
        )
        2 -> Triple(
            "Format, Template & Logo",
            "Pick output format (PDF, XLSX, DOCX, or CSV), color template, report title, and client branding text.",
            "PDF Report · Executive Indigo · 'Al-Noor Traders'"
        )
        3 -> Triple(
            "Preview Sections & Numbers",
            "Confirm every checked section and number matches your screen before generating the file.",
            "All rows & columns preserved with zero truncation"
        )
        else -> Triple(
            "Export Deliverable",
            "Save the final file to your device. Large datasets stream safely without dropping rows.",
            "ClientReport.pdf / .xlsx / .docx / .csv"
        )
    }

    val hasAnyContent = opts.includeDataTable || opts.includeDashboardKpis ||
        opts.includeStatsSummary || opts.includeChartsSummary

    ModuleStepScaffold(
        moduleTitle = "8. File Studio",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = if (step == 1) hasData && hasAnyContent else true,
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
                FsCard("Check Sections to Include") {
                    SectionCheckRow(
                        label = "Full Data Table (${frame.rowCount} rows × ${frame.colCount} cols)",
                        checked = opts.includeDataTable,
                        testTag = "fs_check_data"
                    ) { onUpdateOptions(opts.copy(includeDataTable = it)) }
                    SectionCheckRow(
                        label = "Dashboard KPI Cards Summary",
                        checked = opts.includeDashboardKpis,
                        testTag = "fs_check_kpis"
                    ) { onUpdateOptions(opts.copy(includeDashboardKpis = it)) }
                    SectionCheckRow(
                        label = "Statistics Summary (formulas & rows used)",
                        checked = opts.includeStatsSummary,
                        testTag = "fs_check_stats"
                    ) { onUpdateOptions(opts.copy(includeStatsSummary = it)) }
                    SectionCheckRow(
                        label = "Category Chart Breakdown Table",
                        checked = opts.includeChartsSummary,
                        testTag = "fs_check_charts"
                    ) { onUpdateOptions(opts.copy(includeChartsSummary = it)) }
                }
            }

            2 -> {
                FsCard("Output Format") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StudioExportFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = opts.format == fmt,
                                onClick = { onUpdateOptions(opts.copy(format = fmt)) },
                                label = { Text(fmt.label) },
                                modifier = Modifier.height(48.dp).testTag("fs_fmt_${fmt.extension}")
                            )
                        }
                    }
                }

                FsCard("Color Template") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FileStudioTemplate.entries.forEach { tpl ->
                            FilterChip(
                                selected = opts.template == tpl,
                                onClick = { onUpdateOptions(opts.copy(template = tpl)) },
                                label = { Text(tpl.label) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                FsCard("Branding & Logo Header") {
                    OutlinedTextField(
                        value = opts.reportTitle,
                        onValueChange = { onUpdateOptions(opts.copy(reportTitle = it)) },
                        label = { Text("Report Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = opts.clientSubtitle,
                        onValueChange = { onUpdateOptions(opts.copy(clientSubtitle = it)) },
                        label = { Text("Client Subtitle (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = opts.logoLabel,
                        onValueChange = { onUpdateOptions(opts.copy(logoLabel = it)) },
                        label = { Text("Logo / Brand Name (optional)") },
                        placeholder = { Text("e.g. Al-Noor Traders") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            3 -> {
                if (preview == null) {
                    EmptyDatasetBanner("Preview unavailable", "Go back to Step 1 and select content.", "Go to Step 1") {
                        onStepChange(1)
                    }
                } else {
                    FsCard("Export Preview · ${opts.format.label}") {
                        Text(preview.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Template: ${opts.template.label} · ${preview.rowCount} rows × ${preview.colCount} columns",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Included Sections:", style = MaterialTheme.typography.labelMedium)
                        preview.includedSections.forEach { s ->
                            Text("✓ $s", style = MaterialTheme.typography.bodySmall, color = StudioTheme.colors.success)
                        }
                    }

                    if (preview.kpiLines.isNotEmpty()) {
                        FsCard("KPI Summary Preview") {
                            preview.kpiLines.forEach { (k, v) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(k, style = MaterialTheme.typography.bodySmall)
                                    Text(v, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                    }

                    if (preview.categorySummaryLines.isNotEmpty()) {
                        FsCard("Category Summary Preview") {
                            preview.categorySummaryLines.forEach { (k, v) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(k, style = MaterialTheme.typography.bodySmall)
                                    Text(v, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                    }

                    if (preview.warnings.isNotEmpty()) {
                        FsCard("Notes & Warnings") {
                            preview.warnings.forEach { w ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StudioTheme.colors.warning, modifier = Modifier.size(18.dp))
                                    Text(w, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                FsCard("Ready to Save") {
                    Text("Format: ${opts.format.label} (.${opts.format.extension})", style = MaterialTheme.typography.titleSmall)
                    Text("Rows preserved: 100% (${frame.rowCount} rows × ${frame.colCount} columns)", style = MaterialTheme.typography.bodySmall)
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
                        val safe = opts.reportTitle.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Deliverable" }
                        exportLauncher.launch("$safe.${opts.format.extension}")
                    },
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("fs_export_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Exporting…" else "Export ${opts.format.label} (.${opts.format.extension})")
                }
            }
        }
    }
}

@Composable
private fun FsCard(title: String, content: @Composable () -> Unit) {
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
private fun SectionCheckRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
