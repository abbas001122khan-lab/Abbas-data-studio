package com.example.feature.cleaning

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.BlankHandling
import com.example.core.CleaningPlan
import com.example.core.DuplicateHandling
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.core.OutlierHandling
import com.example.core.PreviewApproveApplyCard
import com.example.core.SpaceCaseHandling
import com.example.core.StudioMath
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@Composable
fun CleaningModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onImportUri: (Uri) -> Unit,
    onCancelImport: () -> Unit,
    onLoadSample: () -> Unit,
    onSelectSheet: (String) -> Unit,
    onSetHeaderRow: (Int) -> Unit,
    onUpdatePlan: (CleaningPlan) -> Unit,
    onPreparePreview: () -> Unit,
    onApproveApply: () -> Unit,
    onUndo: () -> Unit
) {
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportUri(uri)
    }

    val step = state.activeStep.coerceIn(1, 5)
    val hasRows = state.importRawRows.isNotEmpty() || (state.activeProject?.workingFrame?.columns?.isNotEmpty() == true)

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Import XLSX / CSV",
            "Pick a spreadsheet from your device. We save a locked original copy that never changes.",
            "sales_2026.xlsx or orders.csv (UTF-8, UTF-16, Urdu supported)"
        )
        2 -> Triple(
            "Choose Sheet & Header",
            "Select the worksheet and tap the row that contains your column headers.",
            "Header Row #1: ID | Date | Region | Amount"
        )
        3 -> Triple(
            "Data Profile",
            "Inspect blanks, exact duplicates, extra spaces, wrong types, outliers, and exact totals.",
            "7 rows · 1 duplicate · 1 blank · Sum 2,300"
        )
        4 -> Triple(
            "Choose Cleaning Rules",
            "Decide exactly how to treat blanks, duplicates, spaces, types, and outliers. Nothing changes silently.",
            "Remove exact dups + Trim & Title Case + Keep blanks"
        )
        else -> Triple(
            "Review Log, Preview & Save",
            "Verify row counts and numeric totals before applying. You can always undo.",
            "6 rows · 5 amounts · Sum 2,000 · Mean 400 · Median 300"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "2. Cleaning",
        stepNumber = step,
        totalSteps = 5,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = when (step) {
            1 -> hasRows && !state.isBusy
            else -> true
        },
        nextLabel = when (step) {
            4 -> "Preview Changes"
            5 -> "Done"
            else -> "Next"
        },
        onBack = {
            if (step <= 1) onExitHome() else onStepChange(step - 1)
        },
        onNext = {
            when (step) {
                4 -> onPreparePreview()
                5 -> onExitHome()
                else -> onStepChange(step + 1)
            }
        },
        onExitHome = onExitHome
    ) {
        when (step) {
            1 -> {
                Button(
                    onClick = {
                        filePicker.launch(
                            arrayOf(
                                "text/csv",
                                "text/comma-separated-values",
                                "text/tab-separated-values",
                                "text/plain",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.ms-excel.sheet.macroEnabled.12"
                            )
                        )
                    },
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("cleaning_pick_file_button")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick XLSX or CSV File")
                }

                OutlinedButton(
                    onClick = onLoadSample,
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cleaning_load_sample_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load Known-Answer Sample (7 rows)")
                }

                if (state.isBusy) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text("Reading file safely...", modifier = Modifier.weight(1f))
                            OutlinedButton(
                                onClick = onCancelImport,
                                modifier = Modifier.height(48.dp).testTag("cleaning_cancel_import_btn")
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }

                state.activeProject?.originalFile?.let { orig ->
                    Surface(
                        color = StudioTheme.colors.successContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = StudioTheme.colors.success)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Original Locked: ${orig.fileName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "${orig.rowCountAtImport} rows · SHA-256 ${orig.sha256Short}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                if (state.importSheets.size > 1) {
                    Text("Select Worksheet", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.importSheets.forEach { sh ->
                            FilterChip(
                                selected = sh == state.importSelectedSheet,
                                onClick = { onSelectSheet(sh) },
                                label = { Text(sh) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }
                Text("Select Header Row (first 6 rows shown)", style = MaterialTheme.typography.titleSmall)
                state.importRawRows.take(6).forEachIndexed { rIdx, row ->
                    val isHeader = rIdx == state.importHeaderRowIdx
                    Surface(
                        color = if (isHeader) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isHeader) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        onClick = { onSetHeaderRow(rIdx) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "R${rIdx + 1}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isHeader) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                row.take(5).joinToString(" | ").ifBlank { "(empty)" },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isHeader) {
                                Text(
                                    "Header",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                val prof = state.cleaningProfile
                if (prof == null || prof.colCount == 0) {
                    EmptyDatasetBanner("No profile available", "Go back to Step 1 and import a dataset.")
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileStatBox("Rows", prof.rowCount.toString(), Modifier.weight(1f))
                        ProfileStatBox("Blanks", prof.totalBlankCells.toString(), Modifier.weight(1f))
                        ProfileStatBox("Dups", prof.exactDuplicateRows.toString(), Modifier.weight(1f))
                        ProfileStatBox("Spaces", prof.totalWhitespaceIssues.toString(), Modifier.weight(1f))
                    }
                    prof.summaryNotes.forEach { note ->
                        Text("• $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    prof.columns.forEach { col ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(col.name, style = MaterialTheme.typography.titleSmall)
                                    Text(col.inferredType.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(
                                    "Valid: ${col.nonBlankCount} · Blanks: ${col.blankCount} · Unique: ${col.uniqueCount} · Outliers: ${col.outlierCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (col.sum != null && col.mean != null && col.median != null) {
                                    Text(
                                        "Sum: ${StudioMath.formatCleanNumber(col.sum)} · Mean: ${StudioMath.formatCleanNumber(col.mean)} · Median: ${StudioMath.formatCleanNumber(col.median)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = StudioTheme.colors.success
                                    )
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                val plan = state.cleaningPlan
                RuleGroup("1. Blanks") {
                    BlankHandling.entries.forEach { opt ->
                        FilterChip(
                            selected = plan.blankHandling == opt,
                            onClick = { onUpdatePlan(plan.copy(blankHandling = opt)) },
                            label = { Text(opt.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                if (plan.blankHandling == BlankHandling.FILL_CUSTOM) {
                    OutlinedTextField(
                        value = plan.customBlankValue,
                        onValueChange = { onUpdatePlan(plan.copy(customBlankValue = it)) },
                        label = { Text("Custom fill value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                RuleGroup("2. Duplicates") {
                    DuplicateHandling.entries.forEach { opt ->
                        FilterChip(
                            selected = plan.duplicateHandling == opt,
                            onClick = { onUpdatePlan(plan.copy(duplicateHandling = opt)) },
                            label = { Text(opt.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                RuleGroup("3. Spaces & Text Casing") {
                    SpaceCaseHandling.entries.forEach { opt ->
                        FilterChip(
                            selected = plan.spaceCaseHandling == opt,
                            onClick = { onUpdatePlan(plan.copy(spaceCaseHandling = opt)) },
                            label = { Text(opt.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                RuleGroup("4. Outliers (1.5×IQR)") {
                    OutlierHandling.entries.forEach { opt ->
                        FilterChip(
                            selected = plan.outlierHandling == opt,
                            onClick = { onUpdatePlan(plan.copy(outlierHandling = opt)) },
                            label = { Text(opt.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Normalize wrong types (dates & currency)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = plan.fixWrongTypes,
                            onCheckedChange = { onUpdatePlan(plan.copy(fixWrongTypes = it)) }
                        )
                    }
                }
            }

            5 -> {
                val preview = state.cleaningPreview
                if (preview != null) {
                    PreviewApproveApplyCard(
                        preview = preview,
                        canUndo = state.activeProject?.undoStack?.isNotEmpty() == true,
                        onApproveApply = onApproveApply,
                        onUndo = onUndo,
                        applyButtonLabel = "Approve & Apply Clean"
                    )
                } else {
                    EmptyDatasetBanner(
                        title = "Cleaning applied or ready",
                        message = "Tap 'Refresh Preview' to review exact row counts & totals, or Undo the last change.",
                        actionLabel = "Refresh Preview",
                        onAction = onPreparePreview
                    )
                }

                val log = state.activeProject?.auditLog.orEmpty()
                if (log.isNotEmpty()) {
                    Text("Change Audit Log (${log.size})", style = MaterialTheme.typography.titleSmall)
                    log.takeLast(8).reversed().forEach { e ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("${e.actionTitle} (${e.beforeRows} → ${e.afterRows} rows)", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                Text(e.treatmentNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(e.totalsSummary, style = MaterialTheme.typography.labelSmall, color = StudioTheme.colors.success)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleGroup(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            chips()
        }
    }
}

@Composable
private fun ProfileStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
