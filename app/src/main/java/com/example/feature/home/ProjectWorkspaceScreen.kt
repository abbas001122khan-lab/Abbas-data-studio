package com.example.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatPaint
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.StudioMath
import com.example.core.StudioModule
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

/**
 * Project Workspace Hub — shown AFTER the user taps "New Project" or opens a saved project.
 * Organizes all 12 modules into a clear step-by-step client workflow ending with Module 12: Results.
 */
@Composable
fun ProjectWorkspaceScreen(
    state: WorkspaceUiState,
    onBackToHome: () -> Unit,
    onOpenModule: (StudioModule) -> Unit
) {
    BackHandler(onBack = onBackToHome)
    val isUrdu = state.settings.languageCode == "ur"
    val active = state.activeProject ?: return
    val stats = remember(active.workingFrame) {
        StudioMath.computeDatasetStats(active.workingFrame)
    }

    val prepareModules = listOf(StudioModule.DATA_ENTRY, StudioModule.CLEANING, StudioModule.FORMATTING)
    val analyzeModules = listOf(StudioModule.ANALYSIS, StudioModule.DASHBOARD, StudioModule.TEMPLATE_FILL)
    val exportModules = listOf(
        StudioModule.POWER_BI_KIT,
        StudioModule.FILE_STUDIO,
        StudioModule.IMAGE_PDF_TO_EXCEL,
        StudioModule.SCRIPTS,
        StudioModule.ALL_IN_ONE
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Project Header Card
        item {
            Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                if (StudioTheme.colors.isDark) listOf(Color(0xFF1E1B4B), Color(0xFF312E81))
                                else listOf(Color(0xFF312E81), Color(0xFF4F46E5))
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = onBackToHome,
                                modifier = Modifier.testTag("workspace_back_home_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back to Home",
                                    tint = Color.White
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = active.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (active.clientName.isNotBlank()) {
                                    Text(
                                        text = active.clientName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }

                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(16.dp))
                                    Text(
                                        text = if (stats.colCount > 0) {
                                            "${stats.rowCount} rows · ${stats.colCount} cols · ${stats.blankCellCount} blanks"
                                        } else {
                                            if (isUrdu) "شروع کرنے کے لیے ماڈیول 1 میں فائل اپلوڈ کریں" else "Start by uploading a file in Module 1"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = if (active.originalFile != null) "Safe" else "Ready",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF6EE7B7)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Highlighted Final Destination: Module 12 Results Vault
        item {
            Surface(
                color = StudioTheme.colors.successContainer,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StudioTheme.colors.success.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenModule(StudioModule.RESULTS) }
                    .testTag("module_card_results")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioTheme.colors.success),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Inventory2, contentDescription = "Results", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isUrdu) "12. رزلٹ (حتمی فائلیں)" else "12. Results Vault",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isUrdu) {
                                "ٹک/اَن ٹک کر کے PDF، Excel یا ZIP بنائیں"
                            } else {
                                "Tick/untick confirmed work & export PDF, Excel or ZIP"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = StudioTheme.colors.success,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${active.resultsVault.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Section 1: Upload & Prepare
        item {
            SectionLabel(if (isUrdu) "مرحلہ 1: ڈیٹا اپلوڈ اور صفائی" else "Step 1: Upload & Prepare Data")
        }
        items(prepareModules) { mod ->
            WorkspaceModuleCard(mod, isUrdu) { onOpenModule(mod) }
        }

        // Section 2: Analyze & Dashboard
        item {
            SectionLabel(if (isUrdu) "مرحلہ 2: تجزیہ اور ڈیش بورڈ" else "Step 2: Analyze & Dashboard")
        }
        items(analyzeModules) { mod ->
            WorkspaceModuleCard(mod, isUrdu) { onOpenModule(mod) }
        }

        // Section 3: Export & Advanced Tools
        item {
            SectionLabel(if (isUrdu) "مرحلہ 3: ایکسپورٹ اور ایڈوانس ٹولز" else "Step 3: Export & Pro Tools")
        }
        items(exportModules) { mod ->
            WorkspaceModuleCard(mod, isUrdu) { onOpenModule(mod) }
        }

        // Recent Audit Log
        if (active.auditLog.isNotEmpty()) {
            item {
                SectionLabel(if (isUrdu) "حالیہ تبدیلیاں (${active.auditLog.size})" else "Recent Change Log (${active.auditLog.size})")
            }
            items(active.auditLog.takeLast(4).reversed()) { entry ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(entry.actionTitle, style = MaterialTheme.typography.titleSmall)
                            Text("${entry.beforeRows} → ${entry.afterRows} rows", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(entry.treatmentNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun WorkspaceModuleCard(
    module: StudioModule,
    isUrdu: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (module == StudioModule.ALL_IN_ONE) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(if (module == StudioModule.ALL_IN_ONE) "module_card_all_in_one" else "module_card_${module.number}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (module == StudioModule.ALL_IN_ONE) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = workspaceModuleIcon(module),
                    contentDescription = module.titleEn,
                    tint = if (module == StudioModule.ALL_IN_ONE) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${module.number}. ${if (isUrdu) module.titleUr else module.titleEn}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = if (module == StudioModule.DATA_ENTRY) {
                        if (isUrdu) "فائل اپلوڈ کریں یا خود ڈیٹا درج کریں" else "Upload file (CSV/XLSX/PDF) or enter rows"
                    } else module.subtitleEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Open",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun workspaceModuleIcon(m: StudioModule): ImageVector = when (m) {
    StudioModule.DATA_ENTRY -> Icons.Outlined.EditNote
    StudioModule.CLEANING -> Icons.Outlined.CleaningServices
    StudioModule.FORMATTING -> Icons.Outlined.FormatPaint
    StudioModule.ANALYSIS -> Icons.Outlined.Analytics
    StudioModule.DASHBOARD -> Icons.Outlined.Dashboard
    StudioModule.TEMPLATE_FILL -> Icons.Outlined.TableChart
    StudioModule.POWER_BI_KIT -> Icons.Outlined.Insights
    StudioModule.FILE_STUDIO -> Icons.AutoMirrored.Outlined.InsertDriveFile
    StudioModule.IMAGE_PDF_TO_EXCEL -> Icons.Outlined.DocumentScanner
    StudioModule.SCRIPTS -> Icons.Outlined.Code
    StudioModule.ALL_IN_ONE -> Icons.Filled.AutoAwesome
    StudioModule.RESULTS -> Icons.Outlined.Inventory2
}
