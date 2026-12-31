package com.example.model

import com.example.workers.MlLabReport
import java.util.UUID

enum class ColumnType(val labelEn: String, val labelUr: String) {
    TEXT("text", "ٹیکسٹ"),
    NUMBER("number", "نمبر"),
    CURRENCY("currency", "کرنسی"),
    DATE("date", "تاریخ"),
    BOOLEAN("boolean", "ہاں/نہیں"),
    EMPTY("empty", "خالی")
}

data class DataFrame(
    val columns: List<String>,
    val rows: List<List<String>>,
    val sheetName: String = "Sheet1",
    val columnTypes: Map<String, ColumnType> = emptyMap()
) {
    val rowCount: Int get() = rows.size
    val colCount: Int get() = columns.size

    fun deepCopy(): DataFrame = DataFrame(
        columns = columns.toList(),
        rows = rows.map { it.toList() },
        sheetName = sheetName,
        columnTypes = columnTypes.toMap()
    )

    companion object {
        val EMPTY = DataFrame(emptyList(), emptyList())
    }
}

enum class WorkerName(val labelEn: String, val labelUr: String, val shortDesc: String) {
    ENTRY("Entry Worker", "انٹری ورکر", "Trim, headers, blank edge rows"),
    CLEANING("Cleaning Worker", "کلیننگ ورکر", "Duplicates, empty cells, anomalies"),
    FORMATTING("Formatting Worker", "فارمیٹنگ ورکر", "ISO dates, currencies, casing"),
    ANALYSIS("Analysis Worker", "تجزیہ ورکر", "Totals, top 10, trend, groups"),
    STATISTICS("Statistics Worker", "شماریات ورکر", "Mean, median, std dev, growth"),
    GRAPH("Graph Worker", "گراف ورکر", "Auto Line/Bar/Pie/Scatter charts"),
    DASHBOARD("Dashboard Worker", "ڈیش بورڈ ورکر", "4 KPIs, charts, summary table"),
    PREDICTION("Prediction Worker", "پیشگوئی ورکر", "Linear regression & MA forecast"),
    CHECK("Check Worker", "چیک ورکر", "Final integrity & NaN checks")
}

enum class WarningSeverity { INFO, LOW, MEDIUM, HIGH }

data class DataChange(
    val id: String = UUID.randomUUID().toString(),
    val worker: WorkerName,
    val type: String,
    val description: String,
    val descriptionEn: String,
    val before: String = "",
    val after: String = "",
    val reverted: Boolean = false
)

data class DataWarning(
    val id: String = UUID.randomUUID().toString(),
    val worker: WorkerName,
    val severity: WarningSeverity,
    val message: String,
    val fixable: Boolean = false,
    val fixed: Boolean = false,
    val fixKey: String = ""
)

data class WorkerResult(
    val output: DataFrame,
    val changes: List<DataChange>,
    val logs: List<String>,
    val warnings: List<DataWarning>,
    val analysis: AnalysisSummary? = null,
    val stats: List<ColumnStats> = emptyList(),
    val charts: List<ChartSpec> = emptyList(),
    val dashboard: DashboardData? = null,
    val prediction: ForecastResult? = null
)

data class ColumnStats(
    val column: String,
    val count: Int,
    val sum: Double,
    val mean: Double,
    val median: Double,
    val min: Double,
    val max: Double,
    val stdDev: Double,
    val growthPercent: Double? = null,
    val periodChanges: List<Double> = emptyList()
)

data class RankedItem(
    val label: String,
    val value: Double,
    val sharePercent: Double
)

data class AnalysisSummary(
    val domain: String,
    val totals: Map<String, Double>,
    val topItemsByCategory: Map<String, List<RankedItem>>,
    val bestPerformer: String,
    val worstPerformer: String,
    val trendDirection: String,
    val primaryNumericColumn: String?,
    val primaryCategoryColumn: String?,
    val primaryDateColumn: String?,
    val insights: List<String>
)

