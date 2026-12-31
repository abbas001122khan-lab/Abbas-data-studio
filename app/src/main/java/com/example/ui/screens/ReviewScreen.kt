package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Image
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.DashboardMatchUiState
import com.example.ai.DataScientistReport
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.DashboardTemplateEngine
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.ui.components.DashboardSlicerBar
import com.example.ui.components.DashboardTemplatePicker
import com.example.ui.components.ForecastChartCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioChartCard
import com.example.ui.components.TemplatedDashboardCanvas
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
    onSelectDashboardTemplate: (String) -> Unit,
    dashboardMatchState: DashboardMatchUiState = DashboardMatchUiState.Idle,
    onUploadTemplateImage: (Uri) -> Unit = {},
    onRegenerateNarrative: () -> Unit,
    onFinalizeExport: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    val templatePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUploadTemplateImage(uri)
    }
    BackHandler(onBack = onBack)

    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf(strings.tabChanges, strings.tabDashboard, strings.tabBefore, strings.tabAfter)
    var aiCommand by remember { mutableStateOf("") }

    var showAddCol by remember { mutableStateOf(false) }
    var showRenameCol by remember { mutableStateOf(false) }
    var showFixValue by remember { mutableStateOf(false) }
    var showColors by remember { mutableStateOf(false) }
    var selectedMetrics by remember(output.afterFrame.columns) { mutableStateOf<Set<String>>(emptySet()) }
    var activeSlicerValue by remember(output.afterFrame.rowCount) { mutableStateOf<String?>(null) }

    val palette = remember(project.chartPaletteName) {
        runCatching { ChartPaletteChoice.valueOf(project.chartPaletteName) }.getOrDefault(ChartPaletteChoice.INDIGO)
    }

    val dashboardSnapshot = remember(
        output.afterFrame,
        output.analysis,
        output.stats,
        output.charts,
        project.qualityScore,
        project.dashboardTemplateName,
        output.mlReport,
        selectedMetrics,
        activeSlicerValue
    ) {
        DashboardTemplateEngine.buildSnapshot(
            frame = output.afterFrame,
            analysis = output.analysis,
            stats = output.stats,
            charts = output.charts,
            qualityScoreOverride = project.qualityScore,
            savedTemplateName = project.dashboardTemplateName,
            mlReport = output.mlReport,
            selectedMetricCol = selectedMetrics.firstOrNull(),
            slicerFilterValue = activeSlicerValue,
            selectedMetrics = selectedMetrics
        )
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
                                                    "- $line",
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
                                            "${rep.healthScoreBefore} to ${rep.healthScoreAfter}",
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
                                            val fixLabel = when {
                                                w.fixKey.startsWith("fill_median:") -> if (isUrdu) "Median بھریں" else "Fill Median"
                                                w.fixKey.startsWith("fill_mode:") -> if (isUrdu) "Mode بھریں" else "Fill Mode"
                                                w.fixKey == "clear_formula_errors" || w.fixKey == "fix_nan" -> if (isUrdu) "ایررز صاف" else "Clear Errors"
                                                w.fixKey.startsWith("abs_neg:") -> if (isUrdu) "مثبت کریں" else "Make Positive"
                                                else -> strings.fixNow
                                            }
                                            TextButton(
                                                onClick = { onFixWarning(w) },
                                                modifier = Modifier.testTag("warning_fix_${w.fixKey.substringBefore(':')}")
                                            ) {
                                                Text(fixLabel, fontWeight = FontWeight.Bold)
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
                    item {
                        StudioCard(
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (isUrdu) "ڈیش بورڈ ٹیمپلیٹ تصویر اپلوڈ کریں" else "Upload Dashboard Template Image",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        if (isUrdu) {
                                            "تصویر کا لے آؤٹ کوڈ میں بدل کر صرف آپ کے اصل ڈیٹا سے بھر دیا جاتا ہے"
                                        } else {
                                            "Converts your reference layout into code filled with real analyzed data only (AI fallback if unmatched)."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            val isMatching = dashboardMatchState is DashboardMatchUiState.Matching
                            OutlinedButton(
                                onClick = {
                                    templatePhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isMatching,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("upload_dashboard_template_button")
                            ) {
                                if (isMatching) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (isUrdu) dashboardMatchState.messageUr else dashboardMatchState.messageEn,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (isUrdu) "تصویر منتخب کریں (PNG / JPG)" else "Pick Template Image (PNG / JPG)")
                                }
                            }
                            when (dashboardMatchState) {
                                is DashboardMatchUiState.Matched -> {
                                    val r = dashboardMatchState.result
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = StudioTheme.colors.successContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = if (r.usedAi) {
                                                    if (isUrdu) "Gemini AI لے آؤٹ میچ • ${r.confidence}%" else "Gemini AI Layout Match • ${r.confidence}%"
                                                } else {
                                                    if (isUrdu) "مقامی لے آؤٹ میچ • ${r.confidence}%" else "Local Layout Match • ${r.confidence}%"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = StudioTheme.colors.success
                                            )
                                            Text(
                                                text = if (isUrdu) r.summaryUr else r.summaryEn,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (r.aiFallbackNote.isNotBlank()) {
                                                Text(
                                                    text = r.aiFallbackNote,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                                is DashboardMatchUiState.Error -> {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = if (isUrdu) dashboardMatchState.messageUr else dashboardMatchState.messageEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                else -> Unit
                            }
                        }
                    }

                    item {
                        DashboardTemplatePicker(
                            selectedTemplateName = project.dashboardTemplateName,
                            snapshot = dashboardSnapshot,
                            isUrdu = isUrdu,
                            onSelectTemplate = onSelectDashboardTemplate
                        )
                    }

                    item {
                        DashboardSlicerBar(
                            snapshot = dashboardSnapshot,
                            selectedMetricCol = selectedMetrics.firstOrNull(),
                            selectedMetrics = selectedMetrics,
                            activeSlicerValue = dashboardSnapshot.activeSlicerValue,
                            isUrdu = isUrdu,
                            onSelectMetric = { selectedMetrics = setOf(it) },
                            onToggleMetric = { col ->
                                val base = selectedMetrics.ifEmpty {
                                    dashboardSnapshot.activeMetricColumn?.let { setOf(it) }.orEmpty()
                                }
                                selectedMetrics = when {
                                    col in base && base.size > 1 -> base - col
                                    col in base -> base
                                    else -> base + col
                                }
                            },
                            onSelectSlicerValue = { activeSlicerValue = it },
                            onClearAll = {
                                activeSlicerValue = null
                                selectedMetrics = emptySet()
                            }
                        )
                    }

                    item {
                        TemplatedDashboardCanvas(
                            title = project.branding.clientCompanyName.ifBlank { project.clientName },
                            snapshot = dashboardSnapshot,
                            isUrdu = isUrdu
                        )
                    }

                    if (dashboardSnapshot.selectedMetricSections.isNotEmpty()) {
                        item {
                            com.example.ui.components.MultiMetricBreakdownSection(
                                snapshot = dashboardSnapshot,
                                isUrdu = isUrdu
                            )
                        }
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

                    if (output.charts.isNotEmpty()) {
                        item {
                            Text(
                                if (isUrdu) "تمام خودکار چارٹس (${output.charts.size})" else "All Detailed Charts (${output.charts.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(output.charts, key = { it.id }) { chart ->
                            StudioChartCard(chart = chart, palette = palette)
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
                    text = strings.finalizeExport,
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

        ml.recommendedModel?.let { rec ->
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, StudioTheme.colors.success.copy(alpha = 0.65f)),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().testTag("recommended_ml_model_card")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(StudioTheme.colors.success)
                    )
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = StudioTheme.colors.successContainer
                            ) {
                                Text(
                                    if (isUrdu) "#1 بہترین تجویز کردہ ماڈل" else "#1 RECOMMENDED MODEL",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                    color = StudioTheme.colors.success,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                "R² = ${String.format(java.util.Locale.ROOT, "%.2f", rec.rSquared)}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = StudioTheme.colors.success
                            )
                        }
                        Text(
                            rec.modelType.label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            (if (isUrdu) "ہدف کالم: " else "Target: ") + "${rec.targetColumn}  |  ${rec.modelType.family}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            if (isUrdu && ml.recommendationReasonUr.isNotBlank()) ml.recommendationReasonUr else ml.recommendationReasonEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("Test R²", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        String.format(java.util.Locale.ROOT, "%.3f", rec.rSquared),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("RMSE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        com.example.workers.ValueParsers.formatCompact(rec.rmse),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("MAE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        com.example.workers.ValueParsers.formatCompact(rec.mae),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                        val signals = if (isUrdu && ml.datasetSignalsUr.isNotEmpty()) ml.datasetSignalsUr else ml.datasetSignalsEn
                        if (signals.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                signals.forEach { sig ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    ) {
                                        Text(
                                            sig,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (rec.topFeatures.isNotEmpty()) {
                            Text(
                                (if (isUrdu) "اہم فیچرز: " else "Top drivers: ") +
                                    rec.topFeatures.joinToString(", ") { "${it.first} (${it.second.toInt()}%)" },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        if (ml.modelComparison.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "تمام ML ماڈلز کا موازنہ (${ml.modelComparison.size} ماڈلز، 80/20 ٹیسٹ)" else "All ML Models Compared (${ml.modelComparison.size} Models, 80/20 Holdout)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            ml.modelComparison.forEach { m ->
                val accentColor = if (m.isRecommended) StudioTheme.colors.success else MaterialTheme.colorScheme.primary
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (m.isRecommended) StudioTheme.colors.successContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (m.isRecommended) StudioTheme.colors.success.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = accentColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        "#${m.rank}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = accentColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        m.modelType.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (isUrdu) m.bestForUr else m.bestForEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                "R² ${String.format(java.util.Locale.ROOT, "%.2f", m.rSquared)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = accentColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((m.rSquared.toFloat()).coerceIn(0.03f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accentColor)
                            )
                        }
                        Text(
                            "RMSE = ${com.example.workers.ValueParsers.formatCompact(m.rmse)}  |  MAE = ${com.example.workers.ValueParsers.formatCompact(m.mae)}  |  ${m.modelType.family}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (ml.boosters.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "GBDT بوسٹر ماڈلز (80/20 ٹیسٹ رزلٹ)" else "GBDT Booster Models (80/20 Test Evaluation)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            ml.boosters.forEach { b ->
                val isBest = b == ml.bestBooster
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isBest) StudioTheme.colors.successContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(
                            "${if (isBest) "Best: " else ""}${b.boosterType.label} -> ${b.targetColumn}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            "R² = ${String.format(java.util.Locale.ROOT, "%.2f", b.rSquared)}  |  RMSE = ${com.example.workers.ValueParsers.formatCompact(b.rmse)}  |  MAE = ${com.example.workers.ValueParsers.formatCompact(b.mae)}  (${b.trainCount}/${b.testCount})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (ml.columnProfiles.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (isUrdu) "کالم ٹائپ کلاسیفائر" else "Column Type Classifier",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ml.columnProfiles.take(10).forEach { cp ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            "${cp.columnName}: ${cp.semanticType.label}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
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
                "${reg.featureColumn} to ${reg.targetColumn}  |  R² = ${String.format(java.util.Locale.ROOT, "%.2f", reg.rSquared)}  |  RMSE = ${com.example.workers.ValueParsers.formatCompact(reg.rmse)}  (n=${reg.sampleCount})",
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
                            "${pair.colA} vs ${pair.colB}: r=${String.format(java.util.Locale.ROOT, "%.2f", pair.r)} (${pair.strength})",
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

