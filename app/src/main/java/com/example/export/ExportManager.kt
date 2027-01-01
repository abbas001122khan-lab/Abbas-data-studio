package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.parsers.CsvParser
import com.example.data.parsers.DocxHandler
import com.example.data.parsers.ExcelHeaderTheme
import com.example.data.parsers.StyledExcelSheet
import com.example.data.parsers.XlsxParser
import com.example.model.AppSettings
import com.example.model.ChartSpec
import com.example.model.ChartType
import com.example.model.DashboardTemplateEngine
import com.example.model.DataFrame
import com.example.model.ExportConfig
import com.example.model.ExportMode
import com.example.model.ExportedFileInfo
import com.example.model.OutputFormat
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.model.WorkerName
import com.example.workers.ValueParsers
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

object ExportManager {

    /**
     * Generates client-ready output files using ONLY ticked (non-reverted) changes.
     * Supports COMBINED_SINGLE (one deliverable per format) and SEPARATE_BY_STEP (individual file per completed stage).
     * When whiteLabelClean is true, ZERO app, developer, AI, or worker terminology appears anywhere in the outputs.
     */
    fun generateExports(
        context: Context,
        project: StudioProject,
        output: PipelineOutput,
        settings: AppSettings,
        config: ExportConfig = ExportConfig(formats = project.outputFormats)
    ): List<ExportedFileInfo> {
        val exportDir = File(context.filesDir, "exports/${project.id}").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val activeChanges = output.changes.filter { !it.reverted }
        val effectiveTitle = config.customTitle.trim().ifBlank {
            if (project.branding.useClientCompany && project.branding.clientCompanyName.isNotBlank()) {
                "${project.branding.clientCompanyName} — Analytical Report"
            } else {
                "${project.clientName} — Data Report"
            }
        }
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        val effectiveSubtitle = buildString {
            if (config.customSubtitle.trim().isNotBlank()) {
                append(config.customSubtitle.trim())
            } else {
                append(output.analysis?.domain ?: project.domain)
            }
            if (config.includeOrderNumber && project.fiverrOrderNo.isNotBlank()) {
                append("  •  Ref #${project.fiverrOrderNo}")
            }
            append("  •  $dateStr")
        }
        val baseName = buildSafeBaseName(config.customTitle.ifBlank { project.clientName })
        val authorLine = buildAuthorLine(project, settings, config)
        val chosenFormats = config.formats.ifEmpty { project.outputFormats.ifEmpty { setOf(OutputFormat.PDF) } }

        val cleanChangeText: (String) -> String = { raw ->
            if (config.whiteLabelClean) scrubInternalTags(raw) else raw
        }

        return if (config.mode == ExportMode.SEPARATE_BY_STEP) {
            generateSeparateStepExports(
                context = context,
                exportDir = exportDir,
                baseName = baseName,
                reportTitle = effectiveTitle,
                subtitle = effectiveSubtitle,
                authorLine = authorLine,
                chosenFormats = chosenFormats,
                project = project,
                output = output,
                settings = settings,
                activeChanges = activeChanges,
                config = config,
                cleanChangeText = cleanChangeText
            )
        } else {
            generateCombinedExports(
                context = context,
                exportDir = exportDir,
                baseName = baseName,
                reportTitle = effectiveTitle,
                subtitle = effectiveSubtitle,
                authorLine = authorLine,
                chosenFormats = chosenFormats,
                project = project,
                output = output,
                settings = settings,
                activeChanges = activeChanges,
                config = config,
                cleanChangeText = cleanChangeText
            )
        }
    }