enum class ChartType { LINE, BAR, PIE, SCATTER }

data class ChartPoint(
    val label: String,
    val x: Double,
    val y: Double
)

data class ChartSpec(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val type: ChartType,
    val xLabel: String,
    val yLabel: String,
    val points: List<ChartPoint>,
    val impactScore: Int = 50
)

data class KpiCard(
    val title: String,
    val value: String,
    val subtitle: String,
    val isPositive: Boolean = true
)

data class DashboardData(
    val kpis: List<KpiCard>,
    val featuredChartIds: List<String>,
    val summaryTableColumns: List<String>,
    val summaryTableRows: List<List<String>>
)

enum class ConfidenceLevel(val label: String) {
    LOW("Low"), MEDIUM("Medium"), HIGH("High")
}

data class ForecastPoint(
    val periodLabel: String,
    val actual: Double? = null,
    val predicted: Double? = null,
    val movingAvg3: Double? = null,
    val movingAvg6: Double? = null
)

data class ForecastResult(
    val dateColumn: String,
    val valueColumn: String,
    val slope: Double,
    val intercept: Double,
    val rSquared: Double,
    val confidence: ConfidenceLevel,
    val series: List<ForecastPoint>,
    val forecasts: List<Pair<String, Double>>
)

data class WorkerOptions(
    val languageCode: String = "en",
    val removeDuplicates: Boolean = true,
    val fixPricesAndDates: Boolean = true,
    val fillEmptyCells: Boolean = false,
    val dropEmptyRowsCols: Boolean = true,
    val clientInstructions: String = "",
    val forecastPeriods: Int = 3
)

enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    ARCHIVED("Archived")
}

enum class WorkMode { WORKERS, PREMIUM, FULL_AI }

enum class AiProviderMode(val label: String) {
    AUTO("Free Auto: Gemini AI + Local ML"),
    GEMINI("Built-in Gemini AI (Free, No Key)"),
    OPENAI("OpenAI / ChatGPT (API Key)"),
    DEEPSEEK("DeepSeek (API Key)"),
    CLAUDE("Claude (API Key)"),
    NONE("100% Offline (Local ML Only)")
}

enum class ActiveAiProvider(val displayName: String, val badge: String, val isFree: Boolean, val keyUrl: String) {
    GEMINI("GEMINI", "FREE", true, "aistudio.google.com"),
    OPENAI("OPENAI (CHATGPT)", "BYO KEY", false, "platform.openai.com"),
    DEEPSEEK("DEEPSEEK", "BYO KEY", false, "platform.deepseek.com"),
    CLAUDE("CLAUDE", "BYO KEY", false, "console.anthropic.com")
}

enum class OutputFormat(val extension: String, val mimeType: String, val displayName: String) {
    WORD("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word"),
    PDF("pdf", "application/pdf", "PDF"),
    EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel"),
    CSV("csv", "text/csv", "CSV")
}

data class BrandingOptions(
    val includeMyName: Boolean = false,
    val includeMyLogo: Boolean = false,
    val includeMyPicture: Boolean = false,
    val useClientCompany: Boolean = false,
    val clientCompanyName: String = ""
) {
    val anyBrandingEnabled: Boolean
        get() = includeMyName || includeMyLogo || includeMyPicture || (useClientCompany && clientCompanyName.isNotBlank())
}

data class DataSummary(
    val rowCount: Int,
    val colCount: Int,
    val domain: String,
    val columns: List<Pair<String, ColumnType>>,
    val emptyCells: Int,
    val duplicateRows: Int,
    val badlyFormattedPrices: Int,
    val badlyFormattedDates: Int,
    val qualityScore: Int,
    val suggestedPriceUsd: Int
)

enum class WorkflowStep {
    NONE,
    NEW_CLIENT,
    NEW_UPLOAD,
    NEW_SUMMARY,
    NEW_INSTRUCTIONS,
    CUSTOMIZE,
    PROCESSING,
    REVIEW,
    EXPORT
}

