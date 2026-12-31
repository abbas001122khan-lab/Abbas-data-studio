package com.example

import com.example.model.AnalysisSummary
import com.example.model.ColumnStats
import com.example.model.DataFrame
import com.example.workers.ProblemFixer
import com.example.workers.WorkerPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProblemFixerTest {

    @Test
    fun clearsExcelFormulaErrorsWithoutFakeZeroAndRecoversVerifiedTotals() {
        val original = DataFrame(
            columns = listOf("item", "qty", "unit_price", "total"),
            rows = listOf(
                listOf("Pen", "2", "50", "100"),
                listOf("Book", "3", "200", "600"),
                listOf("Bag", "4", "100", "#DIV/0!"),
                listOf("Desk", "1", "500", "#REF!"),
                listOf("Lamp", "", "300", "#VALUE!")
            )
        )
        val snapshot = original.rows.map { it.toList() }

        val res = ProblemFixer.run(original)

        // Original DataFrame MUST NOT be mutated
        assertEquals(snapshot, original.rows)
        assertEquals(3, res.formulaErrorsCleared)
        // Bag & Desk totals were mathematically verified (Qty * Unit Price) and recovered exactly!
        assertEquals("400", res.frame.rows[2][3])
        assertEquals("500", res.frame.rows[3][3])
        // Lamp total was #VALUE! and qty is blank -> stays honestly blank (NOT fake 0!)
        assertEquals("", res.frame.rows[4][3])
        assertEquals("", res.frame.rows[4][1])
        assertTrue(res.warnings.any { it.fixKey == "fill_median:qty" })
    }

    @Test
    fun detectsAllCommonExcelErrorTokens() {
        val tokens = listOf(
            "#ERROR!", "#ERROR", "#REF!", "#DIV/0!", "#VALUE!", "#NAME?",
            "#N/A", "#NUM!", "#NULL!", "#SPILL!", "#CALC!", "Err:502", "NaN", "Infinity"
        )
        tokens.forEach { assertTrue("Expected error token: $it", ProblemFixer.isFormulaErrorToken(it)) }
        assertFalse(ProblemFixer.isFormulaErrorToken("100"))
        assertFalse(ProblemFixer.isFormulaErrorToken("Karachi"))
    }

    @Test
    fun derivesUniqueCategoricalLookupAndProfitIdentity() {
        val df = DataFrame(
            columns = listOf("product", "category", "revenue", "cost", "profit"),
            rows = listOf(
                listOf("Laptop", "Electronics", "1000", "700", "300"),
                listOf("Laptop", "Electronics", "1200", "800", "400"),
                listOf("Laptop", "", "900", "600", "")
            )
        )
        val res = ProblemFixer.run(df)
        assertEquals("Electronics", res.frame.rows[2][1])
        assertEquals("300", res.frame.rows[2][4])
        assertEquals(2, res.derivedBlankCells)
    }

    @Test
    fun fixesCaseAndObviousOneCharTypoWithoutMergingDistinctWords() {
        val df = DataFrame(
            columns = listOf("region", "zone"),
            rows = listOf(
                listOf("Karachi", "East"),
                listOf("Karachi", "West"),
                listOf("Karachi", "East"),
                listOf("Karachi", "West"),
                listOf("karachi ", "East"),
                listOf("KARACHI", "West"),
                listOf("Karachii", "East")
            )
        )
        val res = ProblemFixer.run(df)
        assertTrue(res.frame.rows.all { it[0] == "Karachi" })
        // Distinct short words East/West MUST stay untouched
        assertEquals(4, res.frame.rows.count { it[1] == "East" })
        assertEquals(3, res.frame.rows.count { it[1] == "West" })
    }

    @Test
    fun clearsNumericPlaceholderJunkAndFlagsMixedTypes() {
        val df = DataFrame(
            columns = listOf("amount"),
            rows = listOf(
                listOf("100"),
                listOf("200"),
                listOf("300"),
                listOf("N/A"),
                listOf("null"),
                listOf("bad_text"),
                listOf("oops")
            )
        )
        val res = ProblemFixer.run(df)
        assertEquals(2, res.typeIssuesFixed)
        assertEquals("", res.frame.rows[3][0])
        assertEquals("", res.frame.rows[4][0])
        assertTrue(res.warnings.any { it.message.contains("mixed data types", ignoreCase = true) })
    }

    @Test
    fun auditsUnsupportedConclusionsForSmallSamplesAndUnmatchedFigures() {
        val smallFrame = DataFrame(
            columns = listOf("city", "sales"),
            rows = listOf(
                listOf("Lahore", "100"),
                listOf("Karachi", "200"),
                listOf("Islamabad", "300")
            )
        )
        val stats = listOf(
            ColumnStats(
                column = "sales", count = 3, sum = 600.0, mean = 200.0,
                median = 200.0, min = 100.0, max = 300.0, stdDev = 100.0
            )
        )
        val analysis = AnalysisSummary(
            domain = "Sales Data",
            totals = mapOf("sales" to 600.0),
            topItemsByCategory = emptyMap(),
            bestPerformer = "Islamabad",
            worstPerformer = "Lahore",
            trendDirection = "up",
            primaryNumericColumn = "sales",
            primaryCategoryColumn = "city",
            primaryDateColumn = null,
            insights = emptyList()
        )
        val warnings = ProblemFixer.auditConclusions(
            narrative = "Sales will grow strongly to \$99,500 next quarter, showing a clear upward trend.",
            frame = smallFrame,
            stats = stats,
            analysis = analysis
        )
        assertTrue(warnings.any { it.message.contains("Unsupported conclusion", ignoreCase = true) })
        assertTrue(warnings.any { it.message.contains("99,500") })
    }

    @Test
    fun userApprovedMedianAndModeFixesWorkExplicitly() {
        val df = DataFrame(
            columns = listOf("city", "amount"),
            rows = listOf(
                listOf("Lahore", "100"),
                listOf("Lahore", "200"),
                listOf("Karachi", "900"),
                listOf("", "")
            )
        )
        val (afterMedian, medianChange) = WorkerPipeline.applyWarningFix(df, "fill_median:amount")
        assertEquals("200", afterMedian.rows[3][1])
        assertEquals("user_fill_median", medianChange?.type)

        val (afterMode, modeChange) = WorkerPipeline.applyWarningFix(afterMedian, "fill_mode:city")
        assertEquals("Lahore", afterMode.rows[3][0])
        assertEquals("user_fill_mode", modeChange?.type)
    }
}
