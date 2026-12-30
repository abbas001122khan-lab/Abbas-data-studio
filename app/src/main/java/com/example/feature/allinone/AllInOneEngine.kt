package com.example.feature.allinone

import com.example.core.ChangeAuditEntry
import com.example.core.CleaningPlan
import com.example.core.StudioMath
import com.example.data.parsers.CsvParser
import com.example.feature.analysis.AnalysisEngine
import com.example.feature.analysis.AnalysisReport
import com.example.feature.cleaning.CleaningEngine
import com.example.feature.dashboard.DashboardConfig
import com.example.feature.dashboard.DashboardEngine
import com.example.feature.dashboard.DashboardKpiSpec
import com.example.feature.dashboard.DashboardModel
import com.example.feature.dashboard.KpiAgg
import com.example.feature.filestudio.FileStudioEngine
import com.example.feature.filestudio.FileStudioOptions
import com.example.feature.filestudio.FileStudioTemplate
import com.example.feature.filestudio.StudioExportFormat
import com.example.feature.powerbi.PowerBiKitBundle
import com.example.feature.powerbi.PowerBiKitEngine
import com.example.feature.powerbi.PowerBiThemePreset
import com.example.feature.scripts.ScriptBundle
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

data class ReconciliationRow(
    val stepName: String,
    val rowCount: Int,
    val colCount: Int,
    val blankCount: Int,
    val totalsLine: String
)

data class AllInOneOptions(
    val cleaningPlan: CleaningPlan = CleaningPlan(),
    val reportTemplate: FileStudioTemplate = FileStudioTemplate.EXECUTIVE_INDIGO,
    val powerBiTheme: PowerBiThemePreset = PowerBiThemePreset.INDIGO_EXEC,
    val includePowerBiKit: Boolean = true,
    val includeScripts: Boolean = true,
    val includeDocx: Boolean = true,
    val includePdf: Boolean = true,
    val includeDashboardXlsx: Boolean = true,
    val logoLabel: String = ""
)

data class AllInOnePipelineResult(
    val projectName: String,
    val clientName: String,
    val beforeFrame: DataFrame,
    val cleanedFrame: DataFrame,
    val cleaningNote: String,
    val analysisReport: AnalysisReport?,
    val dashboardConfig: DashboardConfig,
    val dashboardModel: DashboardModel,
    val powerBiBundle: PowerBiKitBundle,
    val scriptBundle: ScriptBundle,
    val reconciliations: List<ReconciliationRow>
)

/**
 * Pure Kotlin orchestrator for Module 11: All-in-One Pipeline.
 * Executes: Import -> Clean -> Format -> Analyze -> Dashboard -> Report -> Delivery ZIP.
 * Reconciles row counts & numeric totals after every step with zero invented data.
 */
object AllInOneEngine {

