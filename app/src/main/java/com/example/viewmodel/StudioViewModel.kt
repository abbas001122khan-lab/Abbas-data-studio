package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AbbasDataStudioApp
import com.example.ai.AiDataScientist
import com.example.ai.AiService
import com.example.ai.DashboardImageMatcher
import com.example.ai.DashboardMatchUiState
import com.example.ai.DataScientistReport
import com.example.ai.GeminiQaGate
import com.example.ai.StepQaResult
import com.example.data.ErrorLogEntity
import com.example.data.PromptEntity
import com.example.data.SmartMemoryEntity
import com.example.data.StudioRepository
import com.example.data.parsers.FileIntakeManager
import com.example.data.parsers.IntakeParseResult
import com.example.data.parsers.SavedOriginalFile
import com.example.export.ExportManager
import com.example.model.ActiveAiProvider
import com.example.model.AiProviderMode
import com.example.model.AiSuggestionItem
import com.example.model.AppSettings
import com.example.model.BrandingOptions
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataSummary
import com.example.model.DataWarning
import com.example.model.ExportConfig
import com.example.model.ExportMode
import com.example.model.ExportedFileInfo
import com.example.model.OutputFormat
import com.example.model.PipelineOutput
import com.example.model.ProjectStatus
import com.example.model.StudioProject
import com.example.model.WorkMode
import com.example.model.AutoPipelineStep
import com.example.model.PipelineStageMapper
import com.example.model.StageProgressItem
import com.example.model.WorkerExecState
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.model.WorkerProgressItem
import com.example.model.WorkflowStep
import com.example.workers.ProblemFixer
import com.example.workers.ValueParsers
import com.example.workers.WorkerPipeline
import com.example.ui.screens.AiChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class MainTab { HOME, PROJECTS, EARNINGS, SETTINGS }

data class StudioError(
    val where: String,
    val whatHappened: String,
    val whatToDo: String
)

