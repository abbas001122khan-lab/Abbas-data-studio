package com.example

import com.example.data.parsers.CsvParser
import com.example.model.DataFrame
import com.example.model.WorkerOptions
import com.example.workers.AnalysisWorker
import com.example.workers.CheckWorker
import com.example.workers.CleaningWorker
import com.example.workers.DashboardWorker
import com.example.workers.EntryWorker
import com.example.workers.FormattingWorker
import com.example.workers.GraphWorker
import com.example.workers.PredictionWorker
import com.example.workers.StatisticsWorker
import com.example.workers.ValueParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerEngineUnitTest {

    private val rawSample = DataFrame(
        columns = listOf(" Order Date ", "City", "Sales Amount"),
        rows = listOf(
            listOf("15/01/2024", " karachi ", "$1,200"),
            listOf("15/01/2024", " karachi ", "$1,200"), // duplicate
            listOf("2024-02-10", "lahore", "Rs 1,500"),
            listOf("", "", ""), // blank row
            listOf("12 Mar 2024", "islamabad", "(250)"), // negative
            listOf("Apr 05, 2024", "karachi", "$2,000"),
            listOf("2024-05-01", "lahore", "$2,400"),
            listOf("2024-06-15", "karachi", "$2,900"),
            listOf("2024-07-10", "karachi", "$3,200"),
            listOf("2024-08-05", "lahore", "") // empty numeric cell
        )
    )

    @Test
    fun csvParser_handlesQuotesAndDelimiters() {
        val csv = "Name,Amount,Note\n\"Ahmed, Traders\",\"\$1,250\",\"Line 1 \"\"urgent\"\"\"\n\"Sara School\",500,Clean"
        val df = CsvParser.parse(csv)
        assertEquals(3, df.colCount)
        assertEquals(2, df.rowCount)
        assertEquals("Ahmed, Traders", df.rows[0][0])
        assertEquals("$1,250", df.rows[0][1])
        assertEquals("Line 1 \"urgent\"", df.rows[0][2])
    }

    @Test
    fun valueParsers_currencyAndDates() {
        assertEquals(1234.5, ValueParsers.parseNumber("$1,234.50") ?: 0.0, 0.001)
        assertEquals(-250.0, ValueParsers.parseNumber("(250)") ?: 0.0, 0.001)
        assertEquals(500.0, ValueParsers.parseNumber("Rs 500") ?: 0.0, 0.001)
        assertEquals("2024-01-15", ValueParsers.parseDateToIso("15/01/2024"))
        assertEquals("2024-03-12", ValueParsers.parseDateToIso("12 Mar 2024"))
        assertEquals("2024-04-05", ValueParsers.parseDateToIso("Apr 05, 2024"))
        org.junit.Assert.assertNull(ValueParsers.parseDateToIso("45296"))
        assertEquals("2024-01-05", ValueParsers.parseDateToIso("45296", allowExcelSerial = true))
    }

    @Test
    fun fullWorkerPipeline_isNonMutatingAndProducesAnalytics() {
        val originalHeaderSnapshot = rawSample.columns.toList()
        val opts = WorkerOptions(languageCode = "en")

        val e = EntryWorker.run(rawSample, opts)
        // Input MUST NOT be mutated
        assertEquals(originalHeaderSnapshot, rawSample.columns)
        assertEquals(listOf("order_date", "city", "sales_amount"), e.output.columns)

        val c = CleaningWorker.run(e.output, opts)
        assertTrue(c.output.rowCount < e.output.rowCount) // empty & duplicate removed
        assertTrue(c.warnings.any { it.fixable && it.fixKey.startsWith("abs_neg:") })

        val f = FormattingWorker.run(c.output, opts)
        assertTrue(f.output.rows.all { ValueParsers.isIsoDate(it[0]) })

        val a = AnalysisWorker.run(f.output, opts)
        assertNotNull(a.analysis)
        assertEquals("Sales Data", a.analysis?.domain)

        val s = StatisticsWorker.run(f.output, opts)
        assertTrue(s.stats.isNotEmpty())

        val g = GraphWorker.run(f.output, opts)
        assertTrue(g.charts.isNotEmpty())

        val d = DashboardWorker.run(f.output, opts, a.analysis, s.stats, g.charts)
        assertEquals(4, d.dashboard?.kpis?.size)

        val p = PredictionWorker.run(f.output, opts)
        assertNotNull(p.prediction)
        assertEquals(3, p.prediction?.forecasts?.size)

        val ck = CheckWorker.run(f.output, opts)
        assertTrue(ck.changes.isNotEmpty())
    }

    @Test
    fun workerPipeline_runsQaGateAfterEachTickedStepInOrder() = kotlinx.coroutines.runBlocking {
        val verifiedOrder = mutableListOf<com.example.model.WorkerName>()
        val sawVerifyingState = mutableListOf<com.example.model.WorkerName>()
        val selected = setOf(
            com.example.model.WorkerName.ENTRY,
            com.example.model.WorkerName.CLEANING,
            com.example.model.WorkerName.CHECK
        )
        val out = com.example.workers.WorkerPipeline.execute(
            input = rawSample,
            selectedWorkers = selected,
            options = WorkerOptions(languageCode = "en"),
            isCancelled = { false },
            onProgress = { _, items, _ ->
                items.filter { it.state == com.example.model.WorkerExecState.VERIFYING }
                    .forEach { if (it.worker !in sawVerifyingState) sawVerifyingState.add(it.worker) }
            },
            onVerifyStep = { worker, _, after, _ ->
                verifiedOrder.add(worker)
                val qa = com.example.ai.StepQaResult(
                    worker = worker,
                    approved = true,
                    score = 96,
                    summary = "${worker.labelEn} checked (${after.rowCount} rows)",
                    fixesApplied = if (worker == com.example.model.WorkerName.ENTRY) listOf("Trimmed test spaces") else emptyList(),
                    checkedBy = "Built-in Gemini AI"
                )
                val fixChanges = if (worker == com.example.model.WorkerName.ENTRY) {
                    listOf(
                        com.example.model.DataChange(
                            worker = worker,
                            type = "ai_step_autofix",
                            description = "Trimmed test spaces",
                            descriptionEn = "Trimmed test spaces"
                        )
                    )
                } else emptyList()
                com.example.ai.StepQaOutcome(updatedFrame = after, qaResult = qa, fixChanges = fixChanges)
            }
        )
        assertEquals(
            listOf(
                com.example.model.WorkerName.ENTRY,
                com.example.model.WorkerName.CLEANING,
                com.example.model.WorkerName.CHECK
            ),
            verifiedOrder
        )
        assertEquals(verifiedOrder, sawVerifyingState)
        assertEquals(3, out.stepQaResults.size)
        assertTrue(out.stepQaResults.all { it.approved && it.score == 96 })
        assertTrue(out.changes.any { it.type == "ai_step_autofix" })
        assertEquals(selected, out.stepFrames.keys)
    }
}
