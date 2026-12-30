package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ExportConfig
import com.example.model.ExportMode
import com.example.model.ExportedFileInfo
import com.example.model.OutputFormat
import com.example.model.StudioProject
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StudioCard
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    project: StudioProject,
    exportedFiles: List<ExportedFileInfo>,
    exportConfig: ExportConfig,
    showSetupDialog: Boolean,
    tickedChangesCount: Int,
    isBusy: Boolean,
    onBack: () -> Unit,
    onDoneHome: () -> Unit,
    onOpenSetup: () -> Unit,
    onDismissSetup: () -> Unit,
    onConfirmExport: (ExportConfig) -> Unit,
    onRegenerate: () -> Unit,
    onSaveFileToUri: (String, android.net.Uri) -> Unit,
    onShareFile: (ExportedFileInfo) -> Unit,
    onDownloadOriginal: () -> Unit,
    onShareDeliveryMessage: () -> Unit,
    onStartRevision: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    val clipboard = LocalClipboardManager.current
    BackHandler(onBack = onBack)

    var pendingSavePath by remember { mutableStateOf<String?>(null) }
    val saveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val srcPath = pendingSavePath
        if (uri != null && !srcPath.isNullOrBlank()) {
            onSaveFileToUri(srcPath, uri)
        }
        pendingSavePath = null
    }

    if (showSetupDialog) {
        ExportSetupDialog(
            initialConfig = exportConfig,
            isUrdu = isUrdu,
            onDismiss = onDismissSetup,
            onConfirm = onConfirmExport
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
                Text(strings.exportTitle, style = MaterialTheme.typography.titleLarge)
                Text(
                    "$tickedChangesCount ${strings.tickedChangesIncluded} • " +
                        if (exportConfig.whiteLabelClean) {
                            if (isUrdu) "کلین / بغیر ایپ نام" else "Clean White-Label"
                        } else {
                            strings.brandingOn
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onOpenSetup,
                modifier = Modifier.testTag("export_customize_icon_button")
            ) {
                Icon(
                    Icons.Outlined.Tune,
                    contentDescription = if (isUrdu) "ایکسپورٹ سیٹنگز" else "Export Options"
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
            // Export Mode & White-Label Config Summary Card
            item {
                StudioCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (exportConfig.mode == ExportMode.SEPARATE_BY_STEP) {
                                    if (isUrdu) "الگ الگ فائلیں (ہر سٹیپ علیحدہ)" else "Separate File Per Step"
                                } else {
                                    if (isUrdu) "ایک مکمل فائل / پیکج" else "Single Combined Package"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                buildString {
                                    append(exportConfig.customTitle.ifBlank { project.clientName })
                                    append(" • ")
                                    append(exportConfig.formats.joinToString(", ") { it.displayName })
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (exportConfig.whiteLabelClean) {
                            if (isUrdu) {
                                "ایپ کا نام، AI یا کسی ٹول کا کوئی حوالہ شامل نہیں — بالکل ہاتھ سے تیار کردہ رپورٹ لگتی ہے۔"
                            } else {
                                "Zero app, developer, AI, or tool mentions — looks 100% handcrafted on a desktop."
                            }
                        } else {
                            if (isUrdu) "کسٹم برانڈنگ آن ہے۔" else "Custom branding enabled."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenSetup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_customize_button")
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isUrdu) "ایکسپورٹ موڈ، ٹائٹل اور فارمیٹ بدلیں" else "Customize Mode, Title & Formats")
                    }
                }
            }

            if (isBusy) {
                item {
                    StudioCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(
                                if (isUrdu) "صاف فائلیں تیار ہو رہی ہیں..." else "Generating clean export files...",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }

            if (exportedFiles.isEmpty() && !isBusy) {
                item {
                    StudioCard {
                        Text(
                            if (isUrdu) "ایکسپورٹ شروع کرنے کے لیے اوپر سے موڈ (ایک یا الگ الگ) اور فارمیٹ منتخب کر کے Generate دبائیں۔"
                            else "Choose Combined or Separate files, pick your formats & custom title, then tap Generate Files.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        PrimaryActionButton(
                            text = if (isUrdu) "ایکسپورٹ آپشنز کھولیں" else "Choose Export Options",
                            onClick = onOpenSetup,
                            testTag = "export_empty_open_setup"
                        )
                    }
                }
            } else {
                item {
                    Text(
                        "${strings.readyToExport} (${exportedFiles.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            items(exportedFiles, key = { it.filePath }) { file ->
                StudioCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StudioTheme.colors.success)
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(file.format.displayName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                if (file.stepLabel.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            file.stepLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                "${file.fileName} • ${formatBytes(file.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pendingSavePath = file.filePath
                                saveDocLauncher.launch(file.fileName)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.saveToPhoneBtn, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onShareFile(file) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.shareWhatsAppBtn, maxLines = 1)
                        }
                    }
                }
            }

            if (exportedFiles.isNotEmpty()) {
                item {
                    OutlinedButton(
                        onClick = onRegenerate,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isUrdu) "دوبارہ تیار کریں" else "Regenerate Exports")
                    }
                }
            }

            // Sacred Original File backup card (Save directly for laptop transfer!)
            item {
                StudioCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
                    Text(strings.originalFile, style = MaterialTheme.typography.titleMedium)
                    Text(
                        project.originalFileName.ifBlank { "No original file" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isUrdu) {
                            "اصلی فائل کبھی تبدیل نہیں ہوتی — اسے لیپ ٹاپ میں منتقل کرنے کے لیے نیچے سے محفوظ یا شیئر کریں۔"
                        } else {
                            "Your original upload is never modified — save or share it anytime to transfer safely to a laptop."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (project.originalFilePath.isNotBlank()) {
                                    pendingSavePath = project.originalFilePath
                                    saveDocLauncher.launch("ORIGINAL_${project.originalFileName.ifBlank { "data.csv" }}")
                                }
                            },
                            enabled = project.originalFilePath.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isUrdu) "محفوظ کریں" else "Save Copy", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onDownloadOriginal,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isUrdu) "شیئر / ٹرانسفر" else "Share / Send", maxLines = 1)
                        }
                    }
                }
            }

            if (project.deliveryMessage.isNotBlank()) {
                item {
                    StudioCard {
                        Text(strings.deliveryMsgTitle, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(project.deliveryMessage, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(project.deliveryMessage)) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.copyMsg)
                            }
                            OutlinedButton(
                                onClick = onShareDeliveryMessage,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.shareMsg)
                            }
                        }
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(onClick = onStartRevision, label = { Text(strings.startRevision) })
                    AssistChip(onClick = onBack, label = { Text(if (isUrdu) "ریویو پر واپس" else "Back to Review") })
                }
            }

            item {
                PrimaryActionButton(
                    text = strings.doneBtn,
                    onClick = onDoneHome,
                    testTag = "export_done_button"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportSetupDialog(
    initialConfig: ExportConfig,
    isUrdu: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ExportConfig) -> Unit
) {
    var mode by remember { mutableStateOf(initialConfig.mode) }
    var formats by remember { mutableStateOf(initialConfig.formats.ifEmpty { setOf(OutputFormat.PDF, OutputFormat.EXCEL) }) }
    var customTitle by remember { mutableStateOf(initialConfig.customTitle) }
    var customSubtitle by remember { mutableStateOf(initialConfig.customSubtitle) }
    var customAuthor by remember { mutableStateOf(initialConfig.customAuthor) }
    var whiteLabel by remember { mutableStateOf(initialConfig.whiteLabelClean) }
    var includeOrderNo by remember { mutableStateOf(initialConfig.includeOrderNumber) }
    var fullData by remember { mutableStateOf(initialConfig.fullDataExport) }
    var pdfDashboard by remember { mutableStateOf(initialConfig.pdfIncludeDashboard) }
    var pdfNarrative by remember { mutableStateOf(initialConfig.pdfIncludeNarrative) }
    var pdfStats by remember { mutableStateOf(initialConfig.pdfIncludeStats) }
    var pdfCharts by remember { mutableStateOf(initialConfig.pdfIncludeCharts) }
    var pdfForecast by remember { mutableStateOf(initialConfig.pdfIncludeForecast) }
    var pdfMl by remember { mutableStateOf(initialConfig.pdfIncludeMl) }
    var pdfDataTable by remember { mutableStateOf(initialConfig.pdfIncludeDataTable) }
    var pdfChangeLog by remember { mutableStateOf(initialConfig.pdfIncludeChangeLog) }

    LaunchedEffect(initialConfig) {
        mode = initialConfig.mode
        formats = initialConfig.formats.ifEmpty { setOf(OutputFormat.PDF, OutputFormat.EXCEL) }
        customTitle = initialConfig.customTitle
        customSubtitle = initialConfig.customSubtitle
        customAuthor = initialConfig.customAuthor
        whiteLabel = initialConfig.whiteLabelClean
        includeOrderNo = initialConfig.includeOrderNumber
        fullData = initialConfig.fullDataExport
        pdfDashboard = initialConfig.pdfIncludeDashboard
        pdfNarrative = initialConfig.pdfIncludeNarrative
        pdfStats = initialConfig.pdfIncludeStats
        pdfCharts = initialConfig.pdfIncludeCharts
        pdfForecast = initialConfig.pdfIncludeForecast
        pdfMl = initialConfig.pdfIncludeMl
        pdfDataTable = initialConfig.pdfIncludeDataTable
        pdfChangeLog = initialConfig.pdfIncludeChangeLog
    }

    val pdfSelected = OutputFormat.PDF in formats
    val anyPdfSectionTicked = pdfDashboard || pdfNarrative || pdfStats || pdfCharts || pdfForecast || pdfMl || pdfDataTable || pdfChangeLog

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isUrdu) "ایکسپورٹ کی تفصیلات منتخب کریں" else "Customize Export Package",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (isUrdu) "فائلیں کیسے بنائیں؟" else "How should files be packaged?",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = mode == ExportMode.COMBINED_SINGLE,
                        onClick = { mode = ExportMode.COMBINED_SINGLE },
                        label = { Text(if (isUrdu) "ایک مکمل فائل" else "Single Combined") },
                        modifier = Modifier.testTag("export_mode_combined")
                    )
                    FilterChip(
                        selected = mode == ExportMode.SEPARATE_BY_STEP,
                        onClick = { mode = ExportMode.SEPARATE_BY_STEP },
                        label = { Text(if (isUrdu) "ہر سٹیپ کی الگ فائل" else "Separate Per Step") },
                        modifier = Modifier.testTag("export_mode_separate")
                    )
                }

                Text(
                    if (isUrdu) "کس فارمیٹ میں ایکسپورٹ کریں؟" else "Select file format(s)",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutputFormat.entries.forEach { fmt ->
                        val selected = fmt in formats
                        FilterChip(
                            selected = selected,
                            onClick = {
                                formats = if (selected && formats.size > 1) formats - fmt else formats + fmt
                            },
                            label = { Text(fmt.displayName) },
                            modifier = Modifier.testTag("export_fmt_${fmt.name.lowercase()}")
                        )
                    }
                }

                if (pdfSelected) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                if (isUrdu) "PDF میں کیا شامل کریں؟ (ٹِک کریں)" else "PDF Content Checkboxes",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                if (isUrdu) "صرف ڈیٹا کے لیے 'Data Only' دبائیں - ڈیش بورڈ اور چارٹس ہٹ جائیں گے۔"
                                else "Tap 'Data Only' for clean rows without dashboard or charts.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = pdfDataTable && !pdfDashboard && !pdfNarrative && !pdfStats && !pdfCharts && !pdfForecast && !pdfMl && !pdfChangeLog,
                                    onClick = {
                                        pdfDashboard = false
                                        pdfNarrative = false
                                        pdfStats = false
                                        pdfCharts = false
                                        pdfForecast = false
                                        pdfMl = false
                                        pdfDataTable = true
                                        pdfChangeLog = false
                                    },
                                    label = { Text(if (isUrdu) "صرف ڈیٹا" else "Data Only") },
                                    modifier = Modifier.testTag("pdf_preset_data_only")
                                )
                                FilterChip(
                                    selected = pdfDashboard && pdfDataTable && !pdfNarrative && !pdfStats && !pdfCharts && !pdfForecast && !pdfMl,
                                    onClick = {
                                        pdfDashboard = true
                                        pdfNarrative = false
                                        pdfStats = false
                                        pdfCharts = false
                                        pdfForecast = false
                                        pdfMl = false
                                        pdfDataTable = true
                                        pdfChangeLog = false
                                    },
                                    label = { Text(if (isUrdu) "ڈیش بورڈ + ڈیٹا" else "Dash + Data") },
                                    modifier = Modifier.testTag("pdf_preset_dash_data")
                                )
                                FilterChip(
                                    selected = pdfDashboard && pdfNarrative && pdfStats && pdfCharts && pdfForecast && pdfMl && pdfDataTable,
                                    onClick = {
                                        pdfDashboard = true
                                        pdfNarrative = true
                                        pdfStats = true
                                        pdfCharts = true
                                        pdfForecast = true
                                        pdfMl = true
                                        pdfDataTable = true
                                        pdfChangeLog = true
                                    },
                                    label = { Text(if (isUrdu) "مکمل رپورٹ" else "Full Report") },
                                    modifier = Modifier.testTag("pdf_preset_full")
                                )
                            }

                            val pdfToggleItems = listOf(
                                Triple("pdf_chk_dash", if (isUrdu) "ڈیش بورڈ صفحہ" else "Dashboard Page", pdfDashboard to { v: Boolean -> pdfDashboard = v }),
                                Triple("pdf_chk_table", if (isUrdu) "مکمل ڈیٹا ٹیبل" else "Data Table", pdfDataTable to { v: Boolean -> pdfDataTable = v }),
                                Triple("pdf_chk_charts", if (isUrdu) "بصری چارٹس" else "Visual Charts", pdfCharts to { v: Boolean -> pdfCharts = v }),
                                Triple("pdf_chk_stats", if (isUrdu) "شماریاتی خلاصہ" else "Statistical Summary", pdfStats to { v: Boolean -> pdfStats = v }),
                                Triple("pdf_chk_summary", if (isUrdu) "ایگزیکٹو وضاحت" else "Executive Summary", pdfNarrative to { v: Boolean -> pdfNarrative = v }),
                                Triple("pdf_chk_forecast", if (isUrdu) "پیشگوئی" else "Trend Forecast", pdfForecast to { v: Boolean -> pdfForecast = v }),
                                Triple("pdf_chk_ml", if (isUrdu) "مشین لرننگ ماڈلز" else "ML Models & Lab", pdfMl to { v: Boolean -> pdfMl = v }),
                                Triple("pdf_chk_log", if (isUrdu) "تبدیلیوں کا لاگ" else "Change Audit Log", pdfChangeLog to { v: Boolean -> pdfChangeLog = v })
                            )
                            pdfToggleItems.forEach { (tag, label, statePair) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(tag),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    androidx.compose.material3.Checkbox(
                                        checked = statePair.first,
                                        onCheckedChange = statePair.second
                                    )
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text(if (isUrdu) "پیج / رپورٹ کا ٹائٹل" else "Report / Page Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_custom_title_input")
                )

                OutlinedTextField(
                    value = customSubtitle,
                    onValueChange = { customSubtitle = it },
                    label = { Text(if (isUrdu) "سب ٹائٹل (اختیاری)" else "Subtitle (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = customAuthor,
                    onValueChange = { customAuthor = it },
                    label = { Text(if (isUrdu) "تیار کردہ (خالی چھوڑیں اگر نام نہ چاہیے)" else "Prepared By (blank = none)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isUrdu) "ایپ / AI کا نام مکمل چھپائیں" else "Hide all app & AI references",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            if (isUrdu) "رپورٹ بالکل لیپ ٹاپ پر ہاتھ سے بنی لگے گی" else "100% white-label handcrafted look",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = whiteLabel, onCheckedChange = { whiteLabel = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isUrdu) "مکمل ڈیٹا شامل کریں (تمام قطاریں)" else "Full Dataset (All Rows & Columns)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            if (isUrdu) "اپ لوڈ کیا گیا 100% پورا ڈیٹا PDF، Word، Excel اور CSV سب میں آتا ہے — ایک بھی قطار نہیں کٹے گی۔"
                            else "100% of ALL uploaded rows exported in PDF, Word, Excel & CSV — zero rows cut.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = fullData, onCheckedChange = { fullData = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isUrdu) "آرڈر / ریفرنس نمبر شامل کریں" else "Include Order / Reference #",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = includeOrderNo, onCheckedChange = { includeOrderNo = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeDataTable = if (pdfSelected && !anyPdfSectionTicked) true else pdfDataTable
                    onConfirm(
                        ExportConfig(
                            mode = mode,
                            formats = formats,
                            customTitle = customTitle.trim(),
                            customSubtitle = customSubtitle.trim(),
                            customAuthor = customAuthor.trim(),
                            whiteLabelClean = whiteLabel,
                            includeOrderNumber = includeOrderNo,
                            fullDataExport = fullData,
                            pdfIncludeDashboard = pdfDashboard,
                            pdfIncludeNarrative = pdfNarrative,
                            pdfIncludeStats = pdfStats,
                            pdfIncludeCharts = pdfCharts,
                            pdfIncludeForecast = pdfForecast,
                            pdfIncludeMl = pdfMl,
                            pdfIncludeDataTable = safeDataTable,
                            pdfIncludeChangeLog = pdfChangeLog
                        )
                    )
                },
                modifier = Modifier.testTag("export_confirm_generate_button")
            ) {
                Text(if (isUrdu) "فائلیں تیار کریں" else "Generate Files")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isUrdu) "بند کریں" else "Cancel")
            }
        }
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576 -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
