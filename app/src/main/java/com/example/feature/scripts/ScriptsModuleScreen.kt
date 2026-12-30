package com.example.feature.scripts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptsModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onSelectScriptCols: (valueCol: String?, categoryCol: String?, dateCol: String?) -> Unit,
    onExportZipToUri: (Uri) -> Unit
) {
    val context = LocalContext.current
    val frame = state.activeProject?.workingFrame
    val cols = frame?.columns.orEmpty()
    val hasData = frame != null && cols.isNotEmpty() && frame.rows.isNotEmpty()
    val bundle = state.scriptBundle
    val totalSteps = 4
    val step = state.activeStep.coerceIn(1, totalSteps)

    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportZipToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Choose Columns & Steps",
            "Confirm which numeric, category, and date columns your reproducible Python and R scripts should analyze.",
            "Numeric = Amount, Category = Region, Date = Date"
        )
        2 -> Triple(
            "Python Script (pandas + numpy)",
            "Review or copy the generated Python script that reproduces your exact cleaning, stats, group-by, and trend steps.",
            "Run on a computer: python analysis_repro.py"
        )
        3 -> Triple(
            "R Script (Base R)",
            "Review or copy the zero-dependency Base R script reproducing the same steps and blank handling.",
            "Run on a computer: Rscript analysis_repro.R"
        )
        else -> Triple(
            "Export Reproducible Bundle (.zip)",
            "Save a ZIP containing analysis_repro.py, analysis_repro.R, RUN_INSTRUCTIONS.md, and cleaned_data.csv.",
            "Share directly with clients or technical reviewers"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "10. Python/R Scripts",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = if (step == 1) hasData else true,
        nextLabel = if (step == totalSteps) "Done" else "Next",
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = { if (step == totalSteps) onExitHome() else onStepChange(step + 1) },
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
                ScrCard("Value Column (Numeric)") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        cols.forEach { col ->
                            FilterChip(
                                selected = bundle?.valueColumn == col,
                                onClick = { onSelectScriptCols(col, bundle?.categoryColumn, bundle?.dateColumn) },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }
                ScrCard("Category Column (optional)") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = bundle?.categoryColumn == null,
                            onClick = { onSelectScriptCols(bundle?.valueColumn, null, bundle?.dateColumn) },
                            label = { Text("None") },
                            modifier = Modifier.height(48.dp)
                        )
                        cols.forEach { col ->
                            FilterChip(
                                selected = bundle?.categoryColumn == col,
                                onClick = { onSelectScriptCols(bundle?.valueColumn, col, bundle?.dateColumn) },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }
                ScrCard("Date Column (optional)") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = bundle?.dateColumn == null,
                            onClick = { onSelectScriptCols(bundle?.valueColumn, bundle?.categoryColumn, null) },
                            label = { Text("None") },
                            modifier = Modifier.height(48.dp)
                        )
                        cols.forEach { col ->
                            FilterChip(
                                selected = bundle?.dateColumn == col,
                                onClick = { onSelectScriptCols(bundle?.valueColumn, bundle?.categoryColumn, col) },
                                label = { Text(col, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }
            }

            2 -> {
                val code = bundle?.pythonScript.orEmpty()
                ScrCard("analysis_repro.py") {
                    CodeBlock(code)
                    OutlinedButton(
                        onClick = { copyText(context, "Python Script", code) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scripts_copy_python_btn")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copy Python Script")
                    }
                }
            }

            3 -> {
                val code = bundle?.rScript.orEmpty()
                ScrCard("analysis_repro.R") {
                    CodeBlock(code)
                    OutlinedButton(
                        onClick = { copyText(context, "R Script", code) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scripts_copy_r_btn")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copy R Script")
                    }
                }
            }

            4 -> {
                ScrCard("ZIP Bundle Contents") {
                    Text("• analysis_repro.py (pandas + numpy)", style = MaterialTheme.typography.bodySmall)
                    Text("• analysis_repro.R (Base R)", style = MaterialTheme.typography.bodySmall)
                    Text("• RUN_INSTRUCTIONS.md", style = MaterialTheme.typography.bodySmall)
                    Text("• cleaned_data.csv (${frame.rowCount} rows × ${frame.colCount} cols)", style = MaterialTheme.typography.bodySmall)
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
                        val safe = (state.activeProject?.name ?: "Project").replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Project" }
                        zipLauncher.launch("${safe}_Python_R_Scripts.zip")
                    },
                    enabled = bundle != null && !state.isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scripts_export_zip_btn")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Creating ZIP…" else "Export Scripts Bundle (.zip)")
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(code: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        )
    }
}

@Composable
private fun ScrCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}
