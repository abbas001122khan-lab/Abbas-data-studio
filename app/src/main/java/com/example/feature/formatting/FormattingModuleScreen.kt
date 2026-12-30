package com.example.feature.formatting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ColumnFormatRule
import com.example.core.CurrencyFormatChoice
import com.example.core.DateFormatChoice
import com.example.core.EmptyDatasetBanner
import com.example.core.FormattingTemplate
import com.example.core.MergeColumnsOp
import com.example.core.ModuleStepScaffold
import com.example.core.NumberFormatChoice
import com.example.core.PreviewApproveApplyCard
import com.example.core.SplitColumnOp
import com.example.core.TextFormatChoice
import com.example.ui.workspace.WorkspaceUiState

@Composable
fun FormattingModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onToggleColumn: (String) -> Unit,
    onUpdateRule: (ColumnFormatRule) -> Unit,
    onUpdateRename: (oldName: String, newName: String) -> Unit,
    onUpdateSplit: (SplitColumnOp?) -> Unit,
    onUpdateMerge: (MergeColumnsOp?) -> Unit,
    onPreparePreview: () -> Unit,
    onApproveApply: () -> Unit,
    onUndo: () -> Unit,
    onSaveTemplate: (String) -> Unit,
    onLoadTemplate: (FormattingTemplate) -> Unit
) {
    val frame = state.activeProject?.workingFrame
    val cols = frame?.columns.orEmpty()
    val step = state.activeStep.coerceIn(1, 4)

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Choose Columns",
            "Tick the columns you want to format, or apply a saved formatting template.",
            "Date, Region, Amount"
        )
        2 -> Triple(
            "Date, Number, Currency & Text",
            "Set display formats for each selected column. Blanks stay blank.",
            "2026-03-15 → 15 Mar 2026 · 1250 → Rs. 1,250.00"
        )
        3 -> Triple(
            "Split, Merge & Rename",
            "Optionally split one column by delimiter, merge two columns, or rename headers.",
            "Split 'Full Name' by space into First & Last"
        )
        else -> Triple(
            "Preview, Save & Template",
            "Review every change before applying, then save your rules as a reusable template.",
            "Save as 'Monthly Sales Format'"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "3. Formatting",
        stepNumber = step,
        totalSteps = 4,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = cols.isNotEmpty() || step == 4,
        nextLabel = when (step) {
            3 -> "Preview Changes"
            4 -> "Done"
            else -> "Next"
        },
        onBack = {
            if (step <= 1) onExitHome() else onStepChange(step - 1)
        },
        onNext = {
            when (step) {
                3 -> onPreparePreview()
                4 -> onExitHome()
                else -> onStepChange(step + 1)
            }
        },
        onExitHome = onExitHome
    ) {
        if (cols.isEmpty()) {
            EmptyDatasetBanner(
                title = "No dataset loaded yet",
                message = "Enter records in Module 1 (Data Entry) or import a file in Module 2 (Cleaning) first.",
                actionLabel = "Back to Home",
                onAction = onExitHome
            )
            return@ModuleStepScaffold
        }

        when (step) {
            1 -> {
                if (state.templates.isNotEmpty()) {
                    Text("Saved Templates", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.templates.forEach { tpl ->
                            OutlinedButton(
                                onClick = { onLoadTemplate(tpl) },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Apply: ${tpl.name}")
                            }
                        }
                    }
                }
                cols.forEach { col ->
                    val checked = col in state.formattingSelectedCols
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        onClick = { onToggleColumn(col) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleColumn(col) })
                            Text(col, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            2 -> {
                state.formattingSelectedCols.forEach { col ->
                    val rule = state.formattingRules[col] ?: ColumnFormatRule(col)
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
                            Text(col, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            ChipRow("Date", DateFormatChoice.entries.map { it.label to (rule.dateFormat == it) }) { idx ->
                                onUpdateRule(rule.copy(dateFormat = DateFormatChoice.entries[idx]))
                            }
                            ChipRow("Number", NumberFormatChoice.entries.map { it.label to (rule.numberFormat == it) }) { idx ->
                                onUpdateRule(rule.copy(numberFormat = NumberFormatChoice.entries[idx]))
                            }
                            ChipRow("Currency", CurrencyFormatChoice.entries.map { it.label to (rule.currencyFormat == it) }) { idx ->
                                onUpdateRule(rule.copy(currencyFormat = CurrencyFormatChoice.entries[idx]))
                            }
                            ChipRow("Text", TextFormatChoice.entries.map { it.label to (rule.textFormat == it) }) { idx ->
                                onUpdateRule(rule.copy(textFormat = TextFormatChoice.entries[idx]))
                            }
                        }
                    }
                }
            }

            3 -> {
                // Rename columns
                Text("Rename Columns (optional)", style = MaterialTheme.typography.titleSmall)
                cols.forEach { col ->
                    OutlinedTextField(
                        value = state.formattingRenames[col] ?: col,
                        onValueChange = { onUpdateRename(col, it) },
                        label = { Text("Header: $col") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Split Column
                var splitSrc by remember { mutableStateOf(state.formattingSplit?.sourceColumn ?: cols.first()) }
                var splitDelim by remember { mutableStateOf(state.formattingSplit?.delimiter ?: " ") }
                var splitFirst by remember { mutableStateOf(state.formattingSplit?.firstName ?: "Part1") }
                var splitSecond by remember { mutableStateOf(state.formattingSplit?.secondName ?: "Part2") }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Split Column (optional)", style = MaterialTheme.typography.titleSmall)
                        ChipRow("Source", cols.map { it to (it == splitSrc) }) { idx -> splitSrc = cols[idx] }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(splitDelim, { splitDelim = it }, label = { Text("Delimiter") }, singleLine = true, modifier = Modifier.weight(0.7f))
                            OutlinedTextField(splitFirst, { splitFirst = it }, label = { Text("First Col") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(splitSecond, { splitSecond = it }, label = { Text("Second Col") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onUpdateSplit(SplitColumnOp(splitSrc, splitDelim, splitFirst, splitSecond)) },
                                modifier = Modifier.height(48.dp)
                            ) { Text("Queue Split") }
                            if (state.formattingSplit != null) {
                                OutlinedButton(onClick = { onUpdateSplit(null) }, modifier = Modifier.height(48.dp)) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }

                // Merge Columns
                if (cols.size >= 2) {
                    var mergeA by remember { mutableStateOf(state.formattingMerge?.firstColumn ?: cols[0]) }
                    var mergeB by remember { mutableStateOf(state.formattingMerge?.secondColumn ?: cols[1]) }
                    var mergeSep by remember { mutableStateOf(state.formattingMerge?.separator ?: " - ") }
                    var mergeName by remember { mutableStateOf(state.formattingMerge?.targetName ?: "Combined") }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Merge Two Columns (optional)", style = MaterialTheme.typography.titleSmall)
                            ChipRow("First", cols.map { it to (it == mergeA) }) { idx -> mergeA = cols[idx] }
                            ChipRow("Second", cols.map { it to (it == mergeB) }) { idx -> mergeB = cols[idx] }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(mergeSep, { mergeSep = it }, label = { Text("Separator") }, singleLine = true, modifier = Modifier.weight(0.7f))
                                OutlinedTextField(mergeName, { mergeName = it }, label = { Text("New Column") }, singleLine = true, modifier = Modifier.weight(1.3f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onUpdateMerge(MergeColumnsOp(mergeA, mergeB, mergeSep, mergeName, dropOriginals = false)) },
                                    modifier = Modifier.height(48.dp)
                                ) { Text("Queue Merge") }
                                if (state.formattingMerge != null) {
                                    OutlinedButton(onClick = { onUpdateMerge(null) }, modifier = Modifier.height(48.dp)) {
                                        Text("Clear")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                val preview = state.formattingPreview
                if (preview != null) {
                    PreviewApproveApplyCard(
                        preview = preview,
                        canUndo = state.activeProject?.undoStack?.isNotEmpty() == true,
                        onApproveApply = onApproveApply,
                        onUndo = onUndo,
                        applyButtonLabel = "Approve & Apply Format"
                    )
                } else {
                    EmptyDatasetBanner(
                        title = "Formatting applied or ready",
                        message = "Tap 'Refresh Preview' to review exact changes before saving.",
                        actionLabel = "Refresh Preview",
                        onAction = onPreparePreview
                    )
                }

                var tplName by remember { mutableStateOf("") }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Save as Reusable Template", style = MaterialTheme.typography.titleSmall)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = tplName,
                                onValueChange = { tplName = it },
                                label = { Text("Template name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("formatting_template_name_input")
                            )
                            Button(
                                onClick = {
                                    onSaveTemplate(tplName)
                                    tplName = ""
                                },
                                modifier = Modifier.height(48.dp).testTag("formatting_save_template_btn")
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipRow(
    label: String,
    items: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEachIndexed { idx, (text, selected) ->
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(idx) },
                    label = { Text(text) },
                    modifier = Modifier.height(48.dp)
                )
            }
        }
    }
}
