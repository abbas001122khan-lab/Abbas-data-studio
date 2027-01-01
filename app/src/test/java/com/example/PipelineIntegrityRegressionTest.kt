package com.example

import com.example.data.parsers.ExcelHeaderTheme
import com.example.data.parsers.StyledExcelSheet
import com.example.data.parsers.XlsxParser
import com.example.export.ExportManager
import com.example.model.ChartType
import com.example.model.DashboardTemplateEngine
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.PipelineOutput
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.workers.AccuracyAudit
import com.example.workers.AnalysisWorker
import com.example.workers.DashboardWorker
import com.example.workers.FormattingWorker
import com.example.workers.GraphWorker
import com.example.workers.StatisticsWorker
import com.example.workers.ValueParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class PipelineIntegrityRegressionTest {

    @Test
    fun formattingPreservesPercentagesAndSmallDecimals() {
        val df = DataFrame(
            columns = listOf("Item", "Margin %", "TaxRate", "OrderID"),
            rows = listOf(
                listOf("Pen", "12.5%", "0.0042", "00123"),
                listOf("Book", "0.4%", "0.15", "00124")
            )
        )
        val formatted = FormattingWorker.run(df, WorkerOptions()).output
        assertEquals("12.5%", formatted.rows[0][1])
        assertEquals("0.4%", formatted.rows[1][1])
        assertEquals("0.0042", formatted.rows[0][2])
        assertEquals("0.15", formatted.rows[1][2])
        assertEquals("00123", formatted.rows[0][3])
    }

    @Test
    fun xlsxSerializesSmallDecimalsCommaNumbersPlainYearAndCachedTotals() {
        val tempFile = File.createTempFile("integrity_test_", ".xlsx")
        try {
            val df = DataFrame(
                columns = listOf("Category", "Year", "Ratio", "Revenue", "Share %"),
                rows = listOf(
                    listOf("A", "2024", "0.0042", "1,234.56", "60.0%"),
                    listOf("B", "2025", "0.2500", "2,000.00", "40.0%")
                ),
                sheetName = "Data"
            )
            XlsxParser.writeExecutiveWorkbook(
                tempFile,
                listOf(
                    StyledExcelSheet(
                        name = "Data",
                        frame = df,
                        headerTheme = ExcelHeaderTheme.NAVY,
                        addTotalsRow = true
                    )
                )
            )
            ZipFile(tempFile).use { zip ->
                val sheetXml = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
                // Small decimals & comma-formatted numbers stored as numeric <v>, NOT inlineStr
                assertTrue("0.0042 must be numeric <v>", sheetXml.contains("<v>0.0042</v>"))
                assertTrue("1,234.56 must be numeric <v>1234.56</v>", sheetXml.contains("<v>1234.56</v>"))
                // Year uses plain style 26/27 (numFmtId="1"), not comma style 9/10
                assertTrue("Year 2024 should use plain integer style 26", sheetXml.contains("""r="B2" s="26"><v>2024</v>"""))
                // Totals row has cached <v> after <f> and sums Share % instead of averaging
                assertTrue("Totals SUM must include cached value", sheetXml.contains("""<f>SUM(D2:D3)</f><v>3234.56</v>"""))
                assertTrue("Share % totals must use SUM = 1", sheetXml.contains("""<f>SUM(E2:E3)</f><v>1</v>"""))
            }
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun pivotSummarySkipsIdsPrefersSummableAndSumsShareTo100WithOtherBucket() {
        val rows = (1..60).map { i ->
            listOf(
                "100$i",                      // OrderID
                "Cat_${((i - 1) % 30) + 1}",  // Category (30 distinct, repeated)
                "${10 + i}",                  // Unit Price (non-summable)
                "${100 * i}"                  // Revenue (summable)
            )
        }
        val df = DataFrame(
            columns = listOf("OrderID", "Category", "Unit Price", "Revenue"),
            rows = rows
        )
        val pivot = ExportManager.buildPivotSummaryFrame(df)
        assertNotNull(pivot)
        val p = pivot!!
        assertTrue("Pivot must aggregate Revenue, got ${p.columns}", p.columns.any { it.contains("Revenue") })
        assertTrue("Pivot must fold >25 categories into Other", p.rows.any { it[0] == "Other" })
        val totalShare = p.rows.sumOf { it.last().removeSuffix("%").toDouble() }
        assertEquals(100.0, totalShare, 0.2)
    }

    @Test
    fun chartsAndDashboardAvoidIdsAndMisleadingTotalOnUnitPrice() {
        val rows = (1..12).map { i ->
            listOf("500$i", "Region_${(i % 8) + 1}", "${20 + i}")
        }
        val df = DataFrame(
            columns = listOf("CustomerID", "Region", "Unit Price"),
            rows = rows
        )
        val analysis = AnalysisWorker.run(df, WorkerOptions()).analysis!!
        val stats = StatisticsWorker.run(df, WorkerOptions()).stats
        val charts = GraphWorker.run(df, WorkerOptions()).charts
        val dashboard = DashboardWorker.run(df, WorkerOptions(), analysis, stats, charts).dashboard!!
        val snapshot = DashboardTemplateEngine.buildSnapshot(df, analysis, stats, charts, 92)

        assertFalse("Charts must not plot CustomerID", charts.any { it.title.contains("CustomerID", ignoreCase = true) })
        assertTrue("Unit Price chart should be labeled Avg, not Sum", charts.any { it.title.contains("Avg Unit Price") })
        val pie = charts.firstOrNull { it.type == ChartType.PIE }
        if (pie != null) {
            assertTrue("Pie with 8 regions should fold tail into Other", pie.points.any { it.label == "Other" })
        }
        assertFalse("Dashboard KPI must not show 'Total' for Unit Price", dashboard.kpis.any { it.title.startsWith("Total") && it.subtitle.contains("Unit Price") })
        assertFalse("Template KPI #1 must not label Unit Price as Total", snapshot.kpis.first().title.startsWith("Total"))
    }

    @Test
    fun accuracyAuditReconcilesLeftoverDuplicateRowPhasing() {
        val before = DataFrame(
            columns = listOf("Name", "Val"),
            rows = listOf(listOf("A", "10"), listOf("A", "10"), listOf("B", "20"))
        )
        val after = DataFrame(
            columns = listOf("Name", "Val"),
            rows = listOf(listOf("A", "10"), listOf("B", "20"))
        )
        val output = PipelineOutput(
            beforeFrame = before,
            afterFrame = after,
            changes = listOf(
                DataChange(
                    worker = WorkerName.CHECK,
                    type = "ai_step_autofix",
                    description = "Removed 1 leftover duplicate row(s)",
                    descriptionEn = "Removed 1 leftover duplicate row(s)"
                )
            ),
            warnings = emptyList(),
            logs = emptyList()
        )
        val audit = AccuracyAudit.run(output)
        assertTrue("Expected leftover duplicate row wording to pass audit, failed=${audit.failedChecks}", audit.allPassed)
        assertEquals(1, audit.accountedRemovedRows)
    }

    @Test
    fun formatPlainNumberNeverProducesScientificNotation() {
        assertEquals("0.000042", ValueParsers.formatPlainNumber(0.000042, 6))
        assertEquals("12345678.5", ValueParsers.formatPlainNumber(12345678.5, 6))
    }
}
