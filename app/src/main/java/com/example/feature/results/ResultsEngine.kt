package com.example.feature.results

import com.example.core.ChangeAuditEntry
import com.example.core.CleaningPlan
import com.example.core.ConfirmedResultItem
import com.example.core.StudioMath
import com.example.data.parsers.CsvParser
import com.example.feature.analysis.AnalysisEngine
import com.example.feature.dashboard.DashboardConfig
import com.example.feature.dashboard.DashboardEngine
import com.example.feature.dashboard.DashboardKpiSpec
import com.example.feature.dashboard.KpiAgg
import com.example.feature.filestudio.FileStudioEngine
import com.example.feature.filestudio.FileStudioOptions
import com.example.feature.filestudio.FileStudioTemplate
import com.example.feature.filestudio.StudioExportFormat
import com.example.feature.powerbi.PowerBiKitEngine
import com.example.feature.powerbi.PowerBiThemePreset
import com.example.feature.scripts.ScriptsEngine
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Tick/untick configuration for Module 12: Results.
 * Users choose strictly which sections and file formats go into their final output.
 */
data class ResultExportSelection(
    val includeCleanedData: Boolean = true,
    val includeDashboardKpis: Boolean = true,
    val includeAnalysisStats: Boolean = true,
    val includeChartsSummary: Boolean = true,
    val includePowerBiKit: Boolean = false,
    val includePythonRScripts: Boolean = false,
    val includeAuditLog: Boolean = true,
    // Output formats inside ZIP
    val includePdfFile: Boolean = true,
    val includeExcelFile: Boolean = true,
    val includeDocxFile: Boolean = false,
    val includeCsvFile: Boolean = true,
    val reportTemplate: FileStudioTemplate = FileStudioTemplate.EXECUTIVE_INDIGO
)

data class ResultExportReport(
    val includedFiles: List<String>,
    val rowCount: Int,
    val totalsLine: String,
    val sizeBytes: Long
)

object ResultsEngine {

    fun buildFileManifest(
        selection: ResultExportSelection,
        selectedItems: List<ConfirmedResultItem>
    ): List<String> = buildList {
        if (selection.includeCsvFile && selection.includeCleanedData) add("01_data.csv")
        if (selection.includeExcelFile && (selection.includeDashboardKpis || selection.includeCleanedData)) {
            add("02_dashboard_workbook.xlsx")
        }
        if (selection.includePdfFile) add("03_report.pdf")
        if (selection.includeDocxFile) add("04_report.docx")
        if (selection.includePowerBiKit) add("05_powerbi_kit/ (CSVs, DAX, theme, guide)")
        if (selection.includePythonRScripts) add("06_scripts/ (Python .py + R .R + guide)")
        if (selection.includeAuditLog || selectedItems.isNotEmpty()) add("RESULTS_SUMMARY.md")
    }

    fun exportSingleFormat(
        outputFile: File,
        projectName: String,
        clientName: String,
        frame: DataFrame,
        selection: ResultExportSelection,
        format: StudioExportFormat,
        dateStr: String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
    ): ResultExportReport {
        val opts = FileStudioOptions(
            reportTitle = "$projectName Results",
            clientSubtitle = clientName,
            template = selection.reportTemplate,
            includeDataTable = selection.includeCleanedData,
            includeDashboardKpis = selection.includeDashboardKpis,
            includeStatsSummary = selection.includeAnalysisStats,
            includeChartsSummary = selection.includeChartsSummary,
            format = format
        )
        FileStudioEngine.export(outputFile, frame, opts, dateStr)
        return ResultExportReport(
            includedFiles = listOf(outputFile.name),
            rowCount = frame.rowCount,
            totalsLine = StudioMath.computeTotalsLine(frame),
            sizeBytes = outputFile.length()
        )
    }