data class ProcessUiState(
    val progress: Float = 0f,
    val items: List<WorkerProgressItem> = emptyList(),
    val logs: List<String> = emptyList(),
    val isRunning: Boolean = false,
    val qaGateBanner: String = "",
    val stages: List<StageProgressItem> = emptyList(),
    val currentStage: AutoPipelineStep = AutoPipelineStep.UPLOAD,
    val totalChangesCount: Int = 0,
    val rowsIn: Int = 0,
    val rowsOut: Int = 0
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val repo: StudioRepository = (application as AbbasDataStudioApp).repository

    val settings: StateFlow<AppSettings> = repo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val projects: StateFlow<List<StudioProject>> = repo.projectsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val prompts: StateFlow<List<PromptEntity>> = repo.promptsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smartMemory: StateFlow<List<SmartMemoryEntity>> = repo.smartMemoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val errorLogs: StateFlow<List<ErrorLogEntity>> = repo.errorLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _showSplash = MutableStateFlow(true)
    val showSplash: StateFlow<Boolean> = _showSplash.asStateFlow()

    private val _activeTab = MutableStateFlow(MainTab.HOME)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _workflowStep = MutableStateFlow(WorkflowStep.NONE)
    val workflowStep: StateFlow<WorkflowStep> = _workflowStep.asStateFlow()

    private val _activeProject = MutableStateFlow<StudioProject?>(null)
    val activeProject: StateFlow<StudioProject?> = _activeProject.asStateFlow()

    private val _intakeResult = MutableStateFlow<IntakeParseResult?>(null)
    val intakeResult: StateFlow<IntakeParseResult?> = _intakeResult.asStateFlow()

    private val _dataSummary = MutableStateFlow<DataSummary?>(null)
    val dataSummary: StateFlow<DataSummary?> = _dataSummary.asStateFlow()

    private val _returningMemory = MutableStateFlow<SmartMemoryEntity?>(null)
    val returningMemory: StateFlow<SmartMemoryEntity?> = _returningMemory.asStateFlow()

    private val _aiSuggestions = MutableStateFlow<List<AiSuggestionItem>>(emptyList())
    val aiSuggestions: StateFlow<List<AiSuggestionItem>> = _aiSuggestions.asStateFlow()

    private val _processState = MutableStateFlow(ProcessUiState())
    val processState: StateFlow<ProcessUiState> = _processState.asStateFlow()

    private val _pipelineOutput = MutableStateFlow<PipelineOutput?>(null)
    val pipelineOutput: StateFlow<PipelineOutput?> = _pipelineOutput.asStateFlow()

    private val _activeChanges = MutableStateFlow<List<DataChange>>(emptyList())
    val activeChanges: StateFlow<List<DataChange>> = _activeChanges.asStateFlow()

    private val _activeWarnings = MutableStateFlow<List<DataWarning>>(emptyList())
    val activeWarnings: StateFlow<List<DataWarning>> = _activeWarnings.asStateFlow()

    private val _exportedFiles = MutableStateFlow<List<ExportedFileInfo>>(emptyList())
    val exportedFiles: StateFlow<List<ExportedFileInfo>> = _exportedFiles.asStateFlow()

    private val _exportConfig = MutableStateFlow(ExportConfig())
    val exportConfig: StateFlow<ExportConfig> = _exportConfig.asStateFlow()

    private val _showExportSetupDialog = MutableStateFlow(false)
    val showExportSetupDialog: StateFlow<Boolean> = _showExportSetupDialog.asStateFlow()

    private var lastExportProjectId: String? = null

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _dashboardMatchState = MutableStateFlow<DashboardMatchUiState>(DashboardMatchUiState.Idle)
    val dashboardMatchState: StateFlow<DashboardMatchUiState> = _dashboardMatchState.asStateFlow()

    private val _aiOfflineBannerVisible = MutableStateFlow(false)
    val aiOfflineBannerVisible: StateFlow<Boolean> = _aiOfflineBannerVisible.asStateFlow()

    private val _testingProvider = MutableStateFlow<ActiveAiProvider?>(null)
    val testingProvider: StateFlow<ActiveAiProvider?> = _testingProvider.asStateFlow()

    private val _providerTestMessage = MutableStateFlow<Map<ActiveAiProvider, String>>(emptyMap())
    val providerTestMessage: StateFlow<Map<ActiveAiProvider, String>> = _providerTestMessage.asStateFlow()

    private val _showAssistantSheet = MutableStateFlow(false)
    val showAssistantSheet: StateFlow<Boolean> = _showAssistantSheet.asStateFlow()

    private val _assistantMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val assistantMessages: StateFlow<List<AiChatMessage>> = _assistantMessages.asStateFlow()

    private val _assistantGenerating = MutableStateFlow(false)
    val assistantGenerating: StateFlow<Boolean> = _assistantGenerating.asStateFlow()

    private val _dataScientistReport = MutableStateFlow<DataScientistReport?>(null)
    val dataScientistReport: StateFlow<DataScientistReport?> = _dataScientistReport.asStateFlow()

    private val _aiRepairRunning = MutableStateFlow(false)
    val aiRepairRunning: StateFlow<Boolean> = _aiRepairRunning.asStateFlow()

    private val _currentError = MutableStateFlow<StudioError?>(null)
    val currentError: StateFlow<StudioError?> = _currentError.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents = _toastEvents.asSharedFlow()

    private var pipelineJob: Job? = null
    @Volatile
    private var pipelineCancelled = false
    private var rawBeforeFrame: DataFrame = DataFrame.EMPTY

    fun openAssistant() {
        _showAssistantSheet.value = true
    }

    fun closeAssistant() {
        _showAssistantSheet.value = false
    }

    fun clearAssistantChat() {
        _assistantMessages.value = emptyList()
    }

    fun askAiAssistant(userPrompt: String) {
        if (userPrompt.isBlank() || _assistantGenerating.value) return
        val userMsg = AiChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = userPrompt.trim()
        )
        val botMsgId = UUID.randomUUID().toString()
        val placeholderBot = AiChatMessage(
            id = botMsgId,
            isUser = false,
            text = "",
            isStreaming = true
        )
        _assistantMessages.value = _assistantMessages.value + userMsg + placeholderBot
        _assistantGenerating.value = true

        viewModelScope.launch {
            try {
                val proj = _activeProject.value
                val out = _pipelineOutput.value
                val lowerPrompt = userPrompt.trim().lowercase()
                val looksLikeFixCommand = proj != null && out != null && listOf(
                    "fix", "clean", "repair", "standardize", "merge", "rename", "remove", "drop",
                    "fill", "replace", "correct", "typo", "outlier", "duplicate", "missing", "negative",
                    "درست", "صاف", "ہٹا", "بھر", "تبدیل", "نام بدل", "ڈپلیکیٹ", "خالی", "غلطی", "ٹھیک"
                ).any { lowerPrompt.contains(it) }

                if (looksLikeFixCommand && proj != null && out != null) {
                    val isUrdu = settings.value.languageCode == "ur"
                    val res = withContext(Dispatchers.Default) {
                        AiDataScientist.analyzeAndAutoFix(
                            frame = out.afterFrame,
                            fileName = proj.originalFileName,
                            instructions = userPrompt.trim(),
                            isUrdu = isUrdu,
                            useCloudGemini = proj.aiProviderMode != AiProviderMode.NONE,
                            customOnlyCommand = true,
                            settings = settings.value,
                            requestedMode = proj.aiProviderMode
                        )
                    }
                    if (res.changes.isNotEmpty()) {
                        val mergedChanges = res.changes + _activeChanges.value
                        val mergedWarnings = (res.warnings + _activeWarnings.value).distinctBy { it.message }
                        val updatedOutput = runFastReconstructAnalytics(
                            before = out.beforeFrame,
                            after = res.updatedFrame,
                            changes = mergedChanges,
                            warnings = mergedWarnings,
                            project = proj
                        )
                        val updatedProj = proj.copy(
                            domain = updatedOutput.analysis?.domain ?: proj.domain,
                            rowCount = res.updatedFrame.rowCount,
                            colCount = res.updatedFrame.colCount,
                            qualityScore = res.report.healthScoreAfter
                        )
                        _pipelineOutput.value = updatedOutput
                        _activeChanges.value = mergedChanges
                        _activeWarnings.value = mergedWarnings
                        _dataScientistReport.value = res.report
                        _activeProject.value = updatedProj
                        repo.upsertProject(updatedProj)
                        repo.replaceChanges(updatedProj.id, mergedChanges)
                        repo.replaceWarnings(updatedProj.id, mergedWarnings)
                        repo.saveFrameCache(updatedProj.id, "after", res.updatedFrame)
                    } else {
                        _dataScientistReport.value = res.report
                    }
                    val replyText = buildString {
                        appendLine(if (isUrdu) res.report.summaryUr else res.report.summaryEn)
                        if (res.changes.isNotEmpty()) {
                            appendLine()
                            res.changes.take(6).forEach { ch ->
                                appendLine("• ${if (isUrdu) ch.description else ch.descriptionEn}")
                            }
                        }
                    }.trim()
                    _assistantMessages.value = _assistantMessages.value.map { msg ->
                        if (msg.id == botMsgId) msg.copy(text = replyText, isStreaming = false) else msg
                    }
                    return@launch
                }

                val contextNote = proj?.let { p ->
                    if (out != null) {
                        val colNames = out.afterFrame.columns.joinToString(", ")
                        "Active dataset context: client=${p.clientName}, file=${p.originalFileName}, domain=${p.domain}, rows=${out.afterFrame.rowCount}, cols=${out.afterFrame.colCount}, columns=[$colNames], quality=${p.qualityScore}/100, best=${out.analysis?.bestPerformer ?: "N/A"}.\n\n"
                    } else ""
                }.orEmpty()
                val langHint = if (settings.value.languageCode == "ur") {
                    "You are an embedded AI Data Scientist inside Abbasi Data Studio. NEVER tell the user to visit another website. Respond helpfully in clear Urdu unless the user writes exclusively in English.\n\n"
                } else {
                    "You are an embedded AI Data Scientist inside Abbasi Data Studio. NEVER tell the user to visit another website. Respond concisely and helpfully matching the user's language (English or Urdu).\n\n"
                }
                val finalPrompt = "$langHint$contextNote User request: ${userPrompt.trim()}"

                val finalText = AiService.streamBuiltInGemini(finalPrompt) { partial ->
                    _assistantMessages.value = _assistantMessages.value.map { msg ->
                        if (msg.id == botMsgId) msg.copy(text = partial, isStreaming = true) else msg
                    }
                }
                if (finalText.isBlank()) {
                    _assistantMessages.value = _assistantMessages.value.map { msg ->
                        if (msg.id == botMsgId) msg.copy(text = "Gemini returned an empty response.", isStreaming = false, isError = true) else msg
                    }
                } else {
                    _assistantMessages.value = _assistantMessages.value.map { msg ->
                        if (msg.id == botMsgId) msg.copy(text = finalText, isStreaming = false) else msg
                    }
                }
            } catch (e: TimeoutCancellationException) {
                _assistantMessages.value = _assistantMessages.value.map { msg ->
                    if (msg.id == botMsgId) msg.copy(text = "Request timed out. Please check your internet and try again.", isStreaming = false, isError = true) else msg
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _assistantMessages.value = _assistantMessages.value.map { msg ->
                    if (msg.id == botMsgId) msg.copy(text = e.localizedMessage ?: "Built-in Gemini AI failed.", isStreaming = false, isError = true) else msg
                }
            } finally {
                _assistantGenerating.value = false
            }
        }
    }

    fun dismissSplash() {
        _showSplash.value = false
    }

    fun selectTab(tab: MainTab) {
        _activeTab.value = tab
    }

    fun clearError() {
        _currentError.value = null
    }

    private fun reportError(where: String, what: String, whatToDo: String) {
        _currentError.value = StudioError(where, what, whatToDo)
        viewModelScope.launch {
            repo.logError(where, what, whatToDo)
        }
    }

    private fun emitToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    // --- Settings Actions ---

    fun toggleDarkMode() {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(darkMode = !it.darkMode) }
        }
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            repo.settingsStore.update {
                val next = if (it.languageCode == "en") "ur" else "en"
                it.copy(languageCode = next)
            }
        }
    }

    fun setLanguage(code: String) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(languageCode = code) }
        }
    }

    fun setDarkMode(dark: Boolean) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(darkMode = dark) }
        }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(fontScale = scale.coerceIn(0.85f, 1.35f)) }
        }
    }

    fun renameProjectFile(projectId: String, newFileName: String) {
        val cleaned = newFileName.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            val target = projects.value.firstOrNull { it.id == projectId }
                ?: _activeProject.value?.takeIf { it.id == projectId }
                ?: return@launch
            val updated = target.copy(originalFileName = cleaned)
            if (_activeProject.value?.id == projectId) {
                _activeProject.value = updated
            }
            repo.upsertProject(updated)
            val isUrdu = settings.value.languageCode == "ur"
            emitToast(
                if (isUrdu) "فائل کا نام اپ ڈیٹ ہو گیا: $cleaned"
                else "File name updated: $cleaned"
            )
        }
    }

    fun selectAssistantProject(project: StudioProject) {
        viewModelScope.launch {
            _activeProject.value = project
            try {
                val cachedBefore = repo.loadFrameCache(project.id, "before")
                val cachedAfter = repo.loadFrameCache(project.id, "after")
                val savedChanges = repo.getChanges(project.id)
                val savedWarnings = repo.getWarnings(project.id)
                _activeChanges.value = savedChanges
                _activeWarnings.value = savedWarnings

                if (cachedBefore != null && cachedAfter != null) {
                    rawBeforeFrame = cachedBefore
                    val summary = ValueParsers.buildDataSummary(cachedBefore)
                    _dataSummary.value = summary
                    _aiSuggestions.value = ValueParsers.buildRuleBasedSuggestions(summary)
                    _pipelineOutput.value = runFastReconstructAnalytics(
                        cachedBefore,
                        cachedAfter,
                        savedChanges,
                        savedWarnings,
                        project
                    )
                } else if (project.originalFilePath.isNotBlank() && File(project.originalFilePath).exists()) {
                    val saved = SavedOriginalFile(
                        fileName = project.originalFileName,
                        absolutePath = project.originalFilePath,
                        extension = project.originalFileName.substringAfterLast('.', "csv").lowercase(),
                        sizeBytes = File(project.originalFilePath).length()
                    )
                    val parsed = withContext(Dispatchers.IO) {
                        FileIntakeManager.parseFile(saved, project.selectedSheet.ifBlank { null })
                    }
                    _intakeResult.value = parsed
                    if (!parsed.isDocxTextOnly && parsed.frame.columns.isNotEmpty()) {
                        rawBeforeFrame = parsed.frame
                        val sum = ValueParsers.buildDataSummary(parsed.frame)
                        _dataSummary.value = sum
                        _aiSuggestions.value = ValueParsers.buildRuleBasedSuggestions(sum)
                    }
                    _pipelineOutput.value = null
                } else {
                    _pipelineOutput.value = null
                }
                val name = project.originalFileName.ifBlank { project.clientName.ifBlank { "Project" } }
                val isUrdu = settings.value.languageCode == "ur"
                emitToast(
                    if (isUrdu) "منتخب فائل: $name"
                    else "Target file: $name"
                )
            } catch (e: Exception) {
                reportError(
                    "Select Assistant File",
                    e.message ?: "Failed to load selected file.",
                    "Try another project file."
                )
            }
        }
    }

    fun setAiProviderMode(mode: AiProviderMode) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(aiProviderMode = mode) }
        }
    }

    fun setAutoFallback(enabled: Boolean) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(autoFallback = enabled) }
        }
    }

    fun updateApiKey(provider: ActiveAiProvider, key: String) {
        viewModelScope.launch {
            repo.settingsStore.update { s ->
                when (provider) {
                    ActiveAiProvider.GEMINI -> s.copy(geminiKey = key, geminiConnected = false)
                    ActiveAiProvider.OPENAI -> s.copy(openaiKey = key, openaiConnected = false)
                    ActiveAiProvider.DEEPSEEK -> s.copy(deepseekKey = key, deepseekConnected = false)
                    ActiveAiProvider.CLAUDE -> s.copy(claudeKey = key, claudeConnected = false)
                }
            }
        }
    }

    fun testProviderConnection(provider: ActiveAiProvider) {
        viewModelScope.launch {
            val s = settings.value
            val key = when (provider) {
                ActiveAiProvider.GEMINI -> s.geminiKey
                ActiveAiProvider.OPENAI -> s.openaiKey
                ActiveAiProvider.DEEPSEEK -> s.deepseekKey
                ActiveAiProvider.CLAUDE -> s.claudeKey
            }
            _testingProvider.value = provider
            val res = AiService.testConnection(provider, key)
            _testingProvider.value = null
            _providerTestMessage.value = _providerTestMessage.value + (provider to res.message)
            repo.settingsStore.update { cur ->
                when (provider) {
                    ActiveAiProvider.GEMINI -> cur.copy(geminiConnected = res.success)
                    ActiveAiProvider.OPENAI -> cur.copy(openaiConnected = res.success)
                    ActiveAiProvider.DEEPSEEK -> cur.copy(deepseekConnected = res.success)
                    ActiveAiProvider.CLAUDE -> cur.copy(claudeConnected = res.success)
                }
            }
            emitToast(res.message)
        }
    }

    fun updateMyName(name: String) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(myName = name) }
        }
    }

    fun updateMyLogoUri(uri: String) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(myLogoUri = uri) }
        }
    }

    fun updateMyPictureUri(uri: String) {
        viewModelScope.launch {
            repo.settingsStore.update { it.copy(myPictureUri = uri) }
        }
    }

    fun resetSmartMemory() {
        viewModelScope.launch {
            repo.resetSmartMemory()
            emitToast("Smart Memory cleared.")
        }
    }

    fun savePrompt(title: String, text: String, languageCode: String, category: String) {
        viewModelScope.launch {
            if (title.isBlank() || text.isBlank()) return@launch
            repo.savePrompt(title, text, languageCode, category)
            emitToast("Prompt saved.")
        }
    }

    fun deletePrompt(id: String) {
        viewModelScope.launch { repo.deletePrompt(id) }
    }

    fun clearErrorLogs() {
        viewModelScope.launch { repo.clearErrorLogs() }
    }

    // --- Project CRUD & Navigation ---

    fun startNewProject() {
        val currentSettings = settings.value
        val draft = StudioProject(
            clientName = "",
            aiProviderMode = currentSettings.aiProviderMode,
            reportLanguage = currentSettings.languageCode,
            lastStep = WorkflowStep.NEW_CLIENT
        )
        _activeProject.value = draft
        _intakeResult.value = null
        _dataSummary.value = null
        _returningMemory.value = null
        _pipelineOutput.value = null
        _activeChanges.value = emptyList()
        _activeWarnings.value = emptyList()
        _exportedFiles.value = emptyList()
        _aiSuggestions.value = emptyList()
        _workflowStep.value = WorkflowStep.NEW_CLIENT
    }

    fun closeWorkflow() {
        _workflowStep.value = WorkflowStep.NONE
    }

    fun goToStep(step: WorkflowStep) {
        _workflowStep.value = step
        val proj = _activeProject.value ?: return
        if (proj.clientName.isNotBlank()) {
            viewModelScope.launch {
                val updated = proj.copy(lastStep = step)
                _activeProject.value = updated
                repo.upsertProject(updated)
            }
        }
    }

    fun openExistingProject(project: StudioProject) {
        viewModelScope.launch {
            _isBusy.value = true
            _activeProject.value = project
            _exportedFiles.value = emptyList()
            try {
                val cachedBefore = repo.loadFrameCache(project.id, "before")
                val cachedAfter = repo.loadFrameCache(project.id, "after")
                val savedChanges = repo.getChanges(project.id)
                val savedWarnings = repo.getWarnings(project.id)
                _activeChanges.value = savedChanges
                _activeWarnings.value = savedWarnings

                if (cachedBefore != null && cachedAfter != null) {
                    rawBeforeFrame = cachedBefore
                    _dataSummary.value = ValueParsers.buildDataSummary(cachedBefore)
                    _aiSuggestions.value = ValueParsers.buildRuleBasedSuggestions(_dataSummary.value!!)
                    val reconstructed = runFastReconstructAnalytics(cachedBefore, cachedAfter, savedChanges, savedWarnings, project)
                    _pipelineOutput.value = reconstructed
                } else if (project.originalFilePath.isNotBlank() && File(project.originalFilePath).exists()) {
                    val saved = SavedOriginalFile(
                        fileName = project.originalFileName,
                        absolutePath = project.originalFilePath,
                        extension = project.originalFileName.substringAfterLast('.', "csv").lowercase(),
                        sizeBytes = File(project.originalFilePath).length()
                    )
                    val parsed = withContext(Dispatchers.IO) {
                        FileIntakeManager.parseFile(saved, project.selectedSheet.ifBlank { null })
                    }
                    _intakeResult.value = parsed
                    if (!parsed.isDocxTextOnly && parsed.frame.columns.isNotEmpty()) {
                        rawBeforeFrame = parsed.frame
                        val sum = ValueParsers.buildDataSummary(parsed.frame)
                        _dataSummary.value = sum
                        _aiSuggestions.value = ValueParsers.buildRuleBasedSuggestions(sum)
                    }
                }

                // Resume where left off (or Review/Export if finished)
                val targetStep = when (project.lastStep) {
                    WorkflowStep.PROCESSING, WorkflowStep.NONE -> {
                        if (_pipelineOutput.value != null) WorkflowStep.REVIEW else WorkflowStep.NEW_UPLOAD
                    }
                    WorkflowStep.EXPORT -> if (_pipelineOutput.value != null) WorkflowStep.EXPORT else WorkflowStep.NEW_UPLOAD
                    WorkflowStep.REVIEW -> if (_pipelineOutput.value != null) WorkflowStep.REVIEW else WorkflowStep.CUSTOMIZE
                    else -> project.lastStep
                }
                _workflowStep.value = targetStep
            } catch (e: Exception) {
                reportError("Open Project", e.message ?: "Failed to load project files.", "Try re-opening or downloading the original file.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteProject(project: StudioProject) {
        viewModelScope.launch {
            repo.deleteProject(project.id)
            if (_activeProject.value?.id == project.id) {
                _activeProject.value = null
                _workflowStep.value = WorkflowStep.NONE
            }
            emitToast("Project deleted.")
        }
    }

    fun archiveProject(project: StudioProject, archive: Boolean) {
        viewModelScope.launch {
            repo.setArchived(project.id, archive)
            emitToast(if (archive) "Project archived." else "Project restored.")
        }
    }

    fun updateProjectAmount(projectId: String, amountUsd: Double) {
        viewModelScope.launch {
            repo.updateProjectAmount(projectId, amountUsd)
            emitToast("Amount updated to $${String.format("%.0f", amountUsd)}.")
        }
    }

    fun repeatProject(project: StudioProject) {
        val copy = project.copy(
            id = UUID.randomUUID().toString(),
            status = ProjectStatus.DRAFT,
            isArchived = false,
            lastStep = if (project.originalFilePath.isNotBlank()) WorkflowStep.CUSTOMIZE else WorkflowStep.NEW_UPLOAD,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            completedAt = null,
            aiNarrative = "",
            deliveryMessage = ""
        )
        viewModelScope.launch {
            repo.upsertProject(copy)
            openExistingProject(copy)
            emitToast("Ready to repeat '${project.clientName}'.")
        }
    }

    fun startRevision(project: StudioProject) {
        val updated = project.copy(
            status = ProjectStatus.IN_PROGRESS,
            isArchived = false,
            lastStep = WorkflowStep.NEW_INSTRUCTIONS
        )
        viewModelScope.launch {
            repo.upsertProject(updated)
            _activeProject.value = updated
            if (rawBeforeFrame.columns.isEmpty() && project.originalFilePath.isNotBlank() && File(project.originalFilePath).exists()) {
                val saved = SavedOriginalFile(
                    fileName = project.originalFileName,
                    absolutePath = project.originalFilePath,
                    extension = project.originalFileName.substringAfterLast('.', "csv").lowercase(),
                    sizeBytes = File(project.originalFilePath).length()
                )
                val parsed = withContext(Dispatchers.IO) {
                    FileIntakeManager.parseFile(saved, project.selectedSheet.ifBlank { null })
                }
                _intakeResult.value = parsed
                rawBeforeFrame = parsed.frame
                _dataSummary.value = ValueParsers.buildDataSummary(parsed.frame)
            }
            _workflowStep.value = WorkflowStep.NEW_INSTRUCTIONS
            emitToast("Revision started from sacred original file.")
        }
    }

    // --- Step 1: Client Details ---

    fun updateClientDetails(clientName: String, fiverrOrderNo: String, amountUsd: Double) {
        val current = _activeProject.value ?: return
        viewModelScope.launch {
            val memory = repo.findSmartMemory(clientName)
            _returningMemory.value = memory
            val updated = current.copy(
                clientName = clientName.trim(),
                fiverrOrderNo = fiverrOrderNo.trim(),
                amountUsd = amountUsd.coerceAtLeast(0.0),
                lastStep = WorkflowStep.NEW_UPLOAD,
                reportLanguage = memory?.preferredReportLanguage ?: current.reportLanguage,
                workMode = memory?.preferredWorkMode?.let {
                    runCatching { WorkMode.valueOf(it) }.getOrDefault(current.workMode)
                } ?: current.workMode,
                instructions = if (current.instructions.isBlank() && memory != null) memory.lastInstructions else current.instructions,
                branding = if (memory != null) {
                    current.branding.copy(
                        includeMyName = memory.preferredIncludeName,
                        includeMyLogo = memory.preferredIncludeLogo,
                        clientCompanyName = memory.preferredCompanyName,
                        useClientCompany = memory.preferredCompanyName.isNotBlank()
                    )
                } else current.branding
            )
            _activeProject.value = updated
            repo.upsertProject(updated)
            _workflowStep.value = WorkflowStep.NEW_UPLOAD
        }
    }

    fun checkReturningClient(clientName: String) {
        viewModelScope.launch {
            _returningMemory.value = repo.findSmartMemory(clientName)
        }
    }

    // --- Step 2: File Upload & Multi-Sheet Selection ---

    fun handleUploadedFile(uri: Uri) {
        val project = _activeProject.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val saved = FileIntakeManager.copyOriginalFile(getApplication(), project.id, uri)
                    FileIntakeManager.parseFile(saved)
                }
                _intakeResult.value = parsed
                if (parsed.isDocxTextOnly) {
                    val updated = project.copy(
                        originalFileName = parsed.savedFile.fileName,
                        originalFilePath = parsed.savedFile.absolutePath,
                        isDocxTextOnly = true,
                        docxExtractedText = parsed.docxText,
                        domain = "Document (Text Only)",
                        lastStep = WorkflowStep.NEW_SUMMARY
                    )
                    _activeProject.value = updated
                    repo.upsertProject(updated)
                    _dataSummary.value = null
                    emitToast("DOCX extracted as text only.")
                } else {
                    rawBeforeFrame = parsed.frame
                    val summary = ValueParsers.buildDataSummary(parsed.frame)
                    _dataSummary.value = summary
                    _aiSuggestions.value = ValueParsers.buildRuleBasedSuggestions(summary)
                    val updated = project.copy(
                        originalFileName = parsed.savedFile.fileName,
                        originalFilePath = parsed.savedFile.absolutePath,
                        isDocxTextOnly = false,
                        selectedSheet = parsed.selectedSheet,
                        domain = summary.domain,
                        rowCount = summary.rowCount,
                        colCount = summary.colCount,
                        qualityScore = summary.qualityScore,
                        lastStep = WorkflowStep.NEW_SUMMARY
                    )
                    _activeProject.value = updated
                    repo.upsertProject(updated)
                    repo.saveFrameCache(project.id, "before", parsed.frame)
                    emitToast("Loaded ${summary.rowCount} rows × ${summary.colCount} columns.")
                }
            } catch (e: Exception) {
                reportError("File Upload", e.message ?: "Could not parse uploaded file.", "Use a valid .xlsx, .csv, or .docx file.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun selectExcelSheet(sheetName: String) {
        val currentIntake = _intakeResult.value ?: return
        val project = _activeProject.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val parsed = withContext(Dispatchers.IO) {
                    FileIntakeManager.parseFile(currentIntake.savedFile, sheetName)
                }
                _intakeResult.value = parsed
                rawBeforeFrame = parsed.frame
                val summary = ValueParsers.buildDataSummary(parsed.frame)
                _dataSummary.value = summary
                _aiSuggestions.value = ValueParsers.buildRuleBasedSuggestions(summary)
                val updated = project.copy(
                    selectedSheet = sheetName,
                    domain = summary.domain,
                    rowCount = summary.rowCount,
                    colCount = summary.colCount,
                    qualityScore = summary.qualityScore
                )
                _activeProject.value = updated
                repo.upsertProject(updated)
                repo.saveFrameCache(project.id, "before", parsed.frame)
            } catch (e: Exception) {
                reportError("Sheet Parser", e.message ?: "Failed to read sheet '$sheetName'.", "Try another sheet in this workbook.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun applySuggestedPrice(priceUsd: Int) {
        val project = _activeProject.value ?: return
        val updated = project.copy(amountUsd = priceUsd.toDouble())
        _activeProject.value = updated
        viewModelScope.launch {
            repo.upsertProject(updated)
            emitToast("Order amount updated to $$priceUsd.")
        }
    }

    // --- Step 4: Instructions ---

    fun updateInstructions(text: String) {
        val project = _activeProject.value ?: return
        val suggested = AiService.suggestWorkersFromInstructions(text)
        val updated = project.copy(
            instructions = text,
            selectedWorkers = (suggested ?: project.selectedWorkers) + WorkerName.STATISTICS
        )
        _activeProject.value = updated
        viewModelScope.launch { repo.upsertProject(updated) }
    }

    // --- Customization ---

    fun setWorkMode(mode: WorkMode) {
        val project = _activeProject.value ?: return
        val defaultWorkers = when (mode) {
            WorkMode.WORKERS -> setOf(
                WorkerName.ENTRY, WorkerName.CLEANING, WorkerName.FORMATTING,
                WorkerName.ANALYSIS, WorkerName.STATISTICS, WorkerName.GRAPH, WorkerName.CHECK
            )
            WorkMode.PREMIUM, WorkMode.FULL_AI -> WorkerName.entries.toSet()
        } + WorkerName.STATISTICS
        val updated = project.copy(workMode = mode, selectedWorkers = defaultWorkers)
        _activeProject.value = updated
    }

    fun applyQuickOrder(preset: String) {
        val project = _activeProject.value ?: return
        val workers = when (preset) {
            "all", "premium" -> WorkerName.entries.toSet()
            "power_bi" -> setOf(
                WorkerName.ENTRY, WorkerName.CLEANING, WorkerName.FORMATTING,
                WorkerName.ANALYSIS, WorkerName.STATISTICS, WorkerName.GRAPH,
                WorkerName.DASHBOARD, WorkerName.PREDICTION, WorkerName.CHECK
            )
            "clean", "basic" -> setOf(WorkerName.ENTRY, WorkerName.CLEANING, WorkerName.FORMATTING, WorkerName.STATISTICS, WorkerName.CHECK)
            "standard", "clean_graphs" -> setOf(
                WorkerName.ENTRY, WorkerName.CLEANING, WorkerName.FORMATTING,
                WorkerName.ANALYSIS, WorkerName.STATISTICS, WorkerName.GRAPH, WorkerName.CHECK
            )
            "predict" -> setOf(WorkerName.ENTRY, WorkerName.CLEANING, WorkerName.FORMATTING, WorkerName.STATISTICS, WorkerName.PREDICTION, WorkerName.CHECK)
            else -> WorkerName.entries.toSet()
        } + WorkerName.STATISTICS
        val formats = when (preset) {
            "premium", "all" -> setOf(OutputFormat.PDF, OutputFormat.EXCEL, OutputFormat.WORD)
            "power_bi" -> setOf(OutputFormat.PDF, OutputFormat.EXCEL)
            "basic", "clean" -> setOf(OutputFormat.EXCEL, OutputFormat.CSV)
            "standard" -> setOf(OutputFormat.PDF, OutputFormat.EXCEL)
            else -> project.outputFormats
        }
        val (workMode, mlOn, aiFixOn, aiSumOn, pdfTblOn) = when (preset) {
            "premium", "all" -> TierConfig(WorkMode.PREMIUM, false, true, true, true)
            "power_bi" -> TierConfig(WorkMode.WORKERS, false, true, true, true)
            "standard", "clean_graphs" -> TierConfig(WorkMode.WORKERS, false, true, true, true)
            "predict" -> TierConfig(WorkMode.WORKERS, false, false, true, false)
            else -> TierConfig(WorkMode.WORKERS, false, true, false, false)
        }
        val templateName = if (preset == "power_bi") "POWER_BI" else project.dashboardTemplateName
        _activeProject.value = project.copy(
            workMode = workMode,
            selectedWorkers = workers,
            outputFormats = formats,
            dashboardTemplateName = templateName,
            includeMlLab = mlOn,
            includeAiAutoFix = aiFixOn,
            includeAiSummary = aiSumOn,
            includeDataPreviewInPdf = pdfTblOn
        )
        val isUrdu = settings.value.languageCode == "ur"
        emitToast(
            if (isUrdu) "پیکیج لاگو: ${workers.size}/9 ٹولز • ML=${if (mlOn) "آن" else "آف"}"
            else "Scope applied: ${workers.size}/9 tools | ML=${if (mlOn) "ON" else "OFF"}"
        )
    }

    private data class TierConfig(
        val mode: WorkMode,
        val ml: Boolean,
        val aiFix: Boolean,
        val aiSum: Boolean,
        val pdfTable: Boolean
    )

    fun setIncludeMlLab(enabled: Boolean) {
        val p = _activeProject.value ?: return
        _activeProject.value = p.copy(includeMlLab = enabled)
    }

    fun setIncludeAiAutoFix(enabled: Boolean) {
        val p = _activeProject.value ?: return
        _activeProject.value = p.copy(includeAiAutoFix = enabled)
    }

    fun setIncludeAiSummary(enabled: Boolean) {
        val p = _activeProject.value ?: return
        _activeProject.value = p.copy(includeAiSummary = enabled)
    }

    fun setIncludeDataPreviewInPdf(enabled: Boolean) {
        val p = _activeProject.value ?: return
        _activeProject.value = p.copy(includeDataPreviewInPdf = enabled)
    }

    fun toggleSuggestion(id: String) {
        val updatedList = _aiSuggestions.value.map {
            if (it.id == id) it.copy(selected = !it.selected) else it
        }
        _aiSuggestions.value = updatedList
        val project = _activeProject.value ?: return
        val mapped = updatedList.filter { it.selected }.mapNotNull { it.mappedWorker }.toSet()
        if (mapped.isNotEmpty()) {
            _activeProject.value = project.copy(selectedWorkers = mapped + WorkerName.STATISTICS)
        }
    }

    fun toggleWorker(worker: WorkerName) {
        val project = _activeProject.value ?: return
        if (worker == WorkerName.STATISTICS) {
            val isUrdu = settings.value.languageCode == "ur"
            emitToast(
                if (isUrdu) "شماریات ورکر (Statistics) ایپ میں لازمی ہے — بند نہیں کیا جا سکتا۔"
                else "Statistics Worker is mandatory and stays enabled."
            )
            return
        }
        val next = project.selectedWorkers.toMutableSet()
        if (worker in next) next.remove(worker) else next.add(worker)
        next.add(WorkerName.STATISTICS)
        if (next.isEmpty()) next.add(WorkerName.ENTRY)
        _activeProject.value = project.copy(selectedWorkers = next)
    }

    fun setProjectAiProvider(mode: AiProviderMode) {
        val project = _activeProject.value ?: return
        _activeProject.value = project.copy(aiProviderMode = mode)
    }

    fun setReportLanguage(code: String) {
        val project = _activeProject.value ?: return
        _activeProject.value = project.copy(reportLanguage = code)
    }

    fun updateBranding(branding: BrandingOptions) {
        val project = _activeProject.value ?: return
        _activeProject.value = project.copy(branding = branding)
    }

    fun toggleOutputFormat(format: OutputFormat) {
        val project = _activeProject.value ?: return
        val next = project.outputFormats.toMutableSet()
        if (format in next) {
            if (next.size > 1) next.remove(format)
        } else {
            next.add(format)
        }
        _activeProject.value = project.copy(outputFormats = next)
    }

    fun setChartPalette(paletteName: String) {
        val project = _activeProject.value ?: return
        val updated = project.copy(chartPaletteName = paletteName)
        _activeProject.value = updated
        viewModelScope.launch { repo.upsertProject(updated) }
    }

    fun setDashboardTemplate(templateName: String) {
        val project = _activeProject.value ?: return
        val updated = project.copy(dashboardTemplateName = templateName)
        _activeProject.value = updated
        viewModelScope.launch { repo.upsertProject(updated) }
    }

    fun clearDashboardMatchState() {
        _dashboardMatchState.value = DashboardMatchUiState.Idle
    }

    fun applyDashboardTemplateImage(uri: Uri) {
        val project = _activeProject.value ?: return
        val isUrdu = settings.value.languageCode == "ur"
        _dashboardMatchState.value = DashboardMatchUiState.Matching(
            messageEn = "Reading uploaded dashboard template image...",
            messageUr = "اپلوڈ کردہ ڈیش بورڈ تصویر پڑھی جا رہی ہے..."
        )
        viewModelScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    DashboardImageMatcher.decodeSafeBitmap(getApplication(), uri, maxDim = 1024)
                }
                if (bitmap == null) {
                    _dashboardMatchState.value = DashboardMatchUiState.Error(
                        messageEn = "Could not read that image. Try a clear PNG or JPG screenshot.",
                        messageUr = "یہ تصویر پڑھی نہیں جا سکی — واضح PNG یا JPG تصویر استعمال کریں۔"
                    )
                    return@launch
                }
                val allowAi = project.aiProviderMode != AiProviderMode.NONE
                val result = try {
                    DashboardImageMatcher.matchDashboardImage(
                        bitmap = bitmap,
                        allowAiFallback = allowAi,
                        isUrdu = isUrdu,
                        onStatus = { en, ur ->
                            _dashboardMatchState.value = DashboardMatchUiState.Matching(en, ur)
                        }
                    )
                } finally {
                    bitmap.recycle()
                }
                setDashboardTemplate(result.template.id)
                _dashboardMatchState.value = DashboardMatchUiState.Matched(result)
                emitToast(
                    if (isUrdu) "ڈیش بورڈ '${result.template.titleUr}' لاگو کر دیا گیا (صرف اصل ڈیٹا)"
                    else "Dashboard '${result.template.titleEn}' applied with your real data"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dashboardMatchState.value = DashboardMatchUiState.Error(
                    messageEn = e.localizedMessage ?: "Failed to match template image.",
                    messageUr = e.localizedMessage ?: "تصویر کا لے آؤٹ میچ نہیں ہو سکا۔"
                )
            }
        }
    }

    // --- Live Processing ---

    fun startProcessing() {
        val project = _activeProject.value ?: return
        if (rawBeforeFrame.columns.isEmpty() && !project.isDocxTextOnly) {
            emitToast("Please upload a CSV or Excel file first.")
            return
        }
        pipelineCancelled = false
        val initialRows = rawBeforeFrame.rowCount
        val isUrduNow = settings.value.languageCode == "ur"
        val initialStages = PipelineStageMapper.mapToStages(
            workerItems = emptyList(),
            rowsIn = initialRows,
            rowsOut = initialRows,
            isUrdu = isUrduNow
        )
        _workflowStep.value = WorkflowStep.PROCESSING
        _processState.value = ProcessUiState(
            isRunning = true,
            progress = 0f,
            stages = initialStages,
            currentStage = AutoPipelineStep.UPLOAD,
            rowsIn = initialRows,
            rowsOut = initialRows
        )

        pipelineJob?.cancel()
        pipelineJob = viewModelScope.launch {
            try {
                val runningProject = project.copy(status = ProjectStatus.IN_PROGRESS, lastStep = WorkflowStep.PROCESSING)
                _activeProject.value = runningProject
                repo.upsertProject(runningProject)
                repo.recordSmartMemory(runningProject)

                val options = WorkerOptions(
                    languageCode = settings.value.languageCode,
                    removeDuplicates = true,
                    fixPricesAndDates = true,
                    clientInstructions = project.instructions
                )

                val collectedStepQa = mutableListOf<StepQaResult>()
                var latestWorkerItems: List<WorkerProgressItem> = emptyList()
                var finalOutput = withContext(Dispatchers.Default) {
                    WorkerPipeline.execute(
                        input = rawBeforeFrame,
                        selectedWorkers = project.selectedWorkers + WorkerName.STATISTICS,
                        options = options,
                        isCancelled = { pipelineCancelled },
                        onProgress = { pct, items, logLine ->
                            latestWorkerItems = items
                            val verifying = items.firstOrNull { it.state == WorkerExecState.VERIFYING }
                            val banner = when {
                                verifying != null -> if (settings.value.languageCode == "ur") {
                                    "جمنائی AI جانچ رہا ہے: ${verifying.worker.labelUr}..."
                                } else {
                                    "Built-in Gemini AI checking: ${verifying.worker.labelEn}..."
                                }
                                collectedStepQa.isNotEmpty() -> {
                                    val last = collectedStepQa.last()
                                    if (settings.value.languageCode == "ur") {
                                        "آخری چیک: ${last.worker.labelUr} (${last.score}/100)"
                                    } else {
                                        "Last QA Gate: ${last.worker.labelEn} (${last.score}/100)"
                                    }
                                }
                                else -> ""
                            }
                            val currentRowsOut = items.lastOrNull { it.state == WorkerExecState.DONE && it.rowsAfter >= 0 }?.rowsAfter ?: initialRows
                            val mappedStages = PipelineStageMapper.mapToStages(
                                workerItems = items,
                                rowsIn = initialRows,
                                rowsOut = currentRowsOut,
                                isUrdu = settings.value.languageCode == "ur"
                            )
                            val curLogs = _processState.value.logs
                            _processState.value = ProcessUiState(
                                progress = pct * 0.72f,
                                items = items,
                                logs = (curLogs + logLine).takeLast(80),
                                isRunning = true,
                                qaGateBanner = banner,
                                stages = mappedStages,
                                currentStage = PipelineStageMapper.currentActiveStage(mappedStages),
                                totalChangesCount = items.sumOf { it.changesCount },
                                rowsIn = initialRows,
                                rowsOut = currentRowsOut
                            )
                        },
                        onVerifyStep = { worker, before, after, result ->
                            val isBigData = rawBeforeFrame.rowCount >= 20_000
                            val qaProject = if (isBigData) runningProject.copy(aiProviderMode = AiProviderMode.NONE) else runningProject
                            val outcome = GeminiQaGate.verifyStepAndAutoFix(
                                worker = worker,
                                before = before,
                                after = after,
                                result = result,
                                project = qaProject,
                                settings = settings.value
                            )
                            collectedStepQa.add(outcome.qaResult)
                            outcome
                        }
                    )
                }

                if (pipelineCancelled) {
                    _processState.value = _processState.value.copy(isRunning = false)
                    _workflowStep.value = WorkflowStep.CUSTOMIZE
                    emitToast("Work cancelled.")
                    return@launch
                }

                // Strictly obey per-order feature toggles & ticked workers!
                val shouldRunAiScientist = runningProject.includeAiAutoFix
                val shouldRunMlLab = runningProject.includeMlLab
                val wantsNarrative = runningProject.includeAiSummary

                var scientistReport: DataScientistReport? = null
                var extraLogs = emptyList<String>()
                var mergedChanges = finalOutput.changes
                var mergedWarnings = finalOutput.warnings
                var repairedFrame = finalOutput.afterFrame
                var usedCloudScientist = false

                if (shouldRunAiScientist) {
                    val isBigData = rawBeforeFrame.rowCount >= 20_000
                    val useCloudAi = !isBigData && runningProject.aiProviderMode != AiProviderMode.NONE
                    _processState.value = _processState.value.copy(
                        progress = 0.78f,
                        logs = (_processState.value.logs + if (isBigData) "Local Big-Data Engine: Auditing ${rawBeforeFrame.rowCount} rows offline..." else "AI Data Scientist: Inspecting file & fixing errors...").takeLast(80),
                        isRunning = true
                    )
                    val scientistRes = withContext(Dispatchers.Default) {
                        AiDataScientist.analyzeAndAutoFix(
                            frame = finalOutput.afterFrame,
                            fileName = runningProject.originalFileName,
                            instructions = runningProject.instructions,
                            isUrdu = settings.value.languageCode == "ur",
                            useCloudGemini = useCloudAi,
                            settings = settings.value,
                            requestedMode = runningProject.aiProviderMode
                        )
                    }
                    scientistReport = scientistRes.report
                    usedCloudScientist = scientistRes.report.usedCloudGemini
                    _dataScientistReport.value = scientistRes.report
                    extraLogs = extraLogs + scientistRes.logs
                    if (scientistRes.changes.isNotEmpty()) {
                        mergedChanges = scientistRes.changes + mergedChanges
                        repairedFrame = scientistRes.updatedFrame
                    }
                    mergedWarnings = (scientistRes.warnings + mergedWarnings).distinctBy { it.message }
                    val autoFixCount = scientistRes.changes.size
                    val repairedRowsOut = repairedFrame.rowCount
                    val cleanRepairNote = if (autoFixCount > 0) {
                        if (settings.value.languageCode == "ur") "$autoFixCount خودکار مرمت" else "$autoFixCount auto-repairs applied"
                    } else ""
                    val updatedStages = PipelineStageMapper.mapToStages(
                        workerItems = latestWorkerItems,
                        rowsIn = initialRows,
                        rowsOut = repairedRowsOut,
                        autoRepairNote = cleanRepairNote,
                        autoRepairChanges = autoFixCount,
                        isUrdu = settings.value.languageCode == "ur"
                    )
                    _processState.value = _processState.value.copy(
                        progress = 0.88f,
                        logs = (_processState.value.logs + scientistRes.logs).takeLast(80),
                        isRunning = true,
                        stages = updatedStages,
                        currentStage = AutoPipelineStep.SUMMARY,
                        totalChangesCount = mergedChanges.size,
                        rowsOut = repairedRowsOut
                    )
                } else {
                    _dataScientistReport.value = null
                    val skipMsg = "Skipped AI Deep Auto-Repair (turned OFF for this order)."
                    extraLogs = extraLogs + skipMsg
                    _processState.value = _processState.value.copy(
                        progress = 0.85f,
                        logs = (_processState.value.logs + skipMsg).takeLast(80),
                        isRunning = true,
                        currentStage = AutoPipelineStep.SUMMARY
                    )
                }

                if (shouldRunMlLab) {
                    val mlLog = "Optional Statistical Lab: Running read-only exploratory models (does not edit data)..."
                    extraLogs = extraLogs + mlLog
                    _processState.value = _processState.value.copy(
                        progress = 0.92f,
                        logs = (_processState.value.logs + mlLog).takeLast(80),
                        isRunning = true
                    )
                } else {
                    val skipMl = "Skipped optional ML Lab (OFF by default)."
                    extraLogs = extraLogs + skipMl
                    _processState.value = _processState.value.copy(
                        progress = 0.92f,
                        logs = (_processState.value.logs + skipMl).takeLast(80),
                        isRunning = true
                    )
                }

                // Recompute analytics strictly for ONLY the ticked workers while preserving per-step snapshots
                val savedStepFrames = finalOutput.stepFrames
                finalOutput = runFastReconstructAnalytics(
                    before = finalOutput.beforeFrame,
                    after = repairedFrame,
                    changes = mergedChanges,
                    warnings = mergedWarnings,
                    project = runningProject
                ).copy(logs = finalOutput.logs + extraLogs, stepFrames = savedStepFrames)

                val totalChangeCount = finalOutput.changes.size
                val finalRowsOut = finalOutput.afterFrame.rowCount
                val repairChangesCount = (totalChangeCount - latestWorkerItems.sumOf { it.changesCount }).coerceAtLeast(0)

                // Narrative strictly obeys includeAiSummary toggle
                val summaryStagesRunning = PipelineStageMapper.mapToStages(
                    workerItems = latestWorkerItems,
                    rowsIn = initialRows,
                    rowsOut = finalRowsOut,
                    autoRepairChanges = repairChangesCount,
                    summaryState = WorkerExecState.RUNNING,
                    isUrdu = settings.value.languageCode == "ur"
                )
                val narrativeRes = if (wantsNarrative) {
                    _processState.value = _processState.value.copy(
                        progress = 0.96f,
                        logs = (_processState.value.logs + "Writing executive summary for ticked results...").takeLast(80),
                        isRunning = true,
                        stages = summaryStagesRunning,
                        currentStage = AutoPipelineStep.SUMMARY,
                        totalChangesCount = totalChangeCount,
                        rowsOut = finalRowsOut
                    )
                    AiService.generateNarrative(runningProject, finalOutput, settings.value)
                } else {
                    val basicSummary = if (settings.value.languageCode == "ur") {
                        "بنیادی کلیننگ مکمل ہو گئی (${finalOutput.beforeFrame.rowCount} سے ${finalOutput.afterFrame.rowCount} قطاریں، ${finalOutput.changes.size} تبدیلیاں)۔ آپ کے منتخب کردہ ٹِک شدہ ورکرز ہی چلائے گئے۔"
                    } else {
                        "Basic cleaning completed (${finalOutput.beforeFrame.rowCount} to ${finalOutput.afterFrame.rowCount} rows, ${finalOutput.changes.size} changes applied). Only your ticked workers were executed."
                    }
                    com.example.ai.AiNarrativeResult(
                        text = basicSummary,
                        providerUsed = "Basic Clean Summary",
                        usedFallbackOffline = false
                    )
                }
                _aiOfflineBannerVisible.value = wantsNarrative && narrativeRes.usedFallbackOffline && !usedCloudScientist &&
                    (runningProject.workMode == WorkMode.FULL_AI || runningProject.aiProviderMode != AiProviderMode.NONE)
                narrativeRes.switchToastMessage?.let { emitToast(it) }

                // Algorithmic audit for unsupported conclusions (small-sample trend claims & unmatched numbers)
                val conclusionWarnings = ProblemFixer.auditConclusions(
                    narrative = narrativeRes.text,
                    frame = finalOutput.afterFrame,
                    stats = finalOutput.stats,
                    analysis = finalOutput.analysis,
                    isUrdu = settings.value.languageCode == "ur"
                )
                if (conclusionWarnings.isNotEmpty()) {
                    finalOutput = finalOutput.copy(
                        warnings = (finalOutput.warnings + conclusionWarnings).distinctBy { it.message }
                    )
                }

                // Final built-in Gemini AI QA Sign-Off audit on the entire finished project
                val qualityBefore = ValueParsers.buildDataSummary(finalOutput.beforeFrame).qualityScore
                val qualityAfter = scientistReport?.healthScoreAfter
                    ?: ValueParsers.buildDataSummary(finalOutput.afterFrame).qualityScore
                val finalQaBanner = if (settings.value.languageCode == "ur") {
                    "فائنل جمنائی AI آڈٹ: پوری فائل اور تمام سٹیپس کی آخری جانچ..."
                } else {
                    "Final Gemini AI Audit: Verifying complete deliverable..."
                }
                val qaStages = PipelineStageMapper.mapToStages(
                    workerItems = latestWorkerItems,
                    rowsIn = initialRows,
                    rowsOut = finalRowsOut,
                    autoRepairChanges = repairChangesCount,
                    summaryState = WorkerExecState.VERIFYING,
                    summaryNote = if (settings.value.languageCode == "ur") "حتمی آڈٹ جاری..." else "Final QA check running...",
                    finalFilesState = WorkerExecState.RUNNING,
                    isUrdu = settings.value.languageCode == "ur"
                )
                _processState.value = _processState.value.copy(
                    progress = 0.98f,
                    qaGateBanner = finalQaBanner,
                    logs = (_processState.value.logs + "Built-in Gemini AI: running final deliverable QA sign-off...").takeLast(80),
                    isRunning = true,
                    stages = qaStages,
                    currentStage = AutoPipelineStep.FINAL_FILES,
                    totalChangesCount = totalChangeCount,
                    rowsOut = finalRowsOut
                )
                val finalQa = withContext(Dispatchers.Default) {
                    GeminiQaGate.verifyFinalDeliverable(
                        project = runningProject,
                        output = finalOutput,
                        stepResults = collectedStepQa.toList(),
                        settings = settings.value,
                        qualityBefore = qualityBefore,
                        qualityAfter = qualityAfter
                    )
                }
                finalOutput = finalOutput.copy(
                    stepQaResults = collectedStepQa.toList(),
                    finalQaReport = finalQa,
                    logs = finalOutput.logs + "Final QA (${finalQa.checkedBy}): ${finalQa.overallScore}/100 (${finalQa.grade}) — ${finalQa.verdictSummary}"
                )

                val deliveryRes = AiService.generateDeliveryMessage(runningProject, finalOutput, settings.value)

                val finalProject = runningProject.copy(
                    domain = scientistReport?.domainDetected?.ifBlank { null }
                        ?: finalOutput.analysis?.domain
                        ?: runningProject.domain,
                    rowCount = finalOutput.afterFrame.rowCount,
                    colCount = finalOutput.afterFrame.colCount,
                    qualityScore = qualityAfter,
                    aiNarrative = narrativeRes.text,
                    aiUsedProvider = if (usedCloudScientist && scientistReport != null) "AI Data Scientist (${scientistReport.providerUsedLabel})" else narrativeRes.providerUsed,
                    deliveryMessage = deliveryRes.text,
                    lastStep = WorkflowStep.REVIEW
                )

                val accuracyReport = com.example.workers.AccuracyAudit.run(
                    output = finalOutput,
                    project = finalProject,
                    narrativeOverride = narrativeRes.text,
                    activeChanges = finalOutput.changes.filter { !it.reverted }
                )
                val auditedOutput = finalOutput.copy(
                    accuracyReport = accuracyReport,
                    logs = finalOutput.logs + if (accuracyReport.allPassed) {
                        "Accuracy Audit PASSED (${accuracyReport.checks.size}/${accuracyReport.checks.size} checks verified)."
                    } else {
                        "Accuracy Audit NEEDS REVIEW: ${accuracyReport.failedChecks.joinToString("; ") { it.title }}"
                    }
                )

                _pipelineOutput.value = auditedOutput
                _activeChanges.value = auditedOutput.changes
                _activeWarnings.value = auditedOutput.warnings
                _activeProject.value = finalProject
                repo.upsertProject(finalProject)
                repo.replaceChanges(finalProject.id, finalOutput.changes)
                repo.replaceWarnings(finalProject.id, finalOutput.warnings)
                repo.saveFrameCache(finalProject.id, "before", finalOutput.beforeFrame)
                repo.saveFrameCache(finalProject.id, "after", finalOutput.afterFrame)

                val doneStages = PipelineStageMapper.mapToStages(
                    workerItems = latestWorkerItems,
                    rowsIn = initialRows,
                    rowsOut = finalRowsOut,
                    autoRepairChanges = repairChangesCount,
                    summaryState = WorkerExecState.DONE,
                    summaryNote = if (wantsNarrative) {
                        if (settings.value.languageCode == "ur") "خلاصہ + QA ${finalQa.overallScore}/100" else "Summary + QA ${finalQa.overallScore}/100"
                    } else {
                        if (settings.value.languageCode == "ur") "بنیادی خلاصہ + QA ${finalQa.overallScore}/100" else "Basic summary + QA ${finalQa.overallScore}/100"
                    },
                    finalFilesState = if (accuracyReport.allPassed) WorkerExecState.DONE else WorkerExecState.VERIFYING,
                    finalFilesNote = if (accuracyReport.allPassed) {
                        if (settings.value.languageCode == "ur") "آڈٹ پاس — ڈیٹا، خلاصہ اور ڈیش بورڈ تیار" else "Audit passed — data, summary & dashboard ready"
                    } else {
                        if (settings.value.languageCode == "ur") "آڈٹ الرٹ: فائنل سے پہلے جائزہ لیں" else "Audit flagged ${accuracyReport.failedChecks.size} check(s) before Final"
                    },
                    isUrdu = settings.value.languageCode == "ur"
                )
                _processState.value = _processState.value.copy(
                    progress = 1f,
                    isRunning = false,
                    stages = doneStages,
                    currentStage = AutoPipelineStep.FINAL_FILES,
                    totalChangesCount = totalChangeCount,
                    rowsOut = finalRowsOut,
                    qaGateBanner = if (settings.value.languageCode == "ur") {
                        "فائنل آڈٹ مکمل: ${finalQa.overallScore}/100 (${finalQa.grade})"
                    } else {
                        "Final QA Complete: ${finalQa.overallScore}/100 (${finalQa.grade})"
                    }
                )
                _workflowStep.value = WorkflowStep.REVIEW
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _processState.value = _processState.value.copy(isRunning = false)
                reportError("Worker Pipeline", e.message ?: "Processing error occurred.", "Check the input file format or try disabling optional workers.")
                _workflowStep.value = WorkflowStep.CUSTOMIZE
            }
        }
    }

    fun cancelProcessing() {
        pipelineCancelled = true
        pipelineJob?.cancel()
        _processState.value = _processState.value.copy(isRunning = false)
        _workflowStep.value = WorkflowStep.CUSTOMIZE
    }

    // --- Review Actions ---

    fun toggleChangeReverted(changeId: String) {
        val updatedList = _activeChanges.value.map {
            if (it.id == changeId) it.copy(reverted = !it.reverted) else it
        }
        _activeChanges.value = updatedList
        val curOut = _pipelineOutput.value
        if (curOut != null) {
            val audit = _activeProject.value?.let { proj ->
                com.example.workers.AccuracyAudit.run(
                    output = curOut,
                    project = proj,
                    activeChanges = updatedList.filter { !it.reverted },
                    exportedFiles = _exportedFiles.value,
                    exportConfig = _exportConfig.value
                )
            }
            _pipelineOutput.value = curOut.copy(changes = updatedList, accuracyReport = audit ?: curOut.accuracyReport)
        }
        viewModelScope.launch {
            val target = updatedList.firstOrNull { it.id == changeId } ?: return@launch
            repo.setChangeReverted(changeId, target.reverted)
        }
    }

    fun applyWarningFix(warning: DataWarning) {
        val out = _pipelineOutput.value ?: return
        val (newFrame, change) = WorkerPipeline.applyWarningFix(out.afterFrame, warning.fixKey)
        val newWarnings = _activeWarnings.value.map { if (it.id == warning.id) it.copy(fixed = true) else it }
        val newChanges = if (change != null) _activeChanges.value + change else _activeChanges.value
        _activeWarnings.value = newWarnings
        _activeChanges.value = newChanges
        _pipelineOutput.value = out.copy(afterFrame = newFrame, changes = newChanges, warnings = newWarnings)
        val project = _activeProject.value ?: return
        viewModelScope.launch {
            val reconstructed = runFastReconstructAnalytics(
                before = out.beforeFrame,
                after = newFrame,
                changes = newChanges,
                warnings = newWarnings,
                project = project
            ).copy(logs = out.logs, stepFrames = out.stepFrames)
            val audit = com.example.workers.AccuracyAudit.run(
                output = reconstructed,
                project = project,
                activeChanges = newChanges.filter { !it.reverted },
                exportedFiles = emptyList(),
                exportConfig = _exportConfig.value
            )
            val qualityAfter = ValueParsers.buildDataSummary(newFrame).qualityScore
            val updatedProj = project.copy(
                domain = reconstructed.analysis?.domain ?: project.domain,
                rowCount = newFrame.rowCount,
                colCount = newFrame.colCount,
                qualityScore = qualityAfter
            )
            _pipelineOutput.value = reconstructed.copy(accuracyReport = audit)
            _activeProject.value = updatedProj
            _exportedFiles.value = emptyList()
            repo.markWarningFixed(warning.id)
            repo.upsertProject(updatedProj)
            repo.replaceChanges(project.id, newChanges)
            repo.saveFrameCache(project.id, "after", newFrame)
            emitToast("Warning fixed and stats updated.")
        }
    }

    fun addManualColumn(columnName: String, defaultValue: String) {
        val out = _pipelineOutput.value ?: return
        val cleanName = ValueParsers.normalizeHeader(columnName, out.afterFrame.colCount)
        if (cleanName in out.afterFrame.columns) {
            emitToast("Column '$cleanName' already exists.")
            return
        }
        val newCols = out.afterFrame.columns + cleanName
        val newRows = out.afterFrame.rows.map { it + defaultValue }
        val newFrame = out.afterFrame.copy(columns = newCols, rows = newRows)
        val newChange = DataChange(
            worker = WorkerName.ENTRY,
            type = "manual_add_column",
            description = "Added manual column '$cleanName' (default: '$defaultValue')",
            descriptionEn = "Added manual column '$cleanName' with default value '$defaultValue'"
        )
        persistManualEdit(out, newFrame, newChange)
    }

    fun renameManualColumn(oldName: String, newName: String) {
        val out = _pipelineOutput.value ?: return
        val idx = out.afterFrame.columns.indexOf(oldName)
        if (idx < 0 || newName.isBlank()) return
        val cleanNew = ValueParsers.normalizeHeader(newName, idx)
        val newCols = out.afterFrame.columns.toMutableList().also { it[idx] = cleanNew }
        val newFrame = out.afterFrame.copy(columns = newCols)
        val newChange = DataChange(
            worker = WorkerName.ENTRY,
            type = "manual_rename_column",
            description = "Renamed column '$oldName' to '$cleanNew'",
            descriptionEn = "Renamed column '$oldName' to '$cleanNew'"
        )
        persistManualEdit(out, newFrame, newChange)
    }

    fun replaceManualValue(columnName: String, findText: String, replaceText: String) {
        val out = _pipelineOutput.value ?: return
        val idx = out.afterFrame.columns.indexOf(columnName)
        if (idx < 0 || findText.isEmpty()) return
        var count = 0
        val newRows = out.afterFrame.rows.map { row ->
            val current = row.getOrNull(idx).orEmpty()
            if (current.equals(findText, ignoreCase = true)) {
                count++
                row.toMutableList().also { it[idx] = replaceText }
            } else row
        }
        val newFrame = out.afterFrame.copy(rows = newRows)
        val newChange = DataChange(
            worker = WorkerName.CLEANING,
            type = "manual_fix_value",
            description = "Replaced $count occurrence(s) of '$findText' with '$replaceText' in '$columnName'",
            descriptionEn = "Replaced $count value(s) of '$findText' with '$replaceText' in '$columnName'"
        )
        persistManualEdit(out, newFrame, newChange)
    }

    private fun persistManualEdit(out: PipelineOutput, newFrame: DataFrame, change: DataChange) {
        val newChanges = _activeChanges.value + change
        _activeChanges.value = newChanges
        _pipelineOutput.value = out.copy(afterFrame = newFrame, changes = newChanges)
        val project = _activeProject.value ?: return
        viewModelScope.launch {
            val reconstructed = runFastReconstructAnalytics(
                before = out.beforeFrame,
                after = newFrame,
                changes = newChanges,
                warnings = _activeWarnings.value,
                project = project
            ).copy(logs = out.logs, stepFrames = out.stepFrames)
            val audit = com.example.workers.AccuracyAudit.run(
                output = reconstructed,
                project = project,
                activeChanges = newChanges.filter { !it.reverted },
                exportedFiles = emptyList(),
                exportConfig = _exportConfig.value
            )
            val qualityAfter = ValueParsers.buildDataSummary(newFrame).qualityScore
            val updatedProj = project.copy(
                domain = reconstructed.analysis?.domain ?: project.domain,
                rowCount = newFrame.rowCount,
                colCount = newFrame.colCount,
                qualityScore = qualityAfter
            )
            _pipelineOutput.value = reconstructed.copy(accuracyReport = audit)
            _activeProject.value = updatedProj
            _exportedFiles.value = emptyList()
            repo.upsertProject(updatedProj)
            repo.replaceChanges(project.id, newChanges)
            repo.saveFrameCache(project.id, "after", newFrame)
            emitToast("Manual edit saved and analytics updated.")
        }
    }

    fun runAiDataScientistFix(customInstruction: String = "") {
        val project = _activeProject.value ?: return
        val out = _pipelineOutput.value ?: return
        if (_aiRepairRunning.value) return
        viewModelScope.launch {
            _aiRepairRunning.value = true
            try {
                val isUrdu = settings.value.languageCode == "ur"
                val res = withContext(Dispatchers.Default) {
                    AiDataScientist.analyzeAndAutoFix(
                        frame = out.afterFrame,
                        fileName = project.originalFileName,
                        instructions = customInstruction.trim().ifBlank { project.instructions },
                        isUrdu = isUrdu,
                        useCloudGemini = project.aiProviderMode != AiProviderMode.NONE,
                        customOnlyCommand = customInstruction.isNotBlank(),
                        settings = settings.value,
                        requestedMode = project.aiProviderMode
                    )
                }
                _dataScientistReport.value = res.report
                if (res.changes.isNotEmpty()) {
                    val mergedChanges = res.changes + _activeChanges.value
                    val mergedWarnings = (res.warnings + _activeWarnings.value).distinctBy { it.message }
                    val updatedOutput = runFastReconstructAnalytics(
                        before = out.beforeFrame,
                        after = res.updatedFrame,
                        changes = mergedChanges,
                        warnings = mergedWarnings,
                        project = project
                    )
                    val updatedProj = project.copy(
                        domain = res.report.domainDetected.ifBlank { updatedOutput.analysis?.domain ?: project.domain },
                        rowCount = res.updatedFrame.rowCount,
                        colCount = res.updatedFrame.colCount,
                        qualityScore = res.report.healthScoreAfter
                    )
                    _pipelineOutput.value = updatedOutput
                    _activeChanges.value = mergedChanges
                    _activeWarnings.value = mergedWarnings
                    _activeProject.value = updatedProj
                    repo.upsertProject(updatedProj)
                    repo.replaceChanges(updatedProj.id, mergedChanges)
                    repo.replaceWarnings(updatedProj.id, mergedWarnings)
                    repo.saveFrameCache(updatedProj.id, "after", res.updatedFrame)
                    emitToast(
                        if (isUrdu) "AI ڈیٹا سائنٹسٹ نے ${res.changes.size} اصلاحات (${res.report.cellsModifiedCount} سیلز) مکمل کر دیں!"
                        else "AI Data Scientist applied ${res.changes.size} fix(es) (${res.report.cellsModifiedCount} cells updated)!"
                    )
                } else {
                    emitToast(
                        if (isUrdu) "AI ڈیٹا سائنٹسٹ کو مزید کوئی خرابی نہیں ملی۔"
                        else "AI Data Scientist found no additional errors to fix."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportError("AI Data Scientist", e.message ?: "Auto-fix failed.", "Try again or check your connection.")
            } finally {
                _aiRepairRunning.value = false
            }
        }
    }

    fun regenerateNarrative() {
        val project = _activeProject.value ?: return
        val out = _pipelineOutput.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = AiService.generateNarrative(project, out.copy(changes = _activeChanges.value), settings.value)
            _aiOfflineBannerVisible.value = res.usedFallbackOffline && project.aiProviderMode != AiProviderMode.NONE
            res.switchToastMessage?.let { emitToast(it) }
            val updated = project.copy(aiNarrative = res.text, aiUsedProvider = res.providerUsed)
            _activeProject.value = updated
            repo.upsertProject(updated)
            _isBusy.value = false
            emitToast("Narrative updated (${res.providerUsed}).")
        }
    }

    fun finalizeToExport() {
        val project = _activeProject.value ?: return
        val currentOut = _pipelineOutput.value
        val auditReport = if (currentOut != null) {
            com.example.workers.AccuracyAudit.run(
                output = currentOut,
                project = project,
                activeChanges = _activeChanges.value.filter { !it.reverted },
                exportedFiles = _exportedFiles.value,
                exportConfig = _exportConfig.value
            ).also { rep ->
                _pipelineOutput.value = currentOut.copy(accuracyReport = rep)
            }
        } else null
        val canMarkFinal = auditReport == null || auditReport.isFinalVerified
        val updated = project.copy(
            status = if (canMarkFinal) ProjectStatus.COMPLETED else ProjectStatus.IN_PROGRESS,
            completedAt = if (canMarkFinal) (project.completedAt ?: System.currentTimeMillis()) else null,
            lastStep = WorkflowStep.EXPORT
        )
        if (!canMarkFinal) {
            val failedCount = auditReport?.failedChecks?.size ?: 1
            emitToast(
                if (settings.value.languageCode == "ur") {
                    "تصحیح درکار: $failedCount آڈٹ چیک فیل ہیں — فائل فائنل مارک نہیں کی گئی۔"
                } else {
                    "Not marked Final: $failedCount accuracy check(s) failed — review details on Export screen."
                }
            )
        }
        _activeProject.value = updated
        val currentCfg = _exportConfig.value
        val isNewProject = lastExportProjectId != project.id
        lastExportProjectId = project.id
        _exportConfig.value = if (isNewProject) {
            ExportConfig(
                mode = ExportMode.COMBINED_SINGLE,
                formats = project.outputFormats.ifEmpty { setOf(OutputFormat.PDF, OutputFormat.EXCEL) },
                customTitle = "${project.clientName} — Analytical Report",
                customSubtitle = "",
                customAuthor = "",
                whiteLabelClean = true,
                includeOrderNumber = false
            )
        } else {
            currentCfg.copy(
                formats = project.outputFormats.ifEmpty { setOf(OutputFormat.PDF, OutputFormat.EXCEL) }
            )
        }
        _showExportSetupDialog.value = false
        viewModelScope.launch {
            repo.upsertProject(updated)
            _workflowStep.value = WorkflowStep.EXPORT
        }
    }

    // --- Export Actions ---

    fun openExportSetupDialog() {
        _showExportSetupDialog.value = true
    }

    fun dismissExportSetupDialog() {
        _showExportSetupDialog.value = false
    }

    fun confirmAndGenerateExports(config: ExportConfig) {
        _exportConfig.value = config
        _showExportSetupDialog.value = false
        val project = _activeProject.value
        if (project != null) {
            val updatedProject = project.copy(outputFormats = config.formats.ifEmpty { project.outputFormats })
            _activeProject.value = updatedProject
            viewModelScope.launch { repo.upsertProject(updatedProject) }
        }
        generateExportFiles()
    }

    fun generateExportFiles() {
        val project = _activeProject.value ?: return
        val out = _pipelineOutput.value ?: return
        val cfg = _exportConfig.value.copy(
            formats = _exportConfig.value.formats.ifEmpty { project.outputFormats }
        )
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val files = withContext(Dispatchers.IO) {
                    ExportManager.generateExports(
                        context = getApplication(),
                        project = project,
                        output = out.copy(changes = _activeChanges.value),
                        settings = settings.value,
                        config = cfg
                    )
                }
                _exportedFiles.value = files
                val exportAudit = withContext(Dispatchers.Default) {
                    com.example.workers.AccuracyAudit.run(
                        output = out,
                        project = project,
                        activeChanges = _activeChanges.value.filter { !it.reverted },
                        exportedFiles = files,
                        exportConfig = cfg
                    )
                }
                _pipelineOutput.value = out.copy(accuracyReport = exportAudit)
                val updatedStatusProject = project.copy(
                    status = if (exportAudit.isFinalVerified) ProjectStatus.COMPLETED else ProjectStatus.IN_PROGRESS,
                    completedAt = if (exportAudit.isFinalVerified) (project.completedAt ?: System.currentTimeMillis()) else null,
                    outputFormats = cfg.formats.ifEmpty { project.outputFormats }
                )
                _activeProject.value = updatedStatusProject
                repo.upsertProject(updatedStatusProject)
                val modeText = if (cfg.mode == ExportMode.SEPARATE_BY_STEP) "separate step files" else "combined package"
                if (exportAudit.isFinalVerified) {
                    emitToast("Verified & generated ${files.size} final file(s) ($modeText).")
                } else {
                    emitToast("Generated ${files.size} file(s), NOT marked Final: ${exportAudit.failedChecks.size} accuracy check(s) failed.")
                }
            } catch (e: Exception) {
                reportError("Export Engine", e.message ?: "Failed to create export files.", "Check available phone storage and selected output formats.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveExportToUri(sourcePath: String, destinationUri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                ExportManager.copyExportToUri(getApplication(), sourcePath, destinationUri)
            }
            emitToast(if (ok) "Saved to phone successfully." else "Could not save file.")
        }
    }

    fun shareExportFile(file: ExportedFileInfo) {
        runCatching {
            ExportManager.shareFile(
                context = getApplication(),
                filePath = file.filePath,
                mimeType = file.format.mimeType,
                title = "Share ${file.format.displayName} Report"
            )
        }.onFailure {
            reportError("Share", it.message ?: "Unable to open share sheet.", "Try saving the file to your phone first.")
        }
    }

    fun shareOriginalFile(project: StudioProject) {
        if (project.originalFilePath.isBlank() || !File(project.originalFilePath).exists()) {
            emitToast("Original file is not available on disk.")
            return
        }
        val ext = project.originalFileName.substringAfterLast('.', "csv").lowercase()
        val mime = when (ext) {
            "xlsx" -> OutputFormat.EXCEL.mimeType
            "docx" -> OutputFormat.WORD.mimeType
            else -> OutputFormat.CSV.mimeType
        }
        runCatching {
            ExportManager.shareFile(getApplication(), project.originalFilePath, mime, "Original: ${project.originalFileName}")
        }.onFailure {
            reportError("Original File", it.message ?: "Could not share original file.", "Check that the file still exists.")
        }
    }

    fun shareDeliveryMessage() {
        val msg = _activeProject.value?.deliveryMessage.orEmpty()
        if (msg.isBlank()) return
        ExportManager.shareText(getApplication(), msg, "Fiverr Delivery Message")
    }

    private suspend fun runFastReconstructAnalytics(
        before: DataFrame,
        after: DataFrame,
        changes: List<DataChange>,
        warnings: List<DataWarning>,
        project: StudioProject
    ): PipelineOutput = withContext(Dispatchers.Default) {
        val selected = project.selectedWorkers
        val opts = WorkerOptions(languageCode = project.reportLanguage)

        val a = if (WorkerName.ANALYSIS in selected) {
            com.example.workers.AnalysisWorker.run(after, opts).analysis
        } else null
        val st = if (WorkerName.STATISTICS in selected) {
            com.example.workers.StatisticsWorker.run(after, opts).stats
        } else emptyList()
        val gr = if (WorkerName.GRAPH in selected) {
            com.example.workers.GraphWorker.run(after, opts).charts
        } else emptyList()
        val db = if (WorkerName.DASHBOARD in selected) {
            com.example.workers.DashboardWorker.run(after, opts, a, st, gr).dashboard
        } else null
        val pr = if (WorkerName.PREDICTION in selected) {
            com.example.workers.PredictionWorker.run(after, opts).prediction
        } else null
        val runMl = project.includeMlLab
        val ml = if (runMl) com.example.workers.MlEngine.analyze(after) else null

        PipelineOutput(
            beforeFrame = before,
            afterFrame = after,
            changes = changes,
            warnings = warnings,
            logs = emptyList(),
            analysis = a,
            stats = st,
            charts = gr,
            dashboard = db,
            prediction = pr,
            mlReport = ml
        )
    }
}