    private fun generateCombinedExports(
        context: Context,
        exportDir: File,
        baseName: String,
        reportTitle: String,
        subtitle: String,
        authorLine: String?,
        chosenFormats: Set<OutputFormat>,
        project: StudioProject,
        output: PipelineOutput,
        settings: AppSettings,
        activeChanges: List<com.example.model.DataChange>,
        config: ExportConfig,
        cleanChangeText: (String) -> String
    ): List<ExportedFileInfo> {
        val results = mutableListOf<ExportedFileInfo>()
        for (format in chosenFormats) {
            val file = File(exportDir, "$baseName.${format.extension}")
            when (format) {
                OutputFormat.CSV -> {
                    CsvParser.writeToFile(file, output.afterFrame)
                }
                OutputFormat.EXCEL -> {
                    val excelSheets = buildExecutiveExcelSheets(
                        reportTitle = reportTitle,
                        subtitle = subtitle,
                        authorLine = authorLine,
                        project = project,
                        output = output,
                        activeChanges = activeChanges,
                        config = config,
                        cleanChangeText = cleanChangeText
                    )
                    XlsxParser.writeExecutiveWorkbook(file, excelSheets)
                }
                OutputFormat.WORD -> {
                    val sections = mutableListOf<Pair<String, String>>()
                    if (config.pdfIncludeNarrative && project.aiNarrative.isNotBlank()) {
                        sections.add("Executive Summary" to cleanChangeText(project.aiNarrative))
                    } else if (config.pdfIncludeNarrative) {
                        sections.add(
                            "Executive Summary" to
                                "Analyzed ${output.afterFrame.rowCount} rows × ${output.afterFrame.colCount} columns (quality score ${project.qualityScore}%)."
                        )
                    }
                    if (config.pdfIncludeDashboard) {
                        val dashLines = buildList {
                            output.dashboard?.kpis?.forEach { kpi ->
                                add("• ${kpi.title}: ${kpi.value}${if (kpi.subtitle.isNotBlank()) " (${kpi.subtitle})" else ""}")
                            }
                            output.analysis?.let { a ->
                                if (a.bestPerformer.isNotBlank()) add("• Top Performer: ${a.bestPerformer}")
                                if (a.trendDirection.isNotBlank()) add("• Trend Direction: ${a.trendDirection}")
                            }
                        }
                        if (dashLines.isNotEmpty()) {
                            sections.add("Dashboard Highlights & KPIs" to dashLines.joinToString("\n"))
                        }
                    }
                    if (config.pdfIncludeStats && output.stats.isNotEmpty()) {
                        val statsText = output.stats.joinToString("\n") { s ->
                            val nonSummable = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
                            val sumPart = if (nonSummable) "Count ${s.count}" else "Sum ${ValueParsers.formatExact(s.sum)}"
                            "• ${s.column}: $sumPart, Mean ${ValueParsers.formatExact(s.mean)}, Median ${ValueParsers.formatExact(s.median)}, Range ${ValueParsers.formatExact(s.min)}–${ValueParsers.formatExact(s.max)}"
                        }
                        sections.add("Statistical Summary" to statsText)
                    }
                    if (project.includeMlLab && config.pdfIncludeMl) {
                        output.mlReport?.let { ml ->
                            val mlLines = buildList {
                                ml.executiveTakeawaysEn.forEach { add("• $it") }
                                ml.clustering?.clusters?.forEach { seg ->
                                    add("• Segment ${seg.label}: ${seg.count} records (${String.format(Locale.ROOT, "%.0f%%", seg.sharePercent)}) — ${seg.centroidSummary}")
                                }
                                if (ml.anomalies.isNotEmpty()) {
                                    add("• Identified ${ml.anomalies.size} statistical outlier value(s) (|Z| >= 2.8).")
                                }
                            }
                            if (mlLines.isNotEmpty()) {
                                val heading = if (config.whiteLabelClean) "Advanced Statistical Modeling" else "Machine Learning Findings"
                                sections.add(heading to mlLines.joinToString("\n"))
                            }
                        }
                    }
                    if (config.pdfIncludeChangeLog) {
                        val changesText = if (activeChanges.isNotEmpty()) {
                            activeChanges.joinToString("\n") { "• [${friendlyStageLabel(it.worker)}] ${cleanChangeText(it.descriptionEn)}" }
                        } else "No modifications logged."
                        sections.add("Revision & Processing Log (${activeChanges.size})" to changesText)
                    }

                    val includeWordTable = config.pdfIncludeDataTable
                    val exportCols = if (!includeWordTable) emptyList()
                    else if (config.fullDataExport) output.afterFrame.columns
                    else output.afterFrame.columns.take(6)
                    val exportRows = if (!includeWordTable) emptyList()
                    else if (config.fullDataExport) output.afterFrame.rows
                    else output.afterFrame.rows.take(40).map { it.take(6) }
                    val wordTableTitle = when {
                        !includeWordTable -> ""
                        config.fullDataExport -> "Complete Analyzed Dataset (${exportRows.size} of ${output.afterFrame.rowCount} rows)"
                        else -> "Cleaned Data Preview (${exportRows.size} of ${output.afterFrame.rowCount} rows)"
                    }
                    DocxHandler.writeReport(
                        outputFile = file,
                        title = reportTitle,
                        subtitle = subtitle,
                        brandingLine = authorLine,
                        sections = sections,
                        tableTitle = wordTableTitle,
                        tableColumns = exportCols,
                        tableRows = exportRows
                    )
                }
                OutputFormat.PDF -> {
                    val rowCount = output.afterFrame.rowCount
                    val isAscii = !StreamingPdfDataWriter.containsNonAscii(output.afterFrame)
                    val dashTpl = DashboardTemplateEngine.recommendTemplate(output.afterFrame, output.analysis).template
                    val selectedTpl = com.example.model.DashboardTemplate.entries.firstOrNull {
                        it.name.equals(project.dashboardTemplateName, ignoreCase = true)
                    } ?: dashTpl

                    if (config.fullDataExport && config.isDataOnlyPdf && rowCount > 2_000 && isAscii) {
                        // Single compressed vector PDF containing 100% of ALL rows & columns (50k-300k+)
                        StreamingPdfDataWriter.writeFullTablePdf(
                            outputFile = file,
                            frame = output.afterFrame,
                            reportTitle = reportTitle,
                            brandingLine = authorLine,
                            headerBgHex = selectedTpl.headerBgHex,
                            accentHex = selectedTpl.primaryHex
                        )
                    } else if (config.fullDataExport && config.pdfIncludeDataTable && rowCount > 2_000 && isAscii) {
                        // Clean executive report PDF + companion streaming PDF containing 100% of ALL rows & columns
                        writePdfReport(
                            context = context,
                            outputFile = file,
                            project = project,
                            output = output,
                            settings = settings,
                            activeChangeTexts = activeChanges.map {
                                cleanChangeText(if (project.reportLanguage == "ur") it.description else it.descriptionEn)
                            },
                            reportTitle = reportTitle,
                            reportSubtitle = subtitle,
                            brandingLine = authorLine,
                            whiteLabelClean = config.whiteLabelClean,
                            fullDataExport = config.fullDataExport,
                            exportConfig = config.copy(pdfIncludeDataTable = false),
                            externalFullDataPdfNote = "All $rowCount rows (100%) are included inside the attached complete dataset PDF file."
                        )
                        val fullDataPdf = File(exportDir, "${baseName}_COMPLETE_ALL_${rowCount}_ROWS.pdf")
                        StreamingPdfDataWriter.writeFullTablePdf(
                            outputFile = fullDataPdf,
                            frame = output.afterFrame,
                            reportTitle = "$reportTitle - Full Dataset ($rowCount rows)",
                            brandingLine = authorLine,
                            headerBgHex = selectedTpl.headerBgHex,
                            accentHex = selectedTpl.primaryHex
                        )
                        if (fullDataPdf.exists()) {
                            results.add(
                                ExportedFileInfo(
                                    format = OutputFormat.PDF,
                                    filePath = fullDataPdf.absolutePath,
                                    fileName = fullDataPdf.name,
                                    sizeBytes = fullDataPdf.length(),
                                    stepLabel = "Full Dataset PDF (All $rowCount rows)"
                                )
                            )
                        }
                    } else if (config.fullDataExport && config.pdfIncludeDataTable && rowCount > 4_000) {
                        // Non-ASCII / Urdu large dataset: keep Nastaliq shaping via chunked PdfDocument parts so ZERO rows are dropped
                        if (!config.isDataOnlyPdf) {
                            writePdfReport(
                                context = context,
                                outputFile = file,
                                project = project,
                                output = output,
                                settings = settings,
                                activeChangeTexts = activeChanges.map {
                                    cleanChangeText(if (project.reportLanguage == "ur") it.description else it.descriptionEn)
                                },
                                reportTitle = reportTitle,
                                reportSubtitle = subtitle,
                                brandingLine = authorLine,
                                whiteLabelClean = config.whiteLabelClean,
                                fullDataExport = config.fullDataExport,
                                exportConfig = config.copy(pdfIncludeDataTable = false),
                                externalFullDataPdfNote = "All $rowCount rows (100%) are saved across the attached PDF data part files."
                            )
                        }
                        val chunkSize = 4_000
                        val chunks = output.afterFrame.rows.chunked(chunkSize)
                        chunks.forEachIndexed { cIdx, chunkRows ->
                            val startRow = cIdx * chunkSize + 1
                            val endRow = startRow + chunkRows.size - 1
                            val partFile = if (config.isDataOnlyPdf && cIdx == 0) {
                                file
                            } else {
                                File(exportDir, "${baseName}_DATA_PART_${cIdx + 1}_ROWS_${startRow}_TO_${endRow}.pdf")
                            }
                            val chunkFrame = output.afterFrame.copy(rows = chunkRows)
                            writePdfReport(
                                context = context,
                                outputFile = partFile,
                                project = project,
                                output = output.copy(afterFrame = chunkFrame),
                                settings = settings,
                                activeChangeTexts = emptyList(),
                                reportTitle = "$reportTitle (Rows $startRow-$endRow of $rowCount)",
                                reportSubtitle = subtitle,
                                brandingLine = authorLine,
                                whiteLabelClean = config.whiteLabelClean,
                                fullDataExport = true,
                                exportConfig = ExportConfig(
                                    pdfIncludeDashboard = false,
                                    pdfIncludeNarrative = false,
                                    pdfIncludeStats = false,
                                    pdfIncludeCharts = false,
                                    pdfIncludeForecast = false,
                                    pdfIncludeMl = false,
                                    pdfIncludeDataTable = true,
                                    pdfIncludeChangeLog = false,
                                    whiteLabelClean = config.whiteLabelClean,
                                    fullDataExport = true
                                ),
                                rowNumberOffset = startRow - 1
                            )
                            if (partFile != file && partFile.exists()) {
                                results.add(
                                    ExportedFileInfo(
                                        format = OutputFormat.PDF,
                                        filePath = partFile.absolutePath,
                                        fileName = partFile.name,
                                        sizeBytes = partFile.length(),
                                        stepLabel = "PDF Data Part ${cIdx + 1} (Rows $startRow-$endRow)"
                                    )
                                )
                            }
                        }
                    } else {
                        writePdfReport(
                            context = context,
                            outputFile = file,
                            project = project,
                            output = output,
                            settings = settings,
                            activeChangeTexts = activeChanges.map {
                                cleanChangeText(if (project.reportLanguage == "ur") it.description else it.descriptionEn)
                            },
                            reportTitle = reportTitle,
                            reportSubtitle = subtitle,
                            brandingLine = authorLine,
                            whiteLabelClean = config.whiteLabelClean,
                            fullDataExport = config.fullDataExport,
                            exportConfig = config
                        )
                    }
                }
            }
            if (file.exists()) {
                results.add(
                    ExportedFileInfo(
                        format = format,
                        filePath = file.absolutePath,
                        fileName = file.name,
                        sizeBytes = file.length(),
                        stepLabel = "Complete Package"
                    )
                )
            }
        }
        // Big-data safeguard: if user exports PDF/Word on large data (e.g. 50k–300k rows),
        // automatically attach complete 100%-rows CSV (and Excel up to 100k rows if missing) so ZERO client rows are ever lost!
        val needsFullCsvPair = config.fullDataExport &&
            config.pdfIncludeDataTable &&
            output.afterFrame.rowCount > 5_000 &&
            OutputFormat.CSV !in chosenFormats &&
            OutputFormat.EXCEL !in chosenFormats
        if (needsFullCsvPair) {
            val fullCsv = File(exportDir, "${baseName}_COMPLETE_ALL_${output.afterFrame.rowCount}_ROWS.csv")
            CsvParser.writeToFile(fullCsv, output.afterFrame)
            if (fullCsv.exists()) {
                results.add(
                    ExportedFileInfo(
                        format = OutputFormat.CSV,
                        filePath = fullCsv.absolutePath,
                        fileName = fullCsv.name,
                        sizeBytes = fullCsv.length(),
                        stepLabel = "Full Dataset CSV (${output.afterFrame.rowCount} rows)"
                    )
                )
            }
            if (output.afterFrame.rowCount <= 100_000) {
                val fullXlsx = File(exportDir, "${baseName}_COMPLETE_ALL_${output.afterFrame.rowCount}_ROWS.xlsx")
                val excelSheets = buildExecutiveExcelSheets(
                    reportTitle = reportTitle,
                    subtitle = subtitle,
                    authorLine = authorLine,
                    project = project,
                    output = output,
                    activeChanges = activeChanges,
                    config = config,
                    cleanChangeText = cleanChangeText
                )
                XlsxParser.writeExecutiveWorkbook(fullXlsx, excelSheets)
                if (fullXlsx.exists()) {
                    results.add(
                        ExportedFileInfo(
                            format = OutputFormat.EXCEL,
                            filePath = fullXlsx.absolutePath,
                            fileName = fullXlsx.name,
                            sizeBytes = fullXlsx.length(),
                            stepLabel = "Full Dataset Excel (${output.afterFrame.rowCount} rows)"
                        )
                    )
                }
            }
        }
        return results
    }

