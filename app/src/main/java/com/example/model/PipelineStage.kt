package com.example.model

/**
 * Exact 7-step automatic client pipeline shown to the user:
 * Upload file -> Cleaning -> Formatting -> Analysis -> Summary -> Dashboard -> Final Files.
 * Maps cleanly onto the existing WorkerPipeline without changing WorkerName enums.
 */
enum class AutoPipelineStep(
    val number: Int,
    val labelEn: String,
    val labelUr: String
) {
    UPLOAD(1, "Upload file", "فائل اپلوڈ"),
    CLEANING(2, "Cleaning", "کلیننگ"),
    FORMATTING(3, "Formatting", "فارمیٹنگ"),
    ANALYSIS(4, "Analysis", "تجزیہ"),
    SUMMARY(5, "Summary", "خلاصہ"),
    DASHBOARD(6, "Dashboard", "ڈیش بورڈ"),
    FINAL_FILES(7, "Final Files", "آخری فائلیں")
}

data class StageProgressItem(
    val step: AutoPipelineStep,
    val state: WorkerExecState = WorkerExecState.PENDING,
    val changeSummary: String = "",
    val rowsBefore: Int = 0,
    val rowsAfter: Int = 0,
    val changesCount: Int = 0,
    val warningsCount: Int = 0
)

object PipelineStageMapper {

    fun mapToStages(
        workerItems: List<WorkerProgressItem>,
        rowsIn: Int,
        rowsOut: Int,
        autoRepairNote: String = "",
        autoRepairChanges: Int = 0,
        summaryState: WorkerExecState = WorkerExecState.PENDING,
        summaryNote: String = "",
        finalFilesState: WorkerExecState = WorkerExecState.PENDING,
        finalFilesNote: String = "",
        isUrdu: Boolean = false
    ): List<StageProgressItem> {
        val byWorker = workerItems.associateBy { it.worker }

        fun aggregateWorkers(
            step: AutoPipelineStep,
            workers: List<WorkerName>,
            extraChanges: Int = 0,
            extraNote: String = ""
        ): StageProgressItem {
            val matched = workers.mapNotNull { byWorker[it] }
            if (matched.isEmpty()) {
                return StageProgressItem(
                    step = step,
                    state = WorkerExecState.PENDING,
                    rowsBefore = rowsIn,
                    rowsAfter = rowsOut
                )
            }
            val active = matched.filter { it.state != WorkerExecState.SKIPPED }
            val state = when {
                active.isEmpty() -> WorkerExecState.SKIPPED
                active.any { it.state == WorkerExecState.FAILED } -> WorkerExecState.FAILED
                active.any { it.state == WorkerExecState.VERIFYING } -> WorkerExecState.VERIFYING
                active.any { it.state == WorkerExecState.RUNNING } -> WorkerExecState.RUNNING
                active.all { it.state == WorkerExecState.DONE } -> WorkerExecState.DONE
                active.any { it.state == WorkerExecState.DONE } -> WorkerExecState.RUNNING
                else -> WorkerExecState.PENDING
            }
            val totalChanges = matched.sumOf { it.changesCount } + extraChanges
            val totalWarnings = matched.sumOf { it.warningsCount }
            val firstBefore = active.firstOrNull { it.rowsBefore > 0 }?.rowsBefore ?: rowsIn
            val lastAfter = active.lastOrNull { it.state == WorkerExecState.DONE && it.rowsAfter >= 0 }?.rowsAfter ?: rowsOut

            val note = when {
                state == WorkerExecState.SKIPPED ->
                    if (isUrdu) "اس آرڈر میں منتخب نہیں" else "Skipped for this order"
                state == WorkerExecState.RUNNING ->
                    if (isUrdu) "جاری ہے..." else "Running..."
                state == WorkerExecState.VERIFYING ->
                    if (isUrdu) "کوالٹی چیک جاری..." else "Checking accuracy..."
                state == WorkerExecState.DONE -> buildDoneSummary(
                    step = step,
                    totalChanges = totalChanges,
                    totalWarnings = totalWarnings,
                    rowsBefore = firstBefore,
                    rowsAfter = lastAfter,
                    workerNote = matched.firstOrNull { it.summary.isNotBlank() }?.summary.orEmpty(),
                    extraNote = extraNote,
                    isUrdu = isUrdu
                )
                else -> extraNote
            }

            return StageProgressItem(
                step = step,
                state = state,
                changeSummary = note,
                rowsBefore = firstBefore,
                rowsAfter = lastAfter,
                changesCount = totalChanges,
                warningsCount = totalWarnings
            )
        }

        val uploadStage = aggregateWorkers(
            step = AutoPipelineStep.UPLOAD,
            workers = listOf(WorkerName.ENTRY)
        ).let { base ->
            if (base.state == WorkerExecState.SKIPPED || base.state == WorkerExecState.PENDING) {
                if (rowsIn > 0) {
                    base.copy(
                        state = WorkerExecState.DONE,
                        changeSummary = if (isUrdu) "اصل فائل محفوظ • $rowsIn قطاریں لوڈ" else "Original locked • $rowsIn rows loaded",
                        rowsBefore = rowsIn,
                        rowsAfter = rowsIn
                    )
                } else base
            } else base
        }

        val cleaningStage = aggregateWorkers(
            step = AutoPipelineStep.CLEANING,
            workers = listOf(WorkerName.CLEANING),
            extraChanges = autoRepairChanges,
            extraNote = autoRepairNote
        )

        val formattingStage = aggregateWorkers(
            step = AutoPipelineStep.FORMATTING,
            workers = listOf(WorkerName.FORMATTING)
        )

        val analysisStage = aggregateWorkers(
            step = AutoPipelineStep.ANALYSIS,
            workers = listOf(WorkerName.ANALYSIS, WorkerName.STATISTICS, WorkerName.PREDICTION, WorkerName.CHECK)
        )

        val summaryStage = StageProgressItem(
            step = AutoPipelineStep.SUMMARY,
            state = summaryState,
            changeSummary = summaryNote.ifBlank {
                when (summaryState) {
                    WorkerExecState.RUNNING -> if (isUrdu) "خلاصہ اور آڈٹ لکھا جا رہا ہے..." else "Writing summary & QA sign-off..."
                    WorkerExecState.DONE -> if (isUrdu) "خلاصہ تیار" else "Summary ready"
                    WorkerExecState.SKIPPED -> if (isUrdu) "بنیادی خلاصہ تیار" else "Basic summary only"
                    else -> ""
                }
            },
            rowsBefore = rowsOut,
            rowsAfter = rowsOut
        )

        val dashboardStage = aggregateWorkers(
            step = AutoPipelineStep.DASHBOARD,
            workers = listOf(WorkerName.GRAPH, WorkerName.DASHBOARD)
        )

        val finalStage = StageProgressItem(
            step = AutoPipelineStep.FINAL_FILES,
            state = finalFilesState,
            changeSummary = finalFilesNote.ifBlank {
                when (finalFilesState) {
                    WorkerExecState.DONE -> if (isUrdu) "ڈیٹا، خلاصہ اور ڈیش بورڈ تیار" else "Analyzed data, summary & dashboard ready"
                    WorkerExecState.RUNNING -> if (isUrdu) "آخری چیک جاری..." else "Preparing final deliverables..."
                    else -> ""
                }
            },
            rowsBefore = rowsIn,
            rowsAfter = rowsOut,
            changesCount = workerItems.sumOf { it.changesCount } + autoRepairChanges,
            warningsCount = workerItems.sumOf { it.warningsCount }
        )

        return listOf(
            uploadStage,
            cleaningStage,
            formattingStage,
            analysisStage,
            summaryStage,
            dashboardStage,
            finalStage
        )
    }

