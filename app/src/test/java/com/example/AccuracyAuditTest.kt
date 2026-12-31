package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.parsers.CsvParser
import com.example.model.AnalysisSummary
import com.example.model.ColumnStats
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.ExportConfig
import com.example.model.ExportedFileInfo
import com.example.model.OutputFormat
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.model.WorkerName
import com.example.workers.AccuracyAudit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccuracyAuditTest {

    @Test
    fun smallCleanDatasetPassesDualMethodAndSummaryVerification() {
        val frame = DataFrame(
            columns = listOf("Region", "Revenue", "Units"),
            rows = listOf(
                listOf("North", "1200.50", "10"),
                listOf("South", "800.25", "5"),
                listOf("East", "499.25", "15")
            ),
            sheetName = "Sales"
        )
        val output = PipelineOutput(
            beforeFrame = frame,
            afterFrame = frame,
            changes = emptyList(),
            warnings = emptyList(),
            logs = emptyList(),
            stats = listOf(
                ColumnStats("Revenue", 3, 2500.0, 833.33, 800.25, 499.25, 1200.50, 287.21),
                ColumnStats("Units", 3, 30.0, 10.0, 10.0, 5.0, 15.0, 4.08)
            ),
            analysis = AnalysisSummary(
                domain = "Sales",
                totals = mapOf("Revenue" to 2500.0, "Units" to 30.0),
                topItemsByCategory = emptyMap(),
                bestPerformer = "North",
                worstPerformer = "East",
                trendDirection = "Stable",
                primaryNumericColumn = "Revenue",
                primaryCategoryColumn = "Region",
                primaryDateColumn = null,
                insights = emptyList()
            )
        )
        val project = StudioProject(
            clientName = "Acme",
            qualityScore = 98,
            aiNarrative = "Across 3 rows, total Revenue reached 2,500 with 30 total Units (mean 833.33, quality 98%)."
        )

        val report = AccuracyAudit.run(output = output, project = project)
        assertTrue("Expected all checks to pass, failed: ${report.failedChecks}", report.allPassed)
        assertTrue(report.isFinalVerified)
        assertEquals(2, report.columnChecks.size)
        assertTrue(report.columnChecks.all { it.passed })
        assertTrue(report.unmatchedSummaryNumbers.isEmpty())
    }

    @Test
    fun removedRowsPassWhenLoggedAndFailWhenUnaccounted() {
        val before = DataFrame(
            columns = listOf("Item", "Amount"),
            rows = listOf(
                listOf("A", "100"),
                listOf("A", "100"),
                listOf("B", "200"),
                listOf("C", "300")
            )
        )
        val after = before.copy(rows = listOf(listOf("A", "100"), listOf("B", "200"), listOf("C", "300")))
        val loggedChange = DataChange(
            worker = WorkerName.CLEANING,
            type = "remove_duplicates",
            description = "1 duplicate removed",
            descriptionEn = "1 duplicate row removed"
        )

        val passReport = AccuracyAudit.run(
            output = PipelineOutput(before, after, listOf(loggedChange), emptyList(), emptyList())
        )
        assertTrue(passReport.allPassed)
        assertEquals(1, passReport.removedRows)
        assertEquals(1, passReport.accountedRemovedRows)

        val failReport = AccuracyAudit.run(
            output = PipelineOutput(before, after, emptyList(), emptyList(), emptyList())
        )
        assertFalse(failReport.allPassed)
        assertFalse(failReport.isFinalVerified)
        assertTrue(failReport.failedChecks.any { it.id == "row_reconciliation" })
    }

    @Test
    fun hallucinatedSummaryNumberBlocksFinalStatus() {
        val frame = DataFrame(
            columns = listOf("Category", "Sales"),
            rows = listOf(listOf("Books", "500"), listOf("Games", "700"))
        )
        val output = PipelineOutput(
            beforeFrame = frame,
            afterFrame = frame,
            changes = emptyList(),
            warnings = emptyList(),
            logs = emptyList(),
            stats = listOf(ColumnStats("Sales", 2, 1200.0, 600.0, 600.0, 500.0, 700.0, 100.0))
        )
        val project = StudioProject(
            clientName = "Shop",
            aiNarrative = "Total Sales jumped to 9,999 with a 47% surge."
        )

        val report = AccuracyAudit.run(output = output, project = project)
        assertFalse(report.allPassed)
        assertFalse(report.isFinalVerified)
        assertTrue(report.unmatchedSummaryNumbers.isNotEmpty())
        assertTrue(report.failedChecks.any { it.id == "summary_numbers" })
    }

    @Test
    fun tamperedColumnStatsTotalFailsDualMethodCheck() {
        val frame = DataFrame(
            columns = listOf("Amount"),
            rows = listOf(listOf("100.10"), listOf("200.20"), listOf("300.30"))
        )
        val output = PipelineOutput(
            beforeFrame = frame,
            afterFrame = frame,
            changes = emptyList(),
            warnings = emptyList(),
            logs = emptyList(),
            stats = listOf(ColumnStats("Amount", 3, 999.99, 333.33, 200.20, 100.10, 300.30, 81.65))
        )

        val report = AccuracyAudit.run(output = output)
        assertFalse(report.allPassed)
        assertTrue(report.failedChecks.any { it.id == "dual_method_totals" })
        assertFalse(report.columnChecks.first().passed)
    }

    @Test
    fun largeTenThousandRowDatasetReconcilesAcrossCsvExport() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rows = (1..10_000).map { i ->
            listOf("ORD-$i", if (i % 2 == 0) "North" else "South", "12.34")
        }
        val frame = DataFrame(listOf("OrderId", "Region", "Price"), rows, "Orders")
        val expectedSum = 10_000 * 12.34
        val output = PipelineOutput(
            beforeFrame = frame,
            afterFrame = frame,
            changes = emptyList(),
            warnings = emptyList(),
            logs = emptyList(),
            stats = listOf(ColumnStats("Price", 10_000, expectedSum, 12.34, 12.34, 12.34, 12.34, 0.0))
        )
        val project = StudioProject(
            clientName = "BigCo",
            aiNarrative = "Processed 10,000 rows with total Price of 123,400."
        )

        val goodCsv = File(context.cacheDir, "audit_good_10k.csv")
        CsvParser.writeToFile(goodCsv, frame)
        val passReport = AccuracyAudit.run(
            output = output,
            project = project,
            exportedFiles = listOf(ExportedFileInfo(OutputFormat.CSV, goodCsv.absolutePath, goodCsv.name, goodCsv.length())),
            exportConfig = ExportConfig(formats = setOf(OutputFormat.CSV))
        )
        assertTrue("Expected 10k audit pass, failed: ${passReport.failedChecks}", passReport.allPassed)

        // Tamper CSV by removing the last row — audit MUST fail and block Final status
        val badCsv = File(context.cacheDir, "audit_bad_9999.csv")
        CsvParser.writeToFile(badCsv, frame.copy(rows = rows.dropLast(1)))
        val failReport = AccuracyAudit.run(
            output = output,
            project = project,
            exportedFiles = listOf(ExportedFileInfo(OutputFormat.CSV, badCsv.absolutePath, badCsv.name, badCsv.length())),
            exportConfig = ExportConfig(formats = setOf(OutputFormat.CSV))
        )
        assertFalse(failReport.allPassed)
        assertFalse(failReport.isFinalVerified)
        assertTrue(failReport.failedChecks.any { it.id.startsWith("csv_row_match_") })
    }

    @Test
    fun diverseFormattedTypesCalculateExactTotals() {
        val frame = DataFrame(
            columns = listOf("Date", "Note", "Amount"),
            rows = listOf(
                listOf("2025-01-01", "Invoice", "$1,250.50"),
                listOf("2025-01-02", "Refund", "-$200.00"),
                listOf("2025-01-03", "Fee", "(50.50)"),
                listOf("2025-01-04", "Pending", ""),
                listOf("2025-01-05", "Bonus", "500")
            )
        )
        // Expected: 1250.50 - 200.00 - 50.50 + 500.00 = 1500.00
        val colChecks = AccuracyAudit.verifyColumnTotals(
            frame = frame,
            stats = listOf(ColumnStats("Amount", 4, 1500.0, 375.0, 224.75, -200.0, 1250.50, 560.0))
        )
        assertEquals(1, colChecks.size)
        assertEquals("Amount", colChecks.first().column)
        assertTrue(colChecks.first().passed)
        assertEquals(1500.0, colChecks.first().methodABigDecimal.toDouble(), 0.001)
    }
}
