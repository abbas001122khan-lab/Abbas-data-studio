package com.example

import com.example.model.ColumnType
import com.example.model.DashboardTemplate
import com.example.model.DashboardTemplateEngine
import com.example.model.DataFrame
import com.example.model.WorkerOptions
import com.example.workers.AnalysisWorker
import com.example.workers.GraphWorker
import com.example.workers.StatisticsWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardTemplatesTest {

    @Test
    fun recommendsEmeraldForSalesDataset() {
        val frame = DataFrame(
            columns = listOf("OrderDate", "Product", "SalesAmount"),
            rows = listOf(
                listOf("2025-01-01", "Shoes", "500"),
                listOf("2025-02-01", "Jackets", "900"),
                listOf("2025-03-01", "Shoes", "700")
            ),
            columnTypes = mapOf(
                "OrderDate" to ColumnType.DATE,
                "Product" to ColumnType.TEXT,
                "SalesAmount" to ColumnType.CURRENCY
            )
        )
        val analysis = AnalysisWorker.run(frame, WorkerOptions()).analysis
        val rec = DashboardTemplateEngine.recommendTemplate(frame, analysis)
        assertEquals(DashboardTemplate.EXECUTIVE_EMERALD, rec.template)
    }

    @Test
    fun recommendsAzureForHealthcareOrHrDataset() {
        val frame = DataFrame(
            columns = listOf("Department", "EmployeeName", "AttendancePct"),
            rows = listOf(
                listOf("Nursing", "Sara", "95"),
                listOf("Surgery", "Ali", "88")
            ),
            columnTypes = mapOf(
                "Department" to ColumnType.TEXT,
                "EmployeeName" to ColumnType.TEXT,
                "AttendancePct" to ColumnType.NUMBER
            )
        )
        val analysis = AnalysisWorker.run(frame, WorkerOptions()).analysis
        val rec = DashboardTemplateEngine.recommendTemplate(frame, analysis)
        assertEquals(DashboardTemplate.CLINICAL_AZURE, rec.template)
    }

    @Test
    fun recommendsVioletForCrmMarketingDataset() {
        val frame = DataFrame(
            columns = listOf("Campaign", "Clicks", "CustomerTier"),
            rows = listOf(
                listOf("Email", "1200", "Pro"),
                listOf("Social", "800", "Basic")
            ),
            columnTypes = mapOf(
                "Campaign" to ColumnType.TEXT,
                "Clicks" to ColumnType.NUMBER,
                "CustomerTier" to ColumnType.TEXT
            )
        )
        val analysis = AnalysisWorker.run(frame, WorkerOptions()).analysis
        val rec = DashboardTemplateEngine.recommendTemplate(frame, analysis)
        assertEquals(DashboardTemplate.GRADIENT_VIOLET, rec.template)
    }

    @Test
    fun buildSnapshotExtractsRealMetricsAndRespectsOverride() {
        val frame = DataFrame(
            columns = listOf("Date", "Region", "Revenue"),
            rows = listOf(
                listOf("2025-01-10", "North", "1000"),
                listOf("2025-02-10", "South", "2000"),
                listOf("2025-03-10", "North", "3000"),
                listOf("2025-04-10", "East", "1500")
            ),
            columnTypes = mapOf(
                "Date" to ColumnType.DATE,
                "Region" to ColumnType.TEXT,
                "Revenue" to ColumnType.CURRENCY
            )
        )
        val opts = WorkerOptions()
        val analysis = AnalysisWorker.run(frame, opts).analysis
        val stats = StatisticsWorker.run(frame, opts).stats
        val charts = GraphWorker.run(frame, opts).charts

        val snap = DashboardTemplateEngine.buildSnapshot(
            frame = frame,
            analysis = analysis,
            stats = stats,
            charts = charts,
            qualityScoreOverride = 94,
            savedTemplateName = DashboardTemplate.MIDNIGHT_ANALYTICS.name
        )
        assertEquals(DashboardTemplate.MIDNIGHT_ANALYTICS, snap.template)
        assertEquals(4, snap.kpis.size)
        assertEquals(94, snap.qualityScore)
        assertEquals("7,500", snap.kpis.first().value)
        assertNotNull(snap.trendChart)
        assertNotNull(snap.barChart)
        assertTrue(snap.leaderboard.isNotEmpty())
        assertEquals("North", snap.leaderboard.first().label)
        assertTrue(snap.tableRows.isNotEmpty())
    }

    @Test
    fun powerBiTemplateAndCrossFilterSlicersWorkAccurately() {
        val frame = DataFrame(
            columns = listOf("Date", "Region", "Channel", "Revenue", "Units"),
            rows = listOf(
                listOf("2025-01-01", "North", "Online", "1000", "10"),
                listOf("2025-02-01", "North", "Retail", "2000", "25"),
                listOf("2025-03-01", "South", "Online", "500", "5"),
                listOf("2025-04-01", "East", "Retail", "1500", "15")
            ),
            columnTypes = mapOf(
                "Date" to ColumnType.DATE,
                "Region" to ColumnType.TEXT,
                "Channel" to ColumnType.TEXT,
                "Revenue" to ColumnType.CURRENCY,
                "Units" to ColumnType.NUMBER
            )
        )
        val opts = WorkerOptions()
        val analysis = AnalysisWorker.run(frame, opts).analysis
        val stats = StatisticsWorker.run(frame, opts).stats
        val charts = GraphWorker.run(frame, opts).charts

        val filtered = DashboardTemplateEngine.buildSnapshot(
            frame = frame,
            analysis = analysis,
            stats = stats,
            charts = charts,
            savedTemplateName = "POWER_BI",
            selectedMetricCol = "Units",
            slicerFilterValue = "North"
        )
        assertEquals(DashboardTemplate.POWER_BI, filtered.template)
        assertEquals("North", filtered.activeSlicerValue)
        assertEquals(2, filtered.totalRecords)
        assertEquals(4, filtered.unfilteredTotalRecords)
        assertEquals("Units", filtered.activeMetricColumn)
        assertEquals("35", filtered.kpis.first().value)
        assertEquals(listOf("Revenue", "Units"), filtered.availableMetrics)
    }

    @Test
    fun twentyDistinctOfflineTemplatesExist() {
        val all = DashboardTemplate.entries
        assertEquals(20, all.size)
        assertEquals(20, all.map { it.id }.toSet().size)
        assertEquals(20, all.map { it.titleEn }.toSet().size)
    }

    @Test
    fun exportConfigDataOnlyPdfFlagWorksAccurately() {
        val dataOnly = com.example.model.ExportConfig(
            pdfIncludeDashboard = false,
            pdfIncludeNarrative = false,
            pdfIncludeStats = false,
            pdfIncludeCharts = false,
            pdfIncludeForecast = false,
            pdfIncludeMl = false,
            pdfIncludeDataTable = true,
            pdfIncludeChangeLog = false
        )
        assertTrue(dataOnly.isDataOnlyPdf)

        val withDash = dataOnly.copy(pdfIncludeDashboard = true)
        assertTrue(!withDash.isDataOnlyPdf)
    }

    @Test
    fun multiMetricDashboardBuildsSeparateCardPerMetric() {
        val frame = DataFrame(
            columns = listOf("Date", "Region", "Price", "Units"),
            rows = listOf(
                listOf("2025-01-01", "North", "100", "2"),
                listOf("2025-02-01", "South", "200", "5"),
                listOf("2025-03-01", "North", "300", "3")
            ),
            columnTypes = mapOf(
                "Date" to ColumnType.DATE,
                "Region" to ColumnType.TEXT,
                "Price" to ColumnType.CURRENCY,
                "Units" to ColumnType.NUMBER
            )
        )
        val snap = DashboardTemplateEngine.buildSnapshot(
            frame = frame,
            analysis = null,
            stats = emptyList(),
            charts = emptyList(),
            selectedMetrics = setOf("Price", "Units")
        )
        assertEquals(2, snap.selectedMetricSections.size)
        val priceSec = snap.selectedMetricSections.first { it.column == "Price" }
        val unitsSec = snap.selectedMetricSections.first { it.column == "Units" }
        assertEquals(600.0, priceSec.total, 0.001)
        assertEquals(10.0, unitsSec.total, 0.001)
        assertNotNull(priceSec.barChart)
        assertNotNull(unitsSec.barChart)
    }
}