    private fun generateSeparateStepExports(
        context: Context,
        exportDir: File,
        baseName: String,
        reportTitle: String,
        subtitle: String,
        authorLine: String?,
        chosenFormats: Set<OutputFormat>,
        project: StudioProject,
        output: PipelineOutput,
        settings: AppSettings,
        activeChanges: List<com.example.model.DataChange>,
        config: ExportConfig,
        cleanChangeText: (String) -> String
    ): List<ExportedFileInfo> {
        val results = mutableListOf<ExportedFileInfo>()
        val selected = project.selectedWorkers
        val tableFormats = chosenFormats.filter { it == OutputFormat.EXCEL || it == OutputFormat.CSV }
        val docFormats = chosenFormats.filter { it == OutputFormat.PDF || it == OutputFormat.WORD }
        val fallbackFormat = chosenFormats.first()

        fun addFile(file: File, fmt: OutputFormat, label: String) {
            if (file.exists()) {
                results.add(ExportedFileInfo(fmt, file.absolutePath, file.name, file.length(), label))
            }
        }

        fun exportDataFrameStep(stepNum: String, slug: String, label: String, frame: DataFrame) {
            val targets = tableFormats.ifEmpty { listOf(fallbackFormat) }
            targets.forEach { fmt ->
                val f = File(exportDir, "${baseName}_${stepNum}_${slug}.${fmt.extension}")
                when (fmt) {
                    OutputFormat.CSV -> CsvParser.writeToFile(f, frame)
                    OutputFormat.EXCEL -> XlsxParser.writeWorkbook(f, listOf(label.take(30) to frame))
                    OutputFormat.WORD -> DocxHandler.writeReport(
                        outputFile = f,
                        title = "$reportTitle — $label",
                        subtitle = subtitle,
                        brandingLine = authorLine,
                        sections = listOf("Overview" to "${frame.rowCount} rows × ${frame.colCount} columns."),
                        tableTitle = if (config.fullDataExport) "$label (All ${frame.rowCount} rows)" else "$label (Preview)",
                        tableColumns = if (config.fullDataExport) frame.columns else frame.columns.take(6),
                        tableRows = if (config.fullDataExport) frame.rows else frame.rows.take(40).map { it.take(6) }
                    )
                    OutputFormat.PDF -> {
                        if (config.fullDataExport && frame.rowCount > 2_000 && !StreamingPdfDataWriter.containsNonAscii(frame)) {
                            StreamingPdfDataWriter.writeFullTablePdf(
                                outputFile = f,
                                frame = frame,
                                reportTitle = "$reportTitle - $label",
                                brandingLine = authorLine
                            )
                        } else {
                            val stepOut = output.copy(
                                afterFrame = frame,
                                analysis = null, stats = emptyList(), charts = emptyList(), dashboard = null, prediction = null, mlReport = null
                            )
                            writePdfReport(
                                context = context,
                                outputFile = f,
                                project = project.copy(includeAiSummary = false, includeMlLab = false, includeDataPreviewInPdf = true),
                                output = stepOut,
                                settings = settings,
                                activeChangeTexts = activeChanges.filter {
                                    when (slug) {
                                        "Cleaned_Data" -> it.worker == WorkerName.CLEANING || it.worker == WorkerName.ENTRY
                                        "Formatted_Data" -> it.worker == WorkerName.FORMATTING
                                        else -> true
                                    }
                                }.map { cleanChangeText(if (project.reportLanguage == "ur") it.description else it.descriptionEn) },
                                reportTitle = "$reportTitle — $label",
                                reportSubtitle = subtitle,
                                brandingLine = authorLine,
                                whiteLabelClean = config.whiteLabelClean,
                                fullDataExport = config.fullDataExport,
                                exportConfig = ExportConfig(
                                    pdfIncludeDashboard = false,
                                    pdfIncludeNarrative = false,
                                    pdfIncludeStats = false,
                                    pdfIncludeCharts = false,
                                    pdfIncludeForecast = false,
                                    pdfIncludeMl = false,
                                    pdfIncludeDataTable = true,
                                    pdfIncludeChangeLog = false,
                                    whiteLabelClean = config.whiteLabelClean,
                                    fullDataExport = config.fullDataExport
                                )
                            )
                        }
                    }
                }
                addFile(f, fmt, label)
            }
        }

        // 01. Cleaned Data snapshot
        if (config.pdfIncludeDataTable && (WorkerName.CLEANING in selected || WorkerName.ENTRY in selected)) {
            val cleanedDf = output.stepFrames[WorkerName.CLEANING]
                ?: output.stepFrames[WorkerName.ENTRY]
                ?: output.afterFrame
            exportDataFrameStep("01", "Cleaned_Data", "Data Cleaning", cleanedDf)
        }

        // 02. Formatted Data snapshot
        if (config.pdfIncludeDataTable && WorkerName.FORMATTING in selected) {
            val fmtDf = output.stepFrames[WorkerName.FORMATTING] ?: output.afterFrame
            exportDataFrameStep("02", "Formatted_Data", "Standardization", fmtDf)
        }

        // 03. Exploratory Analysis
        output.analysis?.let { analysis ->
            if ((config.pdfIncludeNarrative || config.pdfIncludeStats) && WorkerName.ANALYSIS in selected) {
                val rows = buildList {
                    add(listOf("Domain", analysis.domain))
                    add(listOf("Top Performer", analysis.bestPerformer))
                    add(listOf("Lowest Performer", analysis.worstPerformer))
                    add(listOf("Trend Direction", analysis.trendDirection))
                    analysis.insights.forEachIndexed { idx, insight -> add(listOf("Insight ${idx + 1}", insight)) }
                }
                exportDataFrameStep("03", "Analysis_Summary", "Exploratory Analysis", DataFrame(listOf("Metric", "Finding"), rows, "Analysis"))
            }
        }

        // 04. Statistical Summary
        if ((config.pdfIncludeStats || config.isSummaryOnly) && WorkerName.STATISTICS in selected && output.stats.isNotEmpty()) {
            val statsDf = DataFrame(
                listOf("Column", "Count", "Sum", "Mean", "Median", "Min", "Max", "StdDev"),
                output.stats.map {
                    val nonSummable = ValueParsers.isIdentifierColumn(it.column) || ValueParsers.isNonSummableColumn(it.column)
                    listOf(
                        it.column,
                        it.count.toString(),
                        if (nonSummable) "—" else ValueParsers.formatPlainNumber(it.sum, 6),
                        ValueParsers.formatPlainNumber(it.mean, 6),
                        ValueParsers.formatPlainNumber(it.median, 6),
                        ValueParsers.formatPlainNumber(it.min, 6),
                        ValueParsers.formatPlainNumber(it.max, 6),
                        ValueParsers.formatPlainNumber(it.stdDev, 6)
                    )
                },
                "Statistics"
            )
            exportDataFrameStep("04", "Statistical_Summary", "Statistics", statsDf)
        }

        // 05. Visual Charts
        if ((config.pdfIncludeCharts || config.pdfIncludeDashboard) && WorkerName.GRAPH in selected && output.charts.isNotEmpty()) {
            val chartTargets = docFormats.ifEmpty { listOf(fallbackFormat) }
            chartTargets.forEach { fmt ->
                val f = File(exportDir, "${baseName}_05_Charts_Report.${fmt.extension}")
                when (fmt) {
                    OutputFormat.PDF -> writePdfReport(
                        context = context,
                        outputFile = f,
                        project = project.copy(includeAiSummary = false, includeMlLab = false, includeDataPreviewInPdf = false),
                        output = output.copy(analysis = null, stats = emptyList(), dashboard = null, prediction = null, mlReport = null),
                        settings = settings,
                        activeChangeTexts = emptyList(),
                        reportTitle = "$reportTitle — Visual Analytics",
                        reportSubtitle = subtitle,
                        brandingLine = authorLine,
                        whiteLabelClean = config.whiteLabelClean,
                        fullDataExport = false,
                        exportConfig = ExportConfig(
                            pdfIncludeDashboard = false,
                            pdfIncludeNarrative = false,
                            pdfIncludeStats = false,
                            pdfIncludeCharts = true,
                            pdfIncludeForecast = false,
                            pdfIncludeMl = false,
                            pdfIncludeDataTable = false,
                            pdfIncludeChangeLog = false,
                            whiteLabelClean = config.whiteLabelClean,
                            fullDataExport = false
                        )
                    )
                    OutputFormat.WORD -> DocxHandler.writeReport(
                        outputFile = f,
                        title = "$reportTitle — Visual Analytics",
                        subtitle = subtitle,
                        brandingLine = authorLine,
                        sections = output.charts.map { c ->
                            c.title to c.points.take(12).joinToString("\n") { "• ${it.label}: ${ValueParsers.formatExact(it.y)}" }
                        },
                        tableTitle = null, tableColumns = emptyList(), tableRows = emptyList()
                    )
                    OutputFormat.EXCEL -> {
                        val sheets = output.charts.take(5).mapIndexed { i, c ->
                            c.title.take(28).ifBlank { "Chart ${i + 1}" } to DataFrame(
                                listOf(c.xLabel.ifBlank { "Label" }, c.yLabel.ifBlank { "Value" }),
                                c.points.map { listOf(it.label, ValueParsers.formatExact(it.y)) },
                                "Chart"
                            )
                        }
                        XlsxParser.writeWorkbook(f, sheets)
                    }
                    OutputFormat.CSV -> {
                        val rows = output.charts.flatMap { c -> c.points.map { listOf(c.title, it.label, ValueParsers.formatExact(it.y)) } }
                        f.writeText(CsvParser.write(DataFrame(listOf("Chart", "Label", "Value"), rows, "Charts")), Charsets.UTF_8)
                    }
                }
                addFile(f, fmt, "Visual Analytics")
            }
        }

        // 06. KPI Dashboard
        output.dashboard?.let { db ->
            if (config.pdfIncludeDashboard && WorkerName.DASHBOARD in selected) {
                val kpiDf = DataFrame(
                    listOf("KPI", "Value", "Detail"),
                    db.kpis.map { listOf(it.title, it.value, it.subtitle) },
                    "KPIs"
                )
                exportDataFrameStep("06", "Dashboard_KPIs", "Executive KPIs", kpiDf)
            }
        }

        // 07. Trend Forecast
        output.prediction?.let { pred ->
            if (config.pdfIncludeForecast && WorkerName.PREDICTION in selected) {
                val predDf = DataFrame(
                    listOf("Period", "Projected Value", "Confidence", "R²"),
                    pred.forecasts.map { (p, v) ->
                        listOf(p, ValueParsers.formatExact(v), pred.confidence.label, String.format(Locale.ROOT, "%.2f", pred.rSquared))
                    },
                    "Forecast"
                )
                exportDataFrameStep("07", "Trend_Forecast", "Trend Forecasting", predDf)
            }
        }

        // 08. Advanced Statistical Modeling (only if includeMlLab AND pdfIncludeMl ON)
        if (project.includeMlLab && config.pdfIncludeMl && output.mlReport != null) {
            val mlRows = buildMlRows(output.mlReport)
            if (mlRows.isNotEmpty()) {
                val lbl = if (config.whiteLabelClean) "Advanced Analytics" else "ML Lab"
                exportDataFrameStep("08", "Advanced_Analytics", lbl, DataFrame(listOf("Metric", "Finding"), mlRows, lbl))
            }
        }

        // 09. Quality Assurance & Change Log
        if (config.pdfIncludeChangeLog && activeChanges.isNotEmpty()) {
            val logDf = DataFrame(
                listOf("Stage", "Category", "Description"),
                activeChanges.map { listOf(friendlyStageLabel(it.worker), it.type.replace('_', ' '), cleanChangeText(it.descriptionEn)) },
                "Quality Log"
            )
            exportDataFrameStep("09", "Quality_Audit_Log", "Quality Assurance", logDf)
        }

        return results
    }

