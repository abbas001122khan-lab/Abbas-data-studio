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
    fun localAutonomousEnginePreservesBlanksAndNegativesByDefaultWhileFixingRealErrors() = runTest {
        val messy = DataFrame(
            columns = listOf("City", "Price", "Qty", "EmptyCol"),
            rows = listOf(
                listOf("Lahore", "1200", "2", ""),
                listOf("Lahore", "1,2OO", "3", ""),
                listOf("Lahor", "1500", "-4", ""),
                listOf("Lahore", "1200", "2", ""), // exact duplicate
                listOf("Karachi", "", "1", ""),     // missing price -> preserve & warn by default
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
        // OCR typo '1,2OO' repaired to numeric 1200, while missing Price is preserved (not fabricated) and flagged
        val prices = out.rows.map { it[1] }
        assertTrue("Expected OCR typo repaired", prices.count { it.toDoubleOrNull() != null } == 5)
        assertTrue("Expected missing Price preserved instead of fabricated", prices.any { it.isBlank() })
        // Negative Qty '-4' preserved (could be a refund/return) and flagged as warning
        val qtys = out.rows.map { it[2].toDouble() }
        assertTrue("Expected negative qty preserved safely without silent flip, got $qtys", qtys.any { it < 0.0 })
        assertTrue(
            "Expected actionable warning for missing/negative values",
            result.warnings.any { it.fixKey.startsWith("fill_median:") || it.fixKey.startsWith("abs_neg:") }
        )
        // Verified reversible DataChange records emitted
        assertTrue(result.changes.isNotEmpty())
        assertTrue(result.changes.all { it.type.startsWith("ai_scientist_") })
    }

    @Test
    fun explicitUserCommandAppliesImputationAndAbsFixes() = runTest {
        val messy = DataFrame(
            columns = listOf("City", "Price", "Qty"),
            rows = listOf(
                listOf("Lahore", "1200", "2"),
                listOf("Lahore", "1200", "3"),
                listOf("Lahore", "1500", "-4"),
                listOf("Karachi", "", "1"),
                listOf("Karachi", "1300", "5")
            )
        )

        val result = AiDataScientist.analyzeAndAutoFix(
            frame = messy,
            fileName = "sales.csv",
            instructions = "Please fill missing price and fix negative qty values to positive",
            isUrdu = false,
            useCloudGemini = false
        )

        val out = result.updatedFrame
        val prices = out.rows.map { it[1] }
        assertTrue("Expected missing price filled when user explicitly asked, got $prices", prices.all { it.toDoubleOrNull() != null })
        val qtys = out.rows.map { it[2].toDouble() }
        assertTrue("Expected negative qty converted when user explicitly asked, got $qtys", qtys.all { it >= 0.0 })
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
