package com.example.ai

import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.WorkerName

data class StepQaResult(
    val worker: WorkerName,
    val approved: Boolean,
    val score: Int,
    val summary: String,
    val issues: List<String> = emptyList(),
    val fixesApplied: List<String> = emptyList(),
    val checkedBy: String = "Local Audit Engine",
    val usedCloudGemini: Boolean = false
)

data class StepQaOutcome(
    val updatedFrame: DataFrame,
    val qaResult: StepQaResult,
    val fixChanges: List<DataChange> = emptyList()
)

data class FinalQaReport(
    val approved: Boolean,
    val overallScore: Int,
    val grade: String,
    val verdictSummary: String,
    val checkedStepsCount: Int,
    val approvedStepsCount: Int,
    val warningsCount: Int,
    val totalAutoFixesCount: Int = 0,
    val clientReadinessNotes: List<String> = emptyList(),
    val checkedBy: String = "Local Audit Engine",
    val usedCloudGemini: Boolean = false,
    val checkedAtMs: Long = System.currentTimeMillis()
)