    fun currentActiveStage(stages: List<StageProgressItem>): AutoPipelineStep {
        val running = stages.firstOrNull {
            it.state == WorkerExecState.RUNNING || it.state == WorkerExecState.VERIFYING
        }
        if (running != null) return running.step
        val pending = stages.firstOrNull { it.state == WorkerExecState.PENDING }
        if (pending != null) return pending.step
        return AutoPipelineStep.FINAL_FILES
    }

    fun formatRowDelta(rowsBefore: Int, rowsAfter: Int, isUrdu: Boolean = false): String {
        if (rowsBefore <= 0 && rowsAfter <= 0) return ""
        return if (rowsBefore == rowsAfter) {
            if (isUrdu) "$rowsAfter قطاریں محفوظ" else "$rowsAfter rows kept"
        } else {
            val diff = rowsAfter - rowsBefore
            val sign = if (diff > 0) "+" else ""
            if (isUrdu) "$rowsBefore → $rowsAfter ($sign$diff)" else "$rowsBefore → $rowsAfter ($sign$diff)"
        }
    }

    private fun buildDoneSummary(
        step: AutoPipelineStep,
        totalChanges: Int,
        totalWarnings: Int,
        rowsBefore: Int,
        rowsAfter: Int,
        workerNote: String,
        extraNote: String,
        isUrdu: Boolean
    ): String {
        if (extraNote.isNotBlank()) return extraNote
        val parts = mutableListOf<String>()
        if (step == AutoPipelineStep.UPLOAD) {
            parts.add(if (isUrdu) "اصل فائل محفوظ" else "Original safe")
        }
        if (totalChanges > 0) {
            parts.add(
                if (isUrdu) "$totalChanges تبدیلیاں"
                else if (totalChanges == 1) "1 change" else "$totalChanges changes"
            )
        } else if (rowsBefore == rowsAfter && step != AutoPipelineStep.UPLOAD) {
            parts.add(if (isUrdu) "کوئی تبدیلی ضروری نہیں" else "No edits needed")
        }
        if (rowsBefore > 0 && rowsBefore != rowsAfter) {
            parts.add(formatRowDelta(rowsBefore, rowsAfter, isUrdu))
        }
        if (totalWarnings > 0) {
            parts.add(
                if (isUrdu) "$totalWarnings انتباہ"
                else if (totalWarnings == 1) "1 warning" else "$totalWarnings warnings"
            )
        }
        return if (parts.isNotEmpty()) parts.joinToString(" • ") else workerNote.ifBlank {
            if (isUrdu) "مکمل" else "Done"
        }
    }
}
