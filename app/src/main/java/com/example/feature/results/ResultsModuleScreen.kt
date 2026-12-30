package com.example.feature.results

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ConfirmedResultItem
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.feature.filestudio.StudioExportFormat
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ResultsModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitWorkspace: () -> Unit,
    onDismissError: () -> Unit,
    onToggleItem: (String) -> Unit,
    onSetAllItems: (Boolean) -> Unit,
    onRemoveItem: (String) -> Unit,
    onUpdateSelection: (ResultExportSelection) -> Unit,
    onExportZipToUri: (Uri) -> Unit,
    onExportSingleToUri: (Uri, StudioExportFormat) -> Unit
) {
    val isUrdu = state.settings.languageCode == "ur"
    val proj = state.activeProject
    val vault = proj?.resultsVault.orEmpty()
    val sel = state.resultSelection
    val hasData = (proj?.workingFrame?.columns?.isNotEmpty() == true)
    val step = state.activeStep.coerceIn(1, 4)

    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) onExportZipToUri(uri) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> if (uri != null) onExportSingleToUri(uri, StudioExportFormat.PDF) }

    val xlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri -> if (uri != null) onExportSingleToUri(uri, StudioExportFormat.XLSX) }

    val docxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
    ) { uri -> if (uri != null) onExportSingleToUri(uri, StudioExportFormat.DOCX) }

    val csvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) onExportSingleToUri(uri, StudioExportFormat.CSV) }

    val safeProj = remember(proj?.name) {
        (proj?.name ?: "Project").replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Project" }
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()) }

    val (title, instructions, example) = when (step) {
        1 -> Triple(
            if (isUrdu) "تصدیق شدہ کام" else "Confirmed Work",
            if (isUrdu) "جو بھی کام آپ نے مکمل کیا وہ یہاں جمع ہے۔ ٹک یا اَن ٹک کریں۔" else "Every completed & confirmed output lands here automatically. Tick what to include.",
            "Cleaning, Dashboard, Analysis, Power BI Kit"
        )
        2 -> Triple(
            if (isUrdu) "حصے منتخب کریں" else "Select Sections",
            if (isUrdu) "ٹک کریں کہ رزلٹ میں کون کون سے حصے شامل ہوں۔" else "Choose strictly which content sections belong in your final deliverable.",
            "Tick Data + KPIs; untick Charts or Scripts"
        )
        3 -> Triple(
            if (isUrdu) "فائل فارمیٹ چنیں" else "Choose File Formats",
            if (isUrdu) "پی ڈی ایف، ایکسل، ورڈ، یا CSV — جو چاہیے اس پر ٹک کریں۔" else "Select which file types you want included in the final Results package.",
            "PDF + Excel (.xlsx) + CSV"
        )
        else -> Triple(
            if (isUrdu) "پریویو اور ایکسپورٹ" else "Preview & Export",
            if (isUrdu) "صرف آپ کے منتخب کردہ حصے اور فائلیں ایکسپورٹ ہوں گی۔" else "Only ticked items and sections are included. Export individually or as one ZIP.",
            "${safeProj}_Results.zip"
        )
    }

    ModuleStepScaffold(
        moduleTitle = if (isUrdu) "12. رزلٹ (Results)" else "12. Results Vault",
        stepNumber = step,
        totalSteps = 4,
        stepTitle = title,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = true,
        nextLabel = if (step == 4) (if (isUrdu) "مکمل" else "Done") else (if (isUrdu) "آگے" else "Next"),
        backLabel = if (step == 1) (if (isUrdu) "ورک اسپیس" else "Workspace") else (if (isUrdu) "پیچھے" else "Back"),
        onBack = { if (step <= 1) onExitWorkspace() else onStepChange(step - 1) },
        onNext = { if (step >= 4) onExitWorkspace() else onStepChange(step + 1) },
        onExitHome = onExitWorkspace
    ) {
        when (step) {
            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSetAllItems(true) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("results_select_all_btn")
                    ) {
                        Text(if (isUrdu) "سب ٹک کریں" else "Tick All")
                    }
                    OutlinedButton(
                        onClick = { onSetAllItems(false) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("results_clear_all_btn")
                    ) {
                        Text(if (isUrdu) "سب اَن ٹک" else "Untick All")
                    }
                }

                if (vault.isEmpty()) {
                    EmptyDatasetBanner(
                        title = if (isUrdu) "ابھی کوئی تصدیق شدہ رزلٹ نہیں" else "No confirmed results yet",
                        message = if (isUrdu) {
                            "جب آپ کلیننگ، ڈیش بورڈ، تجزیہ یا ایکسپورٹ مکمل کریں گے تو وہ خودبخود یہاں آ جائے گا۔"
                        } else {
                            "Complete or save any step in Data Entry, Cleaning, Analysis, Dashboard, or Exports — it will automatically appear here."
                        },
                        actionLabel = if (isUrdu) "ورک اسپیس پر جائیں" else "Back to Workspace",
                        onAction = onExitWorkspace
                    )
                } else {
                    vault.reversed().forEach { item ->
                        ResultItemCheckCard(
                            item = item,
                            timeText = dateFmt.format(Date(item.timestampMs)),
                            onToggle = { onToggleItem(item.id) },
                            onDelete = { onRemoveItem(item.id) }
                        )
                    }
                }
            }

            2 -> {
                SectionToggleCard(if (isUrdu) "شامل کرنے کے حصے (Tick / Untick)" else "Content Sections (Tick / Untick)") {
                    CheckRow("Cleaned Data Table (All Rows)", sel.includeCleanedData) {
                        onUpdateSelection(sel.copy(includeCleanedData = it))
                    }
                    CheckRow("Dashboard KPIs & Formulas", sel.includeDashboardKpis) {
                        onUpdateSelection(sel.copy(includeDashboardKpis = it))
                    }
                    CheckRow("Analysis & Statistics Summary", sel.includeAnalysisStats) {
                        onUpdateSelection(sel.copy(includeAnalysisStats = it))
                    }
                    CheckRow("Chart Breakdowns Summary", sel.includeChartsSummary) {
                        onUpdateSelection(sel.copy(includeChartsSummary = it))
                    }
                    CheckRow("Power BI Kit (CSVs + DAX + Theme)", sel.includePowerBiKit) {
                        onUpdateSelection(sel.copy(includePowerBiKit = it))
                    }
                    CheckRow("Python & R Reproducible Scripts", sel.includePythonRScripts) {
                        onUpdateSelection(sel.copy(includePythonRScripts = it))
                    }
                    CheckRow("Workspace Audit & Change Log", sel.includeAuditLog) {
                        onUpdateSelection(sel.copy(includeAuditLog = it))
                    }
                }
            }

            3 -> {
                SectionToggleCard(if (isUrdu) "فائل فارمیٹس منتخب کریں" else "Files to Include in Package") {
                    CheckRow("PDF Executive Report (.pdf)", sel.includePdfFile) {
                        onUpdateSelection(sel.copy(includePdfFile = it))
                    }
                    CheckRow("Excel Workbook (.xlsx with live formulas)", sel.includeExcelFile) {
                        onUpdateSelection(sel.copy(includeExcelFile = it))
                    }
                    CheckRow("Word Report (.docx · Urdu safe)", sel.includeDocxFile) {
                        onUpdateSelection(sel.copy(includeDocxFile = it))
                    }
                    CheckRow("Clean Data CSV (.csv · UTF-8 BOM)", sel.includeCsvFile) {
                        onUpdateSelection(sel.copy(includeCsvFile = it))
                    }
                }
            }

            4 -> {
                val selectedItems = vault.filter { it.selected }
                val manifest = remember(sel, selectedItems) {
                    ResultsEngine.buildFileManifest(sel, selectedItems)
                }

                SectionToggleCard(if (isUrdu) "پیکیج میں شامل فائلیں" else "Final Package Preview (${manifest.size} item(s))") {
                    if (!hasData) {
                        Text(
                            if (isUrdu) "ایکسپورٹ کے لیے پہلے ڈیٹا لوڈ کریں۔" else "Upload or enter data in Module 1 first to export files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            "Project: ${proj?.name} · ${proj?.workingFrame?.rowCount ?: 0} rows × ${proj?.workingFrame?.colCount ?: 0} cols",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Confirmed work ticked: ${selectedItems.size} of ${vault.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        manifest.forEach { entry ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioTheme.colors.success)
                                Text(entry, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
                            }
                        }
                    }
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
                    onClick = { zipLauncher.launch("${safeProj}_Selected_Results.zip") },
                    enabled = hasData && !state.isBusy && manifest.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("results_export_zip_btn")
                ) {
                    Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isBusy) "Exporting…" else if (isUrdu) "منتخب رزلٹ ZIP ایکسپورٹ کریں" else "Export Selected Package (.zip)")
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { pdfLauncher.launch("${safeProj}_Results.pdf") },
                        enabled = hasData && !state.isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("results_export_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF")
                    }
                    OutlinedButton(
                        onClick = { xlsxLauncher.launch("${safeProj}_Results.xlsx") },
                        enabled = hasData && !state.isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("results_export_xlsx_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Excel")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { docxLauncher.launch("${safeProj}_Results.docx") },
                        enabled = hasData && !state.isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("results_export_docx_btn")
                    ) {
                        Text("Word (.docx)")
                    }
                    OutlinedButton(
                        onClick = { csvLauncher.launch("${safeProj}_Results.csv") },
                        enabled = hasData && !state.isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("results_export_csv_btn")
                    ) {
                        Text("CSV")
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultItemCheckCard(
    item: ConfirmedResultItem,
    timeText: String,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = if (item.selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (item.selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = item.selected, onCheckedChange = { onToggle() })
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "${item.module.titleEn} · $timeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove result")
            }
        }
    }
}

@Composable
private fun SectionToggleCard(title: String, content: @Composable () -> Unit) {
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

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
