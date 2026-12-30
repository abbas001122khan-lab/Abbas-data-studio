package com.example.feature.powerbi

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PowerBiKitModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onToggleTable: (String) -> Unit,
    onSelectTheme: (PowerBiThemePreset) -> Unit,
    onRebuildBundle: () -> Unit,
    onExportZipToUri: (Uri) -> Unit
) {
    val frame = state.activeProject?.workingFrame
    val hasData = frame != null && frame.columns.isNotEmpty() && frame.rows.isNotEmpty()
    val candidates = state.powerBiCandidateTables
    val selectedIds = state.powerBiSelectedTableIds
    val bundle = state.powerBiBundle
    val totalSteps = 4
    val step = state.activeStep.coerceIn(1, totalSteps)

    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportZipToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Select Tables",
            "Choose the fact table and optional calendar/dimension CSVs with fixed Power BI-ready names.",
            "fact_data.csv, dim_calendar.csv, dim_region.csv"
        )
        2 -> Triple(
            "Theme & DAX Measures",
            "Pick a theme JSON preset and inspect auto-generated DAX measures. Non-summable columns skip SUM automatically.",
            "[Total Amount] = SUM('fact_data'[Amount])"
        )
        3 -> Triple(
            "Review Build Guide",
            "Verify the step-by-step Power BI Desktop setup instructions. No .pbix binary editing is performed.",
            "Load CSVs → Relationships → Apply Theme → Paste DAX"
        )
        else -> Triple(
            "Export Power BI Kit (.zip)",
            "Save the complete ZIP bundle containing all fixed-name CSVs, DAX file, theme JSON, and build guide.",
            "ClientProject_PowerBI_Kit.zip"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "7. Power BI Kit",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = if (step == 1) hasData && selectedIds.isNotEmpty() else true,
        nextLabel = if (step == totalSteps) "Done" else "Next",
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = {
            when (step) {
                1 -> {
                    onRebuildBundle()
                    onStepChange(2)
                }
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
                PbiCard("Notice: No .pbix Binary Editing") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "Exports clean CSVs with fixed filenames, valid DAX measures, a theme JSON, and a build guide for Power BI Desktop.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                PbiCard("Available Tables (${candidates.size})") {
                    candidates.forEach { spec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = spec.id in selectedIds,
                                onCheckedChange = { onToggleTable(spec.id) },
                                modifier = Modifier.testTag("pbi_table_check_${spec.id}")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(spec.fixedFileName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                Text(spec.displayLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            2 -> {
                PbiCard("Power BI Theme Preset") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PowerBiThemePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = state.powerBiTheme == preset,
                                onClick = { onSelectTheme(preset) },
                                label = { Text(preset.label) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .background(Color(android.graphics.Color.parseColor(preset.accentHex)), RoundedCornerShape(999.dp))
                                    )
                                },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                PbiCard("Generated DAX Measures (${bundle?.measureCount ?: 0})") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = bundle?.daxMeasures.orEmpty().ifBlank { "No measures generated yet." },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }
            }

            3 -> {
                PbiCard("Power BI Build Guide (powerbi_build_guide.md)") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = bundle?.buildGuideMd.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            4 -> {
                PbiCard("Kit Contents Ready to Export") {
                    bundle?.tables?.forEach { t ->
                        Text("• ${t.fixedFileName} (${t.frame.rowCount} rows)", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("• measures_dax.dax (${bundle?.measureCount ?: 0} measures)", style = MaterialTheme.typography.bodySmall)
                    Text("• powerbi_theme.json (${state.powerBiTheme.label})", style = MaterialTheme.typography.bodySmall)
                    Text("• powerbi_build_guide.md", style = MaterialTheme.typography.bodySmall)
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
                        val safe = (state.activeProject?.name ?: "Project")
                            .replace(Regex("[^A-Za-z0-9_-]+"), "_")
                            .trim('_')
                            .ifEmpty { "Project" }
                        zipLauncher.launch("${safe}_PowerBI_Kit.zip")
                    },
                    enabled = bundle != null && !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pbi_export_zip_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Creating ZIP…" else "Export Power BI Kit (.zip)")
                }
            }
        }
    }
}

@Composable
private fun PbiCard(title: String, content: @Composable () -> Unit) {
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
