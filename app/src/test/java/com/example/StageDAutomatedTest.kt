package com.example

import com.example.core.CleaningPlan
import com.example.core.DuplicateHandling
import com.example.core.SpaceCaseHandling
import com.example.data.parsers.CsvParser
import com.example.data.parsers.XlsxParser
import com.example.feature.allinone.AllInOneEngine
import com.example.feature.allinone.AllInOneOptions
import com.example.feature.scripts.ScriptsEngine
import com.example.model.DataFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class StageDAutomatedTest {

    private fun rawKnownAnswerFrame(): DataFrame {
        val csv = """
            ID,Date,Region,Amount,Unit_Price
            1,2026-01-05,North,100,10
            2,2026-01-10,South,200,20
            3,2026-02-01,North,300,30
            3,2026-02-01,North,300,30
            4,2026-02-15,"south ",400,40
            5,2026-03-01,North,1000,50
            6,2026-03-05,South,,60
        """.trimIndent()
        return CsvParser.parse(csv, "KnownAnswerRaw")
    }

    @Test
    fun module10_scriptsEngine_generatesPythonAndR_guardsNonSummable_andExportsZip() {
        val raw = rawKnownAnswerFrame()
        val plan = CleaningPlan(
            duplicateHandling = DuplicateHandling.REMOVE_EXACT,
            spaceCaseHandling = SpaceCaseHandling.TRIM_TITLE
        )

        val bundle = ScriptsEngine.generateBundle(
            projectName = "Client Sales",
            sourceFileName = "sales_raw.csv",
            frame = raw,
            cleaningPlan = plan,
            selectedValueCol = "Amount",
            selectedCategoryCol = "Region",
            selectedDateCol = "Date"
        )

        // Python script assertions
        val py = bundle.pythonScript
        assertTrue(py.contains("import pandas as pd"))
        assertTrue(py.contains("import numpy as np"))
        assertTrue(py.contains("drop_duplicates()"))
        assertTrue(py.contains("NaN"))
        assertTrue(py.contains("valid.sum()"))
        assertTrue(py.contains("valid.mean()"))
        assertTrue(py.contains("valid.median()"))
        assertTrue(py.contains("groupby(\"Region\""))
        assertTrue(py.contains("utf-8-sig"))

        // Non-summable column guard in both Python and R
        val unitPriceBundle = ScriptsEngine.generateBundle(
            projectName = "Client Sales",
            sourceFileName = "sales_raw.csv",
            frame = raw,
            cleaningPlan = plan,
            selectedValueCol = "Unit_Price",
            selectedCategoryCol = "Region",
            selectedDateCol = "Date"
        )
        assertTrue(unitPriceBundle.pythonScript.contains("Skipped Sum because 'Unit_Price' appears non-summable"))
        assertFalse(unitPriceBundle.pythonScript.contains("valid.sum()"))
        assertTrue(unitPriceBundle.rScript.contains("Skipped Sum because 'Unit_Price' appears non-summable"))
        assertFalse(unitPriceBundle.rScript.contains("sum(valid_vals)"))

        // R script assertions
        val r = bundle.rScript
        assertTrue(r.contains("read.csv("))
        assertTrue(r.contains("unique(df)"))
        assertTrue(r.contains("NA"))
        assertTrue(r.contains("aggregate("))
        assertTrue(r.contains("lm(val ~ t_idx"))

        // Export ZIP and verify all expected entries
        val tmpZip = Files.createTempFile("scripts_bundle_", ".zip").toFile()
        try {
            ScriptsEngine.exportScriptsZip(tmpZip, bundle, raw)
            val entries = readZipEntries(tmpZip)
            assertTrue(entries.containsKey("analysis_repro.py"))
            assertTrue(entries.containsKey("analysis_repro.R"))
            assertTrue(entries.containsKey("RUN_INSTRUCTIONS.md"))
            assertTrue(entries.containsKey("cleaned_data.csv"))
            val csvText = String(entries["cleaned_data.csv"]!!, Charsets.UTF_8)
            assertTrue(csvText.contains("North"))
            assertTrue(csvText.contains("1000"))
        } finally {
            tmpZip.delete()
        }
    }

    @Test
    fun module11_allInOne_reconcilesKnownAnswer_andExportsCompleteDeliveryZip() {
        val raw = rawKnownAnswerFrame()
        val opts = AllInOneOptions(
            cleaningPlan = CleaningPlan(
                duplicateHandling = DuplicateHandling.REMOVE_EXACT,
                spaceCaseHandling = SpaceCaseHandling.TRIM_TITLE
            ),
            includePowerBiKit = true,
            includeScripts = true,
            includeDocx = true,
            includePdf = true,
            includeDashboardXlsx = true,
            logoLabel = "ADS"
        )

        val result = AllInOneEngine.runPipeline(
            projectName = "Client Delivery",
            clientName = "Acme Corp",
            sourceFrame = raw,
            options = opts
        )

        // Exact Known-Answer reconciliation: 7 raw -> 6 cleaned, 1 blank kept
        assertEquals(7, result.beforeFrame.rowCount)
        assertEquals(6, result.cleanedFrame.rowCount)
        assertEquals(3, result.reconciliations.size)
        assertEquals(7, result.reconciliations[0].rowCount)
        assertEquals(6, result.reconciliations[1].rowCount)
        assertEquals(6, result.reconciliations[2].rowCount)
        assertEquals(1, result.reconciliations[1].blankCount)

        // Exact deterministic math
        val report = result.analysisReport
        assertNotNull(report)
        assertEquals(5, report!!.validNumericRows)
        assertEquals(1, report.blankRows)
        val statMap = report.statsRows.associate { it.label to it.value }
        assertEquals("2,000", statMap["Sum"])
        assertEquals("400", statMap["Mean (Average)"])
        assertEquals("300", statMap["Median"])

        assertEquals(1400.0, report.groupByTotals["North"]!!, 0.001)
        assertEquals(600.0, report.groupByTotals["South"]!!, 0.001)

        val monthlyMap = report.trendForecast!!.periodPoints.toMap()
        assertEquals(300.0, monthlyMap["2026-01"]!!, 0.001)
        assertEquals(700.0, monthlyMap["2026-02"]!!, 0.001)
        assertEquals(1000.0, monthlyMap["2026-03"]!!, 0.001)

        // Export complete delivery ZIP and inspect every artifact
        val tmpZip = Files.createTempFile("aio_delivery_", ".zip").toFile()
        val tmpDashXlsx = Files.createTempFile("aio_dash_check_", ".xlsx").toFile()
        try {
            val included = AllInOneEngine.exportDeliveryZip(tmpZip, result, opts, "2026-12-30")
            val entries = readZipEntries(tmpZip)

            val requiredEntries = listOf(
                "01_cleaned_data.csv",
                "02_dashboard_with_formulas.xlsx",
                "03_executive_report.pdf",
                "04_executive_report.docx",
                "05_powerbi_kit/fact_data.csv",
                "05_powerbi_kit/measures_dax.dax",
                "05_powerbi_kit/powerbi_theme.json",
                "05_powerbi_kit/powerbi_build_guide.md",
                "06_scripts/analysis_repro.py",
                "06_scripts/analysis_repro.R",
                "06_scripts/RUN_INSTRUCTIONS.md",
                "README_DELIVERY.md"
            )
            requiredEntries.forEach { req ->
                assertTrue("Missing ZIP entry: $req (got: ${entries.keys})", entries.containsKey(req))
            }
            assertTrue(included.contains("01_cleaned_data.csv"))

            // Verify README_DELIVERY reconciles 7 -> 6 rows and 2,000 total
            val readme = String(entries["README_DELIVERY.md"]!!, Charsets.UTF_8)
            assertTrue(readme.contains("7 rows"))
            assertTrue(readme.contains("6 rows"))
            assertTrue(readme.contains("2,000") || readme.contains("2000"))

            // Verify PDF signature
            val pdfHeader = entries["03_executive_report.pdf"]!!.take(8).toByteArray().toString(Charsets.US_ASCII)
            assertTrue(pdfHeader.startsWith("%PDF-1.4"))

            // Verify dashboard XLSX has live Excel formulas and parses cleanly
            tmpDashXlsx.writeBytes(entries["02_dashboard_with_formulas.xlsx"]!!)
            val dashSheets = XlsxParser.listSheets(tmpDashXlsx)
            assertTrue("Data" in dashSheets)
            assertTrue("Dashboard" in dashSheets)
            val dashEntries = readZipEntries(tmpDashXlsx)
            val dashSheetXml = dashEntries.entries
                .first { it.key.startsWith("xl/worksheets/sheet") && String(it.value, Charsets.UTF_8).contains("SUM(Data!") }
                .let { String(it.value, Charsets.UTF_8) }
            assertTrue(dashSheetXml.contains("<f>SUM(Data!"))
        } finally {
            tmpZip.delete()
            tmpDashXlsx.delete()
        }
    }

    @Test
    fun stageD_deliveryZip_handlesEmptyDatasetGracefully() {
        val result = AllInOneEngine.runPipeline(
            projectName = "Empty Check",
            clientName = "",
            sourceFrame = DataFrame.EMPTY,
            options = AllInOneOptions(
                includePowerBiKit = true,
                includeScripts = true,
                includeDocx = false,
                includePdf = false,
                includeDashboardXlsx = false
            )
        )
        assertEquals(0, result.cleanedFrame.rowCount)
        assertEquals(3, result.reconciliations.size)

        val tmpZip = Files.createTempFile("aio_empty_", ".zip").toFile()
        try {
            AllInOneEngine.exportDeliveryZip(tmpZip, result, AllInOneOptions(
                includePowerBiKit = true,
                includeScripts = true,
                includeDocx = false,
                includePdf = false,
                includeDashboardXlsx = false
            ))
            val entries = readZipEntries(tmpZip)
            assertTrue(entries.containsKey("README_DELIVERY.md"))
            assertTrue(entries.containsKey("06_scripts/analysis_repro.py"))
            assertTrue(entries.containsKey("06_scripts/analysis_repro.R"))
        } finally {
            tmpZip.delete()
        }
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
