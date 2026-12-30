package com.example

import com.example.core.CleaningPlan
import com.example.core.ConfirmedResultItem
import com.example.core.StudioModule
import com.example.data.parsers.CsvParser
import com.example.data.parsers.XlsxParser
import com.example.feature.earn.ClientOrder
import com.example.feature.earn.EarnCalculator
import com.example.feature.earn.OrderStatus
import com.example.feature.earn.ServicePackage
import com.example.feature.filestudio.StudioExportFormat
import com.example.feature.results.ResultExportSelection
import com.example.feature.results.ResultsEngine
import com.example.model.DataFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ResultsEarnAutomatedTest {

    private fun sampleFrame(): DataFrame {
        val csv = """
            ID,Date,Region,Amount
            1,2026-01-05,North,100
            2,2026-01-10,South,200
            3,2026-02-01,North,300
            4,2026-02-15,South,400
            5,2026-03-01,North,1000
            6,2026-03-05,South,
        """.trimIndent()
        return CsvParser.parse(csv, "Sales")
    }

    @Test
    fun resultsEngine_respectsTickAndUntickSelection_inManifestAndZip() {
        val frame = sampleFrame()
        val vault = listOf(
            ConfirmedResultItem(
                module = StudioModule.CLEANING,
                title = "Cleaned Sales",
                summary = "6 rows kept, 1 blank kept",
                rowCount = 6,
                selected = true
            ),
            ConfirmedResultItem(
                module = StudioModule.ANALYSIS,
                title = "Internal Scratch Analysis",
                summary = "Should be excluded when unticked",
                rowCount = 6,
                selected = false
            )
        )

        // Only Excel + CSV ticked; PDF, DOCX, Power BI, Scripts unticked
        val selOnlyExcelCsv = ResultExportSelection(
            includeCleanedData = true,
            includeDashboardKpis = true,
            includeAnalysisStats = true,
            includePowerBiKit = false,
            includePythonRScripts = false,
            includePdfFile = false,
            includeExcelFile = true,
            includeDocxFile = false,
            includeCsvFile = true
        )

        val manifest = ResultsEngine.buildFileManifest(selOnlyExcelCsv, vault.filter { it.selected })
        assertTrue("01_data.csv" in manifest)
        assertTrue("02_dashboard_workbook.xlsx" in manifest)
        assertFalse("03_report.pdf" in manifest)
        assertFalse("04_report.docx" in manifest)
        assertFalse(manifest.any { it.contains("powerbi") })
        assertFalse(manifest.any { it.contains("scripts") })

        val zipFile = Files.createTempFile("results_sel_", ".zip").toFile()
        val dashFile = Files.createTempFile("results_dash_", ".xlsx").toFile()
        try {
            ResultsEngine.exportSelectedZip(
                outputFile = zipFile,
                projectName = "Client Q1",
                clientName = "Al-Noor",
                frame = frame,
                cleaningPlan = CleaningPlan(),
                auditLog = emptyList(),
                confirmedItems = vault,
                selection = selOnlyExcelCsv,
                dateStr = "2026-12-30"
            )
            val entries = readZipEntries(zipFile)
            assertTrue(entries.containsKey("01_data.csv"))
            assertTrue(entries.containsKey("02_dashboard_workbook.xlsx"))
            assertTrue(entries.containsKey("RESULTS_SUMMARY.md"))
            assertFalse(entries.containsKey("03_report.pdf"))
            assertFalse(entries.containsKey("04_report.docx"))
            assertFalse(entries.keys.any { it.startsWith("05_powerbi_kit/") })
            assertFalse(entries.keys.any { it.startsWith("06_scripts/") })

            val summary = String(entries["RESULTS_SUMMARY.md"]!!, Charsets.UTF_8)
            assertTrue(summary.contains("Cleaned Sales"))
            assertFalse(summary.contains("Internal Scratch Analysis"))
            assertTrue(summary.contains("2,000") || summary.contains("2000"))

            // Verify live Excel formulas inside workbook
            dashFile.writeBytes(entries["02_dashboard_workbook.xlsx"]!!)
            assertTrue("Dashboard" in XlsxParser.listSheets(dashFile))
            val innerXml = readZipEntries(dashFile).values
                .map { String(it, Charsets.UTF_8) }
                .first { it.contains("<f>SUM(Data!") }
            assertTrue(innerXml.contains("<f>SUM(Data!"))
        } finally {
            zipFile.delete()
            dashFile.delete()
        }
    }

    @Test
    fun resultsEngine_fullSelection_includesPdfDocxPowerBiAndScripts() {
        val frame = sampleFrame()
        val fullSel = ResultExportSelection(
            includeCleanedData = true,
            includeDashboardKpis = true,
            includeAnalysisStats = true,
            includeChartsSummary = true,
            includePowerBiKit = true,
            includePythonRScripts = true,
            includePdfFile = true,
            includeExcelFile = true,
            includeDocxFile = true,
            includeCsvFile = true
        )
        val zipFile = Files.createTempFile("results_full_", ".zip").toFile()
        val pdfFile = Files.createTempFile("results_single_", ".pdf").toFile()
        try {
            ResultsEngine.exportSelectedZip(
                outputFile = zipFile,
                projectName = "Full Pack",
                clientName = "Acme",
                frame = frame,
                cleaningPlan = CleaningPlan(),
                auditLog = emptyList(),
                confirmedItems = emptyList(),
                selection = fullSel,
                dateStr = "2026-12-30"
            )
            val entries = readZipEntries(zipFile)
            assertTrue(entries.containsKey("01_data.csv"))
            assertTrue(entries.containsKey("02_dashboard_workbook.xlsx"))
            assertTrue(entries.containsKey("03_report.pdf"))
            assertTrue(entries.containsKey("04_report.docx"))
            assertTrue(entries.containsKey("05_powerbi_kit/fact_data.csv"))
            assertTrue(entries.containsKey("06_scripts/analysis_repro.py"))
            assertTrue(entries.containsKey("06_scripts/analysis_repro.R"))

            // Single PDF export
            val single = ResultsEngine.exportSingleFormat(
                outputFile = pdfFile,
                projectName = "Single",
                clientName = "Acme",
                frame = frame,
                selection = fullSel,
                format = StudioExportFormat.PDF,
                dateStr = "2026-12-30"
            )
            assertEquals(6, single.rowCount)
            assertTrue(pdfFile.readBytes().take(8).toByteArray().toString(Charsets.US_ASCII).startsWith("%PDF-1.4"))
        } finally {
            zipFile.delete()
            pdfFile.delete()
        }
    }

    @Test
    fun earnCalculator_summarizesPaidPendingAndCurrenciesAccurately() {
        val orders = listOf(
            ClientOrder(clientName = "A", projectTitle = "Sales Clean", servicePackage = ServicePackage.CLEANING, amount = 3500.0, currency = "PKR", status = OrderStatus.PAID),
            ClientOrder(clientName = "B", projectTitle = "Dashboard", servicePackage = ServicePackage.DASHBOARD, amount = 6000.0, currency = "PKR", status = OrderStatus.IN_PROGRESS),
            ClientOrder(clientName = "C", projectTitle = "Power BI", servicePackage = ServicePackage.POWER_BI, amount = 5000.0, currency = "PKR", status = OrderStatus.PENDING),
            ClientOrder(clientName = "D", projectTitle = "Full Pack", servicePackage = ServicePackage.ALL_IN_ONE, amount = 120.0, currency = "USD", status = OrderStatus.PAID)
        )
        val summary = EarnCalculator.summarize(orders)
        assertEquals(4, summary.totalOrders)
        assertEquals(2, summary.paidCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(1, summary.pendingCount)
        assertEquals(14500.0, summary.totalsByCurrency["PKR"]!!, 0.001)
        assertEquals(3500.0, summary.paidByCurrency["PKR"]!!, 0.001)
        assertEquals(11000.0, summary.pendingByCurrency["PKR"]!!, 0.001)
        assertEquals(120.0, summary.paidByCurrency["USD"]!!, 0.001)

        // Status cycle
        assertEquals(OrderStatus.IN_PROGRESS, OrderStatus.PENDING.next())
        assertEquals(OrderStatus.PAID, OrderStatus.IN_PROGRESS.next())
        assertEquals(OrderStatus.PENDING, OrderStatus.PAID.next())
    }

    private fun readZipEntries(file: File): Map<String, ByteArray> {
        val map = linkedMapOf<String, ByteArray>()
        ZipInputStream(file.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val baos = ByteArrayOutputStream()
                    zis.copyTo(baos)
                    map[entry.name] = baos.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }
}
