package com.example

import com.example.data.parsers.CsvParser
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.model.WorkerOptions
import com.example.workers.AnalysisWorker
import com.example.workers.BoosterType
import com.example.workers.CleaningWorker
import com.example.workers.EntryWorker
import com.example.workers.FormattingWorker
import com.example.workers.MlEngine
import com.example.workers.MlModelType
import com.example.workers.PredictionWorker
import com.example.workers.StatisticsWorker
import com.example.workers.UnifiedExtractionEngine
import com.example.workers.ValueParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

class FullAuditDatasetsTest {

    // 1. Messy Sales Dataset: currencies, Rs. 500 bug, pipe delimiter with quoted comma, IDs/leading zeros, unit_price non-summable
    @Test
    fun dataset1_messySales_parsesCurrenciesIdsAndPipeCsvCorrectly() {
        assertEquals(500.0, ValueParsers.parseNumber("Rs. 500")!!, 1e-9)
        assertEquals(1250.50, ValueParsers.parseNumber("Rs 1,250.50")!!, 1e-9)
        assertEquals(2000.0, ValueParsers.parseNumber("PKR 2,000")!!, 1e-9)
        assertEquals(-300.0, ValueParsers.parseNumber("(300)")!!, 1e-9)
        assertEquals(0.10, ValueParsers.parseNumber("10%")!!, 1e-9)
        assertEquals(750.25, ValueParsers.parseNumber("AED 750.25")!!, 1e-9)
        assertEquals(-42.5, ValueParsers.parseNumber("−42.5")!!, 1e-9)

        // 5-digit integers must NOT become dates unless explicitly allowed as Excel serials
        assertNull(ValueParsers.parseDateToIso("45123"))
        assertEquals("2023-07-16", ValueParsers.parseDateToIso("45123", allowExcelSerial = true))

        val rawCsv = """
            order_id|sku|phone|city|unit_price|qty|total_sales
            45123|00123|03001234567|"Lahore, PK"|Rs. 500|2|Rs. 1,000
            45124|00124|03009876543|"Karachi, PK"|Rs 250|4|PKR 1,000
            45125|00125|03111112222|"Islamabad, PK"|₨ 300|3|Rs. 900
            45126|00126|03221112222|"Lahore, PK"|(100)|1|(100)
        """.trimIndent()

        val parsed = CsvParser.parse(rawCsv)
        assertEquals(7, parsed.columns.size)
        assertEquals(4, parsed.rowCount)
        assertEquals("Lahore, PK", parsed.rows[0][3])
        assertEquals("00123", parsed.rows[0][1])
        assertEquals("03001234567", parsed.rows[0][2])

        val types = ValueParsers.inferColumnTypes(parsed)
        assertEquals(ColumnType.TEXT, types["order_id"])
        assertEquals(ColumnType.TEXT, types["sku"])
        assertEquals(ColumnType.TEXT, types["phone"])
        assertEquals(ColumnType.CURRENCY, types["unit_price"])
        assertEquals(ColumnType.CURRENCY, types["total_sales"])

        val formatted = FormattingWorker.run(parsed.copy(columnTypes = types), WorkerOptions()).output
        assertEquals("00123", formatted.rows[0][1])
        assertEquals("03001234567", formatted.rows[0][2])
        assertEquals("45123", formatted.rows[0][0])

        val analysis = AnalysisWorker.run(formatted, WorkerOptions()).analysis!!
        // Independent check: total_sales = 1000 + 1000 + 900 - 100 = 2800
        assertEquals(2800.0, analysis.totals["total_sales"]!!, 1e-6)
        // unit_price MUST NOT be summed in totals
        assertFalse("unit_price must not be summed", analysis.totals.containsKey("unit_price"))
        // order_id MUST NOT be summed
        assertFalse("order_id must not be summed", analysis.totals.containsKey("order_id"))
        assertEquals("total_sales", analysis.primaryNumericColumn)
    }

