package com.example

import com.example.data.parsers.CsvParser
import com.example.data.parsers.XlsxParser
import com.example.feature.filestudio.FileStudioEngine
import com.example.feature.filestudio.FileStudioOptions
import com.example.feature.filestudio.FileStudioTemplate
import com.example.feature.filestudio.StudioExportFormat
import com.example.feature.ocr.ImagePdfToExcelEngine
import com.example.feature.powerbi.PowerBiKitEngine
import com.example.feature.powerbi.PowerBiThemePreset
import com.example.model.DataFrame
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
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
class StageCAutomatedTest {

    private fun knownAnswerFrame(): DataFrame {
        val csv = """
            ID,Date,Region,Amount,Unit_Price
            1,2026-01-05,North,100,10
            2,2026-01-10,South,200,20
            3,2026-02-01,North,300,30
            4,2026-02-15,South,400,40
            5,2026-03-01,North,1000,50
            6,2026-03-05,South,,60
        """.trimIndent()
        return CsvParser.parse(csv, "KnownAnswer")
    }

    @Test
    fun module7_powerBiKit_discoversTables_generatesDax_themeJson_andZip() {
        val frame = knownAnswerFrame()
        val candidates = PowerBiKitEngine.discoverCandidateTables(frame)
        val fileNames = candidates.map { it.fixedFileName }.toSet()
        assertTrue("fact_data.csv" in fileNames)
        assertTrue("dim_calendar.csv" in fileNames)
        assertTrue("dim_region.csv" in fileNames)

        val selected = candidates.map { it.id }.toSet()
        val bundle = PowerBiKitEngine.buildKitBundle(
            projectName = "Client Sales",
            source = frame,
            selectedTableIds = selected,
            themePreset = PowerBiThemePreset.CORPORATE_NAVY
        )

        // DAX checks: Amount gets SUM + YTD + MoM; Unit_Price SKIPS SUM
        assertTrue(bundle.daxMeasures.contains("[Total Rows] = COUNTROWS('fact_data')"))
        assertTrue(bundle.daxMeasures.contains("[Total Amount] = SUM('fact_data'[Amount])"))
        assertTrue(bundle.daxMeasures.contains("[YTD Amount]"))
        assertTrue(bundle.daxMeasures.contains("[MoM Growth % Amount]"))
        assertFalse(bundle.daxMeasures.contains("[Total Unit_Price] = SUM"))
        assertTrue(bundle.daxMeasures.contains("Skipped SUM for 'Unit_Price'"))

        // Valid Power BI theme JSON (parsed cleanly with Moshi on pure JVM)
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val themeObj = moshi.adapter<Map<String, Any?>>(mapType).fromJson(bundle.themeJson)!!
        assertTrue((themeObj["name"] as String).contains("Client Sales"))
        assertTrue((themeObj["dataColors"] as List<*>).size >= 4)

        // Build guide explicitly clarifies no .pbix editing
        assertTrue(bundle.buildGuideMd.contains(".pbix"))

        // Export ZIP and verify all entries + UTF-8 BOM on fact_data.csv
        val tmpZip = Files.createTempFile("pbi_kit_", ".zip").toFile()
        try {
            PowerBiKitEngine.exportKitZip(tmpZip, bundle)
            val entries = readZipEntries(tmpZip)
            assertTrue(entries.containsKey("fact_data.csv"))
            assertTrue(entries.containsKey("dim_calendar.csv"))
            assertTrue(entries.containsKey("dim_region.csv"))
            assertTrue(entries.containsKey("measures_dax.dax"))
            assertTrue(entries.containsKey("powerbi_theme.json"))
            assertTrue(entries.containsKey("powerbi_build_guide.md"))

            val factCsv = String(entries["fact_data.csv"]!!, Charsets.UTF_8)
            assertTrue(factCsv.contains("North"))
            assertTrue(factCsv.contains("1000"))
        } finally {
            tmpZip.delete()
        }
    }

