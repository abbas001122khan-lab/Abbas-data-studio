package com.example

import com.example.core.BlankHandling
import com.example.core.CleaningPlan
import com.example.core.ColumnFormatRule
import com.example.core.CurrencyFormatChoice
import com.example.core.DateFormatChoice
import com.example.core.DuplicateHandling
import com.example.core.FieldRule
import com.example.core.FieldType
import com.example.core.FormattingTemplate
import com.example.core.MergeColumnsOp
import com.example.core.NumberFormatChoice
import com.example.core.SpaceCaseHandling
import com.example.core.SplitColumnOp
import com.example.core.StudioMath
import com.example.core.StudioPersistence
import com.example.core.TextFormatChoice
import com.example.data.parsers.CsvParser
import com.example.feature.cleaning.CleaningEngine
import com.example.feature.cleaning.RawImportResult
import com.example.feature.entry.EntryEngine
import com.example.feature.formatting.FormattingEngine
import com.example.model.DataFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class StageAAutomatedTest {

    // 1. EXACT Known-Answer Test from prompt
    @Test
    fun knownAnswerTest_matchesEverySingleNumberExactly() {
        val csv = """
            ID,Date,Region,Amount
            1,2026-01-05,North,100
            2,2026-01-10,South,200
            3,2026-02-01,North,300
            3,2026-02-01,North,300
            4,2026-02-15,"south ",400
            5,2026-03-01,North,1000
            6,2026-03-05,South,
        """.trimIndent()

        val raw = CsvParser.parse(csv, "KnownAnswer")
        assertEquals(7, raw.rowCount)

        val plan = CleaningPlan(
            blankHandling = BlankHandling.KEEP,
            duplicateHandling = DuplicateHandling.REMOVE_EXACT,
            spaceCaseHandling = SpaceCaseHandling.TRIM_TITLE,
            fixWrongTypes = true
        )
        val preview = CleaningEngine.buildPreview(raw, plan)
        val cleaned = preview.candidateFrame

        // Exact assertions required by prompt
        assertEquals(6, cleaned.rowCount)
        assertEquals("South", cleaned.rows[3][2]) // "south " -> "South"
        assertEquals("", cleaned.rows[5][3])      // blank kept!

        val amountStats = StudioMath.computeColumnTotal(cleaned, cleaned.columns.indexOf("Amount"))
        assertEquals(5, amountStats.validCount)
        assertEquals(1, amountStats.blankCount)
        assertEquals(2000.0, amountStats.sum, 1e-9)
        assertEquals(400.0, amountStats.mean, 1e-9)
        assertEquals(300.0, amountStats.median, 1e-9)

        val byRegion = StudioMath.groupBySum(cleaned, "Region", "Amount")
        assertEquals(1400.0, byRegion["North"]!!, 1e-9)
        assertEquals(600.0, byRegion["South"]!!, 1e-9)

        val byMonth = StudioMath.groupByMonthSum(cleaned, "Date", "Amount")
        assertEquals(300.0, byMonth["2026-01"]!!, 1e-9)
        assertEquals(700.0, byMonth["2026-02"]!!, 1e-9)
        assertEquals(1000.0, byMonth["2026-03"]!!, 1e-9)
    }

    // 2. Sizes: empty, 1 row, 10 rows, 1,000 rows, 50,000 rows, 100,000 rows, and 100 columns
    @Test
    fun sizeStress_empty1_10_1k_50k_100kRows_and100Columns() {
        // Empty
        val emptyProf = CleaningEngine.profile(DataFrame.EMPTY)
        assertEquals(0, emptyProf.rowCount)

        // 1 row
        val oneRow = DataFrame(listOf("A", "B"), listOf(listOf("x", "42")))
        assertEquals(1, CleaningEngine.profile(oneRow).rowCount)

        // 10 rows & 1,000 rows
        for (n in listOf(10, 1_000)) {
            val df = DataFrame(listOf("id", "val"), (1..n).map { listOf(it.toString(), it.toString()) })
            val tot = StudioMath.computeColumnTotal(df, 1)
            assertEquals(n, tot.validCount)
            assertEquals(n.toLong() * (n + 1L) / 2.0, tot.sum, 1e-6)
        }

        // 100 columns
        val cols100 = (1..100).map { "col_$it" }
        val rows100Cols = (1..10).map { r -> (1..100).map { c -> (r + c).toString() } }
        val wideDf = DataFrame(cols100, rows100Cols)
        val wideProf = CleaningEngine.profile(wideDf)
        assertEquals(100, wideProf.colCount)
        assertEquals(10, wideProf.rowCount)

        // 50,000 and 100,000 rows via streaming CSV
        for (n in listOf(50_000, 100_000)) {
            val tmp = Files.createTempFile("stage_a_${n}_", ".csv").toFile()
            try {
                tmp.bufferedWriter(Charsets.UTF_8).use { w ->
                    w.write("id,amount\n")
                    var i = 1
                    while (i <= n) {
                        w.write("$i,2\n")
                        i++
                    }
                }
                val parsed = CsvParser.parseFile(tmp)
                assertEquals(n, parsed.rowCount)
                val tot = StudioMath.computeColumnTotal(parsed, 1)
                assertEquals(n, tot.validCount)
                assertEquals(n * 2.0, tot.sum, 1e-3)
                assertEquals(2.0, tot.mean, 1e-6)
            } finally {
                tmp.delete()
            }
        }
    }

    // 3. Mixed Types: negatives, decimals, currency, %, mixed dates, Urdu, emojis, blanks, duplicates
    @Test
    fun types_negativesCurrencyPercentDatesUrduEmojis() {
        val df = DataFrame(
            columns = listOf("Name", "Date", "Amount", "Rate"),
            rows = listOf(
                listOf("احمد 🚀", "15/01/2026", "Rs. 500.50", "10%"),
                listOf("Sara ⭐", "2026-02-20", "(200.50)", "20%"),
                listOf("  ali  ", "05 Mar 2026", "PKR 1,000", "30%"),
                listOf("  ali  ", "05 Mar 2026", "PKR 1,000", "30%"),
                listOf("فاطمہ", "2026-03-10", "", "")
            )
        )
        val preview = CleaningEngine.buildPreview(
            df,
            CleaningPlan(
                blankHandling = BlankHandling.KEEP,
                duplicateHandling = DuplicateHandling.REMOVE_EXACT,
                spaceCaseHandling = SpaceCaseHandling.TRIM_TITLE,
                fixWrongTypes = true
            )
        )
        val out = preview.candidateFrame
        assertEquals(4, out.rowCount)
        assertEquals("احمد 🚀", out.rows[0][0])
        assertEquals("2026-01-15", out.rows[0][1])
        assertEquals("2026-03-05", out.rows[2][1])
        assertEquals("Ali", out.rows[2][0])
        assertEquals("فاطمہ", out.rows[3][0])

        val amt = StudioMath.computeColumnTotal(out, 2)
        // 500.50 + (-200.50) + 1000 = 1300.0
        assertEquals(3, amt.validCount)
        assertEquals(1, amt.blankCount)
        assertEquals(1300.0, amt.sum, 1e-9)
    }

    // 4. Module 1: Data Entry validation & duplicates
    @Test
    fun dataEntry_validatesRulesAndDetectsDuplicates() {
        val rules = listOf(
            FieldRule("ID", FieldType.NUMBER, required = true, unique = true),
            FieldRule("Amount", FieldType.CURRENCY, minValue = 0.0, maxValue = 5000.0),
            FieldRule("Date", FieldType.DATE, required = true)
        )
        val existing = listOf(listOf("1", "500", "2026-01-10"))

        val dupIdIssues = EntryEngine.validateRow(rules, listOf("1", "200", "2026-01-11"), existing)
        assertTrue(dupIdIssues.any { it.reason.contains("Duplicate value", ignoreCase = true) })

        val badRange = EntryEngine.validateRow(rules, listOf("2", "-10", "2026-01-11"), existing)
        assertTrue(badRange.any { it.reason.contains("below minimum", ignoreCase = true) })

        val badDate = EntryEngine.validateRow(rules, listOf("3", "100", "2026-02-31"), existing)
        assertTrue(badDate.any { it.reason.contains("not a valid calendar date", ignoreCase = true) })

        val valid = EntryEngine.validateRow(rules, listOf("2", "Rs. 750", "2026-02-15"), existing)
        assertTrue(valid.isEmpty())

        val preview = EntryEngine.buildPreview(
            previousFrame = DataFrame.EMPTY,
            rules = rules,
            draftRows = listOf(
                listOf("1", "500", "2026-01-10"),
                listOf("1", "500", "2026-01-10"),
                listOf("2", "750", "2026-02-15")
            ),
            removeExactDuplicates = true
        )
        assertEquals(2, preview.afterStats.rowCount)
    }

    // 5. Module 3: Formatting (date, currency, number, text, split, merge, rename, template)
    @Test
    fun formatting_appliesFormatsSplitMergeRenameAndTemplate() {
        val frame = DataFrame(
            columns = listOf("Full Name", "Date", "Region", "Amount"),
            rows = listOf(
                listOf("Ali Khan", "2026-03-15", "north ", "1250"),
                listOf("Sara Bibi", "2026-04-01", "SOUTH", "")
            )
        )
        val tpl = FormattingTemplate(
            name = "Client Sales Format",
            columnRules = listOf(
                ColumnFormatRule("Date", dateFormat = DateFormatChoice.DD_MON_YYYY),
                ColumnFormatRule("Region", textFormat = TextFormatChoice.TITLE_CASE),
                ColumnFormatRule("Amount", numberFormat = NumberFormatChoice.TWO_DECIMALS, currencyFormat = CurrencyFormatChoice.PKR_RS)
            ),
            renames = mapOf("Amount" to "Sales (PKR)"),
            splitOp = SplitColumnOp("Full Name", " ", "First", "Last"),
            mergeOp = MergeColumnsOp("Region", "Date", " · ", "RegionDate", dropOriginals = false)
        )
        val out = FormattingEngine.applyTemplate(frame, tpl).candidateFrame
        assertTrue("Sales (PKR)" in out.columns)
        assertTrue("First" in out.columns && "Last" in out.columns)
        assertTrue("RegionDate" in out.columns)
        assertEquals("Ali", out.rows[0][out.columns.indexOf("First")])
        assertEquals("Khan", out.rows[0][out.columns.indexOf("Last")])
        assertEquals("15 Mar 2026", out.rows[0][out.columns.indexOf("Date")])
        assertEquals("North", out.rows[0][out.columns.indexOf("Region")])
        assertEquals("Rs. 1,250.00", out.rows[0][out.columns.indexOf("Sales (PKR)")])
        // Blank preserved
        assertEquals("", out.rows[1][out.columns.indexOf("Sales (PKR)")])
    }

    // 6. Error handling, cancelled import & original file immutability
    @Test
    fun files_unsupportedEmptyCancelledAndOriginalImmutable() {
        val badExt = Files.createTempFile("bad_", ".exe").toFile()
        val emptyCsv = Files.createTempFile("empty_", ".csv").toFile()
        val validCsv = Files.createTempFile("orig_", ".csv").toFile()
        try {
            badExt.writeText("binary")
            val rBad = CleaningEngine.inspectAndReadFile(badExt)
            assertTrue(rBad is RawImportResult.Failure)
            assertTrue((rBad as RawImportResult.Failure).error.suggestedFix.isNotBlank())

            val rEmpty = CleaningEngine.inspectAndReadFile(emptyCsv)
            assertTrue(rEmpty is RawImportResult.Failure)

            validCsv.writeText("ID,Amount\n1,100\n1,100\n")
            val hashBefore = StudioPersistence.sha256Short(validCsv)

            val rCancel = CleaningEngine.inspectAndReadFile(validCsv, isCancelled = { true })
            assertTrue(rCancel is RawImportResult.Cancelled)

            val rOk = CleaningEngine.inspectAndReadFile(validCsv) as RawImportResult.Success
            val df = CleaningEngine.buildFrameWithHeader(rOk.rawRows, 0, rOk.selectedSheet)
            val cleaned = CleaningEngine.buildPreview(df, CleaningPlan()).candidateFrame
            assertEquals(1, cleaned.rowCount)

            val hashAfter = StudioPersistence.sha256Short(validCsv)
            assertEquals("Original file SHA-256 must never change", hashBefore, hashAfter)
            assertFalse(cleaned === df)
        } finally {
            badExt.delete()
            emptyCsv.delete()
            validCsv.delete()
        }
    }
}