    // 2. Finance w/ Negatives, Blanks & Incomplete Trailing Month
    @Test
    fun dataset2_financeNegativesBlanksAndIncompleteTrailingMonth() {
        val frame = DataFrame(
            columns = listOf("date", "net_profit", "expense"),
            rows = listOf(
                listOf("2025-01-05", "-100", "200"),
                listOf("2025-01-20", "-50", "150"),
                listOf("2025-02-05", "-200", "300"),
                listOf("2025-02-20", "-100", "200"),
                listOf("2025-03-05", "-250", "350"),
                listOf("2025-03-20", "-150", "250"),
                listOf("2025-04-05", "-300", "400"),
                listOf("2025-04-20", "-200", "300"),
                listOf("2025-05-05", "-350", "450"),
                listOf("2025-05-20", "-250", "350"),
                listOf("2025-06-05", "-400", "500"),
                listOf("2025-06-20", "-300", ""),
                // Incomplete trailing month (only 1 row vs median 2)
                listOf("2025-07-02", "-10", "50")
            )
        )

        // Default fillEmptyCells = false must NOT silently invent a value for the blank expense cell
        val cleanDefault = CleaningWorker.run(frame, WorkerOptions())
        assertEquals("", cleanDefault.output.rows[11][2])
        assertTrue(cleanDefault.warnings.any { it.message.contains("blank cell", ignoreCase = true) })

        // Prediction must exclude incomplete 2025-07 AND must preserve negative forecasts (no clamp to 0)
        val predRes = PredictionWorker.run(cleanDefault.output, WorkerOptions(forecastPeriods = 2))
        val forecast = predRes.prediction
        assertNotNull(forecast)
        assertTrue(predRes.warnings.any { it.message.contains("2025-07") })
        // Monthly sums: -150, -300, -400, -500, -600, -700 -> linear continuation is strongly negative
        assertTrue("Expected negative forecast, got ${forecast!!.forecasts.first().second}", forecast.forecasts.first().second < -700.0)
        assertTrue(forecast.rSquared > 0.95)
    }

    // 3. Education / Healthcare: non-summable columns & strict date validation
    @Test
    fun dataset3_educationAndStrictDates() {
        // Impossible dates MUST be rejected
        assertNull(ValueParsers.parseDateToIso("2025-02-31"))
        assertNull(ValueParsers.parseDateToIso("2025-04-31"))
        assertNull(ValueParsers.parseDateToIso("2023-02-29"))
        // Valid leap day accepted
        assertEquals("2024-02-29", ValueParsers.parseDateToIso("2024-02-29"))

        // Ambiguous DD/MM vs MM/DD detection
        assertTrue(ValueParsers.isAmbiguousDateFormat(listOf("01/02/2025", "03/04/2025", "11/12/2025")))
        assertFalse(ValueParsers.isAmbiguousDateFormat(listOf("01/02/2025", "18/04/2025")))

        val df = DataFrame(
            columns = listOf("student_id", "age", "gpa", "rating", "attendance_pct", "exam_date"),
            rows = listOf(
                listOf("001", "20", "3.5", "4.5", "90%", "15/01/2025"),
                listOf("002", "22", "3.8", "4.8", "95%", "16/01/2025"),
                listOf("003", "21", "3.2", "4.1", "85%", "17/01/2025"),
                listOf("004", "23", "3.9", "4.9", "98%", "18/01/2025")
            )
        )
        assertEquals("Education / Students", ValueParsers.detectDomain(df.columns))
        val types = ValueParsers.inferColumnTypes(df)
        assertEquals(ColumnType.TEXT, types["student_id"])
        assertTrue(ValueParsers.isNonSummableColumn("age", ColumnType.NUMBER))
        assertTrue(ValueParsers.isNonSummableColumn("gpa", ColumnType.NUMBER))
        assertTrue(ValueParsers.isNonSummableColumn("rating", ColumnType.NUMBER))
        assertTrue(ValueParsers.isNonSummableColumn("unit_price", ColumnType.CURRENCY))

        val analysis = AnalysisWorker.run(df.copy(columnTypes = types), WorkerOptions()).analysis!!
        assertTrue("No non-summable columns should appear in totals", analysis.totals.isEmpty())

        // Independent mean check for age = (20 + 22 + 21 + 23) / 4 = 21.5
        val stats = StatisticsWorker.run(df.copy(columnTypes = types), WorkerOptions()).stats
        val ageStats = stats.first { it.column == "age" }
        assertEquals(21.5, ageStats.mean, 1e-9)
        assertEquals(21.5, ageStats.median, 1e-9)
    }

