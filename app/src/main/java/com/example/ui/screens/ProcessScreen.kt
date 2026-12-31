package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.rememberIsInternetOnline
import com.example.model.AutoPipelineStep
import com.example.model.PipelineStageMapper
import com.example.model.StageProgressItem
import com.example.model.WorkerExecState
import com.example.ui.theme.StudioTheme
import com.example.viewmodel.ProcessUiState

@Composable
fun ProcessScreen(
    state: ProcessUiState,
    onCancel: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    val isOnline by rememberIsInternetOnline()
    var showWorkerDetails by remember { mutableStateOf(false) }
    BackHandler(onBack = onCancel)

    val displayStages = remember(state.stages, state.items, state.rowsIn, state.rowsOut, isUrdu) {
        if (state.stages.isNotEmpty()) state.stages
        else PipelineStageMapper.mapToStages(
            workerItems = state.items,
            rowsIn = state.rowsIn,
            rowsOut = state.rowsOut,
            isUrdu = isUrdu
        )
    }

    val pctInt = (state.progress * 100).toInt().coerceIn(0, 100)
    val doneStagesCount = displayStages.count { it.state == WorkerExecState.DONE || it.state == WorkerExecState.SKIPPED }
    val activeStagesCount = displayStages.size.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row with live honest Gemini Online / Offline badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    strings.workingTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    if (isUrdu) "$doneStagesCount / $activeStagesCount مراحل مکمل" else "$doneStagesCount of $activeStagesCount steps completed",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isOnline) StudioTheme.colors.successContainer else StudioTheme.colors.warningContainer,
                border = BorderStroke(
                    1.dp,
                    (if (isOnline) StudioTheme.colors.success else StudioTheme.colors.warning).copy(alpha = 0.4f)
                ),
                modifier = Modifier.testTag("process_network_status_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        if (isOnline) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = if (isOnline) StudioTheme.colors.success else StudioTheme.colors.warning,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        if (isOnline) {
                            if (isUrdu) "Gemini آن لائن" else "Gemini Online"
                        } else {
                            if (isUrdu) "آف لائن موڈ" else "Offline Mode"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isOnline) StudioTheme.colors.success else MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        // Progress Hero Card with rows & changes summary strip
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                )
                            )
                        )
                )
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (isUrdu) "خودکار 7-مرحلہ پیش رفت" else "Automatic 7-Step Progress",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                if (isUrdu) {
                                    "موجودہ مرحلہ: ${state.currentStage.number}. ${state.currentStage.labelUr}"
                                } else {
                                    "Now: ${state.currentStage.number}. ${state.currentStage.labelEn}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "$pctInt%",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    // Compact live Rows / Changes / Original-Safe strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProcessStatPill(
                            label = if (isUrdu) "شروع" else "Rows In",
                            value = if (state.rowsIn > 0) state.rowsIn.toString() else "—",
                            modifier = Modifier.weight(1f)
                        )
                        ProcessStatPill(
                            label = if (isUrdu) "اب" else "Rows Now",
                            value = if (state.rowsOut > 0) state.rowsOut.toString() else "—",
                            modifier = Modifier.weight(1f)
                        )
                        ProcessStatPill(
                            label = if (isUrdu) "تبدیلیاں" else "Changes",
                            value = state.totalChangesCount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = StudioTheme.colors.success,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            if (isUrdu) {
                                "آپ کی اصل فائل محفوظ ہے — تمام تبدیلیاں نئی کاپی پر کی جا رہی ہیں۔"
                            } else {
                                "Original file never modified — all changes run on a safe working copy."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.qaGateBanner.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = state.qaGateBanner,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Scrollable 7-step flow cards + collapsible worker details
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("pipeline_7step_tracker"),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(displayStages, key = { it.step.name }) { stage ->
                PipelineStageCard(
                    stage = stage,
                    isUrdu = isUrdu
                )
            }

            if (state.items.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(2.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showWorkerDetails = !showWorkerDetails }
                            .testTag("toggle_worker_details_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (isUrdu) {
                                    "تفصیلی ورکر اور QA سکور (${state.items.size})"
                                } else {
                                    "Detailed Worker & QA Breakdown (${state.items.size})"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                if (showWorkerDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (showWorkerDetails) "Collapse details" else "Expand details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (showWorkerDetails) {
                items(state.items, key = { "worker_${it.worker.name}" }) { item ->
                    val flagged = item.state == WorkerExecState.DONE && item.qaApproved == false
                    val isActive = item.state == WorkerExecState.RUNNING || item.state == WorkerExecState.VERIFYING
                    val cardBorder = when {
                        isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        flagged -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                        item.state == WorkerExecState.DONE -> StudioTheme.colors.success.copy(alpha = 0.30f)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    val badgeBg = when (item.state) {
                        WorkerExecState.DONE -> if (flagged) MaterialTheme.colorScheme.tertiaryContainer else StudioTheme.colors.successContainer
                        WorkerExecState.RUNNING, WorkerExecState.VERIFYING -> MaterialTheme.colorScheme.primaryContainer
                        WorkerExecState.SKIPPED -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                when (item.state) {
                                    WorkerExecState.DONE -> Icon(
                                        if (flagged) Icons.Outlined.WarningAmber else Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = if (flagged) MaterialTheme.colorScheme.tertiary else StudioTheme.colors.success,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    WorkerExecState.VERIFYING -> Icon(
                                        Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    WorkerExecState.RUNNING -> CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp
                                    )
                                    WorkerExecState.SKIPPED -> Icon(
                                        Icons.Outlined.SkipNext,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    else -> Icon(
                                        Icons.Outlined.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (isUrdu) item.worker.labelUr else item.worker.labelEn,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (item.state == WorkerExecState.SKIPPED) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (item.qaScore != null) {
                                        val ok = item.qaApproved != false
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (ok) StudioTheme.colors.successContainer else MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                "${if (ok) "OK" else "Check"} ${item.qaScore}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (ok) StudioTheme.colors.success else MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (item.summary.isNotBlank()) {
                                    Text(
                                        item.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (item.qaFixesApplied.isNotEmpty()) {
                                    AnimatedVisibility(visible = true) {
                                        Column {
                                            item.qaFixesApplied.forEach { fixDesc ->
                                                Text(
                                                    "- $fixDesc",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                    color = StudioTheme.colors.success
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sleek Dark-Slate Terminal Log Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1E293B))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        if (isUrdu) "لائیو ورک لاگ" else "Live Console",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFCBD5E1)
                    )
                }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    reverseLayout = true
                ) {
                    items(state.logs.reversed()) { line ->
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("process_cancel_button")
        ) {
            Text(strings.cancelWorkBtn)
        }
    }
}

@Composable
private fun ProcessStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PipelineStageCard(
    stage: StageProgressItem,
    isUrdu: Boolean
) {
    val isActive = stage.state == WorkerExecState.RUNNING || stage.state == WorkerExecState.VERIFYING
    val hasWarnings = stage.state == WorkerExecState.DONE && stage.warningsCount > 0
    val cardBorder = when {
        isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        hasWarnings -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
        stage.state == WorkerExecState.DONE -> StudioTheme.colors.success.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val circleBg = when (stage.state) {
        WorkerExecState.DONE -> if (hasWarnings) MaterialTheme.colorScheme.tertiaryContainer else StudioTheme.colors.successContainer
        WorkerExecState.RUNNING, WorkerExecState.VERIFYING -> MaterialTheme.colorScheme.primaryContainer
        WorkerExecState.SKIPPED -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pipeline_step_${stage.step.number}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(circleBg),
                contentAlignment = Alignment.Center
            ) {
                when (stage.state) {
                    WorkerExecState.DONE -> Icon(
                        if (hasWarnings) Icons.Outlined.WarningAmber else Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (hasWarnings) MaterialTheme.colorScheme.tertiary else StudioTheme.colors.success,
                        modifier = Modifier.size(18.dp)
                    )
                    WorkerExecState.RUNNING -> CircularProgressIndicator(
                        modifier = Modifier.size(17.dp),
                        strokeWidth = 2.2.dp
                    )
                    WorkerExecState.VERIFYING -> Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    WorkerExecState.SKIPPED -> Icon(
                        Icons.Outlined.SkipNext,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(16.dp)
                    )
                    else -> Text(
                        stage.step.number.toString(),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUrdu) "${stage.step.number}. ${stage.step.labelUr}" else "${stage.step.number}. ${stage.step.labelEn}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (stage.state == WorkerExecState.SKIPPED) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    val statusBadgeText = when (stage.state) {
                        WorkerExecState.DONE -> if (isUrdu) "مکمل" else "Done"
                        WorkerExecState.RUNNING -> if (isUrdu) "جاری..." else "Running"
                        WorkerExecState.VERIFYING -> if (isUrdu) "چیک..." else "QA Check"
                        WorkerExecState.SKIPPED -> if (isUrdu) "بند" else "Skipped"
                        WorkerExecState.FAILED -> if (isUrdu) "خرابی" else "Error"
                        WorkerExecState.PENDING -> if (isUrdu) "انتظار" else "Pending"
                    }
                    val badgeBg = when (stage.state) {
                        WorkerExecState.DONE -> StudioTheme.colors.successContainer
                        WorkerExecState.RUNNING, WorkerExecState.VERIFYING -> MaterialTheme.colorScheme.primaryContainer
                        WorkerExecState.FAILED -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val badgeFg = when (stage.state) {
                        WorkerExecState.DONE -> StudioTheme.colors.success
                        WorkerExecState.RUNNING, WorkerExecState.VERIFYING -> MaterialTheme.colorScheme.primary
                        WorkerExecState.FAILED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeBg
                    ) {
                        Text(
                            statusBadgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (stage.changeSummary.isNotBlank()) {
                    Text(
                        text = stage.changeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (stage.state == WorkerExecState.DONE && stage.changesCount > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
