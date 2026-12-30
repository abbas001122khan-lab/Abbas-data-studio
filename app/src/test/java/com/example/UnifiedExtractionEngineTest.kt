package com.example

import com.example.data.parsers.CsvParser
import com.example.model.DataFrame
import com.example.workers.BoosterType
import com.example.workers.CellSemanticType
import com.example.workers.ExtractedDocumentResult
import com.example.workers.ExtractedKeyFields
import com.example.workers.ExtractedTableData
import com.example.workers.MlEngine
import com.example.workers.UnifiedExtractionEngine
import com.example.workers.UnifiedFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UnifiedExtractionEngineTest {

    @Test
    fun detectFileType_classifiesAllFormats() {
        assertEquals(UnifiedFileType.SPREADSHEET, UnifiedExtractionEngine.detectFileType("sales.xlsx"))
        assertEquals(UnifiedFileType.SPREADSHEET, UnifiedExtractionEngine.detectFileType("data.csv"))
        assertEquals(UnifiedFileType.DOCUMENT, UnifiedExtractionEngine.detectFileType("invoice.pdf"))
        assertEquals(UnifiedFileType.TEXT, UnifiedExtractionEngine.detectFileType("notes.txt"))
    }

    @Test
    fun detectTables_skipsBannerAndFindsRealHeader() {
        val raw = listOf(
            listOf("Q4 Executive Sales Summary"),
            listOf(""),
            listOf("City", "Units", "Revenue"),
            listOf("Lahore", "10", "500"),
            listOf("Karachi", "20", "1000"),
            listOf(""),
            listOf("Region", "Margin"),
            listOf("North", "0.35"),
            listOf("South", "0.42")
        )
        val tables = UnifiedExtractionEngine.detectTables(raw)
        assertEquals(2, tables.size)
        assertEquals(2, tables[0].headerRow)
        assertEquals(listOf("City", "Units", "Revenue"), tables[0].sampleHeaders)
        assertEquals(2, tables[0].rowCount)
    }

    @Test
    fun cleanSpreadsheetStructure_removesSubtotalsAndFillsMergedCategories() {
        val frame = DataFrame(
            columns = listOf("Region", "Product", "Sales"),
            rows = listOf(
                listOf("North", "A", "100"),
                listOf("", "B", "150"),
                listOf("Subtotal", "", "250"),
                listOf("", "", ""),
                listOf("South", "A", "200"),
                listOf("Grand Total", "", "450")
            )
        )
        val res = UnifiedExtractionEngine.cleanSpreadsheetStructure(frame)
        assertEquals(1, res.blankRowsRemoved)
        assertEquals(2, res.subtotalRowsRemoved)
        assertEquals(1, res.filledDownCells)
        assertEquals(3, res.frame.rowCount)
        assertEquals("North", res.frame.rows[1][0])
    }

    @Test
    fun classifyColumns_detectsEmailCurrencyDateAndCategory() {
        val frame = DataFrame(
            columns = listOf("Email", "Price", "OrderDate", "City"),
            rows = (1..10).map { i ->
                listOf("user$i@example.com", "$${i * 10}.00", "2026-01-${i.toString().padStart(2, '0')}", if (i % 2 == 0) "Lahore" else "Karachi")
            }
        )
        val profiles = UnifiedExtractionEngine.classifyColumns(frame).associateBy { it.columnName }
        assertEquals(CellSemanticType.EMAIL, profiles["Email"]?.semanticType)
        assertEquals(CellSemanticType.CURRENCY, profiles["Price"]?.semanticType)
        assertEquals(CellSemanticType.DATE, profiles["OrderDate"]?.semanticType)
        assertEquals(CellSemanticType.CATEGORY, profiles["City"]?.semanticType)
    }

    @Test
    fun trainPredictor_learnsLinearSignalAndRejectsNonNumericTarget() {
        val rows = (1..40).map { i ->
            val cat = if (i % 2 == 0) "Online" else "Store"
            val bonus = if (cat == "Online") 20.0 else 0.0
            listOf(cat, i.toString(), (i * 10 + bonus).toString())
        }
        val frame = DataFrame(listOf("Channel", "Units", "Revenue"), rows)
        val res = MlEngine.trainPredictor(frame, "Revenue", BoosterType.HIST_GBDT_LIGHT)
        assertTrue("Expected solid R² on synthetic signal, got ${res.rSquared}", res.rSquared > 0.7)
        assertTrue(res.testCount >= 6)

        var threw = false
        try {
            MlEngine.trainPredictor(frame, "Channel", BoosterType.REG_GBDT_XGB)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Non-numeric target must throw IllegalArgumentException", threw)
    }

    @Test
    fun validateExtraction_catchesMismatchedSum() {
        val doc = ExtractedDocumentResult(
            fileType = UnifiedFileType.SPREADSHEET,
            documentType = "sales",
            rawText = "",
            sheets = listOf("Sheet1"),
            tables = listOf(ExtractedTableData(listOf("Item", "Amount"), listOf(listOf("A", "100"), listOf("B", "200")))),
            keyFields = ExtractedKeyFields(amounts = listOf("100", "200")),
            summary = mapOf("Amount.sum" to "999"),
            anomalies = emptyList(),
            uncertainRegions = emptyList(),
            isValidated = false,
            validationIssues = emptyList(),
            usedCloudGemini = false
        )
        val validation = UnifiedExtractionEngine.validateExtraction(doc)
        assertFalse(validation.isValid)
        assertTrue(validation.issues.any { it.contains("Sum mismatch") })
    }

    @Test
    fun streamingCsv_roundTripsFiftyThousandRowsWithoutLoss() {
        val rows = (1..50_000).map { i ->
            listOf("ORD-$i", if (i % 3 == 0) "Lahore" else "Karachi", (i * 1.5).toString())
        }
        val original = DataFrame(listOf("OrderId", "City", "Amount"), rows, "BigData")
        val tmp = File.createTempFile("big_test_", ".csv")
        try {
            CsvParser.writeToFile(tmp, original)
            val parsed = CsvParser.parseFile(tmp, "BigData")
            assertEquals(50_000, parsed.rowCount)
            assertEquals(listOf("OrderId", "City", "Amount"), parsed.columns)
            assertEquals("ORD-50000", parsed.rows.last()[0])
        } finally {
            tmp.delete()
        }
    }
}