data class AiSuggestionItem(
    val id: String,
    val labelEn: String,
    val labelUr: String,
    val selected: Boolean,
    val isCore: Boolean = true,
    val mappedWorker: WorkerName? = null
)

enum class ExportMode { COMBINED_SINGLE, SEPARATE_BY_STEP }

data class ExportConfig(
    val mode: ExportMode = ExportMode.COMBINED_SINGLE,
    val formats: Set<OutputFormat> = setOf(OutputFormat.PDF, OutputFormat.EXCEL),
    val customTitle: String = "",
    val customSubtitle: String = "",
    val customAuthor: String = "",
    val whiteLabelClean: Boolean = true,
    val includeOrderNumber: Boolean = false,
    val fullDataExport: Boolean = true,
    val pdfIncludeDashboard: Boolean = true,
    val pdfIncludeNarrative: Boolean = true,
    val pdfIncludeStats: Boolean = true,
    val pdfIncludeCharts: Boolean = true,
    val pdfIncludeForecast: Boolean = true,
    val pdfIncludeMl: Boolean = false,
    val pdfIncludeDataTable: Boolean = true,
    val pdfIncludeChangeLog: Boolean = false
) {
    val isDataOnlyPdf: Boolean
        get() = pdfIncludeDataTable &&
            !pdfIncludeDashboard &&
            !pdfIncludeNarrative &&
            !pdfIncludeStats &&
            !pdfIncludeCharts &&
            !pdfIncludeForecast &&
            !pdfIncludeMl &&
            !pdfIncludeChangeLog

    val isDashboardOnly: Boolean
        get() = pdfIncludeDashboard &&
            !pdfIncludeDataTable &&
            !pdfIncludeNarrative

    val isSummaryOnly: Boolean
        get() = pdfIncludeNarrative &&
            !pdfIncludeDataTable &&
            !pdfIncludeDashboard

    val isAllThreeCore: Boolean
        get() = pdfIncludeDataTable && pdfIncludeNarrative && pdfIncludeDashboard

    companion object {
        fun presetAllThree(base: ExportConfig): ExportConfig = base.copy(
            pdfIncludeDataTable = true,
            pdfIncludeNarrative = true,
            pdfIncludeDashboard = true,
            pdfIncludeStats = true,
            pdfIncludeCharts = true,
            pdfIncludeForecast = true,
            pdfIncludeMl = false,
            pdfIncludeChangeLog = false
        )

        fun presetDataOnly(base: ExportConfig): ExportConfig = base.copy(
            pdfIncludeDataTable = true,
            pdfIncludeNarrative = false,
            pdfIncludeDashboard = false,
            pdfIncludeStats = false,
            pdfIncludeCharts = false,
            pdfIncludeForecast = false,
            pdfIncludeMl = false,
            pdfIncludeChangeLog = false
        )

        fun presetDashboardOnly(base: ExportConfig): ExportConfig = base.copy(
            pdfIncludeDataTable = false,
            pdfIncludeNarrative = false,
            pdfIncludeDashboard = true,
            pdfIncludeStats = false,
            pdfIncludeCharts = true,
            pdfIncludeForecast = false,
            pdfIncludeMl = false,
            pdfIncludeChangeLog = false
        )

        fun presetSummaryOnly(base: ExportConfig): ExportConfig = base.copy(
            pdfIncludeDataTable = false,
            pdfIncludeNarrative = true,
            pdfIncludeDashboard = false,
            pdfIncludeStats = true,
            pdfIncludeCharts = false,
            pdfIncludeForecast = false,
            pdfIncludeMl = false,
            pdfIncludeChangeLog = false
        )
    }
}

data class ExportedFileInfo(
    val format: OutputFormat,
    val filePath: String,
    val fileName: String,
    val sizeBytes: Long,
    val stepLabel: String = ""
)

