package com.example.feature.filestudio

import com.example.core.StudioMath
import com.example.data.parsers.CsvParser
import com.example.data.parsers.DocxHandler
import com.example.data.parsers.XlsxParser
import com.example.export.StreamingPdfDataWriter
import com.example.feature.analysis.AnalysisEngine
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StudioExportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF Report", "pdf", "application/pdf"),
    XLSX("Excel Workbook", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    DOCX("Word Document", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    CSV("UTF-8 CSV", "csv", "text/csv")
}

enum class FileStudioTemplate(
    val label: String,
    val headerHex: String,
    val accentHex: String
) {
    EXECUTIVE_INDIGO("Executive Indigo", "#1E1B4B", "#4F46E5"),
    CORPORATE_NAVY("Corporate Navy", "#0F2942", "#0284C7"),
    EMERALD_FINANCE("Emerald Finance", "#064E3B", "#059669"),
    CLEAN_SLATE("Clean Slate", "#1E293B", "#475569")
}

data class FileStudioOptions(
    val reportTitle: String = "Client Data Deliverable",
    val clientSubtitle: String = "",
    val brandingLine: String = "Prepared with Abbasi Data Studio",
    val logoLabel: String = "",
    val logoUriString: String? = null,
    val template: FileStudioTemplate = FileStudioTemplate.EXECUTIVE_INDIGO,
    val includeDataTable: Boolean = true,
    val includeStatsSummary: Boolean = false,
    val includeDashboardKpis: Boolean = false,
    val includeChartsSummary: Boolean = false,
    val format: StudioExportFormat = StudioExportFormat.PDF
)

data class FileStudioPreviewModel(
    val title: String,
    val rowCount: Int,
    val colCount: Int,
    val hasNonAsciiText: Boolean,
    val kpiLines: List<Pair<String, String>>,
    val statsLines: List<String>,
    val categorySummaryLines: List<Pair<String, String>>,
    val includedSections: List<String>,
    val warnings: List<String>
)

data class FileStudioExportResult(
    val file: File,
    val format: StudioExportFormat,
    val rowCountWritten: Int,
    val colCountWritten: Int,
    val pageCount: Int,
    val summaryNote: String
)

/**
 * Pure Kotlin engine for Module 8: File Studio.
 * Exports ONLY the sections the user checked:
 * - Data-only PDF contains NO dashboard/charts when unchecked!
 * - All rows & columns are preserved across PDF, XLSX, DOCX, and CSV.
 * - Numbers match the app screen strictly (StudioMath).
 */
object FileStudioEngine {

    fun buildPreview(frame: DataFrame, options: FileStudioOptions): FileStudioPreviewModel {
        val types = if (frame.columns.isNotEmpty()) ValueParsers.inferColumnTypes(frame) else emptyMap()
        val valCol = frame.columns.firstOrNull {
            (types[it] == ColumnType.NUMBER || types[it] == ColumnType.CURRENCY) &&
                !ValueParsers.isIdentifierColumn(it, emptyList())
        }
        val catCol = frame.columns.firstOrNull {
            it != valCol && types[it] == ColumnType.TEXT && !ValueParsers.isIdentifierColumn(it, emptyList())
        }
        val nonAscii = StreamingPdfDataWriter.containsNonAscii(frame)

        val kpiLines = mutableListOf<Pair<String, String>>()
        val statsLines = mutableListOf<String>()
        val catLines = mutableListOf<Pair<String, String>>()
        val warnings = mutableListOf<String>()

        if (valCol != null && frame.rows.isNotEmpty()) {
            val report = AnalysisEngine.runAnalysis(frame, valueCol = valCol, categoryCol = catCol)
            if (options.includeDashboardKpis) {
                kpiLines.add("Rows" to frame.rowCount.toString())
                kpiLines.add("Valid $valCol" to report.validNumericRows.toString())
                kpiLines.add("Blanks Excluded" to report.blankRows.toString())
                if (!report.isNonSummable) {
                    report.statsRows.firstOrNull { it.label == "Sum" }?.let { kpiLines.add("Total $valCol" to it.value) }
                }
                report.statsRows.firstOrNull { it.label == "Mean (Average)" }?.let { kpiLines.add("Average $valCol" to it.value) }
                report.statsRows.firstOrNull { it.label == "Median" }?.let { kpiLines.add("Median $valCol" to it.value) }
            }
            if (options.includeStatsSummary) {
                report.statsRows.forEach { sr ->
                    statsLines.add("${sr.label}: ${sr.value} (Formula: ${sr.formula}; ${sr.rowsUsed})")
                }
            }
            if (options.includeChartsSummary && report.groupByTotals.isNotEmpty()) {
                report.groupByTotals.entries.take(10).forEach { (k, v) ->
                    catLines.add(k to StudioMath.formatCleanNumber(v))
                }
            }
            if (options.includeStatsSummary || options.includeDashboardKpis) {
                warnings.addAll(report.warnings)
            }
        }

        val included = buildList {
            if (options.includeDashboardKpis) add("KPI Summary")
            if (options.includeStatsSummary) add("Statistical Summary")
            if (options.includeChartsSummary) add("Category Chart Summary")
            if (options.includeDataTable) add("Full Data Table (${frame.rowCount} rows × ${frame.colCount} cols)")
        }
        if (nonAscii && options.format == StudioExportFormat.PDF) {
            warnings.add("Urdu/non-ASCII text detected. Use DOCX/XLSX/CSV or device-rendered PDF for shaped Nastaliq glyphs.")
        }

        return FileStudioPreviewModel(
            title = options.reportTitle.ifBlank { "Client Deliverable" },
            rowCount = frame.rowCount,
            colCount = frame.colCount,
            hasNonAsciiText = nonAscii,
            kpiLines = kpiLines,
            statsLines = statsLines,
            categorySummaryLines = catLines,
            includedSections = included,
            warnings = warnings
        )
    }

    fun export(
        outputFile: File,
        frame: DataFrame,
        options: FileStudioOptions,
        dateStr: String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
    ): FileStudioExportResult {
        outputFile.parentFile?.mkdirs()
        val preview = buildPreview(frame, options)
        val branding = listOfNotNull(
            options.logoLabel.trim().takeIf { it.isNotEmpty() },
            options.brandingLine.trim().takeIf { it.isNotEmpty() }
        ).joinToString("  |  ").ifEmpty { null }

        return when (options.format) {
            StudioExportFormat.CSV -> {
                CsvParser.writeToFile(outputFile, frame)
                FileStudioExportResult(
                    file = outputFile,
                    format = StudioExportFormat.CSV,
                    rowCountWritten = frame.rowCount,
                    colCountWritten = frame.colCount,
                    pageCount = 1,
                    summaryNote = "Exported all ${frame.rowCount} rows × ${frame.colCount} columns as UTF-8 CSV (BOM included for Excel/Urdu)."
                )
            }

            StudioExportFormat.XLSX -> {
                val sheets = mutableListOf<Pair<String, DataFrame>>()
                if (options.includeDataTable) {
                    sheets.add("Data" to frame)
                }
                if (options.includeDashboardKpis && preview.kpiLines.isNotEmpty()) {
                    sheets.add(
                        "KPI Summary" to DataFrame(
                            listOf("Metric", "Value"),
                            preview.kpiLines.map { listOf(it.first, it.second) },
                            "KPI Summary"
                        )
                    )
                }
                if (options.includeStatsSummary && preview.statsLines.isNotEmpty()) {
                    sheets.add(
                        "Statistics" to DataFrame(
                            listOf("Statistic Details"),
                            preview.statsLines.map { listOf(it) },
                            "Statistics"
                        )
                    )
                }
                if (options.includeChartsSummary && preview.categorySummaryLines.isNotEmpty()) {
                    sheets.add(
                        "Category Summary" to DataFrame(
                            listOf("Category", "Total"),
                            preview.categorySummaryLines.map { listOf(it.first, it.second) },
                            "Category Summary"
                        )
                    )
                }
                if (sheets.isEmpty()) sheets.add("Data" to frame)
                XlsxParser.writeWorkbook(outputFile, sheets)
                FileStudioExportResult(
                    file = outputFile,
                    format = StudioExportFormat.XLSX,
                    rowCountWritten = if (options.includeDataTable) frame.rowCount else 0,
                    colCountWritten = if (options.includeDataTable) frame.colCount else 0,
                    pageCount = sheets.size,
                    summaryNote = "Exported ${sheets.size} Excel sheet(s) (${sheets.joinToString(", ") { it.first }}) with all rows preserved."
                )
            }

            StudioExportFormat.DOCX -> {
                val sections = mutableListOf<Pair<String, String>>()
                if (options.includeDashboardKpis && preview.kpiLines.isNotEmpty()) {
                    sections.add(
                        "KPI Summary" to preview.kpiLines.joinToString("\n") { "• ${it.first}: ${it.second}" }
                    )
                }
                if (options.includeStatsSummary && preview.statsLines.isNotEmpty()) {
                    sections.add("Statistical Summary" to preview.statsLines.joinToString("\n") { "• $it" })
                }
                if (options.includeChartsSummary && preview.categorySummaryLines.isNotEmpty()) {
                    sections.add(
                        "Category Breakdown" to preview.categorySummaryLines.joinToString("\n") { "• ${it.first}: ${it.second}" }
                    )
                }
                if (preview.warnings.isNotEmpty()) {
                    sections.add("Notes & Warnings" to preview.warnings.joinToString("\n") { "- $it" })
                }
                val subtitle = listOfNotNull(
                    options.clientSubtitle.trim().takeIf { it.isNotEmpty() },
                    "Date: $dateStr · ${frame.rowCount} rows × ${frame.colCount} columns"
                ).joinToString("  ·  ")

                DocxHandler.writeReport(
                    outputFile = outputFile,
                    title = preview.title,
                    subtitle = subtitle,
                    brandingLine = branding,
                    sections = sections,
                    tableTitle = if (options.includeDataTable) "Data Table (${frame.rowCount} rows)" else null,
                    tableColumns = if (options.includeDataTable) frame.columns else emptyList(),
                    tableRows = if (options.includeDataTable) frame.rows else emptyList()
                )
                FileStudioExportResult(
                    file = outputFile,
                    format = StudioExportFormat.DOCX,
                    rowCountWritten = if (options.includeDataTable) frame.rowCount else 0,
                    colCountWritten = if (options.includeDataTable) frame.colCount else 0,
                    pageCount = 1,
                    summaryNote = "Exported Word (.docx) with ${sections.size} summary section(s)${if (options.includeDataTable) " and all ${frame.rowCount} data rows" else ""}."
                )
            }

            StudioExportFormat.PDF -> {
                val sectionsIncluded = options.includeDashboardKpis || options.includeStatsSummary || options.includeChartsSummary
                val pdfFrame = if (options.includeDataTable) {
                    frame
                } else {
                    val rows = buildList {
                        if (options.includeDashboardKpis) preview.kpiLines.forEach { add(listOf("KPI", it.first, it.second)) }
                        if (options.includeStatsSummary) preview.statsLines.forEach { add(listOf("Stat", it, "")) }
                        if (options.includeChartsSummary) preview.categorySummaryLines.forEach { add(listOf("Chart", it.first, it.second)) }
                    }
                    DataFrame(listOf("Section", "Item", "Value"), rows, "Summary")
                }
                val summaryBrand = buildString {
                    if (!branding.isNullOrBlank()) append(branding)
                    if (sectionsIncluded && options.includeDataTable) {
                        if (isNotEmpty()) append(" | ")
                        append("Includes: ${preview.includedSections.joinToString(", ")}")
                    }
                }.ifBlank { null }

                val pages = StreamingPdfDataWriter.writeFullTablePdf(
                    outputFile = outputFile,
                    frame = pdfFrame,
                    reportTitle = preview.title,
                    brandingLine = summaryBrand,
                    headerBgHex = options.template.headerHex,
                    accentHex = options.template.accentHex,
                    dateStr = dateStr
                )
                FileStudioExportResult(
                    file = outputFile,
                    format = StudioExportFormat.PDF,
                    rowCountWritten = pdfFrame.rowCount,
                    colCountWritten = pdfFrame.colCount,
                    pageCount = pages,
                    summaryNote = "Exported PDF ($pages page(s), ${pdfFrame.rowCount} rows × ${pdfFrame.colCount} cols). ${if (!sectionsIncluded) "Data-only (no dashboard)." else "Includes checked sections."}"
                )
            }
        }
    }
}