    private fun buildExecutiveExcelSheets(
        reportTitle: String,
        subtitle: String,
        authorLine: String?,
        project: StudioProject,
        output: PipelineOutput,
        activeChanges: List<com.example.model.DataChange>,
        config: ExportConfig,
        cleanChangeText: (String) -> String
    ): List<StyledExcelSheet> {
        val sheets = mutableListOf<StyledExcelSheet>()
        val isPowerBi = project.dashboardTemplateName.equals("POWER_BI", ignoreCase = true)

        // 1. Executive Summary sheet (only when Summary or Dashboard is selected)
        if (config.pdfIncludeNarrative || config.pdfIncludeDashboard) {
            val summaryRows = mutableListOf<List<String>>()
            summaryRows.add(listOf("Report Title", reportTitle, "Active Deliverable"))
            summaryRows.add(listOf("Client / Subject", project.clientName.ifBlank { "Client" }, "Verified"))
            if (config.includeOrderNumber && project.fiverrOrderNo.isNotBlank()) {
                summaryRows.add(listOf("Reference #", project.fiverrOrderNo, "Order Tracking"))
            }
            summaryRows.add(listOf("Detected Domain", output.analysis?.domain ?: project.domain, "Auto-Detected"))
            summaryRows.add(listOf("Rows (Before to After)", "${output.beforeFrame.rowCount} to ${output.afterFrame.rowCount}", "Cleaned"))
            summaryRows.add(listOf("Columns", output.afterFrame.colCount.toString(), "Structured"))
            summaryRows.add(listOf("Data Quality Score", "${project.qualityScore}%", if (project.qualityScore >= 85) "PASS" else "Reviewed"))
            summaryRows.add(listOf("Changes Applied", activeChanges.size.toString(), "Audited"))
            if (authorLine != null) {
                summaryRows.add(listOf("Prepared By", authorLine, "Analyst"))
            }
            output.analysis?.let { a ->
                if (a.bestPerformer.isNotBlank()) summaryRows.add(listOf("Top Performer", a.bestPerformer, "Insight"))
                if (a.trendDirection.isNotBlank()) summaryRows.add(listOf("Trend Direction", a.trendDirection, "Trend"))
            }
            if (config.pdfIncludeDashboard) {
                output.dashboard?.kpis?.forEach { kpi ->
                    summaryRows.add(listOf("KPI: ${kpi.title}", kpi.value, kpi.subtitle.ifBlank { "Dashboard" }))
                }
            }
            if (project.includeMlLab && config.pdfIncludeMl) {
                output.mlReport?.recommendedModel?.let { rec ->
                    summaryRows.add(
                        listOf(
                            "Best ML Model",
                            "${rec.modelType.label} (R2=${String.format(Locale.ROOT, "%.2f", rec.rSquared)})",
                            "RECOMMENDED"
                        )
                    )
                }
            }
            if (config.pdfIncludeNarrative && project.aiNarrative.isNotBlank()) {
                val cleaned = cleanChangeText(project.aiNarrative)
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val brief = if (cleaned.length <= 2000) cleaned else cleaned.take(2000).substringBeforeLast(' ') + "..."
                summaryRows.add(listOf("Executive Summary", brief, "Summary"))
            }
            val sheetTitle = if (config.isDashboardOnly) "Dashboard Overview" else "Executive Summary"
            sheets.add(
                StyledExcelSheet(
                    name = sheetTitle,
                    frame = DataFrame(listOf("Metric", "Value", "Status"), summaryRows, sheetTitle),
                    headerTheme = if (isPowerBi) ExcelHeaderTheme.CHARCOAL else ExcelHeaderTheme.NAVY,
                    titleBanner = reportTitle,
                    subtitleBanner = subtitle,
                    enableAutoFilter = false,
                    enableFreezeHeader = true,
                    addTotalsRow = false
                )
            )
        }

        // 2. Cleaned Data sheet (only when Analyzed Data checkbox is ticked)
        if (config.pdfIncludeDataTable) {
            sheets.add(
                StyledExcelSheet(
                    name = "Cleaned Data",
                    frame = output.afterFrame,
                    headerTheme = ExcelHeaderTheme.NAVY,
                    enableAutoFilter = output.afterFrame.columns.isNotEmpty() && output.afterFrame.rowCount > 0,
                    enableFreezeHeader = true,
                    addTotalsRow = output.afterFrame.rowCount in 2..300_000,
                    enableConditionalFormatting = true
                )
            )
        }

        // 3. Pivot Summary sheet (only when Dashboard checkbox is ticked)
        if (config.pdfIncludeDashboard) {
            val pivotDf = buildPivotSummaryFrame(output.afterFrame)
            if (pivotDf != null) {
                sheets.add(
                    StyledExcelSheet(
                        name = "Pivot Summary",
                        frame = pivotDf,
                        headerTheme = if (isPowerBi) ExcelHeaderTheme.TEAL else ExcelHeaderTheme.INDIGO,
                        titleBanner = "Pivot Analysis — ${pivotDf.sheetName}",
                        subtitleBanner = "Grouped totals, averages, record counts, and share percentages",
                        enableAutoFilter = true,
                        enableFreezeHeader = true,
                        addTotalsRow = true,
                        enableConditionalFormatting = true
                    )
                )
            }
        }

        // 4. Proper Numeric Statistics sheet (only when Statistics or Summary/Dashboard is ticked)
        if ((config.pdfIncludeStats || config.isSummaryOnly) && output.stats.isNotEmpty()) {
            val statsDf = DataFrame(
                listOf("Column", "Count", "Sum", "Mean", "Median", "Min", "Max", "Std Dev"),
                output.stats.map { s ->
                    val nonSummable = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
                    listOf(
                        s.column,
                        s.count.toString(),
                        if (nonSummable) "—" else ValueParsers.formatPlainNumber(s.sum, 6),
                        ValueParsers.formatPlainNumber(s.mean, 6),
                        ValueParsers.formatPlainNumber(s.median, 6),
                        ValueParsers.formatPlainNumber(s.min, 6),
                        ValueParsers.formatPlainNumber(s.max, 6),
                        ValueParsers.formatPlainNumber(s.stdDev, 6)
                    )
                },
                "Statistics"
            )
            sheets.add(
                StyledExcelSheet(
                    name = "Statistics",
                    frame = statsDf,
                    headerTheme = ExcelHeaderTheme.TEAL,
                    titleBanner = "Descriptive Statistics",
                    subtitleBanner = "Computed across all cleaned numeric variables",
                    enableAutoFilter = true,
                    enableFreezeHeader = true,
                    addTotalsRow = false
                )
            )
        }

        // 5. ML Model Comparison Tournament sheet (only if BOTH project ML Lab and export ML checkbox are ON)
        if (project.includeMlLab && config.pdfIncludeMl) {
            output.mlReport?.let { ml ->
                if (ml.modelComparison.isNotEmpty()) {
                    val sheetTitle = if (config.whiteLabelClean) "Predictive Models" else "ML Model Comparison"
                    val modelDf = DataFrame(
                        listOf("Rank", "Model", "Category", "Target", "Test R2", "Fit %", "RMSE", "MAE", "Status", "Best For"),
                        ml.modelComparison.map { m ->
                            listOf(
                                m.rank.toString(),
                                m.modelType.label,
                                m.modelType.family,
                                m.targetColumn,
                                String.format(Locale.ROOT, "%.3f", m.rSquared),
                                "${m.accuracyPercent}%",
                                ValueParsers.formatExact(m.rmse),
                                ValueParsers.formatExact(m.mae),
                                if (m.isRecommended) "RECOMMENDED" else "Evaluated",
                                m.bestForEn
                            )
                        },
                        sheetTitle
                    )
                    sheets.add(
                        StyledExcelSheet(
                            name = sheetTitle,
                            frame = modelDf,
                            headerTheme = ExcelHeaderTheme.CHARCOAL,
                            titleBanner = "$sheetTitle — 80/20 Holdout Evaluation",
                            subtitleBanner = ml.recommendationReasonEn.ifBlank { "Ranked by Test R² and lowest RMSE" },
                            enableAutoFilter = true,
                            enableFreezeHeader = true,
                            addTotalsRow = false
                        )
                    )
                }

                val mlRows = buildMlRows(ml)
                if (mlRows.isNotEmpty()) {
                    val sheetName = if (config.whiteLabelClean) "Advanced Analytics" else "ML Insights"
                    sheets.add(
                        StyledExcelSheet(
                            name = sheetName,
                            frame = DataFrame(listOf("Model / Metric", "Finding"), mlRows, sheetName),
                            headerTheme = ExcelHeaderTheme.INDIGO,
                            titleBanner = "$sheetName & Key Drivers",
                            subtitleBanner = "Correlations, segments, anomalies, and column profiling",
                            enableAutoFilter = true,
                            enableFreezeHeader = true
                        )
                    )
                }
            }
        }

        // 6. Audit / Change Log sheet (only when Change Log checkbox is ticked)
        if (config.pdfIncludeChangeLog && activeChanges.isNotEmpty()) {
            val changesDf = DataFrame(
                listOf("Stage", "Category", "Description"),
                activeChanges.map {
                    listOf(
                        friendlyStageLabel(it.worker),
                        it.type.replace('_', ' '),
                        cleanChangeText(it.descriptionEn)
                    )
                },
                "Change Log"
            )
            sheets.add(
                StyledExcelSheet(
                    name = "Change Log",
                    frame = changesDf,
                    headerTheme = ExcelHeaderTheme.CHARCOAL,
                    titleBanner = "Quality & Revision Log",
                    subtitleBanner = "${activeChanges.size} verified modifications applied",
                    enableAutoFilter = true,
                    enableFreezeHeader = true
                )
            )
        }
        // Safe fallback so workbook is never empty even if all optional sheets were empty
        if (sheets.isEmpty()) {
            sheets.add(
                StyledExcelSheet(
                    name = "Cleaned Data",
                    frame = output.afterFrame,
                    headerTheme = ExcelHeaderTheme.NAVY,
                    enableAutoFilter = output.afterFrame.columns.isNotEmpty() && output.afterFrame.rowCount > 0,
                    enableFreezeHeader = true,
                    addTotalsRow = output.afterFrame.rowCount in 2..300_000,
                    enableConditionalFormatting = true
                )
            )
        }
        return sheets
    }

