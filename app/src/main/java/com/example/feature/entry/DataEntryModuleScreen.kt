package com.example.feature.entry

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.EmptyDatasetBanner
import com.example.core.FieldRule
import com.example.core.FieldType
import com.example.core.ModuleStepScaffold
import com.example.core.PlainError
import com.example.core.PreviewApproveApplyCard
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@Composable
fun DataEntryModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onUpdateRules: (List<FieldRule>) -> Unit,
    onUpdateRows: (List<List<String>>) -> Unit,
    onPreparePreview: (removeExactDups: Boolean) -> Unit,
    onApproveApply: () -> Unit,
    onUndo: () -> Unit,
    onUploadFileUri: (Uri) -> Unit = {}
) {
    val rules = state.entryDraftRules
    val rows = state.entryDraftRows
    val step = state.activeStep.coerceIn(1, 5)
    var removeDupsOnSave by remember { mutableStateOf(true) }
    var useGridMode by remember { mutableStateOf(false) }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Create Fields",
            "Define the columns you want to collect for this client dataset.",
            "ID, Date, Region, Amount"
        )
        2 -> Triple(
            "Set Types & Rules",
            "Pick each field's data type and turn on Required, Unique, or Min/Max limits.",
            "ID = Unique Number, Date = Date, Amount = Currency (min 0)"
        )
        3 -> Triple(
            "Enter Records (Form or Grid)",
            "Add rows using the guided Form or switch to Grid view to edit cells directly.",
            "2026-03-01, North, Rs. 1,000"
        )
        4 -> Triple(
            "Check Duplicates & Errors",
            "Review any rule violations or exact duplicate rows before saving.",
            "Exact duplicate row #4 matches row #3"
        )
        else -> Triple(
            "Preview, Approve & Save",
            "Compare before/after row counts and totals, then approve to update the shared dataset.",
            "6 rows · 5 amounts · Sum 2,000"
        )
    }

    val localError = when {
        step == 1 && rules.isEmpty() -> PlainError(
            title = "Add at least one field",
            message = "You need at least 1 column before setting rules or entering rows.",
            suggestedFix = "Type a field name like 'Name' or 'Amount' and tap Add Field."
        )
        else -> state.error
    }

    ModuleStepScaffold(
        moduleTitle = "1. Data Entry",
        stepNumber = step,
        totalSteps = 5,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = localError,
        onDismissError = onDismissError,
        canGoNext = when (step) {
            1, 2 -> rules.isNotEmpty()
            else -> true
        },
        nextLabel = when (step) {
            4 -> "Preview Save"
            5 -> "Done"
            else -> "Next"
        },
        onBack = {
            if (step <= 1) onExitHome() else onStepChange(step - 1)
        },
        onNext = {
            when (step) {
                4 -> onPreparePreview(removeDupsOnSave)
                5 -> onExitHome()
                else -> onStepChange(step + 1)
            }
        },
        onExitHome = onExitHome
    ) {
        when (step) {
            1 -> StepCreateFields(
                rules = rules,
                onUpdateRules = onUpdateRules,
                onUploadFileUri = onUploadFileUri,
                uploadedFileName = state.activeProject?.originalFile?.fileName,
                isBusy = state.isBusy
            )
            2 -> StepTypesAndRules(rules, onUpdateRules)
            3 -> StepFormOrGrid(
                rules = rules,
                rows = rows,
                useGridMode = useGridMode,
                onToggleMode = { useGridMode = it },
                onUpdateRows = onUpdateRows
            )
            4 -> StepCheckDuplicates(
                rules = rules,
                rows = rows,
                removeDupsOnSave = removeDupsOnSave,
                onToggleRemoveDups = { removeDupsOnSave = it },
                onDeleteRow = { idx -> onUpdateRows(rows.filterIndexed { i, _ -> i != idx }) }
            )
            5 -> {
                val preview = state.entryPreview
                if (preview != null) {
                    PreviewApproveApplyCard(
                        preview = preview,
                        canUndo = state.activeProject?.undoStack?.isNotEmpty() == true,
                        onApproveApply = onApproveApply,
                        onUndo = onUndo,
                        applyButtonLabel = "Approve & Save"
                    )
                } else {
                    EmptyDatasetBanner(
                        title = "Ready to preview",
                        message = "Tap 'Refresh Preview' or go back to edit records. Your original file is never touched.",
                        actionLabel = "Refresh Preview",
                        onAction = { onPreparePreview(removeDupsOnSave) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StepCreateFields(
    rules: List<FieldRule>,
    onUpdateRules: (List<FieldRule>) -> Unit,
    onUploadFileUri: (Uri) -> Unit,
    uploadedFileName: String?,
    isBusy: Boolean
) {
    var newFieldName by remember { mutableStateOf("") }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onUploadFileUri(uri) }

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Upload Your File (Fastest Start)", style = MaterialTheme.typography.titleSmall)
            Text(
                uploadedFileName?.let { "Current file: $it (original locked safely)" }
                    ?: "Upload CSV, XLSX, PDF, DOCX, or TXT to analyze right away. Or create fields manually below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    filePicker.launch(
                        arrayOf(
                            "text/csv",
                            "text/comma-separated-values",
                            "text/plain",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/vnd.ms-excel",
                            "application/pdf",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "*/*"
                        )
                    )
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("entry_upload_file_button")
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBusy) "Reading file…" else "Upload File (CSV / XLSX / PDF)")
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = newFieldName,
            onValueChange = { newFieldName = it },
            label = { Text("New field name") },
            placeholder = { Text("e.g. Amount") },
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("entry_new_field_input")
        )
        Button(
            onClick = {
                val clean = newFieldName.trim()
                if (clean.isNotEmpty() && rules.none { it.name.equals(clean, ignoreCase = true) }) {
                    onUpdateRules(rules + FieldRule(name = clean))
                    newFieldName = ""
                }
            },
            modifier = Modifier
                .height(48.dp)
                .testTag("entry_add_field_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Add")
        }
    }

    if (rules.isEmpty()) {
        OutlinedButton(
            onClick = {
                onUpdateRules(
                    listOf(
                        FieldRule("ID", FieldType.NUMBER, required = true, unique = true),
                        FieldRule("Date", FieldType.DATE, required = true),
                        FieldRule("Region", FieldType.TEXT, required = true),
                        FieldRule("Amount", FieldType.CURRENCY, minValue = 0.0)
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("entry_quick_sales_schema")
        ) {
            Text("Quick-Start: ID, Date, Region, Amount")
        }
    }

    rules.forEachIndexed { idx, field ->
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${idx + 1}. ${field.name}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = field.type.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = { onUpdateRules(rules.filterIndexed { i, _ -> i != idx }) }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove field")
                }
            }
        }
    }
}

@Composable
private fun StepTypesAndRules(
    rules: List<FieldRule>,
    onUpdateRules: (List<FieldRule>) -> Unit
) {
    rules.forEachIndexed { idx, rule ->
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(rule.name, style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FieldType.entries.forEach { t ->
                        FilterChip(
                            selected = rule.type == t,
                            onClick = {
                                onUpdateRules(rules.toMutableList().apply { set(idx, rule.copy(type = t)) })
                            },
                            label = { Text(t.label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = rule.required,
                            onCheckedChange = {
                                onUpdateRules(rules.toMutableList().apply { set(idx, rule.copy(required = it)) })
                            }
                        )
                        Text("Required", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = rule.unique,
                            onCheckedChange = {
                                onUpdateRules(rules.toMutableList().apply { set(idx, rule.copy(unique = it)) })
                            }
                        )
                        Text("Unique", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (rule.type == FieldType.NUMBER || rule.type == FieldType.CURRENCY || rule.type == FieldType.PERCENT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = rule.minValue?.toString().orEmpty(),
                            onValueChange = { txt ->
                                val v = txt.toDoubleOrNull()
                                onUpdateRules(rules.toMutableList().apply { set(idx, rule.copy(minValue = v)) })
                            },
                            label = { Text("Min") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = rule.maxValue?.toString().orEmpty(),
                            onValueChange = { txt ->
                                val v = txt.toDoubleOrNull()
                                onUpdateRules(rules.toMutableList().apply { set(idx, rule.copy(maxValue = v)) })
                            },
                            label = { Text("Max") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepFormOrGrid(
    rules: List<FieldRule>,
    rows: List<List<String>>,
    useGridMode: Boolean,
    onToggleMode: (Boolean) -> Unit,
    onUpdateRows: (List<List<String>>) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !useGridMode,
            onClick = { onToggleMode(false) },
            label = { Text("Form Entry") },
            modifier = Modifier.height(48.dp)
        )
        FilterChip(
            selected = useGridMode,
            onClick = { onToggleMode(true) },
            label = { Text("Grid View (${rows.size})") },
            modifier = Modifier.height(48.dp)
        )
    }

    if (!useGridMode) {
        val draft = remember(rules.size) {
            mutableStateListOf<String>().apply { repeat(rules.size) { add(rules[it].defaultValue) } }
        }
        var formError by remember { mutableStateOf<String?>(null) }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rules.forEachIndexed { idx, rule ->
                    OutlinedTextField(
                        value = draft.getOrNull(idx).orEmpty(),
                        onValueChange = { if (idx < draft.size) draft[idx] = it },
                        label = { Text("${rule.name} (${rule.type.label}${if (rule.required) " *" else ""})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                formError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        val candidate = draft.toList()
                        val issues = EntryEngine.validateRow(rules, candidate, rows)
                        if (issues.isNotEmpty()) {
                            formError = issues.first().reason + " Fix: " + issues.first().suggestedFix
                        } else {
                            formError = null
                            onUpdateRows(rows + listOf(candidate))
                            for (i in draft.indices) draft[i] = rules[i].defaultValue
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("entry_add_row_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Row (Total: ${rows.size})")
                }
            }
        }
    } else {
        if (rows.isEmpty()) {
            EmptyDatasetBanner(
                title = "No rows yet",
                message = "Switch to Form Entry or tap 'Add Empty Row' to type directly in the grid.",
                actionLabel = "Add Empty Row",
                onAction = { onUpdateRows(listOf(List(rules.size) { "" })) }
            )
        } else {
            Column(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("#", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(34.dp))
                    rules.forEach { r ->
                        Text(r.name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.width(124.dp))
                    }
                    Spacer(modifier = Modifier.width(48.dp))
                }
                rows.take(50).forEachIndexed { rIdx, row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${rIdx + 1}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(34.dp))
                        rules.indices.forEach { cIdx ->
                            OutlinedTextField(
                                value = row.getOrNull(cIdx).orEmpty(),
                                onValueChange = { txt ->
                                    val copy = rows.map { it.toMutableList() }.toMutableList()
                                    while (copy[rIdx].size < rules.size) copy[rIdx].add("")
                                    copy[rIdx][cIdx] = txt
                                    onUpdateRows(copy.map { it.toList() })
                                },
                                singleLine = true,
                                modifier = Modifier.width(124.dp)
                            )
                        }
                        IconButton(onClick = { onUpdateRows(rows.filterIndexed { i, _ -> i != rIdx }) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete row")
                        }
                    }
                }
            }
            if (rows.size > 50) {
                Text(
                    "Showing first 50 of ${rows.size} rows for smooth editing. All ${rows.size} rows are preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = { onUpdateRows(rows + listOf(List(rules.size) { "" })) },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Add Blank Row")
            }
        }
    }
}

@Composable
private fun StepCheckDuplicates(
    rules: List<FieldRule>,
    rows: List<List<String>>,
    removeDupsOnSave: Boolean,
    onToggleRemoveDups: (Boolean) -> Unit,
    onDeleteRow: (Int) -> Unit
) {
    val dupIndices = remember(rows) { EntryEngine.findDuplicateRowIndices(rows) }
    val issues = remember(rules, rows) { EntryEngine.validateAllRows(rules, rows) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Exact Duplicate Rows: ${dupIndices.size}", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Validation Issues: ${issues.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (issues.isEmpty()) StudioTheme.colors.success else StudioTheme.colors.warning
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Auto-drop dups", style = MaterialTheme.typography.bodySmall)
                Switch(checked = removeDupsOnSave, onCheckedChange = onToggleRemoveDups)
            }
        }
    }

    dupIndices.forEach { idx ->
        Surface(
            color = StudioTheme.colors.warningContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StudioTheme.colors.warning)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Row ${idx + 1} is an exact duplicate: ${rows[idx].joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onDeleteRow(idx) }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete duplicate")
                }
            }
        }
    }

    issues.take(15).forEach { issue ->
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    "Row ${issue.rowIndex + 1} · ${issue.column}: ${issue.reason}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    "Fix: ${issue.suggestedFix}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}
