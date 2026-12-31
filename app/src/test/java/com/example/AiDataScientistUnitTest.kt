package com.example

import com.example.ai.AiDataScientist
import com.example.ai.AutonomousFixAction
import com.example.ai.FixActionType
import com.example.model.DataFrame
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiDataScientistUnitTest {

    @Test
    fun localAutonomousEngineFixesTyposMissingNegativesDuplicatesAndBlankCol() = runTest {
        val messy = DataFrame(
            columns = listOf("City", "Price", "Qty", "EmptyCol"),
            rows = listOf(
                listOf("Lahore", "1200", "2", ""),
                listOf("Lahore", "1,2OO", "3", ""),
                listOf("Lahor", "1500", "-4", ""),
                listOf("Lahore", "1200", "2", ""), // exact duplicate
                listOf("Karachi", "", "1", ""),     // missing price
                listOf("Karachi", "1300", "5", ""),
                listOf("Lahore", "1400", "2", "")
            )
        )

        val result = AiDataScientist.analyzeAndAutoFix(
            frame = messy,
            fileName = "sales.csv",
            instructions = "",
            isUrdu = false,
            useCloudGemini = false
        )

        val out = result.updatedFrame
        // Empty column removed
        assertEquals(listOf("City", "Price", "Qty"), out.columns)
        // Duplicate row removed (7 -> 6)
        assertEquals(6, out.rowCount)
        // Fuzzy spelling 'Lahor' unified to 'Lahore'
        val cities = out.rows.map { it[0] }
        assertTrue("Expected 'Lahor' to be standardized to 'Lahore', got $cities", cities.none { it == "Lahor" })
        // OCR typo '1,2OO' repaired to numeric 1200 and missing price filled
        val prices = out.rows.map { it[1] }
        assertTrue("Expected all prices numeric & filled, got $prices", prices.all { it.toDoubleOrNull() != null })
        // Impossible negative Qty '-4' converted to positive '4'
        val qtys = out.rows.map { it[2].toDouble() }
        assertTrue("Expected no negative qty, got $qtys", qtys.all { it >= 0.0 })
        // Verified reversible DataChange records emitted
        assertTrue(result.changes.isNotEmpty())
        assertTrue(result.changes.all { it.type.startsWith("ai_scientist_") })
    }

    @Test
    fun applyAutonomousFixesSupportsRenameAndCellOverride() {
        val frame = DataFrame(
            columns = listOf("Unnamed: 0", "Amount"),
            rows = listOf(
                listOf("A", "100"),
                listOf("B", "9999")
            )
        )
        val exec = AiDataScientist.applyAutonomousFixes(
            input = frame,
            fixes = listOf(
                AutonomousFixAction(FixActionType.RENAME_COLUMN, column = "Unnamed: 0", newColumnName = "Category"),
                AutonomousFixAction(FixActionType.SET_CELL_VALUE, column = "Amount", rowIndex = 1, replaceValue = "250")
            )
        )
        assertEquals(listOf("category", "Amount"), exec.updatedFrame.columns)
        assertEquals("250", exec.updatedFrame.rows[1][1])
        assertEquals(2, exec.changes.size)
    }

    @Test
    fun blocksFakeZeroFillOnFinancialColumnsAndReconcilesDedupWithAccuracyAudit() {
        val frame = DataFrame(
            columns = listOf("Product", "Price"),
            rows = listOf(
                listOf("Pen", "50"),
                listOf("Pen", "50"),
                listOf("Book", "")
            )
        )
        val exec = AiDataScientist.applyAutonomousFixes(
            input = frame,
            fixes = listOf(
                AutonomousFixAction(FixActionType.FILL_MISSING, column = "Price", strategy = "ZERO"),
                AutonomousFixAction(FixActionType.DROP_DUPLICATE_ROWS)
            )
        )
        // Must NOT invent fake "0" for Book's blank Price
        assertEquals("", exec.updatedFrame.rows.last()[1])
        // Duplicate removed (3 -> 2) and accounted for by AccuracyAudit
        assertEquals(2, exec.updatedFrame.rowCount)
        val audit = com.example.workers.AccuracyAudit.run(
            output = com.example.model.PipelineOutput(
                beforeFrame = frame,
                afterFrame = exec.updatedFrame,
                changes = exec.changes,
                warnings = emptyList(),
                logs = exec.logs
            )
        )
        assertTrue("Expected dedup rows to reconcile cleanly, failed: ${audit.failedChecks}", audit.allPassed)
        assertEquals(1, audit.removedRows)
        assertEquals(1, audit.accountedRemovedRows)
    }

    @Test
    fun instructionSuggestionsAlwaysIncludeStatisticsWorker() {
        val suggested = com.example.ai.AiService.suggestWorkersFromInstructions("clean duplicates")
        assertTrue(suggested != null && com.example.model.WorkerName.STATISTICS in suggested)
    }
}