    internal fun buildPivotSummaryFrame(frame: DataFrame): DataFrame? {
        if (frame.columns.size < 2 || frame.rows.size < 3) return null
        val sample = frame.rows.take(400)
        val catIdx = frame.columns.indices.firstOrNull { cIdx ->
            val colName = frame.columns[cIdx]
            val vals = sample.mapNotNull { it.getOrNull(cIdx)?.trim()?.takeIf(String::isNotEmpty) }
            if (vals.isEmpty()) return@firstOrNull false
            if (ValueParsers.isIdentifierColumn(colName, vals)) return@firstOrNull false
            val numericCount = vals.count { ValueParsers.parseNumber(it) != null }
            val uniqueCount = vals.toSet().size
            numericCount < vals.size * 0.4 && uniqueCount in 2..80 && uniqueCount <= (vals.size * 0.85).toInt().coerceAtLeast(2)
        } ?: return null

        val numericCandidates = frame.columns.indices.filter { cIdx ->
            if (cIdx == catIdx) return@filter false
            val colName = frame.columns[cIdx]
            val vals = sample.mapNotNull { it.getOrNull(cIdx)?.trim()?.takeIf(String::isNotEmpty) }
            vals.isNotEmpty() &&
                !ValueParsers.isIdentifierColumn(colName, vals) &&
                vals.count { ValueParsers.parseNumber(it) != null } >= vals.size * 0.65
        }
        val numIdx = numericCandidates.firstOrNull { cIdx ->
            !ValueParsers.isNonSummableColumn(frame.columns[cIdx])
        } ?: numericCandidates.firstOrNull() ?: return null

        val catCol = frame.columns[catIdx]
        val numCol = frame.columns[numIdx]
        val grouped = linkedMapOf<String, Pair<Int, Double>>()
        var grandTotal = 0.0
        for (row in frame.rows) {
            val key = row.getOrNull(catIdx)?.trim()?.takeIf(String::isNotEmpty) ?: "Other"
            val v = ValueParsers.parseNumber(row.getOrNull(numIdx).orEmpty()) ?: continue
            val prev = grouped[key] ?: (0 to 0.0)
            grouped[key] = (prev.first + 1) to (prev.second + v)
            grandTotal += v
        }
        if (grouped.size < 2 || grandTotal == 0.0) return null

        val sortedAll = grouped.entries.sortedByDescending { it.value.second }
        val displayEntries: List<Pair<String, Pair<Int, Double>>> = if (sortedAll.size > 25) {
            val top = sortedAll.take(24).map { it.key to it.value }.toMutableList()
            val rest = sortedAll.drop(24)
            val otherCnt = rest.sumOf { it.value.first }
            val otherSum = rest.sumOf { it.value.second }
            val existingOtherIdx = top.indexOfFirst { it.first.equals("Other", ignoreCase = true) }
            if (existingOtherIdx >= 0) {
                val cur = top[existingOtherIdx]
                top[existingOtherIdx] = cur.first to ((cur.second.first + otherCnt) to (cur.second.second + otherSum))
            } else {
                top.add("Other" to (otherCnt to otherSum))
            }
            top
        } else {
            sortedAll.map { it.key to it.value }
        }

        val rows = displayEntries.map { (cat, pair) ->
            val (cnt, sum) = pair
            val avg = sum / cnt.coerceAtLeast(1)
            val share = (sum / grandTotal) * 100.0
            listOf(
                cat,
                cnt.toString(),
                ValueParsers.formatPlainNumber(sum, 6),
                ValueParsers.formatPlainNumber(avg, 6),
                "${ValueParsers.formatPlainNumber(share, 2)}%"
            )
        }
        return DataFrame(
            columns = listOf(catCol, "Records", "Total $numCol", "Avg $numCol", "Share %"),
            rows = rows,
            sheetName = "$numCol by $catCol"
        )
    }

    private fun buildMlRows(ml: com.example.workers.MlLabReport): List<List<String>> = buildList {
        ml.recommendedModel?.let { rec ->
            add(listOf("RECOMMENDED MODEL", "${rec.modelType.label} | R2=${String.format(Locale.ROOT, "%.3f", rec.rSquared)} | RMSE=${ValueParsers.formatCompact(rec.rmse)} | ${ml.recommendationReasonEn}"))
        }
        ml.executiveTakeawaysEn.forEach { add(listOf("Insight", it)) }
        ml.modelComparison.forEach { m ->
            add(listOf("#${m.rank} ${m.modelType.label}", "Target=${m.targetColumn} | Test R2=${String.format(Locale.ROOT, "%.3f", m.rSquared)} | RMSE=${ValueParsers.formatCompact(m.rmse)} | MAE=${ValueParsers.formatCompact(m.mae)}"))
        }
        ml.columnProfiles.forEach { cp ->
            add(listOf("Cell Type: ${cp.columnName}", "${cp.semanticType.label} (${(cp.confidence * 100).toInt()}% confidence, ${cp.uniqueCount} unique)"))
        }
        ml.regression?.let { r ->
            add(listOf("Linear Regression", "${r.featureColumn} -> ${r.targetColumn} (R2=${String.format(Locale.ROOT, "%.2f", r.rSquared)}, RMSE=${ValueParsers.formatCompact(r.rmse)})"))
        }
        ml.correlations.forEach { c ->
            add(listOf("Correlation", "${c.colA} vs ${c.colB}: r=${String.format(Locale.ROOT, "%.2f", c.r)} (${c.strength})"))
        }
        ml.clustering?.clusters?.forEach { seg ->
            add(listOf("Segment", "${seg.label}: ${seg.count} records (${String.format(Locale.ROOT, "%.0f%%", seg.sharePercent)}) - ${seg.centroidSummary}"))
        }
        ml.anomalies.forEach { an ->
            add(listOf("Outlier", "Row ${an.rowNumber} | ${an.column} = ${an.value} (Z=${String.format(Locale.ROOT, "%+.1f", an.zScore)})"))
        }
    }

    private fun friendlyStageLabel(worker: WorkerName): String = when (worker) {
        WorkerName.ENTRY -> "Data Preparation"
        WorkerName.CLEANING -> "Data Cleaning"
        WorkerName.FORMATTING -> "Standardization"
        WorkerName.ANALYSIS -> "Exploratory Analysis"
        WorkerName.STATISTICS -> "Statistical Summary"
        WorkerName.GRAPH -> "Visual Analytics"
        WorkerName.DASHBOARD -> "Executive KPIs"
        WorkerName.PREDICTION -> "Trend Forecasting"
        WorkerName.CHECK -> "Quality Assurance"
    }

    private fun scrubInternalTags(text: String): String =
        text.replace(Regex("\\[AI Data Scientist\\]\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\bBuilt-in Gemini AI\\b", RegexOption.IGNORE_CASE), "Quality Verification")
            .replace(Regex("\\bAbbasi? Data Studio\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\bGemini\\b", RegexOption.IGNORE_CASE), "Analytical Review")
            .replace(Regex("\\bworker(s)?\\b", RegexOption.IGNORE_CASE), "processing step$1")
            .replace("\u2192", " to ")
            .replace("\u2194", " vs ")
            .replace("\u2713", "")
            .replace("\u26A0", "")
            .replace("\u2605", "")
            .replace("\u2265", ">=")
            .replace("\u2248", "~")
            .replace(Regex(" {2,}"), " ")
            .trim()

