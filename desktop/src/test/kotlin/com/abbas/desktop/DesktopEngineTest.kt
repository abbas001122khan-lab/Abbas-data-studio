package com.abbas.desktop

import com.example.model.DashboardTemplate
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.workers.AccuracyAudit
import com.example.workers.ValueParsers
import com.example.workers.WorkerPipeline
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

class DesktopEngineTest {

    @Test
    fun `csv ingest pipeline accuracy audit and multi-format export succeeds`() = runBlocking {
        val tempDir = Files.createTempDirectory("abbasi_desktop_test").toFile()
        try {
            val inputCsv = File(tempDir, "sales_sample.csv")
            inputCsv.writeText(
                """
                OrderID,Region,Product,Units,Revenue,DiscountPct
                1001,North,Laptop,2,2400.50,10%
                1002,South,Phone,5,1750.00,5%
                1002,South,Phone,5,1750.00,5%
                1003,North,Tablet,3,#DIV/0!,8%
                1004,West,Monitor,4,1200.00,12%
                """.trimIndent()
            )

            val loaded = DesktopFileEngine.loadFile(inputCsv)
            assertEquals(5, loaded.frame.rowCount)
            val typed = loaded.frame.copy(columnTypes = ValueParsers.inferColumnTypes(loaded.frame))

            val output = WorkerPipeline.execute(
                input = typed,
                selectedWorkers = WorkerName.entries.toSet(),
                options = WorkerOptions(languageCode = "en"),
                isCancelled = { false },
                onProgress = { _, _, _ -> }
            )
            val audited = output.copy(accuracyReport = AccuracyAudit.run(output))

            // Duplicate removed (5 -> 4), formula error #DIV/0! cleared (not turned into fake 0)
            assertEquals(4, audited.afterFrame.rowCount)
            assertTrue(audited.accuracyReport?.allPassed == true)
            assertFalse(audited.afterFrame.rows.flatten().any { it == "#DIV/0!" })

            val outDir = File(tempDir, "exports")
            val exported = DesktopFileEngine.exportAll(
                outputDir = outDir,
                projectTitle = "Q1 Sales Report",
                output = audited,
                options = DesktopExportOptions(
                    template = DashboardTemplate.POWER_BI,
                    formats = DesktopExportFormat.entries.toSet()
                )
            )
            assertEquals(5, exported.size)
            exported.forEach { file ->
                assertTrue("${file.name} should exist and be non-empty", file.exists() && file.length() > 100)
            }

            // Re-read generated XLSX with DesktopFileEngine to verify sheet parsing & Totals formula cache
            val xlsxFile = exported.first { it.extension == "xlsx" }
            val sheetNames = DesktopFileEngine.listExcelSheets(xlsxFile)
            assertTrue(sheetNames.contains("Cleaned Data"))
            assertTrue(sheetNames.contains("Pivot Summary"))

            val cleanedReload = DesktopFileEngine.loadFile(xlsxFile, "Cleaned Data")
            assertEquals(audited.afterFrame.columns, cleanedReload.frame.columns)
            ZipFile(xlsxFile).use { zip ->
                val cleanedEntry = zip.entries().toList().firstOrNull { it.name.endsWith("sheet2.xml") }
                assertNotNull(cleanedEntry)
                val xml = zip.getInputStream(cleanedEntry!!).bufferedReader().readText()
                assertTrue("Cleaned Data should embed numeric <v> tags", xml.contains("<v>"))
                assertTrue("Totals row should compute SUM/AVERAGE with cached <v>", xml.contains("<f>SUM(") && xml.contains("</f><v>"))
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `pivot skips identifier columns and sums category share cleanly`() {
        val frame = com.example.model.DataFrame(
            columns = listOf("OrderID", "Category", "Revenue"),
            rows = listOf(
                listOf("101", "Hardware", "500"),
                listOf("102", "Software", "300"),
                listOf("103", "Hardware", "200")
            )
        )
        val pivot = DesktopFileEngine.buildPivotSummaryFrame(frame)
        assertNotNull(pivot)
        assertEquals("Category", pivot!!.columns.first())
        assertEquals("Total Revenue", pivot.columns[2])
        assertEquals("Hardware", pivot.rows.first()[0])
        assertEquals("700", pivot.rows.first()[2])
        assertEquals("70%", pivot.rows.first()[4])
    }
}
