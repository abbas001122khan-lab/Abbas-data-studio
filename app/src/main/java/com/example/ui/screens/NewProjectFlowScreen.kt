package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.PromptEntity
import com.example.data.SmartMemoryEntity
import com.example.data.parsers.IntakeParseResult
import com.example.model.DataSummary
import com.example.model.StudioProject
import com.example.model.WorkflowStep
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StudioCard
import com.example.ui.theme.StudioTheme
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewProjectFlowScreen(
    step: WorkflowStep,
    project: StudioProject,
    intakeResult: IntakeParseResult?,
    summary: DataSummary?,
    returningMemory: SmartMemoryEntity?,
    prompts: List<PromptEntity>,
    isBusy: Boolean,
    onBack: () -> Unit,
    onCheckClient: (String) -> Unit,
    onSaveClientDetails: (String, String, Double) -> Unit,
    onFilePicked: (android.net.Uri) -> Unit,
    onSelectSheet: (String) -> Unit,
    onApplySuggestedPrice: (Int) -> Unit,
    onUpdateInstructions: (String) -> Unit,
    onGoToStep: (WorkflowStep) -> Unit
) {
    val strings = StudioTheme.strings
    BackHandler(onBack = onBack)

    val stepNumber = when (step) {
        WorkflowStep.NEW_CLIENT -> 1
        WorkflowStep.NEW_UPLOAD -> 2
        WorkflowStep.NEW_SUMMARY -> 3
        WorkflowStep.NEW_INSTRUCTIONS -> 4
        else -> 1
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onFilePicked(uri)
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val combined = if (project.instructions.isBlank()) spoken else "${project.instructions} $spoken"
                onUpdateInstructions(combined)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + step indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backBtn)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (step) {
                        WorkflowStep.NEW_CLIENT -> strings.stepClientDetails
                        WorkflowStep.NEW_UPLOAD -> strings.stepUploadFile
                        WorkflowStep.NEW_SUMMARY -> strings.stepDataSummary
                        else -> strings.stepInstructions
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "Step $stepNumber of 4",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        LinearProgressIndicator(
            progress = { stepNumber / 4f },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (step) {
                WorkflowStep.NEW_CLIENT -> {
                    item {
                        var clientName by remember(project.id) { mutableStateOf(project.clientName) }
                        var orderNo by remember(project.id) { mutableStateOf(project.fiverrOrderNo) }
                        var amountText by remember(project.id) {
                            mutableStateOf(if (project.amountUsd > 0) String.format(Locale.ROOT, "%.0f", project.amountUsd) else "")
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            StudioCard {
                                OutlinedTextField(
                                    value = clientName,
                                    onValueChange = {
                                        clientName = it
                                        onCheckClient(it)
                                    },
                                    label = { Text(strings.clientNameLabel) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("client_name_input")
                                )
                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = orderNo,
                                    onValueChange = { orderNo = it },
                                    label = { Text(strings.orderNumberLabel) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("order_number_input")
                                )
                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = amountText,
                                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text(strings.orderAmountLabel) },
                                    prefix = { Text("$") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("order_amount_input")
                                )
                            }

                            if (returningMemory != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Column {
                                            Text(strings.returningClientDetected, style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                "Orders: ${returningMemory.orderCount} • Pref: ${returningMemory.preferredWorkMode}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            PrimaryActionButton(
                                text = "${strings.continueBtn} →",
                                enabled = clientName.isNotBlank(),
                                onClick = {
                                    onSaveClientDetails(
                                        clientName,
                                        orderNo,
                                        amountText.toDoubleOrNull() ?: 0.0
                                    )
                                },
                                testTag = "step1_continue_button"
                            )
                        }
                    }
                }

                WorkflowStep.NEW_UPLOAD -> {
                    item {
                        StudioCard(
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "text/csv",
                                        "text/comma-separated-values",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/octet-stream",
                                        "*/*"
                                    )
                                )
                            },
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.testTag("upload_file_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator()
                                } else {
                                    Icon(
                                        Icons.Outlined.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = strings.tapToUpload,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = strings.uploadHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    if (project.originalFileName.isNotBlank()) {
                        item {
                            StudioCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StudioTheme.colors.success)
                                    Column {
                                        Text(project.originalFileName, style = MaterialTheme.typography.titleMedium)
                                        Text("Sacred original copy saved securely on device", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    if (intakeResult != null && intakeResult.availableSheets.size > 1) {
                        item {
                            StudioCard {
                                Text(strings.selectSheet, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    intakeResult.availableSheets.forEach { sheet ->
                                        FilterChip(
                                            selected = intakeResult.selectedSheet == sheet,
                                            onClick = { onSelectSheet(sheet) },
                                            label = { Text(sheet) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (project.originalFileName.isNotBlank()) {
                        item {
                            PrimaryActionButton(
                                text = "${strings.continueBtn} →",
                                onClick = { onGoToStep(WorkflowStep.NEW_SUMMARY) },
                                testTag = "step2_continue_button"
                            )
                        }
                    }
                }

                WorkflowStep.NEW_SUMMARY -> {
                    if (project.isDocxTextOnly) {
                        item {
                            StudioCard {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(strings.docxNotice, style = MaterialTheme.typography.titleMedium)
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    project.docxExtractedText.ifBlank { "(No readable text found in DOCX.)" },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    } else if (summary != null) {
                        // Multi-sheet quick switch
                        if (intakeResult != null && intakeResult.availableSheets.size > 1) {
                            item {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    intakeResult.availableSheets.forEach { sheet ->
                                        FilterChip(
                                            selected = intakeResult.selectedSheet == sheet,
                                            onClick = { onSelectSheet(sheet) },
                                            label = { Text(sheet) }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(strings.stepDataSummary, style = MaterialTheme.typography.titleLarge)
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (summary.qualityScore >= 80) StudioTheme.colors.successContainer else StudioTheme.colors.warningContainer
                                    ) {
                                        Text(
                                            "${strings.qualityScoreLabel}: ${summary.qualityScore}/100",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (summary.qualityScore >= 80) StudioTheme.colors.success else StudioTheme.colors.warning,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                SummaryRow(strings.rowsLabel, summary.rowCount.toString())
                                SummaryRow(strings.colsLabel, summary.colCount.toString())
                                SummaryRow(strings.domainLabel, summary.domain)
                            }
                        }

                        // Suggested Price card
                        item {
                            StudioCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(strings.suggestedPrice, style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            "$${summary.suggestedPriceUsd}",
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    TextButton(onClick = { onApplySuggestedPrice(summary.suggestedPriceUsd) }) {
                                        Text(strings.applySuggestedPrice, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Columns & inferred types
                        item {
                            StudioCard {
                                Text("Columns", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                summary.columns.forEach { (colName, colType) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("• $colName", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            colType.labelEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        // Problems Found
                        item {
                            val totalProblems = summary.emptyCells + summary.duplicateRows + summary.badlyFormattedPrices + summary.badlyFormattedDates
                            StudioCard(
                                borderColor = if (totalProblems > 0) StudioTheme.colors.warning.copy(alpha = 0.6f) else StudioTheme.colors.success.copy(alpha = 0.5f)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        if (totalProblems > 0) Icons.Outlined.WarningAmber else Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = if (totalProblems > 0) StudioTheme.colors.warning else StudioTheme.colors.success
                                    )
                                    Text(
                                        if (totalProblems > 0) strings.problemsFound else strings.noProblemsFound,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                if (totalProblems > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    if (summary.emptyCells > 0) Text("• ${summary.emptyCells} empty cells", style = MaterialTheme.typography.bodyMedium)
                                    if (summary.duplicateRows > 0) Text("• ${summary.duplicateRows} duplicate rows", style = MaterialTheme.typography.bodyMedium)
                                    if (summary.badlyFormattedPrices > 0) Text("• ${summary.badlyFormattedPrices} prices need formatting", style = MaterialTheme.typography.bodyMedium)
                                    if (summary.badlyFormattedDates > 0) Text("• ${summary.badlyFormattedDates} dates need ISO formatting", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    item {
                        PrimaryActionButton(
                            text = "${strings.continueBtn} →",
                            onClick = { onGoToStep(WorkflowStep.NEW_INSTRUCTIONS) },
                            testTag = "step3_continue_button"
                        )
                    }
                }

                WorkflowStep.NEW_INSTRUCTIONS -> {
                    item {
                        StudioCard {
                            Text("Any specific instructions?", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(strings.instructionsHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = project.instructions,
                                onValueChange = onUpdateInstructions,
                                minLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("instructions_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak client instructions")
                                    }
                                    runCatching { voiceLauncher.launch(intent) }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.speakInstead)
                            }
                        }
                    }

                    if (prompts.isNotEmpty()) {
                        item {
                            StudioCard {
                                Text(strings.promptLibrarySection, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    prompts.take(6).forEach { prompt ->
                                        AssistChip(
                                            onClick = { onUpdateInstructions(prompt.promptText) },
                                            label = { Text(prompt.title, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        PrimaryActionButton(
                            text = "${strings.continueToCustomize} →",
                            icon = Icons.AutoMirrored.Filled.ArrowForward,
                            onClick = { onGoToStep(WorkflowStep.CUSTOMIZE) },
                            testTag = "step4_continue_button"
                        )
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
    }
}