    fun runPipeline(
        projectName: String,
        clientName: String,
        sourceFrame: DataFrame,
        options: AllInOneOptions,
        auditLog: List<ChangeAuditEntry> = emptyList()
    ): AllInOnePipelineResult {
        val beforeStats = StudioMath.computeDatasetStats(sourceFrame)
        val preview = CleaningEngine.buildPreview(sourceFrame, options.cleaningPlan)
        val cleaned = preview.candidateFrame
        val afterStats = StudioMath.computeDatasetStats(cleaned)

        val types = if (cleaned.columns.isNotEmpty()) ValueParsers.inferColumnTypes(cleaned) else emptyMap()
        val valCol = cleaned.columns.firstOrNull {
            (types[it] == ColumnType.NUMBER || types[it] == ColumnType.CURRENCY) &&
                !ValueParsers.isIdentifierColumn(it, emptyList())
        }
        val dateCol = cleaned.columns.firstOrNull { types[it] == ColumnType.DATE }
        val catCol = cleaned.columns.firstOrNull {
            it != valCol && it != dateCol && types[it] == ColumnType.TEXT && !ValueParsers.isIdentifierColumn(it, emptyList())
        }

        val analysis = if (valCol != null && cleaned.rows.isNotEmpty()) {
            AnalysisEngine.runAnalysis(
                frame = cleaned,
                valueCol = valCol,
                categoryCol = catCol,
                dateCol = dateCol
            )
        } else null

        val kpis = if (valCol != null) {
            buildList {
                val isNonSum = ValueParsers.isNonSummableColumn(valCol, types[valCol] ?: ColumnType.NUMBER)
                if (!isNonSum) add(DashboardKpiSpec(valCol, KpiAgg.SUM))
                add(DashboardKpiSpec(valCol, KpiAgg.AVERAGE))
                add(DashboardKpiSpec(valCol, KpiAgg.MEDIAN))
                add(DashboardKpiSpec(valCol, KpiAgg.COUNT))
            }
        } else emptyList()

        val dashCfg = DashboardConfig(
            title = "$projectName Dashboard",
            selectedKpis = kpis,
            categoryColumn = catCol,
            dateColumn = dateCol,
            chartValueColumn = valCol
        )
        val dashModel = DashboardEngine.buildDashboard(cleaned, dashCfg)

        val candidates = PowerBiKitEngine.discoverCandidateTables(cleaned)
        val pbiBundle = PowerBiKitEngine.buildKitBundle(
            projectName = projectName,
            source = cleaned,
            selectedTableIds = candidates.map { it.id }.toSet(),
            themePreset = options.powerBiTheme
        )

        val scriptBundle = ScriptsEngine.generateBundle(
            projectName = projectName,
            sourceFileName = "01_cleaned_data.csv",
            frame = cleaned,
            cleaningPlan = options.cleaningPlan,
            auditLog = auditLog,
            selectedValueCol = valCol,
            selectedCategoryCol = catCol,
            selectedDateCol = dateCol
        )

        val reconciliations = listOf(
            ReconciliationRow(
                stepName = "1. Source Input",
                rowCount = beforeStats.rowCount,
                colCount = beforeStats.colCount,
                blankCount = beforeStats.blankCellCount,
                totalsLine = StudioMath.computeTotalsLine(sourceFrame)
            ),
            ReconciliationRow(
                stepName = "2. After Cleaning",
                rowCount = afterStats.rowCount,
                colCount = afterStats.colCount,
                blankCount = afterStats.blankCellCount,
                totalsLine = StudioMath.computeTotalsLine(cleaned)
            ),
            ReconciliationRow(
                stepName = "3. Dashboard & Export",
                rowCount = dashModel.filteredFrame.rowCount,
                colCount = dashModel.filteredFrame.colCount,
                blankCount = afterStats.blankCellCount,
                totalsLine = StudioMath.computeTotalsLine(dashModel.filteredFrame)
            )
        )

        return AllInOnePipelineResult(
            projectName = projectName,
            clientName = clientName,
            beforeFrame = sourceFrame,
            cleanedFrame = cleaned,
            cleaningNote = preview.treatmentNote,
            analysisReport = analysis,
            dashboardConfig = dashCfg,
            dashboardModel = dashModel,
            powerBiBundle = pbiBundle,
            scriptBundle = scriptBundle,
            reconciliations = reconciliations
        )
    }

