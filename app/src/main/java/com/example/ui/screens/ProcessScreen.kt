package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.WorkerExecState
import com.example.ui.components.StudioCard
import com.example.ui.theme.StudioTheme
import com.example.viewmodel.ProcessUiState

@Composable
fun ProcessScreen(
    state: ProcessUiState,
    onCancel: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    BackHandler(onBack = onCancel)

    val pctInt = (state.progress * 100).toInt().coerceIn(0, 100)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(strings.workingTitle, style = MaterialTheme.typography.headlineMedium)

        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (isUrdu) "پیش رفت اور جمنائی جانچ" else "Progress & Gemini QA", style = MaterialTheme.typography.titleMedium)
                Text(
                    "$pctInt%",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { state.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
            )
            if (state.qaGateBanner.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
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

        // Worker status list with per-step Gemini QA verdicts
        StudioCard(modifier = Modifier.weight(1f)) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(state.items, key = { it.worker.name }) { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (item.state) {
                            WorkerExecState.DONE -> {
                                val flagged = item.qaApproved == false
                                Icon(
                                    if (flagged) Icons.Outlined.WarningAmber else Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = if (flagged) MaterialTheme.colorScheme.tertiary else StudioTheme.colors.success,
                                    modifier = Modifier.size(20.dp).padding(top = 2.dp)
                                )
                            }
                            WorkerExecState.VERIFYING -> Icon(
                                Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp).padding(top = 2.dp)
                            )
                            WorkerExecState.RUNNING -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp).padding(top = 2.dp),
                                strokeWidth = 2.dp
                            )
                            WorkerExecState.SKIPPED -> Icon(
                                Icons.Outlined.SkipNext,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(20.dp).padding(top = 2.dp)
                            )
                            else -> Icon(
                                Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp).padding(top = 2.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (isUrdu) item.worker.labelUr else item.worker.labelEn,
                                    style = MaterialTheme.typography.labelLarge
                                )
                                when {
                                    item.state == WorkerExecState.VERIFYING -> Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            if (isUrdu) "AI چیک..." else "AI checking...",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    item.qaScore != null -> {
                                        val ok = item.qaApproved != false
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (ok) StudioTheme.colors.successContainer else MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                "${if (ok) "AI OK" else "AI !"} ${item.qaScore}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (ok) StudioTheme.colors.success else MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (item.summary.isNotBlank()) {
                                Text(
                                    item.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (item.qaStatus.isNotBlank()) {
                                Text(
                                    item.qaStatus,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.qaApproved == false) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                )
                            }
                            if (item.qaFixesApplied.isNotEmpty()) {
                                item.qaFixesApplied.forEach { fixDesc ->
                                    Text(
                                        "  - $fixDesc",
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

        // Live timestamped log console
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(145.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                reverseLayout = true
            ) {
                items(state.logs.reversed()) { line ->
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text(strings.cancelWorkBtn)
        }
    }
}