    fun exportSelectedZip(
        outputFile: File,
        projectName: String,
        clientName: String,
        frame: DataFrame,
        cleaningPlan: CleaningPlan,
        auditLog: List<ChangeAuditEntry>,
        confirmedItems: List<ConfirmedResultItem>,
        selection: ResultExportSelection,
        dateStr: String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
    ): ResultExportReport {
        outputFile.parentFile?.mkdirs()
        val chosenItems = confirmedItems.filter { it.selected }
        val included = mutableListOf<String>()
        val tmpDir = File(outputFile.parentFile ?: File("."), "results_tmp_${System.currentTimeMillis()}").apply { mkdirs() }

        try {
            ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
                fun putFile(name: String, file: File) {
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    included.add(name)
                }

                fun putText(name: String, content: String) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    included.add(name)
                }

                // 1. CSV data (only if ticked)
                if (selection.includeCsvFile && selection.includeCleanedData && frame.columns.isNotEmpty()) {
                    val f = File(tmpDir, "01_data.csv")
                    CsvParser.writeToFile(f, frame)
                    putFile("01_data.csv", f)
                }

                // 2. Excel workbook (live formulas if dashboard ticked, otherwise clean data sheet)
                if (selection.includeExcelFile && frame.columns.isNotEmpty()) {
                    val f = File(tmpDir, "02_dashboard_workbook.xlsx")
                    if (selection.includeDashboardKpis) {
                        val types = ValueParsers.inferColumnTypes(frame)
                        val valCol = frame.columns.firstOrNull {
                            (types[it] == ColumnType.NUMBER || types[it] == ColumnType.CURRENCY) &&
                                !ValueParsers.isIdentifierColumn(it, emptyList())
                        }
                        val dateCol = frame.columns.firstOrNull { types[it] == ColumnType.DATE }
                        val catCol = frame.columns.firstOrNull {
                            it != valCol && it != dateCol && types[it] == ColumnType.TEXT && !ValueParsers.isIdentifierColumn(it, emptyList())
                        }
                        val kpis = if (valCol != null) {
                            buildList {
                                val nonSum = ValueParsers.isNonSummableColumn(valCol, types[valCol] ?: ColumnType.NUMBER)
                                if (!nonSum) add(DashboardKpiSpec(valCol, KpiAgg.SUM))
                                add(DashboardKpiSpec(valCol, KpiAgg.AVERAGE))
                                add(DashboardKpiSpec(valCol, KpiAgg.MEDIAN))
                                add(DashboardKpiSpec(valCol, KpiAgg.COUNT))
                            }
                        } else emptyList()
                        val cfg = DashboardConfig(
                            title = "$projectName Dashboard",
                            selectedKpis = kpis,
                            categoryColumn = catCol,
                            dateColumn = dateCol,
                            chartValueColumn = valCol
                        )
                        val model = DashboardEngine.buildDashboard(frame, cfg)
                        DashboardEngine.exportDashboardXlsxWithFormulas(f, cfg, model)
                    } else {
                        FileStudioEngine.export(
                            f,
                            frame,
                            FileStudioOptions(
                                reportTitle = "$projectName Data",
                                clientSubtitle = clientName,
                                template = selection.reportTemplate,
                                includeDataTable = selection.includeCleanedData,
                                includeDashboardKpis = false,
                                includeStatsSummary = selection.includeAnalysisStats,
                                includeChartsSummary = selection.includeChartsSummary,
                                format = StudioExportFormat.XLSX
                            ),
                            dateStr
                        )
                    }
                    putFile("02_dashboard_workbook.xlsx", f)
                }

                // 3. PDF Report (only if ticked)
                if (selection.includePdfFile && frame.columns.isNotEmpty()) {
                    val f = File(tmpDir, "03_report.pdf")
                    exportSingleFormat(f, projectName, clientName, frame, selection, StudioExportFormat.PDF, dateStr)
                    putFile("03_report.pdf", f)
                }

                // 4. DOCX Report (only if ticked)
                if (selection.includeDocxFile && frame.columns.isNotEmpty()) {
                    val f = File(tmpDir, "04_report.docx")
                    exportSingleFormat(f, projectName, clientName, frame, selection, StudioExportFormat.DOCX, dateStr)
                    putFile("04_report.docx", f)
                }

                // 5. Power BI Kit (only if ticked)
                if (selection.includePowerBiKit && frame.columns.isNotEmpty()) {
                    val cands = PowerBiKitEngine.discoverCandidateTables(frame)
                    val bundle = PowerBiKitEngine.buildKitBundle(
                        projectName = projectName,
                        source = frame,
                        selectedTableIds = cands.map { it.id }.toSet(),
                        themePreset = PowerBiThemePreset.INDIGO_EXEC
                    )
                    bundle.tables.forEach { t ->
                        val tf = File(tmpDir, t.fixedFileName)
                        CsvParser.writeToFile(tf, t.frame)
                        putFile("05_powerbi_kit/${t.fixedFileName}", tf)
                    }
                    putText("05_powerbi_kit/measures_dax.dax", bundle.daxMeasures)
                    putText("05_powerbi_kit/powerbi_theme.json", bundle.themeJson)
                    putText("05_powerbi_kit/powerbi_build_guide.md", bundle.buildGuideMd)
                }

                // 6. Python & R Scripts (only if ticked)
                if (selection.includePythonRScripts && frame.columns.isNotEmpty()) {
                    val bundle = ScriptsEngine.generateBundle(
                        projectName = projectName,
                        sourceFileName = "01_data.csv",
                        frame = frame,
                        cleaningPlan = cleaningPlan,
                        auditLog = auditLog
                    )
                    putText("06_scripts/analysis_repro.py", bundle.pythonScript)
                    putText("06_scripts/analysis_repro.R", bundle.rScript)
                    putText("06_scripts/RUN_INSTRUCTIONS.md", bundle.runInstructionsMd)
                }

                // 7. Summary Markdown reflecting ONLY ticked items
                val summary = buildString {
                    appendLine("# Confirmed Results Package — $projectName")
                    if (clientName.isNotBlank()) appendLine("**Client:** $clientName")
                    appendLine("**Generated:** $dateStr by Abbasi Data Studio")
                    appendLine("**Dataset Reconciliation:** ${frame.rowCount} rows × ${frame.colCount} cols · ${StudioMath.computeTotalsLine(frame)}")
                    appendLine()
                    if (chosenItems.isNotEmpty()) {
                        appendLine("## Selected Confirmed Work (${chosenItems.size})")
                        chosenItems.forEach { item ->
                            appendLine("- **[${item.module.titleEn}] ${item.title}:** ${item.summary}")
                        }
                        appendLine()
                    }
                    if (selection.includeAuditLog && auditLog.isNotEmpty()) {
                        appendLine("## Audit Log")
                        auditLog.takeLast(20).forEach { e ->
                            appendLine("- **${e.actionTitle}** (${e.beforeRows} → ${e.afterRows} rows): ${e.treatmentNote}")
                        }
                        appendLine()
                    }
                    if (selection.includeAnalysisStats && frame.rows.isNotEmpty()) {
                        val types = ValueParsers.inferColumnTypes(frame)
                        val vCol = frame.columns.firstOrNull {
                            (types[it] == ColumnType.NUMBER || types[it] == ColumnType.CURRENCY) &&
                                !ValueParsers.isIdentifierColumn(it, emptyList())
                        }
                        if (vCol != null) {
                            val r = AnalysisEngine.runAnalysis(frame, vCol)
                            appendLine("## Key Statistics ($vCol)")
                            r.statsRows.forEach { s -> appendLine("- **${s.label}:** ${s.value}") }
                            appendLine()
                        }
                    }
                    appendLine("## Included Files")
                    included.forEach { appendLine("- `$it`") }
                }
                putText("RESULTS_SUMMARY.md", summary)
            }
        } finally {
            tmpDir.deleteRecursively()
        }

        return ResultExportReport(
            includedFiles = included,
            rowCount = frame.rowCount,
            totalsLine = StudioMath.computeTotalsLine(frame),
            sizeBytes = outputFile.length()
        )
    }
}
