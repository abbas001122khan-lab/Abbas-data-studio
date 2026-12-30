package com.example.feature.ocr

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.rememberIsInternetOnline
import com.example.core.EmptyDatasetBanner
import com.example.core.ModuleStepScaffold
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

@Composable
fun ImagePdfToExcelModuleScreen(
    state: WorkspaceUiState,
    onStepChange: (Int) -> Unit,
    onExitHome: () -> Unit,
    onDismissError: () -> Unit,
    onPickFileUri: (Uri, String) -> Unit,
    onSetConsent: (Boolean) -> Unit,
    onExtractWithGemini: () -> Unit,
    onUpdateCell: (rowIdx: Int, colIdx: Int, newValue: String) -> Unit,
    onExportXlsxToUri: (Uri) -> Unit,
    onSaveToSharedDataset: () -> Unit
) {
    val isOnline by rememberIsInternetOnline()
    val pickedName = state.ocrFileName
    val pickedMime = state.ocrMimeType
    val result = state.ocrResult
    val totalSteps = 5
    val step = state.activeStep.coerceIn(1, totalSteps)

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickFileUri(uri, "image/jpeg")
    }

    val pickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickFileUri(uri, "application/pdf")
    }

    val exportXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) onExportXlsxToUri(uri)
    }

    val (stepTitle, instructions, example) = when (step) {
        1 -> Triple(
            "Pick Image or PDF",
            "Choose a scanned table photo (zero-permission Photo Picker) or PDF document under 20 MB.",
            "Invoice scan, printed report, or Urdu ledger photo"
        )
        2 -> Triple(
            "Privacy & AI Permission",
            "Nothing is sent until you give explicit permission. Gemini AI runs via Firebase AI Logic with no API key needed.",
            "Check permission box → Allow & Extract"
        )
        3 -> Triple(
            "Extract Table with Gemini",
            "Gemini reads columns, rows, and flags uncertain cells so you can double-check them before export.",
            "Model: gemini-4-hydrogen (fallback: gemini-3.5-flash-lite)"
        )
        4 -> Triple(
            "Compare & Fix Flagged Cells",
            "Review extracted rows against your source image/PDF. Fix any flagged or blurry cells right here.",
            "Verify digits like 0/O or 1/l before saving"
        )
        else -> Triple(
            "Export Excel (.xlsx)",
            "Save the verified table as Microsoft Excel (.xlsx) or load it directly into your project's shared dataset.",
            "ExtractedTable.xlsx"
        )
    }

    ModuleStepScaffold(
        moduleTitle = "9. Image/PDF to Excel",
        stepNumber = step,
        totalSteps = totalSteps,
        stepTitle = stepTitle,
        instructions = instructions,
        example = example,
        error = state.error,
        onDismissError = onDismissError,
        canGoNext = when (step) {
            1 -> state.ocrFilePath != null
            2 -> state.ocrConsentGranted
            3 -> result != null
            else -> true
        },
        nextLabel = if (step == totalSteps) "Done" else "Next",
        backLabel = if (step == 1) "Home" else "Back",
        onBack = { if (step == 1) onExitHome() else onStepChange(step - 1) },
        onNext = { if (step == totalSteps) onExitHome() else onStepChange(step + 1) },
        onExitHome = onExitHome
    ) {
        // Honest Online / Offline status bar
        Surface(
            color = if (isOnline) StudioTheme.colors.successContainer else StudioTheme.colors.warningContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isOnline) Icons.Outlined.CloudQueue else Icons.Outlined.CloudOff,
                    contentDescription = "Connection status",
                    tint = if (isOnline) StudioTheme.colors.success else StudioTheme.colors.warning,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isOnline) "Online — Gemini AI Logic Ready" else "Offline — Internet required for AI extraction",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        when (step) {
            1 -> {
                OcrCard("Choose Source Document") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("ocr_pick_image_btn")
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Image")
                        }
                        OutlinedButton(
                            onClick = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("ocr_pick_pdf_btn")
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick PDF")
                        }
                    }

                    if (pickedName != null) {
                        Text(
                            "Selected: $pickedName (${state.ocrFileSizeKb} KB · $pickedMime)",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTheme.colors.success
                        )
                        if (pickedMime.startsWith("image/") && state.ocrFilePath != null) {
                            AsyncImage(
                                model = state.ocrFilePath,
                                contentDescription = "Selected source image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                            )
                        }
                    }
                }
            }

            2 -> {
                OcrCard("Permission Required Before Sending") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "To extract tables from '$pickedName' (${state.ocrFileSizeKb} KB), this file will be sent securely to Gemini via Firebase AI Logic. No API key is stored in the app, and no data is sent without your approval.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = state.ocrConsentGranted,
                            onCheckedChange = onSetConsent,
                            modifier = Modifier.testTag("ocr_consent_checkbox")
                        )
                        Text(
                            "I allow sending this file to Gemini AI for extraction",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            3 -> {
                OcrCard("Run Gemini Extraction") {
                    Text(
                        "File: ${pickedName ?: "None"} · Consent: ${if (state.ocrConsentGranted) "Approved" else "Not granted"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = onExtractWithGemini,
                        enabled = !state.isBusy && state.ocrConsentGranted && state.ocrFilePath != null && isOnline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ocr_extract_button")
                    ) {
                        if (state.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Extracting with Gemini…")
                        } else {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Extract Table with Gemini")
                        }
                    }

                    if (result != null) {
                        Surface(
                            color = StudioTheme.colors.successContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "Extracted ${result.rows.size} row(s) × ${result.columns.size} col(s) via ${result.modelUsed}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    "${result.flaggedCells.size} cell(s) flagged for review.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (result.notes.isNotBlank()) {
                                    Text(result.notes, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                if (result == null) {
                    EmptyDatasetBanner("Nothing extracted yet", "Run extraction on Step 3 first.", "Go to Step 3") {
                        onStepChange(3)
                    }
                } else {
                    if (pickedMime.startsWith("image/") && state.ocrFilePath != null) {
                        OcrCard("Source Preview") {
                            AsyncImage(
                                model = state.ocrFilePath,
                                contentDescription = "Source image preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().height(150.dp)
                            )
                        }
                    }

                    if (result.flaggedCells.isNotEmpty()) {
                        OcrCard("Flagged Cells (${result.flaggedCells.size})") {
                            result.flaggedCells.forEach { flag ->
                                val colName = result.columns.getOrNull(flag.colIndex) ?: "Col ${flag.colIndex + 1}"
                                val curVal = result.rows.getOrNull(flag.rowIndex)?.getOrNull(flag.colIndex).orEmpty()
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StudioTheme.colors.warning, modifier = Modifier.size(16.dp))
                                    Text("R${flag.rowIndex + 1} · $colName: ${flag.reason}", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedTextField(
                                    value = curVal,
                                    onValueChange = { onUpdateCell(flag.rowIndex, flag.colIndex, it) },
                                    label = { Text("Fix R${flag.rowIndex + 1} · $colName") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    OcrCard("Extracted Rows (${result.rows.size} × ${result.columns.size})") {
                        Text(
                            "Headers: ${result.columns.joinToString(" | ")}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        result.rows.take(15).forEachIndexed { rIdx, row ->
                            Text(
                                "R${rIdx + 1}: ${row.joinToString(" | ")}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (result.rows.size > 15) {
                            Text(
                                "… and ${result.rows.size - 15} more row(s) included in export.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            5 -> {
                if (result == null) {
                    EmptyDatasetBanner("No table ready", "Complete extraction on Step 3 first.", "Go to Step 3") {
                        onStepChange(3)
                    }
                } else {
                    OcrCard("Export or Reuse Table") {
                        Text(
                            "${result.rows.size} rows × ${result.columns.size} columns ready.",
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (state.lastExportSummary != null) {
                            Surface(
                                color = StudioTheme.colors.successContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StudioTheme.colors.success)
                                    Text(state.lastExportSummary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val base = pickedName?.substringBeforeLast('.') ?: "ExtractedTable"
                                exportXlsxLauncher.launch("${base}_extracted.xlsx")
                            },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ocr_export_xlsx_button")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export to Excel (.xlsx)")
                        }
                        OutlinedButton(
                            onClick = onSaveToSharedDataset,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ocr_load_into_project_btn")
                        ) {
                            Text("Load into Active Project Dataset")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrCard(title: String, content: @Composable () -> Unit) {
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
