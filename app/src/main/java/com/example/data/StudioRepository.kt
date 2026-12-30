package com.example.data

import android.content.Context
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import com.example.model.BrandingOptions
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.OutputFormat
import com.example.model.ProjectStatus
import com.example.model.StudioProject
import com.example.model.WarningSeverity
import com.example.model.WorkMode
import com.example.model.WorkerName
import com.example.model.WorkflowStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class StudioRepository(
    private val context: Context,
    private val db: AbbasDatabase,
    val settingsStore: SettingsStore
) {
    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    val projectsFlow: Flow<List<StudioProject>> = db.projectDao().observeAllProjects()
        .map { list -> list.map { it.toDomain() } }

    val promptsFlow: Flow<List<PromptEntity>> = db.promptDao().observePrompts()

    val smartMemoryFlow: Flow<List<SmartMemoryEntity>> = db.smartMemoryDao().observeAll()

    val errorLogsFlow: Flow<List<ErrorLogEntity>> = db.errorLogDao().observeLogs()

    fun observeChanges(projectId: String): Flow<List<DataChange>> =
        db.changeDao().observeChanges(projectId).map { list -> list.map { it.toDomain() } }

    fun observeWarnings(projectId: String): Flow<List<DataWarning>> =
        db.warningDao().observeWarnings(projectId).map { list -> list.map { it.toDomain() } }

    suspend fun getChanges(projectId: String): List<DataChange> =
        db.changeDao().getChangesForProject(projectId).map { it.toDomain() }

    suspend fun getWarnings(projectId: String): List<DataWarning> =
        db.warningDao().getWarningsForProject(projectId).map { it.toDomain() }

    suspend fun upsertProject(project: StudioProject) {
        db.projectDao().upsertProject(project.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun getProjectById(id: String): StudioProject? =
        db.projectDao().getProjectById(id)?.toDomain()

    suspend fun deleteProject(projectId: String) {
        db.changeDao().deleteForProject(projectId)
        db.warningDao().deleteForProject(projectId)
        db.projectDao().deleteProjectById(projectId)
        val cacheDir = File(context.filesDir, "cache/$projectId")
        if (cacheDir.exists()) cacheDir.deleteRecursively()
        val origDir = File(context.filesDir, "originals/$projectId")
        if (origDir.exists()) origDir.deleteRecursively()
        val expDir = File(context.filesDir, "exports/$projectId")
        if (expDir.exists()) expDir.deleteRecursively()
    }

    suspend fun setArchived(projectId: String, archived: Boolean) {
        val status = if (archived) ProjectStatus.ARCHIVED else ProjectStatus.COMPLETED
        db.projectDao().updateArchiveState(projectId, archived, status.name, System.currentTimeMillis())
    }

    suspend fun updateProjectAmount(projectId: String, amountUsd: Double) {
        db.projectDao().updateAmount(projectId, amountUsd.coerceAtLeast(0.0), System.currentTimeMillis())
    }

    suspend fun replaceChanges(projectId: String, changes: List<DataChange>) {
        db.changeDao().deleteForProject(projectId)
        val entities = changes.mapIndexed { idx, c ->
            ChangeEntity(
                id = c.id,
                projectId = projectId,
                worker = c.worker.name,
                type = c.type,
                description = c.description,
                descriptionEn = c.descriptionEn,
                beforeValue = c.before,
                afterValue = c.after,
                reverted = c.reverted,
                sortOrder = idx
            )
        }
        db.changeDao().insertAll(entities)
    }

    suspend fun setChangeReverted(changeId: String, reverted: Boolean) {
        db.changeDao().setReverted(changeId, reverted)
    }

    suspend fun replaceWarnings(projectId: String, warnings: List<DataWarning>) {
        db.warningDao().deleteForProject(projectId)
        val entities = warnings.map { w ->
            WarningEntity(
                id = w.id,
                projectId = projectId,
                worker = w.worker.name,
                severity = w.severity.name,
                message = w.message,
                fixable = w.fixable,
                fixed = w.fixed,
                fixKey = w.fixKey
            )
        }
        db.warningDao().insertAll(entities)
    }

    suspend fun markWarningFixed(warningId: String) {
        db.warningDao().setFixed(warningId, true)
    }

    suspend fun saveFrameCache(projectId: String, tag: String, frame: DataFrame) {
        runCatching {
            val dir = File(context.filesDir, "cache/$projectId").apply { mkdirs() }
            // Streaming CSV cache handles 100k–200k+ rows cleanly with tiny memory footprint
            com.example.data.parsers.CsvParser.writeToFile(File(dir, "$tag.csv"), frame)
            File(dir, "$tag.meta").writeText(frame.sheetName.ifBlank { "Sheet1" }, Charsets.UTF_8)
        }
    }

    suspend fun loadFrameCache(projectId: String, tag: String): DataFrame? {
        return runCatching {
            val dir = File(context.filesDir, "cache/$projectId")
            val csvFile = File(dir, "$tag.csv")
            if (csvFile.exists()) {
                val sheet = File(dir, "$tag.meta").takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim().orEmpty().ifBlank { "Sheet1" }
                return com.example.data.parsers.CsvParser.parseFile(csvFile, sheet)
            }
            // Legacy JSON cache fallback for older saved projects
            val file = File(dir, "$tag.json")
            if (!file.exists()) return null
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val sheet = json.optString("sheetName", "Sheet1")
            val colsArr = json.getJSONArray("columns")
            val cols = (0 until colsArr.length()).map { colsArr.getString(it) }
            val rowsArr = json.getJSONArray("rows")
            val rows = (0 until rowsArr.length()).map { r ->
                val rowArr = rowsArr.getJSONArray(r)
                (0 until rowArr.length()).map { c -> rowArr.optString(c, "") }
            }
            DataFrame(columns = cols, rows = rows, sheetName = sheet)
        }.getOrNull()
    }

    suspend fun findSmartMemory(clientName: String): SmartMemoryEntity? {
        val key = clientName.trim().lowercase()
        if (key.isEmpty()) return null
        return db.smartMemoryDao().findByClient(key)
    }

    suspend fun recordSmartMemory(project: StudioProject) {
        val key = project.clientName.trim().lowercase()
        if (key.isEmpty()) return
        val existing = db.smartMemoryDao().findByClient(key)
        db.smartMemoryDao().upsert(
            SmartMemoryEntity(
                clientKey = key,
                clientDisplayName = project.clientName.trim(),
                preferredReportLanguage = project.reportLanguage,
                preferredFormatsCsv = project.outputFormats.joinToString(",") { it.name },
                preferredWorkMode = project.workMode.name,
                preferredIncludeName = project.branding.includeMyName,
                preferredIncludeLogo = project.branding.includeMyLogo,
                preferredCompanyName = project.branding.clientCompanyName,
                lastInstructions = project.instructions,
                orderCount = (existing?.orderCount ?: 0) + 1,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun resetSmartMemory() {
        db.smartMemoryDao().clearAll()
    }

    suspend fun seedDefaultPromptsIfEmpty() {
        if (db.promptDao().count() > 0) return
        val defaults = listOf(
            PromptEntity(
                id = UUID.randomUUID().toString(),
                title = "Sales Report by City",
                promptText = "Clean duplicates and currencies, then summarize sales by city with top 5 products.",
                languageCode = "en",
                category = "Sales",
                createdAt = System.currentTimeMillis()
            ),
            PromptEntity(
                id = UUID.randomUUID().toString(),
                title = "Clean & Forecast Next 3 Months",
                promptText = "Fix date formats to ISO, remove empty rows, and forecast the next 3 periods with trend charts.",
                languageCode = "en",
                category = "Forecast",
                createdAt = System.currentTimeMillis() - 1000
            ),
            PromptEntity(
                id = UUID.randomUUID().toString(),
                title = "Financial Executive Summary",
                promptText = "Format all amounts as clean numbers, flag negative prices or outliers, and prepare a branded PDF summary.",
                languageCode = "en",
                category = "Finance",
                createdAt = System.currentTimeMillis() - 2000
            ),
            PromptEntity(
                id = UUID.randomUUID().toString(),
                title = "شہر کے حساب سے سیلز رپورٹ",
                promptText = "تمام ڈپلیکیٹ قطاریں ہٹائیں، قیمتیں درست کریں اور شہر کے حساب سے ٹاپ پراڈکٹس کا خلاصہ بنائیں۔",
                languageCode = "ur",
                category = "Sales",
                createdAt = System.currentTimeMillis() - 3000
            )
        )
        db.promptDao().insertAll(defaults)
    }

    suspend fun savePrompt(title: String, text: String, languageCode: String, category: String) {
        db.promptDao().upsertPrompt(
            PromptEntity(
                id = UUID.randomUUID().toString(),
                title = title.trim(),
                promptText = text.trim(),
                languageCode = languageCode,
                category = category.trim().ifEmpty { "General" },
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deletePrompt(id: String) = db.promptDao().deletePrompt(id)

    suspend fun logError(where: String, whatHappened: String, whatToDo: String) {
        runCatching {
            db.errorLogDao().insert(
                ErrorLogEntity(
                    whereOccurred = where.take(120),
                    whatHappened = whatHappened.take(600),
                    whatToDo = whatToDo.take(300),
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearErrorLogs() = db.errorLogDao().clearAll()

    private fun StudioProject.toEntity() = ProjectEntity(
        id = id,
        clientName = clientName,
        fiverrOrderNo = fiverrOrderNo,
        amountUsd = amountUsd,
        status = status.name,
        isArchived = isArchived,
        originalFileName = originalFileName,
        originalFilePath = originalFilePath,
        isDocxTextOnly = isDocxTextOnly,
        docxExtractedText = docxExtractedText,
        selectedSheet = selectedSheet,
        instructions = instructions,
        workMode = workMode.name,
        selectedWorkersCsv = selectedWorkers.joinToString(",") { it.name },
        aiProviderMode = aiProviderMode.name,
        reportLanguage = reportLanguage,
        includeMyName = branding.includeMyName,
        includeMyLogo = branding.includeMyLogo,
        includeMyPicture = branding.includeMyPicture,
        useClientCompany = branding.useClientCompany,
        clientCompanyName = branding.clientCompanyName,
        outputFormatsCsv = outputFormats.joinToString(",") { it.name },
        chartPaletteName = chartPaletteName,
        dashboardTemplateName = dashboardTemplateName,
        domain = domain,
        rowCount = rowCount,
        colCount = colCount,
        qualityScore = qualityScore,
        lastStep = lastStep.name,
        aiNarrative = aiNarrative,
        aiUsedProvider = aiUsedProvider,
        deliveryMessage = deliveryMessage,
        includeMlLab = includeMlLab,
        includeAiAutoFix = includeAiAutoFix,
        includeAiSummary = includeAiSummary,
        includeDataPreviewInPdf = includeDataPreviewInPdf,
        createdAt = createdAt,
        updatedAt = updatedAt,
        completedAt = completedAt
    )

    private fun ProjectEntity.toDomain() = StudioProject(
        id = id,
        clientName = clientName,
        fiverrOrderNo = fiverrOrderNo,
        amountUsd = amountUsd,
        status = runCatching { ProjectStatus.valueOf(status) }.getOrDefault(ProjectStatus.DRAFT),
        isArchived = isArchived,
        originalFileName = originalFileName,
        originalFilePath = originalFilePath,
        isDocxTextOnly = isDocxTextOnly,
        docxExtractedText = docxExtractedText,
        selectedSheet = selectedSheet,
        instructions = instructions,
        workMode = runCatching { WorkMode.valueOf(workMode) }.getOrDefault(WorkMode.WORKERS),
        selectedWorkers = selectedWorkersCsv.split(",")
            .mapNotNull { name -> runCatching { WorkerName.valueOf(name) }.getOrNull() }
            .toSet()
            .ifEmpty { WorkerName.entries.toSet() },
        aiProviderMode = runCatching { AiProviderMode.valueOf(aiProviderMode) }.getOrDefault(AiProviderMode.AUTO),
        reportLanguage = reportLanguage,
        branding = BrandingOptions(
            includeMyName = includeMyName,
            includeMyLogo = includeMyLogo,
            includeMyPicture = includeMyPicture,
            useClientCompany = useClientCompany,
            clientCompanyName = clientCompanyName
        ),
        outputFormats = outputFormatsCsv.split(",")
            .mapNotNull { name -> runCatching { OutputFormat.valueOf(name) }.getOrNull() }
            .toSet()
            .ifEmpty { setOf(OutputFormat.PDF, OutputFormat.EXCEL) },
        chartPaletteName = chartPaletteName,
        dashboardTemplateName = dashboardTemplateName,
        domain = domain,
        rowCount = rowCount,
        colCount = colCount,
        qualityScore = qualityScore,
        lastStep = runCatching { WorkflowStep.valueOf(lastStep) }.getOrDefault(WorkflowStep.NEW_UPLOAD),
        aiNarrative = aiNarrative,
        aiUsedProvider = aiUsedProvider,
        deliveryMessage = deliveryMessage,
        includeMlLab = includeMlLab,
        includeAiAutoFix = includeAiAutoFix,
        includeAiSummary = includeAiSummary,
        includeDataPreviewInPdf = includeDataPreviewInPdf,
        createdAt = createdAt,
        updatedAt = updatedAt,
        completedAt = completedAt
    )

    private fun ChangeEntity.toDomain() = DataChange(
        id = id,
        worker = runCatching { WorkerName.valueOf(worker) }.getOrDefault(WorkerName.CLEANING),
        type = type,
        description = description,
        descriptionEn = descriptionEn,
        before = beforeValue,
        after = afterValue,
        reverted = reverted
    )

    private fun WarningEntity.toDomain() = DataWarning(
        id = id,
        worker = runCatching { WorkerName.valueOf(worker) }.getOrDefault(WorkerName.CHECK),
        severity = runCatching { WarningSeverity.valueOf(severity) }.getOrDefault(WarningSeverity.LOW),
        message = message,
        fixable = fixable,
        fixed = fixed,
        fixKey = fixKey
    )
}