    // 4. Urdu / Non-ASCII Headers & CSV Round-Trip
    @Test
    fun dataset4_urduHeadersAndDomainPreserved() {
        val raw = DataFrame(
            columns = listOf("نام", "شہر", "قیمت", "مقدار"),
            rows = listOf(
                listOf("احمد", "لاہور", "Rs. 500", "2"),
                listOf("فاطمہ", "کراچی", "Rs. 800", "3"),
                listOf("علی", "اسلام آباد", "Rs. 1,200", "1")
            )
        )
        assertEquals("Sales Data", ValueParsers.detectDomain(raw.columns))

        val entered = EntryWorker.run(raw, WorkerOptions(languageCode = "ur")).output
        assertEquals(listOf("نام", "شہر", "قیمت", "مقدار"), entered.columns)

        val csvText = CsvParser.write(entered)
        val roundTripped = CsvParser.parse(csvText)
        assertEquals(raw.columns, roundTripped.columns)
        assertEquals("لاہور", roundTripped.rows[0][1])
        assertEquals("Rs. 1,200", roundTripped.rows[2][2])
    }

    // 5. Single-Column Dataset Stability
    @Test
    fun dataset5_singleColumnDoesNotCrashAnyWorker() {
        val single = DataFrame(
            columns = listOf("score"),
            rows = (1..12).map { listOf((it * 5).toString()) }
        )
        val c = CleaningWorker.run(single, WorkerOptions()).output
        val f = FormattingWorker.run(c, WorkerOptions()).output
        val a = AnalysisWorker.run(f, WorkerOptions())
        val s = StatisticsWorker.run(f, WorkerOptions())
        val p = PredictionWorker.run(f, WorkerOptions())
        val ml = MlEngine.analyze(f)

        assertEquals(12, f.rowCount)
        assertNotNull(a.analysis)
        assertEquals(1, s.stats.size)
        // Independent mean of 5,10,...,60 = 32.5
        assertEquals(32.5, s.stats.first().mean, 1e-9)
        // Prediction must NOT invent a forecast without a date column
        assertNull(p.prediction)
        assertNotNull(ml)
    }

