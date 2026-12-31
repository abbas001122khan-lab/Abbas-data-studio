package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.export.ExportManager
import com.example.model.AnalysisSummary
import com.example.model.AppSettings
import com.example.model.ColumnStats
import com.example.model.DashboardData
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.ExportConfig
import com.example.model.ExportMode
import com.example.model.KpiCard
import com.example.model.OutputFormat
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.model.WorkerName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportSelectionTest {

    private fun sampleProject(includeMlLab: Boolean = false) = StudioProject(
        id = "part6-test",
        clientName = "Northwind",
        domain = "Sales",
        rowCount = 4,
        colCount = 3,
        qualityScore = 96,
        aiNarrative = "Revenue reached 1000 across North and South regions.",
        includeMlLab = includeMlLab,
        selectedWorkers = WorkerName.entries.toSet()
    )

    private fun sampleOutput(): PipelineOutput {
        val frame = DataFrame(
            columns = listOf("Region", "Product", "Revenue"),
            rows = listOf(
                listOf("North", "Widget", "200"),
                listOf("North", "Gadget", "300"),
                listOf("South", "Widget", "150"),
                listOf("South", "Gadget", "350")
            ),
            sheetName = "Sales"
        )
        return PipelineOutput(
            beforeFrame = frame,
            afterFrame = frame,
            changes = listOf(
                DataChange(
                    worker = WorkerName.CLEANING,
                    type = "FIX_CASE",
                    description = "Cleaned casing",
                    descriptionEn = "Standardized region casing"
                )
            ),
            warnings = emptyList(),
            logs = listOf("Done"),
            analysis = AnalysisSummary(
                domain = "Sales",
                totals = mapOf("Revenue" to 1000.0),
                topItemsByCategory = emptyMap(),
                bestPerformer = "North",
                worstPerformer = "South",
                trendDirection = "Stable",
                primaryNumericColumn = "Revenue",
                primaryCategoryColumn = "Region",
                primaryDateColumn = null,
                insights = listOf("Gadget leads revenue.")
            ),
            stats = listOf(
                ColumnStats(
                    column = "Revenue",
                    count = 4,
                    sum = 1000.0,
                    mean = 250.0,
                    median = 250.0,
                    min = 150.0,
                    max = 350.0,
                    stdDev = 79.05
                )
            ),
            dashboard = DashboardData(
                kpis = listOf(KpiCard("Total Revenue", "1,000", "4 orders")),
                featuredChartIds = emptyList(),
                summaryTableColumns = emptyList(),
                summaryTableRows = emptyList()
            )
        )
    }

    private fun readZipEntryText(file: File, entryName: String): String {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(entryName) ?: error("Missing ZIP entry $entryName in ${file.name}")
            return zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }
    }

    @Test
    fun exportConfigDefaultsAndPresetsWork() {
        val defaults = ExportConfig()
        assertFalse(defaults.pdfIncludeMl)
        assertTrue(defaults.isAllThreeCore)

        val dataOnly = ExportConfig.presetDataOnly(defaults)
        assertTrue(dataOnly.isDataOnlyPdf)
        assertFalse(dataOnly.isDashboardOnly)
        assertFalse(dataOnly.isSummaryOnly)
        assertFalse(dataOnly.isAllThreeCore)

        val dashOnly = ExportConfig.presetDashboardOnly(defaults)
        assertTrue(dashOnly.isDashboardOnly)
        assertFalse(dashOnly.pdfIncludeDataTable)
        assertFalse(dashOnly.pdfIncludeNarrative)
        assertFalse(dashOnly.pdfIncludeMl)

        val summaryOnly = ExportConfig.presetSummaryOnly(defaults)
        assertTrue(summaryOnly.isSummaryOnly)
        assertTrue(summaryOnly.pdfIncludeStats)
        assertFalse(summaryOnly.pdfIncludeDataTable)
        assertFalse(summaryOnly.pdfIncludeDashboard)
        assertFalse(summaryOnly.pdfIncludeMl)

        val allThree = ExportConfig.presetAllThree(dataOnly)
        assertTrue(allThree.isAllThreeCore)
        assertFalse(allThree.pdfIncludeMl)
    }

    @Test
    fun excelExportHonorsAllThreeAndSingleDeliverableSelections() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val project = sampleProject()
        val output = sampleOutput()
        val settings = AppSettings()

        // 1. Only Data
        val dataFiles = ExportManager.generateExports(
            context = context,
            project = project,
            output = output,
            settings = settings,
            config = ExportConfig.presetDataOnly(ExportConfig(formats = setOf(OutputFormat.EXCEL)))
        )
        assertEquals(1, dataFiles.size)
        val dataWb = readZipEntryText(File(dataFiles.first().filePath), "xl/workbook.xml")
        assertTrue(dataWb.contains("Cleaned Data"))
        assertFalse(dataWb.contains("Executive Summary"))
        assertFalse(dataWb.contains("Dashboard Overview"))
        assertFalse(dataWb.contains("Pivot Summary"))
        assertFalse(dataWb.contains("Statistics"))

        // 2. Only Dashboard
        val dashFiles = ExportManager.generateExports(
            context = context,
            project = project,
            output = output,
            settings = settings,
            config = ExportConfig.presetDashboardOnly(ExportConfig(formats = setOf(OutputFormat.EXCEL)))
        )
        val dashWb = readZipEntryText(File(dashFiles.first().filePath), "xl/workbook.xml")
        assertTrue(dashWb.contains("Dashboard Overview"))
        assertTrue(dashWb.contains("Pivot Summary"))
        assertFalse(dashWb.contains("Cleaned Data"))
        assertFalse(dashWb.contains("Statistics"))

        // 3. Only Summary
        val sumFiles = ExportManager.generateExports(
            context = context,
            project = project,
            output = output,
            settings = settings,
            config = ExportConfig.presetSummaryOnly(ExportConfig(formats = setOf(OutputFormat.EXCEL)))
        )
        val sumWb = readZipEntryText(File(sumFiles.first().filePath), "xl/workbook.xml")
        assertTrue(sumWb.contains("Executive Summary"))
        assertTrue(sumWb.contains("Statistics"))
        assertFalse(sumWb.contains("Cleaned Data"))
        assertFalse(sumWb.contains("Pivot Summary"))

        // 4. All 3 combined
        val allFiles = ExportManager.generateExports(
            context = context,
            project = project,
            output = output,
            settings = settings,
            config = ExportConfig.presetAllThree(ExportConfig(formats = setOf(OutputFormat.EXCEL)))
        )
        val allWb = readZipEntryText(File(allFiles.first().filePath), "xl/workbook.xml")
        assertTrue(allWb.contains("Executive Summary"))
        assertTrue(allWb.contains("Cleaned Data"))
        assertTrue(allWb.contains("Pivot Summary"))
        assertTrue(allWb.contains("Statistics"))
        assertFalse(allWb.contains("ML Model"))
    }

    @Test
    fun wordExportHonorsDataOnlyDashboardOnlyAndSummaryOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val project = sampleProject()
        val output = sampleOutput()
        val settings = AppSettings()

        val dataOnlyDoc = ExportManager.generateExports(
            context, project, output, settings,
            ExportConfig.presetDataOnly(ExportConfig(formats = setOf(OutputFormat.WORD)))
        )
        val dataXml = readZipEntryText(File(dataOnlyDoc.first().filePath), "word/document.xml")
        assertTrue(dataXml.contains("Widget"))
        assertFalse(dataXml.contains("Executive Summary"))
        assertFalse(dataXml.contains("Dashboard Highlights"))

        val summaryOnlyDoc = ExportManager.generateExports(
            context, project, output, settings,
            ExportConfig.presetSummaryOnly(ExportConfig(formats = setOf(OutputFormat.WORD)))
        )
        val summaryXml = readZipEntryText(File(summaryOnlyDoc.first().filePath), "word/document.xml")
        assertTrue(summaryXml.contains("Executive Summary"))
        assertTrue(summaryXml.contains("Statistical Summary"))
        assertFalse(summaryXml.contains("Dashboard Highlights"))
        assertFalse(summaryXml.contains("Widget"))

        val dashOnlyDoc = ExportManager.generateExports(
            context, project, output, settings,
            ExportConfig.presetDashboardOnly(ExportConfig(formats = setOf(OutputFormat.WORD)))
        )
        val dashXml = readZipEntryText(File(dashOnlyDoc.first().filePath), "word/document.xml")
        assertTrue(dashXml.contains("Dashboard Highlights"))
        assertFalse(dashXml.contains("Executive Summary"))
        assertFalse(dashXml.contains("Widget"))
    }

    @Test
    fun separateStepModeHonorsSummaryOnlyCheckboxes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val project = sampleProject()
        val output = sampleOutput()
        val settings = AppSettings()

        val files = ExportManager.generateExports(
            context,
            project,
            output,
            settings,
            ExportConfig.presetSummaryOnly(
                ExportConfig(
                    mode = ExportMode.SEPARATE_BY_STEP,
                    formats = setOf(OutputFormat.EXCEL)
                )
            )
        )
        val names = files.map { it.fileName }
        assertTrue(names.any { it.contains("Analysis_Summary") })
        assertTrue(names.any { it.contains("Statistical_Summary") })
        assertFalse(names.any { it.contains("Cleaned_Data") })
        assertFalse(names.any { it.contains("Formatted_Data") })
        assertFalse(names.any { it.contains("Dashboard_KPIs") })
        assertFalse(names.any { it.contains("Quality_Audit_Log") })
    }
}