    fun exportDeliveryZip(
        outputFile: File,
        result: AllInOnePipelineResult,
        options: AllInOneOptions,
        dateStr: String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
    ): List<String> {
        outputFile.parentFile?.mkdirs()
        val includedFiles = mutableListOf<String>()
        val tmpDir = File(outputFile.parentFile ?: File("."), "aio_tmp_${System.currentTimeMillis()}").apply { mkdirs() }

        try {
            ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
                fun putFile(entryName: String, file: File) {
                    zip.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    includedFiles.add(entryName)
                }

                fun putText(entryName: String, content: String) {
                    zip.putNextEntry(ZipEntry(entryName))
                    zip.write(content.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    includedFiles.add(entryName)
                }

                // 1. Cleaned CSV (100% of cleaned rows, UTF-8 BOM)
                val csvFile = File(tmpDir, "01_cleaned_data.csv")
                CsvParser.writeToFile(csvFile, result.cleanedFrame)
                putFile("01_cleaned_data.csv", csvFile)

                // 2. Dashboard XLSX with live Excel formulas
                if (options.includeDashboardXlsx) {
                    val xlsxFile = File(tmpDir, "02_dashboard_with_formulas.xlsx")
                    DashboardEngine.exportDashboardXlsxWithFormulas(xlsxFile, result.dashboardConfig, result.dashboardModel)
                    putFile("02_dashboard_with_formulas.xlsx", xlsxFile)
                }

                // 3. Executive PDF report
                if (options.includePdf) {
                    val pdfFile = File(tmpDir, "03_executive_report.pdf")
                    FileStudioEngine.export(
                        pdfFile,
                        result.cleanedFrame,
                        FileStudioOptions(
                            reportTitle = "${result.projectName} Report",
                            clientSubtitle = result.clientName,
                            logoLabel = options.logoLabel,
                            template = options.reportTemplate,
                            includeDataTable = true,
                            includeDashboardKpis = true,
                            includeStatsSummary = true,
                            includeChartsSummary = true,
                            format = StudioExportFormat.PDF
                        ),
                        dateStr
                    )
                    putFile("03_executive_report.pdf", pdfFile)
                }

                // 4. Word DOCX report (supports Urdu UTF-8)
                if (options.includeDocx) {
                    val docxFile = File(tmpDir, "04_executive_report.docx")
                    FileStudioEngine.export(
                        docxFile,
                        result.cleanedFrame,
                        FileStudioOptions(
                            reportTitle = "${result.projectName} Report",
                            clientSubtitle = result.clientName,
                            logoLabel = options.logoLabel,
                            template = options.reportTemplate,
                            includeDataTable = true,
                            includeDashboardKpis = true,
                            includeStatsSummary = true,
                            includeChartsSummary = true,
                            format = StudioExportFormat.DOCX
                        ),
                        dateStr
                    )
                    putFile("04_executive_report.docx", docxFile)
                }

                // 5. Power BI Kit subfolder
                if (options.includePowerBiKit) {
                    result.powerBiBundle.tables.forEach { t ->
                        val f = File(tmpDir, t.fixedFileName)
                        CsvParser.writeToFile(f, t.frame)
                        putFile("05_powerbi_kit/${t.fixedFileName}", f)
                    }
                    putText("05_powerbi_kit/measures_dax.dax", result.powerBiBundle.daxMeasures)
                    putText("05_powerbi_kit/powerbi_theme.json", result.powerBiBundle.themeJson)
                    putText("05_powerbi_kit/powerbi_build_guide.md", result.powerBiBundle.buildGuideMd)
                }

                // 6. Reproducible Python & R scripts subfolder
                if (options.includeScripts) {
                    putText("06_scripts/analysis_repro.py", result.scriptBundle.pythonScript)
                    putText("06_scripts/analysis_repro.R", result.scriptBundle.rScript)
                    putText("06_scripts/RUN_INSTRUCTIONS.md", result.scriptBundle.runInstructionsMd)
                }

                // 7. Reconciliation & delivery summary README
                val readme = buildString {
                    appendLine("# Client Delivery Package — ${result.projectName}")
                    if (result.clientName.isNotBlank()) appendLine("**Client:** ${result.clientName}")
                    appendLine("**Generated:** $dateStr by Abbasi Data Studio")
                    appendLine("**Treatment Note:** ${result.cleaningNote}")
                    appendLine()
                    appendLine("## Row Count & Totals Reconciliation")
                    result.reconciliations.forEach { r ->
                        appendLine("- **${r.stepName}:** ${r.rowCount} rows × ${r.colCount} cols · ${r.blankCount} blanks · ${r.totalsLine}")
                    }
                    appendLine()
                    appendLine("## Included Files")
                    includedFiles.forEach { appendLine("- `$it`") }
                }
                putText("README_DELIVERY.md", readme)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
        return includedFiles
    }
}