data class AppSettings(
    val darkMode: Boolean = false,
    val languageCode: String = "en",
    val aiProviderMode: AiProviderMode = AiProviderMode.AUTO,
    val autoFallback: Boolean = true,
    val geminiKey: String = "",
    val openaiKey: String = "",
    val deepseekKey: String = "",
    val claudeKey: String = "",
    val geminiConnected: Boolean = false,
    val openaiConnected: Boolean = false,
    val deepseekConnected: Boolean = false,
    val claudeConnected: Boolean = false,
    val myName: String = "Qari Muhammad Abbas",
    val myLogoUri: String = "",
    val myPictureUri: String = "",
    val fontScale: Float = 1.0f
)

data class MidWorkPrompt(
    val id: String,
    val messageEn: String,
    val messageUr: String,
    val actionKey: String
)

data class WorkerProgressItem(
    val worker: WorkerName,
    val state: WorkerExecState = WorkerExecState.PENDING,
    val summary: String = "",
    val qaStatus: String = "",
    val qaApproved: Boolean? = null,
    val qaScore: Int? = null,
    val qaCheckedBy: String = "",
    val qaFixesApplied: List<String> = emptyList(),
    val changesCount: Int = 0,
    val rowsBefore: Int = 0,
    val rowsAfter: Int = 0,
    val warningsCount: Int = 0
)

enum class WorkerExecState { PENDING, RUNNING, VERIFYING, DONE, SKIPPED, FAILED }

data class StudioProject(
    val id: String = UUID.randomUUID().toString(),
    val clientName: String,
    val fiverrOrderNo: String = "",
    val amountUsd: Double = 0.0,
    val status: ProjectStatus = ProjectStatus.DRAFT,
    val isArchived: Boolean = false,
    val originalFileName: String = "",
    val originalFilePath: String = "",
    val isDocxTextOnly: Boolean = false,
    val docxExtractedText: String = "",
    val selectedSheet: String = "",
    val instructions: String = "",
    val workMode: WorkMode = WorkMode.WORKERS,
    val selectedWorkers: Set<WorkerName> = WorkerName.entries.toSet(),
    val aiProviderMode: AiProviderMode = AiProviderMode.AUTO,
    val reportLanguage: String = "en",
    val branding: BrandingOptions = BrandingOptions(),
    val outputFormats: Set<OutputFormat> = setOf(OutputFormat.PDF, OutputFormat.EXCEL),
    val chartPaletteName: String = "INDIGO",
    val dashboardTemplateName: String = "AUTO",
    val domain: String = "General",
    val rowCount: Int = 0,
    val colCount: Int = 0,
    val qualityScore: Int = 0,
    val lastStep: WorkflowStep = WorkflowStep.NEW_UPLOAD,
    val aiNarrative: String = "",
    val aiUsedProvider: String = "Offline Template",
    val deliveryMessage: String = "",
    val includeMlLab: Boolean = false,
    val includeAiAutoFix: Boolean = true,
    val includeAiSummary: Boolean = false,
    val includeDataPreviewInPdf: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)

data class PipelineOutput(
    val beforeFrame: DataFrame,
    val afterFrame: DataFrame,
    val changes: List<DataChange>,
    val warnings: List<DataWarning>,
    val logs: List<String>,
    val analysis: AnalysisSummary? = null,
    val stats: List<ColumnStats> = emptyList(),
    val charts: List<ChartSpec> = emptyList(),
    val dashboard: DashboardData? = null,
    val prediction: ForecastResult? = null,
    val mlReport: MlLabReport? = null,
    val stepQaResults: List<com.example.ai.StepQaResult> = emptyList(),
    val finalQaReport: com.example.ai.FinalQaReport? = null,
    val stepFrames: Map<WorkerName, DataFrame> = emptyMap(),
    val accuracyReport: com.example.workers.AccuracyAuditReport? = null
)