    fun copyExportToUri(context: Context, sourcePath: String, destinationUri: Uri): Boolean {
        return runCatching {
            val src = File(sourcePath)
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                src.inputStream().use { input -> input.copyTo(out) }
            }
            true
        }.getOrDefault(false)
    }

    fun shareFile(context: Context, filePath: String, mimeType: String, title: String) {
        val file = File(filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareText(context: Context, text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun buildAuthorLine(project: StudioProject, settings: AppSettings, config: ExportConfig): String? {
        if (config.customAuthor.trim().isNotBlank()) {
            return "Prepared by ${config.customAuthor.trim()}"
        }
        if (config.whiteLabelClean) return null
        val b = project.branding
        if (!b.anyBrandingEnabled) return null
        val parts = mutableListOf<String>()
        if (b.useClientCompany && b.clientCompanyName.isNotBlank()) {
            parts.add("Prepared for ${b.clientCompanyName}")
        }
        if (b.includeMyName) {
            val name = settings.myName.ifBlank { "Analyst" }
            parts.add("Prepared by $name")
        }
        return parts.joinToString(" • ").ifBlank { null }
    }

    private fun buildSafeBaseName(clientName: String): String {
        val cleaned = clientName.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifEmpty { "DataReport" }
        val stamp = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
        return "${cleaned}_$stamp"
    }

    private fun writePdfReport(
        context: Context,
        outputFile: File,
        project: StudioProject,
        output: PipelineOutput,
        settings: AppSettings,
        activeChangeTexts: List<String>,
        reportTitle: String,
        reportSubtitle: String,
        brandingLine: String?,
        whiteLabelClean: Boolean,
        fullDataExport: Boolean = true,
        exportConfig: ExportConfig = ExportConfig(whiteLabelClean = whiteLabelClean, fullDataExport = fullDataExport),
        externalFullDataPdfNote: String? = null,
        rowNumberOffset: Int = 0
    ) {
        val isUrdu = project.reportLanguage == "ur"
        val bodyTypeface: Typeface = if (isUrdu) {
            ResourcesCompat.getFont(context, R.font.noto_nastaliq_urdu) ?: Typeface.DEFAULT
        } else {
            ResourcesCompat.getFont(context, R.font.inter) ?: Typeface.DEFAULT
        }

        val portraitWidth = 595 // A4 portrait @ 72dpi
        val portraitHeight = 842
        var pageWidth = portraitWidth
        var pageHeight = portraitHeight
        val margin = 34f
        var contentWidth = pageWidth - margin * 2
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())

        val pdf = PdfDocument()
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        var y = margin

        fun drawPageFooter() {
            val footerLine = Paint().apply { color = Color.parseColor("#E5E7EB"); strokeWidth = 0.8f }
            canvas.drawLine(margin, pageHeight - 30f, pageWidth - margin, pageHeight - 30f, footerLine)
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#9CA3AF")
                textSize = 8.2f
                typeface = bodyTypeface
            }
            if (brandingLine != null) {
                canvas.drawText(brandingLine.take(64), margin, pageHeight - 17f, footerPaint)
            }
            val pgTxt = "Page $pageNum"
            val pgW = footerPaint.measureText(pgTxt)
            canvas.drawText(pgTxt, pageWidth - margin - pgW, pageHeight - 17f, footerPaint)
        }

        fun drawRunningHeader() {
            val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#4338CA")
                textSize = 8.5f
                typeface = Typeface.create(bodyTypeface, Typeface.BOLD)
            }
            canvas.drawText(reportTitle.take(64), margin, 26f, hdrPaint)
            val dateP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#9CA3AF")
                textSize = 8f
                typeface = bodyTypeface
            }
            val dw = dateP.measureText(dateStr)
            canvas.drawText(dateStr, pageWidth - margin - dw, 26f, dateP)
            val rule = Paint().apply { color = Color.parseColor("#E5E7EB"); strokeWidth = 0.8f }
            canvas.drawLine(margin, 32f, pageWidth - margin, 32f, rule)
        }

        fun newPage(landscape: Boolean = false) {
            drawPageFooter()
            pdf.finishPage(page)
            pageNum++
            pageWidth = if (landscape) portraitHeight else portraitWidth
            pageHeight = if (landscape) portraitWidth else portraitHeight
            contentWidth = pageWidth - margin * 2
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            drawRunningHeader()
            y = 46f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 44f) newPage()
        }

        val dashSnapshot = DashboardTemplateEngine.buildSnapshot(
            frame = output.afterFrame,
            analysis = output.analysis,
            stats = output.stats,
            charts = output.charts,
            qualityScoreOverride = project.qualityScore,
            savedTemplateName = project.dashboardTemplateName,
            mlReport = output.mlReport
        )
        val tpl = dashSnapshot.template
        val tplPrimaryInt = runCatching { Color.parseColor(tpl.primaryHex) }.getOrDefault(Color.parseColor("#4338CA"))
        val tplHeaderInt = runCatching { Color.parseColor(tpl.headerBgHex) }.getOrDefault(Color.parseColor("#1E293B"))
        val tplChartColors = tpl.chartPaletteHex.map { hex -> runCatching { Color.parseColor(hex) }.getOrDefault(tplPrimaryInt) }

        val showDashboard = exportConfig.pdfIncludeDashboard
        val showNarrative = exportConfig.pdfIncludeNarrative
        val showStats = exportConfig.pdfIncludeStats && output.stats.isNotEmpty()
        val showCharts = exportConfig.pdfIncludeCharts && output.charts.isNotEmpty()
        val showForecast = exportConfig.pdfIncludeForecast && output.prediction != null
        val showMl = project.includeMlLab && exportConfig.pdfIncludeMl && output.mlReport != null
        val showDataTable = exportConfig.pdfIncludeDataTable && output.afterFrame.columns.isNotEmpty() && output.afterFrame.rows.isNotEmpty()
        val showChangeLog = exportConfig.pdfIncludeChangeLog && activeChangeTexts.isNotEmpty()

        // Track whether we have already placed content on Page 1
        var isFreshPageOne = true

        if (showDashboard) {
            // === PAGE 1: Full-Bleed Template-Matched Executive BI Dashboard ===
            val logoBmp = if (project.branding.includeMyLogo && settings.myLogoUri.isNotBlank()) {
                loadBitmapFromUri(context, settings.myLogoUri)
            } else null
            PdfDashboardRenderer.drawDashboardPage(
                canvas = canvas,
                pageWidth = pageWidth.toFloat(),
                pageHeight = pageHeight.toFloat(),
                margin = margin,
                reportTitle = reportTitle,
                reportSubtitle = reportSubtitle,
                brandingLine = brandingLine,
                logoBitmap = logoBmp,
                snapshot = dashSnapshot,
                bodyTypeface = bodyTypeface,
                isUrdu = isUrdu
            )
            logoBmp?.recycle()
            isFreshPageOne = false

            // Start Page 2 cleanly (white print-friendly background) for any additional ticked sections
            val hasMoreSections = showNarrative || showStats || showCharts || showForecast || showMl || showDataTable || showChangeLog
            if (hasMoreSections) {
                newPage(landscape = false)
            }
        } else {
            // Start cleanly on white Page 1 with running header (no dashboard page, no template name!)
            val useLandscapeFirst = showDataTable && !showNarrative && !showStats && !showCharts && !showForecast && !showMl && output.afterFrame.columns.size > 6
            if (useLandscapeFirst) {
                // Switch Page 1 to landscape for crisp Data-Only wide table
                pdf.finishPage(page)
                pageWidth = portraitHeight
                pageHeight = portraitWidth
                contentWidth = pageWidth - margin * 2
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
            }
            drawRunningHeader()
            y = 46f
        }

        // Executive Summary Callout Card
        if (showNarrative) {
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = if (isUrdu) 10.5f else 9.8f
                typeface = bodyTypeface
            }
            val alignment = if (isUrdu) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            val boxPad = 12f
            val rawNarrative = project.aiNarrative.ifBlank {
                if (isUrdu) {
                    "تجزیہ مکمل ہوا: ${output.afterFrame.rowCount} قطاریں اور ${output.afterFrame.colCount} کالم (کوالٹی اسکور ${project.qualityScore}%)۔"
                } else {
                    "Analyzed ${output.afterFrame.rowCount} rows across ${output.afterFrame.colCount} columns (quality score ${project.qualityScore}%)."
                }
            }
            val cleanNarrative = if (whiteLabelClean) scrubInternalTags(rawNarrative) else rawNarrative
            val layout = StaticLayout.Builder.obtain(
                cleanNarrative, 0, cleanNarrative.length, textPaint, (contentWidth - boxPad * 2).toInt()
            ).setAlignment(alignment).setLineSpacing(2f, if (isUrdu) 1.35f else 1.25f).build()
            ensureSpace(22f + layout.height + boxPad * 2 + 18f)
            drawSectionHeader(canvas, if (isUrdu) "رپورٹ کی وضاحت" else "Executive Summary", margin, y, bodyTypeface)
            y += 22f
            val boxBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
            val boxBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tplPrimaryInt }
            canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + layout.height + boxPad * 2), 8f, 8f, boxBg)
            canvas.drawRect(RectF(margin, y + 4f, margin + 4f, y + layout.height + boxPad * 2 - 4f), boxBar)
            canvas.save()
            canvas.translate(margin + boxPad, y + boxPad)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + boxPad * 2 + 18f
            isFreshPageOne = false
        }

        // Statistical Summary Zebra Table
        if (showStats) {
            ensureSpace(115f)
            drawSectionHeader(canvas, if (isUrdu) "شماریاتی خلاصہ" else "Statistical Summary", margin, y, bodyTypeface)
            y += 22f
            isFreshPageOne = false
            val rowH = 20f
            val colWidths = listOf(
                contentWidth * 0.22f,
                contentWidth * 0.10f,
                contentWidth * 0.14f,
                contentWidth * 0.14f,
                contentWidth * 0.14f,
                contentWidth * 0.13f,
                contentWidth * 0.13f
            )
            val headers = listOf("Column", "Count", "Sum", "Mean", "Median", "Min", "Max")
            drawPdfTableRow(canvas, headers, colWidths, margin, y, rowH, isHeader = true, bodyTypeface, fontSize = 7.4f)
            y += rowH
            output.stats.forEachIndexed { idx, s ->
                ensureSpace(rowH + 6f)
                val nonSummable = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
                drawPdfTableRow(
                    canvas,
                    listOf(
                        s.column.take(18),
                        s.count.toString(),
                        if (nonSummable) "—" else ValueParsers.formatExact(s.sum),
                        ValueParsers.formatExact(s.mean),
                        ValueParsers.formatExact(s.median),
                        ValueParsers.formatExact(s.min),
                        ValueParsers.formatExact(s.max)
                    ),
                    colWidths,
                    margin,
                    y,
                    rowH,
                    isHeader = false,
                    bodyTypeface,
                    striped = idx % 2 == 1,
                    fontSize = 7.3f
                )
                y += rowH
            }
            y += 16f
        }

        // === VISUAL CHARTS SECTION ===
        if (showCharts) {
            ensureSpace(205f)
            drawSectionHeader(canvas, if (isUrdu) "بصری تجزیہ اور چارٹس" else "Visual Analytics & Charts", margin, y, bodyTypeface)
            y += 22f
            isFreshPageOne = false
            for (chart in output.charts.take(6)) {
                ensureSpace(186f)
                PdfDashboardRenderer.drawChartCard(
                    canvas = canvas,
                    chart = chart,
                    x = margin,
                    y = y,
                    w = contentWidth,
                    h = 168f,
                    cardBg = Color.parseColor("#FFFFFF"),
                    cardBorder = Color.parseColor("#E2E8F0"),
                    textMain = Color.parseColor("#0F172A"),
                    textSub = Color.parseColor("#64748B"),
                    colors = tplChartColors,
                    isDark = false,
                    bodyTypeface = bodyTypeface
                )
                y += 182f
            }
        }

        // === FORECAST SECTION ===
        if (showForecast) {
        output.prediction?.let { pred ->
            ensureSpace(130f)
            drawSectionHeader(canvas, if (isUrdu) "مستقبل کی پیشگوئی" else "Trend Forecast & Projection", margin, y, bodyTypeface)
            y += 22f
            isFreshPageOne = false
            val boxBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ECFDF5") }
            val boxBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6EE7B7"); style = Paint.Style.STROKE; strokeWidth = 1f }
            val hBox = 36f + pred.forecasts.size * 18f
            ensureSpace(hBox + 14f)
            canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + hBox), 8f, 8f, boxBg)
            canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + hBox), 8f, 8f, boxBorder)
            val headP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#065F46"); textSize = 10f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
            canvas.drawText(
                "${pred.valueColumn} Projection  •  R² = ${String.format(Locale.ROOT, "%.2f", pred.rSquared)}  •  Confidence: ${pred.confidence.label}",
                margin + 12f,
                y + 18f,
                headP
            )
            val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#064E3B"); textSize = 9.5f; typeface = bodyTypeface }
            var fy = y + 36f
            pred.forecasts.forEach { (period, value) ->
                canvas.drawText("• $period:  ${ValueParsers.formatExact(value)}", margin + 16f, fy, rowP)
                fy += 18f
            }
            y += hBox + 16f
        }
        }

        // === MACHINE LEARNING LAB SECTION ===
        if (showMl) {
            output.mlReport?.let { ml ->
                ensureSpace(160f)
                isFreshPageOne = false
                val mlHeading = when {
                    isUrdu && whiteLabelClean -> "اعلیٰ شماریاتی تجزیہ اور ماڈلنگ"
                    isUrdu -> "مشین لرننگ اور ڈیٹا سائنس لیب"
                    whiteLabelClean -> "Advanced Statistical Modeling"
                    else -> "Machine Learning & Data Science Lab"
                }
                drawSectionHeader(canvas, mlHeading, margin, y, bodyTypeface)
                y += 22f

                // Recommended Model + 10-Model AutoML Leaderboard
                ml.recommendedModel?.let { best ->
                    ensureSpace(64f)
                    val recBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ECFDF5") }
                    val recBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981"); style = Paint.Style.STROKE; strokeWidth = 1f }
                    canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 54f), 8f, 8f, recBg)
                    canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 54f), 8f, 8f, recBorder)
                    val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#065F46"); textSize = 10f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
                    val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#064E3B"); textSize = 8.8f; typeface = bodyTypeface }
                    canvas.drawText(
                        "#1 Recommended: ${best.modelType.label}  |  R2 Fit ${best.accuracyPercent}%  |  R2 = ${String.format(Locale.ROOT, "%.3f", best.rSquared)}",
                        margin + 12f, y + 18f, titleP
                    )
                    val reason = (if (isUrdu) ml.recommendationReasonUr else ml.recommendationReasonEn).ifBlank { best.bestForEn }
                    canvas.drawText(reason.take(92), margin + 12f, y + 34f, subP)
                    canvas.drawText(
                        "Target: ${best.targetColumn}  |  RMSE: ${ValueParsers.formatCompact(best.rmse)}  |  MAE: ${ValueParsers.formatCompact(best.mae)}  |  Train/Test: ${best.trainCount}/${best.testCount}",
                        margin + 12f, y + 47f, subP
                    )
                    y += 64f
                }

                if (ml.modelComparison.isNotEmpty()) {
                    ensureSpace(90f)
                    val mWidths = listOf(contentWidth * 0.08f, contentWidth * 0.34f, contentWidth * 0.14f, contentWidth * 0.14f, contentWidth * 0.15f, contentWidth * 0.15f)
                    drawPdfTableRow(canvas, listOf("#", "Model", "R2 Fit", "R2 Score", "RMSE", "MAE"), mWidths, margin, y, 19f, true, bodyTypeface)
                    y += 19f
                    ml.modelComparison.take(10).forEachIndexed { idx, ev ->
                        ensureSpace(22f)
                        drawPdfTableRow(
                            canvas,
                            listOf(
                                "${ev.rank}",
                                ev.modelType.label.take(26),
                                "${ev.accuracyPercent}%",
                                String.format(Locale.ROOT, "%.3f", ev.rSquared),
                                ValueParsers.formatCompact(ev.rmse),
                                ValueParsers.formatCompact(ev.mae)
                            ),
                            mWidths,
                            margin,
                            y,
                            18f,
                            false,
                            bodyTypeface,
                            striped = idx % 2 == 1
                        )
                        y += 18f
                    }
                    y += 14f
                }

                // Regression model highlight
                ml.regression?.let { reg ->
                    ensureSpace(58f)
                    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
                    canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 48f), 8f, 8f, bg)
                    val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3730A3"); textSize = 10f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
                    val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 9f; typeface = bodyTypeface }
                    canvas.drawText("Linear Regression: ${reg.featureColumn} to ${reg.targetColumn}", margin + 12f, y + 18f, titleP)
                    canvas.drawText("R² = ${String.format(Locale.ROOT, "%.2f", reg.rSquared)}  •  RMSE = ${ValueParsers.formatCompact(reg.rmse)}  •  Samples = ${reg.sampleCount}", margin + 12f, y + 36f, subP)
                    y += 58f
                }

                // Correlations table
                if (ml.correlations.isNotEmpty()) {
                    ensureSpace(80f)
                    val cWidths = listOf(contentWidth * 0.34f, contentWidth * 0.34f, contentWidth * 0.16f, contentWidth * 0.16f)
                    drawPdfTableRow(canvas, listOf("Feature A", "Feature B", "Pearson r", "Strength"), cWidths, margin, y, 19f, true, bodyTypeface)
                    y += 19f
                    ml.correlations.take(6).forEachIndexed { idx, cp ->
                        ensureSpace(22f)
                        drawPdfTableRow(
                            canvas,
                            listOf(cp.colA.take(20), cp.colB.take(20), String.format(Locale.ROOT, "%.2f", cp.r), cp.strength),
                            cWidths,
                            margin,
                            y,
                            18f,
                            false,
                            bodyTypeface,
                            striped = idx % 2 == 1
                        )
                        y += 18f
                    }
                    y += 12f
                }

                // K-Means++ Segment Bars
                ml.clustering?.let { cl ->
                    ensureSpace(80f)
                    val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#111827"); textSize = 10f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
                    canvas.drawText("K-Means++ Customer/Record Segmentation (${cl.k} Tiers)", margin, y + 10f, lblP)
                    y += 18f
                    cl.clusters.forEach { seg ->
                        ensureSpace(26f)
                        val trackW = contentWidth * 0.45f
                        val fillW = (trackW * (seg.sharePercent.toFloat() / 100f)).coerceIn(6f, trackW)
                        val segTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 9f; typeface = bodyTypeface }
                        canvas.drawText("${seg.label} (${seg.count}, ${String.format(Locale.ROOT, "%.0f%%", seg.sharePercent)})", margin, y + 12f, segTxt)
                        val barBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E2E8F0") }
                        val barFg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4338CA") }
                        val barX = margin + 150f
                        canvas.drawRoundRect(RectF(barX, y + 3f, barX + trackW, y + 14f), 4f, 4f, barBg)
                        canvas.drawRoundRect(RectF(barX, y + 3f, barX + fillW, y + 14f), 4f, 4f, barFg)
                        val sumP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 7.8f; typeface = bodyTypeface }
                        canvas.drawText(seg.centroidSummary.take(26), barX + trackW + 8f, y + 12f, sumP)
                        y += 22f
                    }
                    y += 8f
                }

                // Anomalies summary
                if (ml.anomalies.isNotEmpty()) {
                    ensureSpace(55f)
                    val anP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B45309"); textSize = 9.5f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
                    canvas.drawText("Flagged Anomalies (${ml.anomalies.size}, |Z| >= 2.8)", margin, y + 10f, anP)
                    y += 16f
                    val itemP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#475569"); textSize = 8.8f; typeface = bodyTypeface }
                    ml.anomalies.take(6).forEach { an ->
                        ensureSpace(16f)
                        canvas.drawText("• Row ${an.rowNumber} | ${an.column} = ${an.value} (Z=${String.format(Locale.ROOT, "%+.1f", an.zScore)})", margin + 8f, y + 8f, itemP)
                        y += 14f
                    }
                    y += 10f
                }
            }
        }

        if (!externalFullDataPdfNote.isNullOrBlank()) {
            ensureSpace(44f)
            val noteBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
            val noteBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6366F1"); style = Paint.Style.STROKE; strokeWidth = 0.9f }
            val noteRect = RectF(margin, y, pageWidth - margin, y + 30f)
            canvas.drawRoundRect(noteRect, 6f, 6f, noteBg)
            canvas.drawRoundRect(noteRect, 6f, 6f, noteBorder)
            val noteP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#312E81"); textSize = 8.8f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
            canvas.drawText(externalFullDataPdfNote.take(108), margin + 10f, y + 18.5f, noteP)
            y += 40f
        }

        // === COMPLETE ANALYZED DATA TABLE (100% of rows; zero truncation!) ===
        if (showDataTable) {
            val allCols = output.afterFrame.columns
            val targetRows = if (fullDataExport) output.afterFrame.rows else output.afterFrame.rows.take(50)
            val useLandscape = allCols.size > 6
            // Band very wide datasets (>12 cols) into readable horizontal bands so zero columns are dropped
            val colBands = if (fullDataExport) {
                allCols.indices.chunked(if (useLandscape) 12 else 6)
            } else {
                listOf(allCols.indices.take(6))
            }

            colBands.forEachIndexed { bandIdx, colIdxList ->
                if (bandIdx > 0 || !isFreshPageOne) {
                    newPage(landscape = useLandscape)
                } else {
                    isFreshPageOne = false
                }
                val numW = if (fullDataExport) 38f else 0f
                val bandCols = colIdxList.map { allCols[it] }
                val colW = (contentWidth - numW) / bandCols.size.coerceAtLeast(1)
                val widths = buildList {
                    if (fullDataExport) add(numW)
                    repeat(bandCols.size) { add(colW) }
                }
                val headerLabels = buildList {
                    if (fullDataExport) add("#")
                    bandCols.forEach { add(it) }
                }
                val cellTextSize = when {
                    bandCols.size >= 10 -> 6.4f
                    bandCols.size >= 7 -> 7.1f
                    else -> 7.9f
                }
                val maxCharsPerCell = (colW / (cellTextSize * 0.56f)).toInt().coerceIn(8, 36)
                val rowH = if (fullDataExport) 15.0f else 17f
                val headerH = 19f
                val bandNote = if (colBands.size > 1) " (Part ${bandIdx + 1}/${colBands.size}: Cols ${colIdxList.first() + 1}-${colIdxList.last() + 1})" else ""
                val titleText = if (fullDataExport) {
                    if (isUrdu) "مکمل صاف شدہ ڈیٹا (${targetRows.size} قطاریں)$bandNote"
                    else "Complete Analyzed Dataset (${targetRows.size} rows)$bandNote"
                } else {
                    if (isUrdu) "صاف شدہ ڈیٹا کا نمونہ (${targetRows.size}/${output.afterFrame.rowCount})"
                    else "Cleaned Data Preview (${targetRows.size} of ${output.afterFrame.rowCount} rows)"
                }

                drawSectionHeader(canvas, titleText, margin, y, bodyTypeface, pageWidth - margin)
                y += 22f
                drawPdfTableRow(canvas, headerLabels.map { it.take(maxCharsPerCell) }, widths, margin, y, headerH, true, bodyTypeface, fontSize = cellTextSize + 0.3f)
                y += headerH

                targetRows.forEachIndexed { rIdx, row ->
                    if (y + rowH > pageHeight - 40f) {
                        newPage(landscape = useLandscape)
                        drawPdfTableRow(canvas, headerLabels.map { it.take(maxCharsPerCell) }, widths, margin, y, headerH, true, bodyTypeface, fontSize = cellTextSize + 0.3f)
                        y += headerH
                    }
                    val rowCells = buildList {
                        if (fullDataExport) add("${rowNumberOffset + rIdx + 1}")
                        colIdxList.forEach { cIdx -> add(row.getOrNull(cIdx).orEmpty().take(maxCharsPerCell)) }
                    }
                    drawPdfTableRow(
                        canvas,
                        rowCells,
                        widths,
                        margin,
                        y,
                        rowH,
                        false,
                        bodyTypeface,
                        striped = rIdx % 2 == 1,
                        fontSize = cellTextSize
                    )
                    y += rowH
                }
            }
            if (showChangeLog) {
                if (useLandscape) newPage(landscape = false) else y += 14f
            }
        }

        // === APPLIED CHANGES AUDIT LOG ===
        if (showChangeLog) {
            ensureSpace(90f)
            drawSectionHeader(canvas, if (isUrdu) "لاگو تبدیلیاں (${activeChangeTexts.size})" else "Verified Changes Audit Log (${activeChangeTexts.size})", margin, y, bodyTypeface, pageWidth - margin)
            y += 20f
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 8.8f; typeface = bodyTypeface }
            activeChangeTexts.forEachIndexed { idx, desc ->
                ensureSpace(15f)
                canvas.drawText("${idx + 1}. ${desc.take(102)}", margin + 4f, y + 6f, linePaint)
                y += 13.5f
            }
        }

        drawPageFooter()
        pdf.finishPage(page)
        FileOutputStream(outputFile).use { out -> pdf.writeTo(out) }
        pdf.close()
    }

    private fun drawSectionHeader(canvas: Canvas, title: String, x: Float, y: Float, typeface: Typeface, lineEndX: Float = 555f) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 13f
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
        }
        canvas.drawText(title, x, y + 12f, p)
        val lineP = Paint().apply { color = Color.parseColor("#E5E7EB"); strokeWidth = 1f }
        canvas.drawLine(x, y + 17f, lineEndX, y + 17f, lineP)
    }

    private fun drawPdfTableRow(
        canvas: Canvas,
        cells: List<String>,
        widths: List<Float>,
        startX: Float,
        y: Float,
        height: Float,
        isHeader: Boolean,
        typeface: Typeface,
        striped: Boolean = false,
        fontSize: Float = 8.2f
    ) {
        var cx = startX
        val bg = Paint().apply {
            color = when {
                isHeader -> Color.parseColor("#4338CA")
                striped -> Color.parseColor("#F1F5F9")
                else -> Color.WHITE
            }
        }
        val border = Paint().apply { color = Color.parseColor("#E2E8F0"); style = Paint.Style.STROKE; strokeWidth = 0.5f }
        val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isHeader) Color.WHITE else Color.parseColor("#0F172A")
            textSize = fontSize
            this.typeface = if (isHeader) Typeface.create(typeface, Typeface.BOLD) else typeface
        }
        cells.forEachIndexed { idx, txt ->
            val w = widths[idx]
            val rect = RectF(cx, y, cx + w, y + height)
            canvas.drawRect(rect, bg)
            canvas.drawRect(rect, border)
            var fittedSize = fontSize
            textP.textSize = fittedSize
            val maxTextW = (w - 6f).coerceAtLeast(10f)
            while (fittedSize > 5.4f && textP.measureText(txt) > maxTextW) {
                fittedSize -= 0.4f
                textP.textSize = fittedSize
            }
            val baseline = y + height * 0.5f + fittedSize * 0.34f
            canvas.drawText(txt, cx + 3f, baseline, textP)
            cx += w
        }
    }

    private fun drawPdfChart(
        canvas: Canvas,
        chart: ChartSpec,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        typeface: Typeface
    ) {
        PdfDashboardRenderer.drawChartCard(
            canvas = canvas,
            chart = chart,
            x = x,
            y = y,
            w = w,
            h = h,
            cardBg = Color.WHITE,
            cardBorder = Color.parseColor("#E2E8F0"),
            textMain = Color.parseColor("#0F172A"),
            textSub = Color.parseColor("#64748B"),
            colors = listOf(
                Color.parseColor("#4F46E5"),
                Color.parseColor("#10B981"),
                Color.parseColor("#F59E0B"),
                Color.parseColor("#06B6D4"),
                Color.parseColor("#8B5CF6"),
                Color.parseColor("#EC4899")
            ),
            isDark = false,
            bodyTypeface = typeface
        )
    }

    private fun loadBitmapFromUri(context: Context, uriStr: String): Bitmap? = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
            BitmapFactory.decodeStream(stream)
        }
    }.getOrNull()
}
