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
import com.example.data.parsers.XlsxParser
import com.example.model.AppSettings
import com.example.model.ChartSpec
import com.example.model.ChartType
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
                    file.writeText(CsvParser.write(output.afterFrame), Charsets.UTF_8)
                }
                OutputFormat.EXCEL -> {
                    val summaryRows = mutableListOf<List<String>>()
                    summaryRows.add(listOf("Report Title", reportTitle))
                    summaryRows.add(listOf("Client / Subject", project.clientName))
                    if (config.includeOrderNumber && project.fiverrOrderNo.isNotBlank()) {
                        summaryRows.add(listOf("Reference #", project.fiverrOrderNo))
                    }
                    summaryRows.add(listOf("Domain", output.analysis?.domain ?: project.domain))
                    summaryRows.add(listOf("Rows (Before -> After)", "${output.beforeFrame.rowCount} -> ${output.afterFrame.rowCount}"))
                    summaryRows.add(listOf("Columns", output.afterFrame.colCount.toString()))
                    if (authorLine != null) {
                        summaryRows.add(listOf("Prepared By", authorLine))
                    }
                    output.stats.forEach { s ->
                        summaryRows.add(
                            listOf(
                                "Stats: ${s.column}",
                                "Sum=${ValueParsers.formatExact(s.sum)}, Mean=${ValueParsers.formatExact(s.mean)}, Median=${ValueParsers.formatExact(s.median)}, Min=${ValueParsers.formatExact(s.min)}, Max=${ValueParsers.formatExact(s.max)}"
                            )
                        )
                    }
                    val summaryDf = DataFrame(listOf("Metric", "Value"), summaryRows, "Summary")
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
                    val sheets = mutableListOf(
                        "Cleaned Data" to output.afterFrame,
                        "Summary" to summaryDf,
                        "Change Log" to changesDf
                    )
                    if (project.includeMlLab) {
                        output.mlReport?.let { ml ->
                            val mlRows = buildMlRows(ml)
                            if (mlRows.isNotEmpty()) {
                                val sheetName = if (config.whiteLabelClean) "Advanced Analytics" else "ML Insights"
                                sheets.add(sheetName to DataFrame(listOf("Model / Metric", "Finding"), mlRows, sheetName))
                            }
                        }
                    }
                    XlsxParser.writeWorkbook(file, sheets)
                }
                OutputFormat.WORD -> {
                    val sections = mutableListOf<Pair<String, String>>()
                    if (project.includeAiSummary && project.aiNarrative.isNotBlank()) {
                        sections.add("Executive Summary" to cleanChangeText(project.aiNarrative))
                    }
                    if (output.stats.isNotEmpty()) {
                        val statsText = output.stats.joinToString("\n") { s ->
                            "• ${s.column}: Sum ${ValueParsers.formatExact(s.sum)}, Mean ${ValueParsers.formatExact(s.mean)}, Median ${ValueParsers.formatExact(s.median)}, Range ${ValueParsers.formatExact(s.min)}–${ValueParsers.formatExact(s.max)}"
                        }
                        sections.add("Statistical Summary" to statsText)
                    }
                    if (project.includeMlLab) {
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
                    val changesText = if (activeChanges.isNotEmpty()) {
                        activeChanges.joinToString("\n") { "• [${friendlyStageLabel(it.worker)}] ${cleanChangeText(it.descriptionEn)}" }
                    } else "No modifications logged."
                    sections.add("Revision & Processing Log (${activeChanges.size})" to changesText)

                    DocxHandler.writeReport(
                        outputFile = file,
                        title = reportTitle,
                        subtitle = subtitle,
                        brandingLine = authorLine,
                        sections = sections,
                        tableTitle = "Cleaned Data Preview (Top 25 Rows)",
                        tableColumns = output.afterFrame.columns.take(6),
                        tableRows = output.afterFrame.rows.take(25).map { it.take(6) }
                    )
                }
                OutputFormat.PDF -> {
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
                        whiteLabelClean = config.whiteLabelClean
                    )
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
                    OutputFormat.CSV -> f.writeText(CsvParser.write(frame), Charsets.UTF_8)
                    OutputFormat.EXCEL -> XlsxParser.writeWorkbook(f, listOf(label.take(30) to frame))
                    OutputFormat.WORD -> DocxHandler.writeReport(
                        outputFile = f,
                        title = "$reportTitle — $label",
                        subtitle = subtitle,
                        brandingLine = authorLine,
                        sections = listOf("Overview" to "${frame.rowCount} rows × ${frame.colCount} columns."),
                        tableTitle = label,
                        tableColumns = frame.columns.take(6),
                        tableRows = frame.rows.take(40).map { it.take(6) }
                    )
                    OutputFormat.PDF -> {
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
                            whiteLabelClean = config.whiteLabelClean
                        )
                    }
                }
                addFile(f, fmt, label)
            }
        }

        // 01. Cleaned Data snapshot
        if (WorkerName.CLEANING in selected || WorkerName.ENTRY in selected) {
            val cleanedDf = output.stepFrames[WorkerName.CLEANING]
                ?: output.stepFrames[WorkerName.ENTRY]
                ?: output.afterFrame
            exportDataFrameStep("01", "Cleaned_Data", "Data Cleaning", cleanedDf)
        }

        // 02. Formatted Data snapshot
        if (WorkerName.FORMATTING in selected) {
            val fmtDf = output.stepFrames[WorkerName.FORMATTING] ?: output.afterFrame
            exportDataFrameStep("02", "Formatted_Data", "Standardization", fmtDf)
        }

        // 03. Exploratory Analysis
        output.analysis?.let { analysis ->
            if (WorkerName.ANALYSIS in selected) {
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
        if (WorkerName.STATISTICS in selected && output.stats.isNotEmpty()) {
            val statsDf = DataFrame(
                listOf("Column", "Count", "Sum", "Mean", "Median", "Min", "Max", "StdDev"),
                output.stats.map {
                    listOf(
                        it.column,
                        it.count.toString(),
                        ValueParsers.formatExact(it.sum),
                        ValueParsers.formatExact(it.mean),
                        ValueParsers.formatExact(it.median),
                        ValueParsers.formatExact(it.min),
                        ValueParsers.formatExact(it.max),
                        ValueParsers.formatExact(it.stdDev)
                    )
                },
                "Statistics"
            )
            exportDataFrameStep("04", "Statistical_Summary", "Statistics", statsDf)
        }

        // 05. Visual Charts
        if (WorkerName.GRAPH in selected && output.charts.isNotEmpty()) {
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
                        whiteLabelClean = config.whiteLabelClean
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
            if (WorkerName.DASHBOARD in selected) {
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
            if (WorkerName.PREDICTION in selected) {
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

        // 08. Advanced Statistical Modeling (only if includeMlLab ON)
        if (project.includeMlLab && output.mlReport != null) {
            val mlRows = buildMlRows(output.mlReport)
            if (mlRows.isNotEmpty()) {
                val lbl = if (config.whiteLabelClean) "Advanced Analytics" else "ML Lab"
                exportDataFrameStep("08", "Advanced_Analytics", lbl, DataFrame(listOf("Metric", "Finding"), mlRows, lbl))
            }
        }

        // 09. Quality Assurance & Change Log
        if (activeChanges.isNotEmpty()) {
            val logDf = DataFrame(
                listOf("Stage", "Category", "Description"),
                activeChanges.map { listOf(friendlyStageLabel(it.worker), it.type.replace('_', ' '), cleanChangeText(it.descriptionEn)) },
                "Quality Log"
            )
            exportDataFrameStep("09", "Quality_Audit_Log", "Quality Assurance", logDf)
        }

        return results
    }

    private fun buildMlRows(ml: com.example.workers.MlLabReport): List<List<String>> = buildList {
        ml.executiveTakeawaysEn.forEach { add(listOf("Insight", it)) }
        ml.regression?.let { r ->
            add(listOf("Linear Regression", "${r.featureColumn} -> ${r.targetColumn} (R²=${String.format(Locale.ROOT, "%.2f", r.rSquared)}, RMSE=${ValueParsers.formatCompact(r.rmse)})"))
        }
        ml.correlations.forEach { c ->
            add(listOf("Correlation", "${c.colA} vs ${c.colB}: r=${String.format(Locale.ROOT, "%.2f", c.r)} (${c.strength})"))
        }
        ml.clustering?.clusters?.forEach { seg ->
            add(listOf("Segment", "${seg.label}: ${seg.count} records (${String.format(Locale.ROOT, "%.0f%%", seg.sharePercent)}) — ${seg.centroidSummary}"))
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
            .replace(Regex("\\bAbbas Data Studio\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\bGemini\\b", RegexOption.IGNORE_CASE), "Analytical Review")
            .replace(Regex("\\bworker(s)?\\b", RegexOption.IGNORE_CASE), "processing step$1")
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
        whiteLabelClean: Boolean
    ) {
        val isUrdu = project.reportLanguage == "ur"
        val bodyTypeface: Typeface = if (isUrdu) {
            ResourcesCompat.getFont(context, R.font.noto_nastaliq_urdu) ?: Typeface.DEFAULT
        } else {
            ResourcesCompat.getFont(context, R.font.inter) ?: Typeface.DEFAULT
        }

        val pageWidth = 595 // A4 portrait @ 72dpi
        val pageHeight = 842
        val margin = 38f
        val contentWidth = pageWidth - margin * 2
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
            canvas.drawText(reportTitle.take(48), margin, 26f, hdrPaint)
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

        fun newPage() {
            drawPageFooter()
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            drawRunningHeader()
            y = 46f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 44f) newPage()
        }

        // === PAGE 1: Executive Cover Header Banner ===
        val headerBannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4338CA") }
        canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 104f), 14f, 14f, headerBannerPaint)
        // Emerald bottom accent strip
        val accentStrip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981") }
        canvas.drawRoundRect(RectF(margin + 18f, y + 90f, margin + 128f, y + 94f), 2f, 2f, accentStrip)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 19f
            typeface = Typeface.create(bodyTypeface, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0E7FF")
            textSize = 10f
            typeface = bodyTypeface
        }
        canvas.drawText(reportTitle.take(40), margin + 18f, y + 36f, titlePaint)
        canvas.drawText(
            reportSubtitle.take(72),
            margin + 18f,
            y + 58f,
            subtitlePaint
        )
        if (brandingLine != null) {
            canvas.drawText(brandingLine.take(64), margin + 18f, y + 76f, subtitlePaint)
        }
        if (project.branding.includeMyLogo && settings.myLogoUri.isNotBlank()) {
            loadBitmapFromUri(context, settings.myLogoUri)?.let { bmp ->
                canvas.drawBitmap(bmp, null, RectF(pageWidth - margin - 62f, y + 22f, pageWidth - margin - 16f, y + 68f), null)
                bmp.recycle()
            }
        }
        y += 120f

        // 4 Executive Overview Cards (always shown cleanly)
        val qualityBefore = ValueParsers.buildDataSummary(output.beforeFrame).qualityScore
        val qualityAfter = project.qualityScore.takeIf { it > 0 } ?: ValueParsers.buildDataSummary(output.afterFrame).qualityScore
        val overviewItems = listOf(
            Triple(if (isUrdu) "قطاریں (Rows)" else "Rows", "${output.beforeFrame.rowCount} → ${output.afterFrame.rowCount}", "#4338CA"),
            Triple(if (isUrdu) "کالمز (Cols)" else "Columns", "${output.afterFrame.colCount}", "#4338CA"),
            Triple(if (isUrdu) "کوالٹی اسکور" else "Quality Score", "$qualityBefore → $qualityAfter/100", "#059669"),
            Triple(if (isUrdu) "تبدیلیاں" else "Improvements", "${activeChangeTexts.size}", "#059669")
        )
        val ovGap = 10f
        val ovW = (contentWidth - ovGap * 3) / 4f
        overviewItems.forEachIndexed { idx, (lbl, v, colHex) ->
            val left = margin + idx * (ovW + ovGap)
            val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
            val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E2E8F0"); style = Paint.Style.STROKE; strokeWidth = 1f }
            canvas.drawRoundRect(RectF(left, y, left + ovW, y + 54f), 9f, 9f, cardBg)
            canvas.drawRoundRect(RectF(left, y, left + ovW, y + 54f), 9f, 9f, cardBorder)
            val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 8.5f; typeface = bodyTypeface }
            val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(colHex); textSize = 12.5f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
            canvas.drawText(lbl, left + 10f, y + 19f, lp)
            canvas.drawText(v, left + 10f, y + 40f, vp)
        }
        y += 70f

        // Executive Summary Callout Card (ONLY if includeAiSummary is ON)
        if (project.includeAiSummary && project.aiNarrative.isNotBlank()) {
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = if (isUrdu) 10.5f else 9.8f
                typeface = bodyTypeface
            }
            val alignment = if (isUrdu) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            val boxPad = 12f
            val cleanNarrative = if (whiteLabelClean) scrubInternalTags(project.aiNarrative) else project.aiNarrative
            val layout = StaticLayout.Builder.obtain(
                cleanNarrative, 0, cleanNarrative.length, textPaint, (contentWidth - boxPad * 2).toInt()
            ).setAlignment(alignment).setLineSpacing(2f, if (isUrdu) 1.35f else 1.25f).build()
            ensureSpace(22f + layout.height + boxPad * 2 + 18f)
            drawSectionHeader(canvas, if (isUrdu) "رپورٹ کی وضاحت" else "Executive Summary", margin, y, bodyTypeface)
            y += 22f
            val boxBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
            val boxBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4338CA") }
            canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + layout.height + boxPad * 2), 8f, 8f, boxBg)
            canvas.drawRect(RectF(margin, y + 4f, margin + 4f, y + layout.height + boxPad * 2 - 4f), boxBar)
            canvas.save()
            canvas.translate(margin + boxPad, y + boxPad)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + boxPad * 2 + 18f
        }

        // Dashboard KPI Cards (ONLY if DASHBOARD worker ticked)
        val kpis = output.dashboard?.kpis.orEmpty()
        if (kpis.isNotEmpty()) {
            ensureSpace(86f)
            drawSectionHeader(canvas, if (isUrdu) "اہم KPI انڈیکیٹرز" else "Key Performance Indicators", margin, y, bodyTypeface)
            y += 22f
            val gap = 10f
            val cardW = (contentWidth - gap * 3) / 4f
            kpis.take(4).forEachIndexed { idx, kpi ->
                val left = margin + idx * (cardW + gap)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F1F5F9") }
                canvas.drawRoundRect(RectF(left, y, left + cardW, y + 58f), 8f, 8f, bgPaint)
                val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 8.5f; typeface = bodyTypeface }
                val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 12.5f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
                canvas.drawText(kpi.title.take(16), left + 10f, y + 20f, lblP)
                canvas.drawText(kpi.value.take(13), left + 10f, y + 40f, valP)
            }
            y += 74f
        }

        // Statistical Summary Zebra Table (ONLY if STATISTICS worker ticked)
        if (output.stats.isNotEmpty()) {
            ensureSpace(115f)
            drawSectionHeader(canvas, if (isUrdu) "شماریاتی خلاصہ" else "Statistical Summary", margin, y, bodyTypeface)
            y += 22f
            val rowH = 20f
            val colWidths = listOf(contentWidth * 0.28f, contentWidth * 0.18f, contentWidth * 0.18f, contentWidth * 0.18f, contentWidth * 0.18f)
            val headers = listOf("Column", "Sum", "Mean", "Median", "Max")
            drawPdfTableRow(canvas, headers, colWidths, margin, y, rowH, isHeader = true, bodyTypeface)
            y += rowH
            output.stats.take(10).forEachIndexed { idx, s ->
                ensureSpace(rowH + 6f)
                drawPdfTableRow(
                    canvas,
                    listOf(
                        s.column.take(18),
                        ValueParsers.formatCompact(s.sum),
                        ValueParsers.formatCompact(s.mean),
                        ValueParsers.formatCompact(s.median),
                        ValueParsers.formatCompact(s.max)
                    ),
                    colWidths,
                    margin,
                    y,
                    rowH,
                    isHeader = false,
                    bodyTypeface,
                    striped = idx % 2 == 1
                )
                y += rowH
            }
            y += 16f
        }

        // === VISUAL CHARTS SECTION (ONLY if GRAPH worker ticked) ===
        if (output.charts.isNotEmpty()) {
            ensureSpace(205f)
            drawSectionHeader(canvas, if (isUrdu) "بصری تجزیہ اور چارٹس" else "Visual Analytics & Charts", margin, y, bodyTypeface)
            y += 22f
            for (chart in output.charts.take(4)) {
                ensureSpace(176f)
                drawPdfChart(canvas, chart, margin, y, contentWidth, 156f, bodyTypeface)
                y += 172f
            }
        }

        // === FORECAST SECTION (ONLY if PREDICTION worker ticked) ===
        output.prediction?.let { pred ->
            ensureSpace(130f)
            drawSectionHeader(canvas, if (isUrdu) "مستقبل کی پیشگوئی" else "Trend Forecast & Projection", margin, y, bodyTypeface)
            y += 22f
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

        // === MACHINE LEARNING LAB SECTION (STRICTLY ONLY if includeMlLab is ON!) ===
        if (project.includeMlLab) {
            output.mlReport?.let { ml ->
                ensureSpace(160f)
                val mlHeading = when {
                    isUrdu && whiteLabelClean -> "اعلیٰ شماریاتی تجزیہ اور ماڈلنگ"
                    isUrdu -> "مشین لرننگ اور ڈیٹا سائنس لیب"
                    whiteLabelClean -> "Advanced Statistical Modeling"
                    else -> "Machine Learning & Data Science Lab"
                }
                drawSectionHeader(canvas, mlHeading, margin, y, bodyTypeface)
                y += 22f

                // Regression model highlight
                ml.regression?.let { reg ->
                    ensureSpace(58f)
                    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
                    canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 48f), 8f, 8f, bg)
                    val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3730A3"); textSize = 10f; typeface = Typeface.create(bodyTypeface, Typeface.BOLD) }
                    val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 9f; typeface = bodyTypeface }
                    canvas.drawText("Linear Regression: ${reg.featureColumn} → ${reg.targetColumn}", margin + 12f, y + 18f, titleP)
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
                    canvas.drawText("Flagged Anomalies (${ml.anomalies.size}, |Z| ≥ 2.8)", margin, y + 10f, anP)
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

        // === CLEANED DATA PREVIEW TABLE (ONLY if includeDataPreviewInPdf is ON) ===
        if (project.includeDataPreviewInPdf && output.afterFrame.columns.isNotEmpty()) {
            val previewCols = output.afterFrame.columns.take(6)
            val colW = contentWidth / previewCols.size.coerceAtLeast(1)
            val widths = List(previewCols.size) { colW }
            val previewRows = output.afterFrame.rows.take(40)
            if (previewRows.isNotEmpty()) {
                newPage()
                drawSectionHeader(
                    canvas,
                    if (isUrdu) "صاف شدہ ڈیٹا کا نمونہ (${previewRows.size}/${output.afterFrame.rowCount})" else "Cleaned Data Preview (${previewRows.size} of ${output.afterFrame.rowCount} rows)",
                    margin,
                    y,
                    bodyTypeface
                )
                y += 22f
                drawPdfTableRow(canvas, previewCols.map { it.take(14) }, widths, margin, y, 20f, true, bodyTypeface)
                y += 20f
                previewRows.forEachIndexed { rIdx, row ->
                    if (y + 18f > pageHeight - 44f) {
                        newPage()
                        drawPdfTableRow(canvas, previewCols.map { it.take(14) }, widths, margin, y, 20f, true, bodyTypeface)
                        y += 20f
                    }
                    drawPdfTableRow(
                        canvas,
                        previewCols.indices.map { cIdx -> row.getOrNull(cIdx).orEmpty().take(15) },
                        widths,
                        margin,
                        y,
                        17f,
                        false,
                        bodyTypeface,
                        striped = rIdx % 2 == 1
                    )
                    y += 17f
                }
                y += 14f
            }
        }

        // === APPLIED CHANGES AUDIT LOG ===
        ensureSpace(90f)
        drawSectionHeader(canvas, if (isUrdu) "لاگو تبدیلیاں (${activeChangeTexts.size})" else "Verified Changes Audit Log (${activeChangeTexts.size})", margin, y, bodyTypeface)
        y += 20f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 9f; typeface = bodyTypeface }
        activeChangeTexts.take(30).forEachIndexed { idx, desc ->
            ensureSpace(16f)
            canvas.drawText("${idx + 1}. ${desc.take(86)}", margin + 4f, y + 6f, linePaint)
            y += 14f
        }

        drawPageFooter()
        pdf.finishPage(page)
        FileOutputStream(outputFile).use { out -> pdf.writeTo(out) }
        pdf.close()
    }

    private fun drawSectionHeader(canvas: Canvas, title: String, x: Float, y: Float, typeface: Typeface) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 13f
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
        }
        canvas.drawText(title, x, y + 12f, p)
        val lineP = Paint().apply { color = Color.parseColor("#E5E7EB"); strokeWidth = 1f }
        canvas.drawLine(x, y + 17f, 555f, y + 17f, lineP)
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
        striped: Boolean = false
    ) {
        var cx = startX
        val bg = Paint().apply {
            color = when {
                isHeader -> Color.parseColor("#4338CA")
                striped -> Color.parseColor("#F1F5F9")
                else -> Color.WHITE
            }
        }
        val border = Paint().apply { color = Color.parseColor("#E2E8F0"); style = Paint.Style.STROKE; strokeWidth = 0.6f }
        val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isHeader) Color.WHITE else Color.parseColor("#0F172A")
            textSize = if (isHeader) 8.6f else 8.3f
            this.typeface = if (isHeader) Typeface.create(typeface, Typeface.BOLD) else typeface
        }
        cells.forEachIndexed { idx, txt ->
            val w = widths[idx]
            val rect = RectF(cx, y, cx + w, y + height)
            canvas.drawRect(rect, bg)
            canvas.drawRect(rect, border)
            canvas.drawText(txt.take(18), cx + 6f, y + height - 5.5f, textP)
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
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FAFAFA") }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5E7EB"); style = Paint.Style.STROKE; strokeWidth = 1f }
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 8f, 8f, bg)
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 8f, 8f, border)
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#111827"); textSize = 11f; this.typeface = Typeface.create(typeface, Typeface.BOLD) }
        canvas.drawText(chart.title.take(52), x + 12f, y + 20f, titleP)

        val plotLeft = x + 18f
        val plotRight = x + w - 18f
        val plotTop = y + 34f
        val plotBottom = y + h - 22f
        val plotW = plotRight - plotLeft
        val plotH = plotBottom - plotTop
        val pts = chart.points.take(12)
        if (pts.isEmpty()) return
        val maxVal = max(pts.maxOf { it.y }, 1.0)
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4F46E5"); strokeWidth = 2.5f }
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6B7280"); textSize = 7.5f; this.typeface = typeface }

        if (chart.type == ChartType.LINE) {
            val stepX = if (pts.size > 1) plotW / (pts.size - 1) else plotW
            var prevX = 0f
            var prevY = 0f
            pts.forEachIndexed { idx, pt ->
                val px = plotLeft + idx * stepX
                val py = plotBottom - ((pt.y / maxVal).toFloat() * plotH)
                if (idx > 0) canvas.drawLine(prevX, prevY, px, py, accent)
                canvas.drawCircle(px, py, 3f, accent)
                if (idx % 2 == 0 || pts.size <= 6) {
                    canvas.drawText(pt.label.take(7), px - 12f, plotBottom + 12f, lblP)
                }
                prevX = px
                prevY = py
            }
        } else {
            val barGap = 8f
            val barW = ((plotW - barGap * (pts.size - 1)) / pts.size).coerceAtLeast(10f)
            val colors = listOf("#4F46E5", "#10B981", "#F59E0B", "#06B6D4", "#8B5CF6", "#EC4899")
            pts.forEachIndexed { idx, pt ->
                val left = plotLeft + idx * (barW + barGap)
                val barH = ((pt.y.coerceAtLeast(0.0) / maxVal).toFloat() * plotH).coerceAtLeast(2f)
                val barP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(colors[idx % colors.size]) }
                canvas.drawRoundRect(RectF(left, plotBottom - barH, left + barW, plotBottom), 4f, 4f, barP)
                canvas.drawText(pt.label.take(7), left, plotBottom + 12f, lblP)
            }
        }
    }

    private fun loadBitmapFromUri(context: Context, uriStr: String): Bitmap? = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
            BitmapFactory.decodeStream(stream)
        }
    }.getOrNull()
}
