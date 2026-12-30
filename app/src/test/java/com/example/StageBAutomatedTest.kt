package com.example

import com.example.core.StudioPersistence
import com.example.data.parsers.CsvParser
import com.example.feature.analysis.AnalysisEngine
import com.example.feature.dashboard.DashboardConfig
import com.example.feature.dashboard.DashboardEngine
import com.example.feature.dashboard.DashboardKpiSpec
import com.example.feature.dashboard.KpiAgg
import com.example.feature.templatefill.PlaceholderAgg
import com.example.feature.templatefill.PlaceholderMapping
import com.example.feature.templatefill.TemplateFillEngine
import com.example.model.DataFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class StageBAutomatedTest {

    private fun knownAnswerCleanedFrame(): DataFrame {
        val csv = """
            ID,Date,Region,Amount
            1,2026-01-05,North,100
            2,2026-01-10,South,200
            3,2026-02-01,North,300
            4,2026-02-15,South,400
            5,2026-03-01,North,1000
            6,2026-03-05,South,
        """.trimIndent()
        return CsvParser.parse(csv, "KnownAnswer")
    }

    @Test
    fun module4_knownAnswer_stats_groupBy_pivot_and_warnings() {
        val frame = knownAnswerCleanedFrame()
        val report = AnalysisEngine.runAnalysis(
            frame = frame,
            valueCol = "Amount",
            categoryCol = "Region",
            pivotCol = "Date",
            dateCol = "Date",
            forecastPeriods = 2
        )

        assertEquals(6, report.totalRows)
        assertEquals(5, report.validNumericRows)
        assertEquals(1, report.blankRows)
        assertEquals(0, report.excludedTextRows)
        assertEquals(false, report.isNonSummable)

        val byLabel = report.statsRows.associateBy { it.label }
        assertEquals("2,000", byLabel["Sum"]?.value)
        assertEquals("400", byLabel["Mean (Average)"]?.value)
        assertEquals("300", byLabel["Median"]?.value)
        assertTrue(byLabel["Sum"]?.formula?.contains("Σ") == true)
        assertTrue(byLabel["Sum"]?.rowsUsed?.contains("5 valid of 6") == true)
        assertTrue(byLabel["Sum"]?.rowsUsed?.contains("1 blank") == true)

        assertEquals(1400.0, report.groupByTotals["North"] ?: -1.0, 0.001)
        assertEquals(600.0, report.groupByTotals["South"] ?: -1.0, 0.001)

        val pivot = report.pivot
        assertNotNull(pivot)
        assertEquals(2000.0, pivot!!.grandTotal, 0.001)
        assertEquals(1400.0, pivot.rowTotals["North"] ?: -1.0, 0.001)
        assertEquals(600.0, pivot.rowTotals["South"] ?: -1.0, 0.001)
        assertEquals(5, pivot.rowsUsed)
        assertEquals(1, pivot.skippedCount)

        // Trend has 3 months (Jan 300, Feb 700, Mar 1000) -> indicative warning present
        val tf = report.trendForecast
        assertNotNull(tf)
        assertEquals(3, tf!!.periodPoints.size)
        assertEquals(300.0, tf.periodPoints[0].second, 0.001)
        assertEquals(700.0, tf.periodPoints[1].second, 0.001)
        assertEquals(1000.0, tf.periodPoints[2].second, 0.001)
        assertTrue(report.warnings.any { it.contains("blank", ignoreCase = true) })
        assertTrue(report.warnings.any { it.contains("3 completed periods", ignoreCase = true) })
    }

    @Test
    fun module4_nonSummable_correlation_and_incompleteTrailingPeriod() {
        // Non-summable guard
        val priceFrame = CsvParser.parse(
            "Item,Unit_Price,Age\nA,100,25\nB,200,30\nC,300,35",
            "Prices"
        )
        val priceReport = AnalysisEngine.runAnalysis(priceFrame, valueCol = "Unit_Price")
        assertTrue(priceReport.isNonSummable)
        assertNull(priceReport.statsRows.firstOrNull { it.label == "Sum" })

        val ageReport = AnalysisEngine.runAnalysis(priceFrame, valueCol = "Age")
        assertTrue(ageReport.isNonSummable)
        assertNull(ageReport.statsRows.firstOrNull { it.label == "Sum" })

        // Perfect positive and negative correlation
        val corrFrame = CsvParser.parse(
            "X,Y,Z\n1,10,100\n2,20,90\n3,30,80\n4,40,70",
            "Corr"
        )
        val pos = AnalysisEngine.computeCorrelation(corrFrame, "X", "Y")
        val neg = AnalysisEngine.computeCorrelation(corrFrame, "X", "Z")
        assertNotNull(pos)
        assertNotNull(neg)
        assertEquals(1.0, pos!!.r, 1e-6)
        assertEquals(-1.0, neg!!.r, 1e-6)

        // Too few periods (< 3) warns cleanly without inventing forecasts
        val shortFrame = CsvParser.parse(
            "Date,Sales\n2026-01-01,100\n2026-02-01,200",
            "Short"
        )
        val shortTf = AnalysisEngine.computeTrendAndForecast(shortFrame, "Date", "Sales", 2, false)
        assertTrue(shortTf.forecastPoints.isEmpty())
        assertTrue(shortTf.warning?.contains("at least 3") == true)

        // 7+ months with incomplete trailing month (1 row vs median 2 rows prior)
        val rows = listOf(
            "Date,Sales",
            "2026-01-05,100", "2026-01-15,100",
            "2026-02-05,150", "2026-02-15,150",
            "2026-03-05,200", "2026-03-15,200",
            "2026-04-05,250", "2026-04-15,250",
            "2026-05-05,300", "2026-05-15,300",
            "2026-06-05,350", "2026-06-15,350",
            "2026-07-02,50" // incomplete trailing month
        ).joinToString("\n")
        val tf7 = AnalysisEngine.computeTrendAndForecast(CsvParser.parse(rows, "Trend"), "Date", "Sales", 2, false)
        assertEquals("2026-07", tf7.excludedIncompletePeriod)
        assertEquals(6, tf7.periodPoints.size)
        assertEquals(2, tf7.forecastPoints.size)
        assertEquals(1.0, tf7.rSquared, 1e-6)
    }

    @Test
    fun module5_dashboard_filters_and_formulaXlsxExport() {
        val frame = knownAnswerCleanedFrame()
        val baseCfg = DashboardConfig(
            title = "Client Sales",
            selectedKpis = listOf(
                DashboardKpiSpec("Amount", KpiAgg.SUM),
                DashboardKpiSpec("Amount", KpiAgg.AVERAGE),
                DashboardKpiSpec("Amount", KpiAgg.MEDIAN),
                DashboardKpiSpec("Amount", KpiAgg.COUNT)
            ),
            categoryColumn = "Region",
            dateColumn = "Date",
            chartValueColumn = "Amount"
        )

        val fullModel = DashboardEngine.buildDashboard(frame, baseCfg)
        assertEquals(6, fullModel.filteredFrame.rowCount)
        assertEquals(2000.0, fullModel.kpis[0].value, 0.001)
        assertEquals(400.0, fullModel.kpis[1].value, 0.001)
        assertEquals(300.0, fullModel.kpis[2].value, 0.001)
        assertEquals(5.0, fullModel.kpis[3].value, 0.001)

        // Category filter: North only -> 1400
        val northModel = DashboardEngine.buildDashboard(frame, baseCfg.copy(filterCategoryValues = setOf("North")))
        assertEquals(3, northModel.filteredFrame.rowCount)
        assertEquals(1400.0, northModel.kpis[0].value, 0.001)

        // Month filter: 2026-02 only -> 700
        val febModel = DashboardEngine.buildDashboard(frame, baseCfg.copy(filterMonths = setOf("2026-02")))
        assertEquals(2, febModel.filteredFrame.rowCount)
        assertEquals(700.0, febModel.kpis[0].value, 0.001)

        // Export real .xlsx with live Excel formulas
        val tmpFile = Files.createTempFile("dash_test_", ".xlsx").toFile()
        try {
            DashboardEngine.exportDashboardXlsxWithFormulas(tmpFile, baseCfg, fullModel)
            val entries = readZipEntries(tmpFile)
            val sheet1 = String(entries["xl/worksheets/sheet1.xml"]!!, Charsets.UTF_8)
            val sheet2 = String(entries["xl/worksheets/sheet2.xml"]!!, Charsets.UTF_8)

            assertTrue("Missing SUM formula", sheet1.contains("<f>SUM(Data!D2:D7)</f>"))
            assertTrue("Missing AVERAGE formula", sheet1.contains("<f>AVERAGE(Data!D2:D7)</f>"))
            assertTrue("Missing MEDIAN formula", sheet1.contains("<f>MEDIAN(Data!D2:D7)</f>"))
            assertTrue("Missing COUNT formula", sheet1.contains("<f>COUNT(Data!D2:D7)</f>"))
            assertTrue("Missing SUMIF formula", sheet1.contains("SUMIF(Data!C2:C7,A"))
            assertTrue("Missing cached 2000.0", sheet1.contains("<v>2000.0</v>"))

            // Sheet 2 has numeric <v> cells for Amount and keeps ISO dates as inlineStr
            assertTrue(sheet2.contains("<v>100.0</v>"))
            assertTrue(sheet2.contains("<v>1000.0</v>"))
            assertTrue(sheet2.contains("2026-01-05"))
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun module6_templateFill_preservesXmlVerbatim_andNeverMutatesOriginal() {
        val tempDir = Files.createTempDirectory("tpl_test_").toFile()
        try {
            val tplFile = File(tempDir, "client_template.xlsx")
            val outFile = File(tempDir, "client_template_filled.xlsx")

            val stylesBytes = """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><marker id="keep-styles"/></styleSheet>""".toByteArray(Charsets.UTF_8)
            val chartBytes = """<chartSpace xmlns="http://schemas.openxmlformats.org/drawingml/2006/chart"><marker id="keep-chart"/></chartSpace>""".toByteArray(Charsets.UTF_8)
            val pivotBytes = """<pivotTableDefinition xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" name="PivotKeep"/>""".toByteArray(Charsets.UTF_8)
            val sheetXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="inlineStr"><is><t>{{total_sales}}</t></is></c>
                      <c r="B1" t="inlineStr"><is><t>{{region_name}}</t></is></c>
                      <c r="C1" t="inlineStr"><is><t>{{unmapped_tag}}</t></is></c>
                    </row>
                    <row r="2">
                      <c r="A2"><f>SUM(A1:A2)</f><v>0</v></c>
                    </row>
                  </sheetData>
                </worksheet>
            """.trimIndent()

            ZipOutputStream(FileOutputStream(tplFile)).use { zip ->
                fun put(name: String, bytes: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                put("xl/workbook.xml", """<workbook><sheets><sheet name="Summary"/></sheets></workbook>""".toByteArray(Charsets.UTF_8))
                put("xl/styles.xml", stylesBytes)
                put("xl/charts/chart1.xml", chartBytes)
                put("xl/pivotTables/pivotTable1.xml", pivotBytes)
                put("xl/worksheets/sheet1.xml", sheetXml.toByteArray(Charsets.UTF_8))
            }

            val origHash = StudioPersistence.sha256Short(tplFile)
            val data = knownAnswerCleanedFrame()

            val inspection = TemplateFillEngine.inspectTemplate(tplFile)
            assertNull(inspection.error)
            assertEquals(3, inspection.placeholders.size)
            assertEquals(1, inspection.formulaCount)
            assertEquals(1, inspection.chartCount)
            assertEquals(1, inspection.pivotCount)
            assertTrue(inspection.hasStyles)

            val mappings = listOf(
                PlaceholderMapping("{{total_sales}}", sourceColumn = "Amount", agg = PlaceholderAgg.SUM),
                PlaceholderMapping("{{region_name}}", sourceColumn = "Region", agg = PlaceholderAgg.FIRST)
            )
            val report = TemplateFillEngine.fillTemplateCopy(tplFile, outFile, data, mappings, inspection)

            // Original template untouched
            assertEquals(origHash, StudioPersistence.sha256Short(tplFile))

            // Replaced values match exact calculations
            assertEquals("2,000", report.replacedTokens["{{total_sales}}"])
            assertEquals("North", report.replacedTokens["{{region_name}}"])
            assertTrue("{{unmapped_tag}}" in report.unmappedTokens)
            assertEquals(2000.0, report.sourceTotals["Amount"] ?: -1.0, 0.001)
            assertEquals(2000.0, report.filledNumericValues["{{total_sales}}"] ?: -1.0, 0.001)
            assertTrue(report.limitations.any { it.contains("Refresh All", ignoreCase = true) })
            assertTrue(report.limitations.any { it.contains("unmapped_tag") })

            // Verify verbatim preservation of styles, chart, pivot, and formula XML
            val outEntries = readZipEntries(outFile)
            assertArrayEquals(stylesBytes, outEntries["xl/styles.xml"])
            assertArrayEquals(chartBytes, outEntries["xl/charts/chart1.xml"])
            assertArrayEquals(pivotBytes, outEntries["xl/pivotTables/pivotTable1.xml"])
            val filledSheet = String(outEntries["xl/worksheets/sheet1.xml"]!!, Charsets.UTF_8)
            assertTrue(filledSheet.contains("<f>SUM(A1:A2)</f>"))
            assertTrue(filledSheet.contains("<t>2,000</t>"))
            assertTrue(filledSheet.contains("<t>North</t>"))
            assertTrue(filledSheet.contains("<t>{{unmapped_tag}}</t>"))

            // Invalid extension & empty file produce plain errors with suggestedFix
            val badExt = File(tempDir, "notes.txt").apply { writeText("hello") }
            val badInsp = TemplateFillEngine.inspectTemplate(badExt)
            assertNotNull(badInsp.error)
            assertTrue(badInsp.error!!.suggestedFix.isNotBlank())

            val emptyFile = File(tempDir, "empty.xlsx").apply { createNewFile() }
            val emptyInsp = TemplateFillEngine.inspectTemplate(emptyFile)
            assertNotNull(emptyInsp.error)
            assertTrue(emptyInsp.error!!.suggestedFix.isNotBlank())
        } finally {
            tempDir.deleteRecursively()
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
