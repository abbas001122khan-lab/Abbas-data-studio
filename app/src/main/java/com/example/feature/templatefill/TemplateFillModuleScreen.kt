package com.example.feature.templatefill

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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.core.StudioMath
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplateFillModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onImportTemplateUri: (Uri) -> Unit,
    onUpdateMapping: (PlaceholderMapping) -> Unit,
    onFillTemplateCopy: () -> Unit,
    onSaveFilledCopyToUri: (Uri) -> Unit
) {
    val frame = state.activeProject?.workingFrame
    val cols = frame?.columns.orEmpty()
    val hasData = frame != null && cols.isNotEmpty() && frame.rows.isNotEmpty()
    val inspection = state.templateInspection
    val mappings = state.templateMappings
    val report = state.templateFillReport
    val totalSteps = 6
    val step = state.activeStep.coerceIn(1, totalSteps)

    val pickTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportTemplateUri(uri)
    }

    val saveCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) onSaveFilledCopyToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Confirm Source Dataset",
            "Verify the shared dataset whose values will fill your Excel template copy.",
            "6 rows, Amount sum = 2,000"
        )
        2 -> Triple(
            "Import .xlsx Template",
            "Choose a Microsoft Excel (.xlsx) template containing {{placeholders}}. The original file is never modified.",
            "Cells like {{total_sales}} or {{region_name}}"
        )
        3 -> Triple(
            "Review Detected Structure",
            "Check every detected {{placeholder}}, formula, chart, style, and pivot table. Untouched XML parts stay intact.",
            "3 placeholders · 2 formulas · 1 chart preserved"
        )
        4 -> Triple(
            "Approve Placeholder Mapping",
            "Map each {{placeholder}} to a dataset column + aggregation (Sum, Avg, Count, Median, First) or custom text.",
            "{{total_sales}} → Sum of Amount"
        )
        5 -> Triple(
            "Fill Copy & Preservation Report",
            "Generate a filled copy safely. Review replaced values, unmapped tags, and any Excel refresh limitations.",
            "Pivot cache refreshes in Excel via Data → Refresh All"
        )
        else -> Triple(
            "Compare Totals & Export",
            "Reconcile source dataset totals against filled values, then save the filled .xlsx copy.",
            "Source Amount sum (2,000) == Filled {{total_sales}} (2,000)"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "6. Template Fill",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = when (step) {
            1 -> hasData
            2 -> inspection != null && inspection.error == null
            5 -> report != null
            else -> true
        },
        nextLabel = when (step) {
            4 -> "Fill Copy"
            totalSteps -> "Done"
            else -> "Next"
        },
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = {
            when (step) {
                4 -> onFillTemplateCopy()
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
                TplCard("Active Source Dataset") {
                    Text(
                        "${state.activeProject?.name.orEmpty()} · ${frame.rowCount} rows × ${frame.colCount} columns",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        StudioMath.computeTotalsLine(frame),
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTheme.colors.success
                    )
                    Text(
                        "Columns: ${cols.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            2 -> {
                TplCard("Select Excel Template (.xlsx)") {
                    Text(
                        "We copy your template into project storage first. Your original template file is never overwritten.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            pickTemplateLauncher.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.ms-excel.sheet.macroEnabled.12"
                                )
                            )
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("template_pick_button")
                    ) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (state.isBusy) "Inspecting…" else "Pick .xlsx Template")
                    }
                    if (inspection != null && inspection.error == null) {
                        Surface(
                            color = StudioTheme.colors.successContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = StudioTheme.colors.success)
                                Text(
                                    "Loaded: ${inspection.templateFileName} (${inspection.placeholders.size} placeholders)",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                if (inspection == null) {
                    EmptyDatasetBanner("No template imported", "Return to Step 2 and pick an .xlsx template.", "Go to Step 2") {
                        onStepChange(2)
                    }
                } else {
                    TplCard("Preservation Inventory") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CountPill("Formulas", inspection.formulaCount.toString(), Modifier.weight(1f))
                            CountPill("Charts", inspection.chartCount.toString(), Modifier.weight(1f))
                            CountPill("Pivots", inspection.pivotCount.toString(), Modifier.weight(1f))
                            CountPill("Styles", if (inspection.hasStyles) "Yes" else "No", Modifier.weight(1f))
                        }
                        Text(
                            "Sheets: ${inspection.sheetNames.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    TplCard("Detected {{placeholders}} (${inspection.placeholders.size})") {
                        if (inspection.placeholders.isEmpty()) {
                            Text(
                                "No {{placeholder}} tokens found in this template.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            inspection.placeholders.forEach { ph ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        ph.token,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        ph.locations.joinToString(", ") { it.substringAfterLast('/') },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                            }
                        }
                    }

                    if (inspection.notes.isNotEmpty()) {
                        TplCard("Inspection Notes") {
                            inspection.notes.forEach { n ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(n, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                if (mappings.isEmpty()) {
                    TplCard("No Placeholders to Map") {
                        Text(
                            "No {{placeholder}} tokens were detected. You can still proceed to create a preserved copy.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else {
                    mappings.forEach { m ->
                        TplCard("Mapping: ${m.token}") {
                            Text("Source Column", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                cols.forEach { col ->
                                    FilterChip(
                                        selected = m.sourceColumn == col && m.agg != PlaceholderAgg.STATIC,
                                        onClick = {
                                            val nextAgg = if (m.agg == PlaceholderAgg.STATIC) PlaceholderAgg.SUM else m.agg
                                            onUpdateMapping(m.copy(sourceColumn = col, agg = nextAgg))
                                        },
                                        label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.height(48.dp)
                                    )
                                }
                            }
                            Text("Value Type", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PlaceholderAgg.entries.forEach { agg ->
                                    FilterChip(
                                        selected = m.agg == agg,
                                        onClick = { onUpdateMapping(m.copy(agg = agg)) },
                                        label = { Text(agg.label) },
                                        modifier = Modifier.height(48.dp)
                                    )
                                }
                            }
                            if (m.agg == PlaceholderAgg.STATIC) {
                                OutlinedTextField(
                                    value = m.customText,
                                    onValueChange = { onUpdateMapping(m.copy(customText = it)) },
                                    label = { Text("Custom Text") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onFillTemplateCopy,
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("template_fill_copy_button")
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Filling Copy…" else "Fill Template Copy")
                }
            }

            5 -> {
                if (report == null) {
                    EmptyDatasetBanner("Copy not generated yet", "Approve mappings on Step 4 to fill a copy.", "Go to Step 4") {
                        onStepChange(4)
                    }
                } else {
                    TplCard("Replaced Tokens (${report.replacedTokens.size})") {
                        if (report.replacedTokens.isEmpty()) {
                            Text("No placeholders were replaced.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            report.replacedTokens.forEach { (tok, valStr) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(tok, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    Text(valStr, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                    }

                    TplCard("Preserved Excel Parts (Copied Verbatim)") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CountPill("Formulas", report.preservedFormulaCount.toString(), Modifier.weight(1f))
                            CountPill("Charts", report.preservedChartCount.toString(), Modifier.weight(1f))
                            CountPill("Pivots", report.preservedPivotCount.toString(), Modifier.weight(1f))
                            CountPill("Styles", if (report.preservedStyles) "Yes" else "No", Modifier.weight(1f))
                        }
                    }

                    if (report.limitations.isNotEmpty()) {
                        TplCard("Unmapped & Limitations Report") {
                            report.limitations.forEach { lim ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = StudioTheme.colors.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(lim, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            6 -> {
                if (report == null) {
                    EmptyDatasetBanner("No filled copy ready", "Run Step 4 → Fill Copy first.", "Go to Step 4") {
                        onStepChange(4)
                    }
                } else {
                    TplCard("Source Totals vs Filled Values") {
                        if (report.sourceTotals.isNotEmpty()) {
                            Text("Source Dataset Sums", style = MaterialTheme.typography.labelMedium)
                            report.sourceTotals.forEach { (col, total) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(col, style = MaterialTheme.typography.bodySmall)
                                    Text(StudioMath.formatCleanNumber(total), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                        if (report.filledNumericValues.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text("Filled Template Numeric Tokens", style = MaterialTheme.typography.labelMedium)
                            report.filledNumericValues.forEach { (tok, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(tok, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    Text(StudioMath.formatCleanNumber(v), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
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
                            val base = inspection?.templateFileName?.substringBeforeLast('.') ?: "Template"
                            saveCopyLauncher.launch("${base}_filled.xlsx")
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("template_export_copy_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Filled Copy (.xlsx)")
                    }

                    OutlinedButton(
                        onClick = { onStepChange(4) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Adjust Mappings")
                    }
                }
            }
        }
    }
}

@Composable
private fun TplCard(title: String, content: @Composable () -> Unit) {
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
private fun CountPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
