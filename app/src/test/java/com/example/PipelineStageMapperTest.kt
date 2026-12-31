package com.example

import com.example.model.AutoPipelineStep
import com.example.model.PipelineStageMapper
import com.example.model.WorkerExecState
import com.example.model.WorkerName
import com.example.model.WorkerProgressItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineStageMapperTest {

    @Test
    fun mapsToExactSevenOrderedSteps() {
        val stages = PipelineStageMapper.mapToStages(
            workerItems = emptyList(),
            rowsIn = 100,
            rowsOut = 100
        )
        assertEquals(7, stages.size)
        assertEquals(
            listOf(
                AutoPipelineStep.UPLOAD,
                AutoPipelineStep.CLEANING,
                AutoPipelineStep.FORMATTING,
                AutoPipelineStep.ANALYSIS,
                AutoPipelineStep.SUMMARY,
                AutoPipelineStep.DASHBOARD,
                AutoPipelineStep.FINAL_FILES
            ),
            stages.map { it.step }
        )
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), stages.map { it.step.number })
    }

    @Test
    fun summarizesChangesRowDeltasAndWarnings() {
        val workers = listOf(
            WorkerProgressItem(
                worker = WorkerName.ENTRY,
                state = WorkerExecState.DONE,
                rowsBefore = 50,
                rowsAfter = 50,
                changesCount = 1
            ),
            WorkerProgressItem(
                worker = WorkerName.CLEANING,
                state = WorkerExecState.DONE,
                rowsBefore = 50,
                rowsAfter = 48,
                changesCount = 4,
                warningsCount = 1
            ),
            WorkerProgressItem(
                worker = WorkerName.FORMATTING,
                state = WorkerExecState.DONE,
                rowsBefore = 48,
                rowsAfter = 48,
                changesCount = 2
            ),
            WorkerProgressItem(
                worker = WorkerName.ANALYSIS,
                state = WorkerExecState.RUNNING,
                rowsBefore = 48,
                rowsAfter = 48
            )
        )
        val stages = PipelineStageMapper.mapToStages(
            workerItems = workers,
            rowsIn = 50,
            rowsOut = 48
        )
        val clean = stages.first { it.step == AutoPipelineStep.CLEANING }
        assertEquals(WorkerExecState.DONE, clean.state)
        assertEquals(4, clean.changesCount)
        assertEquals(1, clean.warningsCount)
        assertTrue(clean.changeSummary.contains("4 changes"))
        assertTrue(clean.changeSummary.contains("50 → 48 (-2)"))
        assertTrue(clean.changeSummary.contains("1 warning"))
        assertEquals(AutoPipelineStep.ANALYSIS, PipelineStageMapper.currentActiveStage(stages))
    }

    @Test
    fun marksSkippedDashboardAndCompletedFinalFiles() {
        val workers = listOf(
            WorkerProgressItem(worker = WorkerName.GRAPH, state = WorkerExecState.SKIPPED),
            WorkerProgressItem(worker = WorkerName.DASHBOARD, state = WorkerExecState.SKIPPED)
        )
        val stages = PipelineStageMapper.mapToStages(
            workerItems = workers,
            rowsIn = 20,
            rowsOut = 20,
            summaryState = WorkerExecState.DONE,
            finalFilesState = WorkerExecState.DONE
        )
        val dashboard = stages.first { it.step == AutoPipelineStep.DASHBOARD }
        val finalFiles = stages.first { it.step == AutoPipelineStep.FINAL_FILES }
        assertEquals(WorkerExecState.SKIPPED, dashboard.state)
        assertEquals(WorkerExecState.DONE, finalFiles.state)
        assertTrue(dashboard.changeSummary.contains("Skipped"))
    }
}