    @Test
    fun module8_fileStudio_selectiveExports_pdf_xlsx_docx_csv_andUrdu() {
        val frame = knownAnswerFrame()
        val tempDir = Files.createTempDirectory("fs_test_").toFile()
        try {
            // 1. Data-only PDF (no dashboard / KPIs / stats / charts)
            val dataOnlyOpts = FileStudioOptions(
                reportTitle = "Data Only Export",
                includeDataTable = true,
                includeDashboardKpis = false,
                includeStatsSummary = false,
                includeChartsSummary = false,
                format = StudioExportFormat.PDF
            )
            val pdfPreview = FileStudioEngine.buildPreview(frame, dataOnlyOpts)
            assertEquals(1, pdfPreview.includedSections.size)
            assertTrue(pdfPreview.kpiLines.isEmpty())
            assertTrue(pdfPreview.statsLines.isEmpty())

            val pdfFile = File(tempDir, "data_only.pdf")
            val pdfRes = FileStudioEngine.export(pdfFile, frame, dataOnlyOpts, "2026-12-30")
            assertEquals(6, pdfRes.rowCountWritten)
            assertTrue(pdfRes.summaryNote.contains("Data-only"))
            val pdfHeader = pdfFile.readBytes().take(8).toByteArray().toString(Charsets.US_ASCII)
            assertTrue(pdfHeader.startsWith("%PDF-1.4"))

            // 2. Full XLSX with all sections checked
            val xlsxOpts = FileStudioOptions(
                reportTitle = "Executive Pack",
                includeDataTable = true,
                includeDashboardKpis = true,
                includeStatsSummary = true,
                includeChartsSummary = true,
                template = FileStudioTemplate.EMERALD_FINANCE,
                format = StudioExportFormat.XLSX
            )
            val xlsxPreview = FileStudioEngine.buildPreview(frame, xlsxOpts)
            assertTrue(xlsxPreview.kpiLines.any { it.first == "Total Amount" && it.second == "2,000" })
            assertTrue(xlsxPreview.kpiLines.any { it.first == "Average Amount" && it.second == "400" })
            assertTrue(xlsxPreview.categorySummaryLines.any { it.first == "North" && it.second == "1,400" })
            assertTrue(xlsxPreview.categorySummaryLines.any { it.first == "South" && it.second == "600" })

            val xlsxFile = File(tempDir, "full.xlsx")
            FileStudioEngine.export(xlsxFile, frame, xlsxOpts, "2026-12-30")
            val sheets = XlsxParser.listSheets(xlsxFile)
            assertTrue("Data" in sheets)
            assertTrue("KPI Summary" in sheets)
            assertTrue("Statistics" in sheets)
            assertTrue("Category Summary" in sheets)

            // 3. DOCX with Urdu text preserved in UTF-8 XML
            val urduFrame = DataFrame(
                listOf("شہر", "رقم"),
                listOf(listOf("لاہور", "1500"), listOf("کراچی", "2500")),
                "UrduData"
            )
            val docxFile = File(tempDir, "urdu_report.docx")
            val docxOpts = FileStudioOptions(
                reportTitle = "سیلز رپورٹ",
                includeDataTable = true,
                includeDashboardKpis = true,
                format = StudioExportFormat.DOCX
            )
            FileStudioEngine.export(docxFile, urduFrame, docxOpts, "2026-12-30")
            val docxEntries = readZipEntries(docxFile)
            val docXml = String(docxEntries["word/document.xml"]!!, Charsets.UTF_8)
            assertTrue(docXml.contains("لاہور"))
            assertTrue(docXml.contains("کراچی"))
            assertTrue(docXml.contains("2500"))

            // 4. CSV preserves all 6 rows and blanks
            val csvFile = File(tempDir, "all_rows.csv")
            val csvRes = FileStudioEngine.export(csvFile, frame, dataOnlyOpts.copy(format = StudioExportFormat.CSV))
            assertEquals(6, csvRes.rowCountWritten)
            val reParsed = CsvParser.parseFile(csvFile, "Check")
            assertEquals(6, reParsed.rowCount)
            assertEquals("", reParsed.rows[5][3]) // blank kept empty
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun module9_ocr_consentGate_validation_jsonParsing_andXlsxExport() = runTest {
        // 1. Reject without explicit user consent
        var consentError: String? = null
        try {
            ImagePdfToExcelEngine.extractTableWithGemini(
                fileBytes = byteArrayOf(1, 2, 3),
                mimeType = "image/jpeg",
                userConsentGranted = false
            )
        } catch (e: IllegalArgumentException) {
            consentError = e.message
        }
        assertTrue(consentError?.contains("Permission required") == true)

        // 2. Reject empty bytes
        var emptyError: String? = null
        try {
            ImagePdfToExcelEngine.extractTableWithGemini(
                fileBytes = byteArrayOf(),
                mimeType = "image/jpeg",
                userConsentGranted = true
            )
        } catch (e: IllegalArgumentException) {
            emptyError = e.message
        }
        assertTrue(emptyError?.contains("empty") == true)

        // 3. Parse structured JSON (raw, no markdown stripping) + auto-flag [?] & explicit flagged
        val sampleJson = """
            {
              "columns": ["Date", "Region", "Amount"],
              "rows": [
                ["2026-01-05", "North", "100"],
                ["2026-01-10", "لاہور", "2[?]0"],
                ["2026-02-01", "South"]
              ],
              "flagged": [
                {"row": 0, "col": 2, "reason": "Faded ink"}
              ],
              "notes": "Mixed Urdu and English invoice table."
            }
        """.trimIndent()
        val parsed = ImagePdfToExcelEngine.parseExtractionJson(sampleJson, "gemini-4-hydrogen")
        assertEquals(3, parsed.columns.size)
        assertEquals(3, parsed.rows.size)
        assertEquals("لاہور", parsed.rows[1][1])
        assertEquals("", parsed.rows[2][2]) // ragged row padded cleanly
        assertEquals(3, parsed.flaggedCells.size) // faded ink + [?] + ragged row
        assertEquals("gemini-4-hydrogen", parsed.modelUsed)

        // 4. Export extracted table to .xlsx
        val tmpXlsx = Files.createTempFile("ocr_test_", ".xlsx").toFile()
        try {
            ImagePdfToExcelEngine.exportExtractedToXlsx(tmpXlsx, parsed, "Scanned")
            val reRead = XlsxParser.parseSheet(tmpXlsx, "Scanned")
            assertEquals(listOf("Date", "Region", "Amount"), reRead.columns)
            assertEquals("لاہور", reRead.rows[1][1])
            assertEquals("100", reRead.rows[0][2])
        } finally {
            tmpXlsx.delete()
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