    // 6. Very Large Dataset (50,000 rows): exact independent sum & mean, no truncation
    @Test
    fun dataset6_fiftyThousandRowsExactMathAndZeroTruncation() {
        val tempFile = Files.createTempFile("audit_50k_", ".csv").toFile()
        try {
            val totalRows = 50_000
            tempFile.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("order_id,category,amount\n")
                var i = 1
                while (i <= totalRows) {
                    val cat = if (i % 2 == 0) "A" else "B"
                    w.write("$i,$cat,$i\n")
                    i++
                }
            }
            val parsed = CsvParser.parseFile(tempFile)
            assertEquals(totalRows, parsed.rowCount)
            assertEquals(3, parsed.columns.size)

            // Independent exact formula: sum(1..n) = n*(n+1)/2 = 1,250,025,000
            val expectedSum = totalRows.toLong() * (totalRows + 1L) / 2.0
            val expectedMean = (totalRows + 1L) / 2.0
            val stats = StatisticsWorker.run(parsed, WorkerOptions()).stats
            val amountStats = stats.first { it.column == "amount" }
            assertEquals(totalRows, amountStats.count)
            assertEquals(expectedSum, amountStats.sum, 1e-3)
            assertEquals(expectedMean, amountStats.mean, 1e-6)
        } finally {
            tempFile.delete()
        }
    }

    // 7. ML Honesty, Identifier Exclusion & Negative R2 Exposure
    @Test
    fun dataset7_mlHonestyLabelsAndIdentifierExclusion() {
        assertTrue(BoosterType.HIST_GBDT_LIGHT.label.contains("built-in"))
        assertTrue(BoosterType.REG_GBDT_XGB.label.contains("built-in"))
        assertTrue(BoosterType.CAT_NATIVE_BOOST.label.contains("built-in"))
        assertTrue(MlModelType.HIST_GBDT_LIGHT.label.contains("built-in"))
        assertTrue(MlModelType.REG_GBDT_XGB.label.contains("built-in"))
        assertTrue(MlModelType.CAT_NATIVE_BOOST.label.contains("built-in"))

        val rows = (1..30).map { i ->
            val x = i.toDouble()
            val y = 2.0 * x + 10.0 + (if (i % 3 == 0) 1.0 else -0.5)
            listOf((10000 + i).toString(), "030012345$i", x.toString(), String.format(java.util.Locale.ROOT, "%.2f", y))
        }
        val df = DataFrame(listOf("order_id", "phone", "feature_x", "target_y"), rows)
        val report = MlEngine.analyze(df)
        // Identifiers must be excluded from ML numeric columns
        assertFalse(report.numericColumnsAnalyzed.contains("order_id"))
        assertFalse(report.numericColumnsAnalyzed.contains("phone"))
        assertTrue(report.numericColumnsAnalyzed.contains("feature_x"))
        assertTrue(report.numericColumnsAnalyzed.contains("target_y"))

        // PredictionWorker on wildly oscillating series must report low confidence honestly
        val noisyRows = (1..8).map { i ->
            val y = if (i % 2 == 0) 100.0 else -100.0
            listOf("2025-0$i-15", y.toString())
        }
        val noisyRes = PredictionWorker.run(DataFrame(listOf("date", "value"), noisyRows), WorkerOptions())
        assertNotNull(noisyRes.prediction)
        assertTrue(noisyRes.prediction!!.rSquared < 0.35)
        assertTrue(noisyRes.warnings.any { it.message.contains("Low forecast reliability", ignoreCase = true) })
    }

    // 8. Encrypted / Empty PDF & UTF-16LE CSV Encoding Detection
    @Test
    fun dataset8_encryptedEmptyPdfAndUtf16Csv() {
        val emptyPdf = Files.createTempFile("empty_", ".pdf").toFile()
        val encryptedPdf = Files.createTempFile("enc_", ".pdf").toFile()
        val utf16Csv = Files.createTempFile("utf16_", ".csv").toFile()
        try {
            val emptyRes = UnifiedExtractionEngine.parsePdf(emptyPdf)
            assertFalse(emptyRes.isDigital)
            assertTrue(emptyRes.warning.orEmpty().contains("empty", ignoreCase = true))

            encryptedPdf.writeText("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\ntrailer << /Encrypt 5 0 R >>\n%%EOF", Charsets.ISO_8859_1)
            val encRes = UnifiedExtractionEngine.parsePdf(encryptedPdf)
            assertFalse(encRes.isDigital)
            assertTrue("Expected encrypted warning, got: ${encRes.warning}", encRes.warning.orEmpty().contains("Encrypted", ignoreCase = true))

            // Write UTF-16LE with BOM
            val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            val body = "name,city,amount\nAli,Lahore,500\nSara,Karachi,750\n".toByteArray(Charsets.UTF_16LE)
            utf16Csv.writeBytes(bom + body)
            val parsedUtf16 = CsvParser.parseFile(utf16Csv)
            assertEquals(listOf("name", "city", "amount"), parsedUtf16.columns)
            assertEquals(2, parsedUtf16.rowCount)
            assertEquals("Karachi", parsedUtf16.rows[1][1])
            assertTrue(abs((ValueParsers.parseNumber(parsedUtf16.rows[0][2]) ?: 0.0) - 500.0) < 1e-9)
        } finally {
            emptyPdf.delete()
            encryptedPdf.delete()
            utf16Csv.delete()
        }
    }
}
