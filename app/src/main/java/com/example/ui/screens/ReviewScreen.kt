package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.DataScientistReport
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.ui.components.ForecastChartCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioChartCard
import com.example.ui.theme.ChartPaletteChoice
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(
    project: StudioProject,
    output: PipelineOutput,
    changes: List<DataChange>,
    warnings: List<DataWarning>,
    dataScientistReport: DataScientistReport?,
    aiRepairRunning: Boolean,
    onRunAiAutoFix: (String) -> Unit,
    onBack: () -> Unit,
    onToggleChange: (String) -> Unit,
    onFixWarning: (DataWarning) -> Unit,
    onAddColumn: (String, String) -> Unit,
    onRenameColumn: (String, String) -> Unit,
    onReplaceValue: (String, String, String) -> Unit,
    onSelectPalette: (String) -> Unit,
    onRegenerateNarrative: () -> Unit,
    onFinalizeExport: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    BackHandler(onBack = onBack)

    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf(strings.tabChanges, strings.tabDashboard, strings.tabBefore, strings.tabAfter)
    var aiCommand by remember { mutableStateOf("") }

    var showAddCol by remember { mutableStateOf(false) }
    var showRenameCol by remember { mutableStateOf(false) }
    var showFixValue by remember { mutableStateOf(false) }
    var showColors by remember { mutableStateOf(false) }

    val palette = remember(project.chartPaletteName) {
        runCatching { ChartPaletteChoice.valueOf(project.chartPaletteName) }.getOrDefault(ChartPaletteChoice.INDIGO)
    }

    Column(modifier = Modifier.fillMaxSize()) {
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
                Text(strings.reviewTitle, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${changes.count { !it.reverted }}/${changes.size} ${strings.tickedChangesIncluded}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (project.qualityScore > 0) {
                Surface(shape = RoundedCornerShape(10.dp), color = StudioTheme.colors.successContainer) {
                    Text(
                        "Q:${project.qualityScore}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = StudioTheme.colors.success,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        TabRow(selectedTabIndex = tabIndex) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = tabIndex == idx,
                    onClick = { tabIndex = idx },
                    text = { Text(label, maxLines = 1) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tabIndex) {
                0 -> {
                    // Built-in Final Gemini AI QA Sign-Off Card
                    output.finalQaReport?.let { qa ->
                        item {
                            StudioCard(
                                containerColor = if (qa.approved) {
                                    StudioTheme.colors.successContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                                },
                                borderColor = if (qa.approved) {
                                    StudioTheme.colors.success.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            if (qa.approved) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                            contentDescription = null,
                                            tint = if (qa.approved) StudioTheme.colors.success else MaterialTheme.colorScheme.tertiary
                                        )
                                        Column {
                                            Text(
                                                if (isUrdu) "فائنل جمنائی AI آڈٹ" else "Final Gemini QA Sign-Off",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                "${qa.checkedBy}  •  ${qa.approvedStepsCount}/${qa.checkedStepsCount} " +
                                                    if (isUrdu) "سٹیپس منظور" else "steps verified",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (qa.approved) StudioTheme.colors.success else MaterialTheme.colorScheme.tertiary
                                    ) {
                                        Text(
                                            "${qa.grade}  ${qa.overallScore}/100",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    qa.verdictSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (qa.clientReadinessNotes.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    qa.clientReadinessNotes.forEach { note ->
                                        Text(
                                            "• $note",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                val allStepFixes = output.stepQaResults.flatMap { step ->
                                    step.fixesApplied.map { desc -> "${if (isUrdu) step.worker.labelUr else step.worker.labelEn}: $desc" }
                                }
                                if (allStepFixes.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = StudioTheme.colors.successContainer.copy(alpha = 0.65f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                if (isUrdu) {
                                                    "AI نے یہ غلطیاں خود درست کیں (${allStepFixes.size}):"
                                                } else {
                                                    "Mistakes Auto-Fixed by AI (${allStepFixes.size}):"
                                                },
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = StudioTheme.colors.success
                                            )
                                            allStepFixes.forEach { line ->
                                                Text(
                                                    "✓ $line",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Autonomous In-App AI Data Scientist Card
                    item {
                        StudioCard(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        if (isUrdu) "AI ڈیٹا سائنٹسٹ" else "AI Data Scientist",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                                dataScientistReport?.let { rep ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = StudioTheme.colors.successContainer
                                    ) {
                                        Text(
                                            "${rep.healthScoreBefore} → ${rep.healthScoreAfter}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = StudioTheme.colors.success,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = dataScientistReport?.let {
                                    if (isUrdu) it.summaryUr else it.summaryEn
                                } ?: if (isUrdu) {
                                    "یہ AI آپ کی پوری فائل خود چیک کرتا ہے، غلطیاں، ہجے کا فرق اور خالی سیلز پکڑتا ہے اور ایپ کے اندر ہی درست کر دیتا ہے۔"
                                } else {
                                    "Inspects your entire file inside the app, catches errors, typos & missing cells, and fixes them directly."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            dataScientistReport?.let { rep ->
                                if (rep.insightsEn.isNotEmpty() || rep.insightsUr.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    val insightsList = if (isUrdu && rep.insightsUr.isNotEmpty()) rep.insightsUr else rep.insightsEn
                                    insightsList.take(3).forEach { ins ->
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = StudioTheme.colors.success,
                                                modifier = Modifier.size(15.dp).padding(top = 2.dp)
                                            )
                                            Text(ins, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = aiCommand,
                                    onValueChange = { aiCommand = it },
                                    placeholder = {
                                        Text(
                                            if (isUrdu) "حکم لکھیں (مثلاً: لاہور ایک جیسا کرو)" else "Command AI to fix (e.g. merge City typos)",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    singleLine = true,
                                    enabled = !aiRepairRunning,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (aiCommand.isNotBlank()) {
                                            onRunAiAutoFix(aiCommand)
                                            aiCommand = ""
                                        }
                                    },
                                    enabled = !aiRepairRunning && aiCommand.isNotBlank()
                                ) {
                                    if (aiRepairRunning) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Send,
                                            contentDescription = if (isUrdu) "AI حکم چلائیں" else "Run AI fix command",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { onRunAiAutoFix("") },
                                enabled = !aiRepairRunning,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (aiRepairRunning) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (isUrdu) "AI درست کر رہا ہے..." else "AI is diagnosing & fixing...")
                                } else {
                                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isUrdu) "پوری فائل خودکار درست کریں" else "Auto-Scan & Fix Entire File")
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            strings.changesHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Manual edits bar (Section 12)
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(onClick = { showAddCol = true }, label = { Text(strings.addColumn) })
                            AssistChip(onClick = { showRenameCol = true }, label = { Text(strings.renameColumn) })
                            AssistChip(onClick = { showFixValue = true }, label = { Text(strings.fixValue) })
                            AssistChip(onClick = { showColors = true }, label = { Text(strings.chartColors) })
                        }
                    }

                    // Warnings
                    val openWarnings = warnings.filter { !it.fixed }
                    if (openWarnings.isNotEmpty()) {
                        item {
                            StudioCard(
                                containerColor = StudioTheme.colors.warningContainer.copy(alpha = 0.7f),
                                borderColor = StudioTheme.colors.warning.copy(alpha = 0.5f)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StudioTheme.colors.warning)
                                    Text("${strings.warningsTitle} (${openWarnings.size})", style = MaterialTheme.typography.titleMedium)
                                }
                                Spacer(Modifier.height(6.dp))
                                openWarnings.forEach { w ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("• ${w.message}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        if (w.fixable) {
                                            TextButton(onClick = { onFixWarning(w) }) {
                                                Text(strings.fixNow, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Tickable changes grouped visually
                    items(changes, key = { it.id }) { ch ->
                        val isTicked = !ch.reverted
                        StudioCard(
                            onClick = { onToggleChange(ch.id) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            borderColor = if (isTicked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = isTicked, onCheckedChange = { onToggleChange(ch.id) })
                                Column(modifier = Modifier.weight(1f)) {
                                    val isAiFix = ch.type.startsWith("ai_scientist_")
                                    Text(
                                        if (isAiFix) "AI Data Scientist • ${ch.worker.labelEn}" else ch.worker.labelEn,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isAiFix) StudioTheme.colors.success else MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        if (strings.language.code == "ur") ch.description else ch.descriptionEn,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            textDecoration = if (isTicked) TextDecoration.None else TextDecoration.LineThrough
                                        ),
                                        color = if (isTicked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // AI Report Narrative Preview
                    if (project.aiNarrative.isNotBlank()) {
                        item {
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(strings.aiNarrativeTitle, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Source: ${project.aiUsedProvider}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = onRegenerateNarrative) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = strings.regenerateNarrative)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(project.aiNarrative, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                1 -> {
                    // Dashboard KPIs
                    output.dashboard?.let { dash ->
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                dash.kpis.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { kpi ->
                                            StudioCard(
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(14.dp)
                                            ) {
                                                Text(kpi.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(kpi.value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(kpi.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Charts
                    items(output.charts, key = { it.id }) { chart ->
                        StudioChartCard(chart = chart, palette = palette)
                    }

                    // Prediction chart if present
                    output.prediction?.let { pred ->
                        item {
                            ForecastChartCard(forecast = pred, palette = palette)
                        }
                    }

                    // In-App Machine Learning & Data Science Lab
                    output.mlReport?.let { ml ->
                        item {
                            MlLabCard(ml = ml, isUrdu = isUrdu)
                        }
                    }

                    if (output.charts.isEmpty() && output.prediction == null && output.mlReport == null) {
                        item {
                            StudioCard {
                                Text("No charts were generated for this dataset. Enable the Graph Worker to auto-select charts.", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                2 -> item { DataFrameTablePreview(output.beforeFrame, "Before (Original Snapshot)") }
                3 -> item { DataFrameTablePreview(output.afterFrame, "After (Cleaned Working Copy)") }
            }
        }

        Surface(
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                PrimaryActionButton(
                    text = "${strings.finalizeExport} →",
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = onFinalizeExport,
                    testTag = "continue_to_export_button"
                )
            }
        }
    }

    if (showAddCol) {
        var name by remember { mutableStateOf("") }
        var defVal by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCol = false },
            title = { Text("Add Column") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Column name") }, singleLine = true)
                    OutlinedTextField(value = defVal, onValueChange = { defVal = it }, label = { Text("Default value") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = { onAddColumn(name, defVal); showAddCol = false }, enabled = name.isNotBlank()) { Text(strings.saveBtn) }
            },
            dismissButton = { TextButton(onClick = { showAddCol = false }) { Text(strings.cancelBtn) } }
        )
    }

    if (showRenameCol) {
        var selectedCol by remember { mutableStateOf(output.afterFrame.columns.firstOrNull().orEmpty()) }
        var newName by remember { mutableStateOf(selectedCol) }
        AlertDialog(
            onDismissRequest = { showRenameCol = false },
            title = { Text("Rename Column") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        output.afterFrame.columns.take(8).forEach { col ->
                            FilterChip(selected = selectedCol == col, onClick = { selectedCol = col; newName = col }, label = { Text(col) })
                        }
                    }
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("New name") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = { onRenameColumn(selectedCol, newName); showRenameCol = false }, enabled = newName.isNotBlank()) { Text(strings.saveBtn) }
            },
            dismissButton = { TextButton(onClick = { showRenameCol = false }) { Text(strings.cancelBtn) } }
        )
    }

    if (showFixValue) {
        var selectedCol by remember { mutableStateOf(output.afterFrame.columns.firstOrNull().orEmpty()) }
        var findTxt by remember { mutableStateOf("") }
        var replaceTxt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFixValue = false },
            title = { Text("Find & Replace Value") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        output.afterFrame.columns.take(6).forEach { col ->
                            FilterChip(selected = selectedCol == col, onClick = { selectedCol = col }, label = { Text(col) })
                        }
                    }
                    OutlinedTextField(value = findTxt, onValueChange = { findTxt = it }, label = { Text("Find value") }, singleLine = true)
                    OutlinedTextField(value = replaceTxt, onValueChange = { replaceTxt = it }, label = { Text("Replace with") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = { onReplaceValue(selectedCol, findTxt, replaceTxt); showFixValue = false }, enabled = findTxt.isNotEmpty()) { Text(strings.saveBtn) }
            },
            dismissButton = { TextButton(onClick = { showFixValue = false }) { Text(strings.cancelBtn) } }
        )
    }

    if (showColors) {
        AlertDialog(
            onDismissRequest = { showColors = false },
            title = { Text("Chart Color Palette") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartPaletteChoice.entries.forEach { choice ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPalette(choice.name); showColors = false },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(if (palette == choice) 2.dp else 1.dp, if (palette == choice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    choice.colors.take(4).forEach { c ->
                                        Box(modifier = Modifier.size(16.dp).background(c, RoundedCornerShape(4.dp)))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showColors = false }) { Text(strings.closeBtn) } }
        )
    }
}

@Composable
private fun DataFrameTablePreview(frame: DataFrame, title: String) {
    StudioCard {
        Text("$title (${frame.rowCount} rows × ${frame.colCount} cols)", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                        .padding(vertical = 8.dp)
                ) {
                    frame.columns.forEach { col ->
                        Text(
                            col,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(116.dp)
                                .padding(horizontal = 8.dp)
                        )
                    }
                }
                frame.rows.take(25).forEachIndexed { idx, row ->
                    val bg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface
                    Row(
                        modifier = Modifier
                            .background(bg)
                            .padding(vertical = 6.dp)
                    ) {
                        frame.columns.indices.forEach { cIdx ->
                            Text(
                                row.getOrNull(cIdx).orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .width(116.dp)
                                    .padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        }
        if (frame.rowCount > 25) {
            Spacer(Modifier.height(6.dp))
            Text("Showing first 25 of ${frame.rowCount} rows.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MlLabCard(ml: com.example.workers.MlLabReport, isUrdu: Boolean) {
    StudioCard(
        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f),
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (isUrdu) "مشین لرننگ اور ڈیٹا سائنس لیب" else "ML & Data Science Lab",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = StudioTheme.colors.successContainer
            ) {
                Text(
                    "${ml.numericColumnsAnalyzed.size} cols",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = StudioTheme.colors.success,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        val takeaways = if (isUrdu && ml.executiveTakeawaysUr.isNotEmpty()) ml.executiveTakeawaysUr else ml.executiveTakeawaysEn
        takeaways.forEach { t ->
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = StudioTheme.colors.success,
                    modifier = Modifier.size(15.dp).padding(top = 2.dp)
                )
                Text(t, style = MaterialTheme.typography.bodyMedium)
            }
        }

        ml.regression?.let { reg ->
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "لینئیر ریگریشن ماڈل" else "Linear Regression Model",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "${reg.featureColumn} → ${reg.targetColumn}  |  R² = ${String.format(java.util.Locale.ROOT, "%.2f", reg.rSquared)}  |  RMSE = ${com.example.workers.ValueParsers.formatCompact(reg.rmse)}  (n=${reg.sampleCount})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (ml.correlations.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "اہم تعلقات (Correlations)" else "Feature Correlations",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ml.correlations.take(4).forEach { pair ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            "${pair.colA} ↔ ${pair.colB}: r=${String.format(java.util.Locale.ROOT, "%.2f", pair.r)} (${pair.strength})",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        ml.clustering?.let { cl ->
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "K-Means کلسٹرنگ گروپس" else "K-Means++ Segmentation (${cl.k} Tiers)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            cl.clusters.forEach { seg ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "• ${seg.label} (${seg.count} rows, ${String.format(java.util.Locale.ROOT, "%.0f%%", seg.sharePercent)})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        seg.centroidSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (ml.anomalies.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "پکڑی گئی غیر معمولی قدریں (Anomalies)" else "Detected Anomalies (${ml.anomalies.size})",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = StudioTheme.colors.warning
            )
            ml.anomalies.take(4).forEach { an ->
                Text(
                    "• Row ${an.rowNumber} • ${an.column} = ${an.value} (Z=${String.format(java.util.Locale.ROOT, "%+.1f", an.zScore)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

