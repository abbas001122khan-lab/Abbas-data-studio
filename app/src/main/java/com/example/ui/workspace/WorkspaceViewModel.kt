package com.example.ui.workspace

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ChangeAuditEntry
import com.example.core.ChangePreview
import com.example.core.CleaningPlan
import com.example.core.ColumnFormatRule
import com.example.core.ConfirmedResultItem
import com.example.core.DatasetProfileReport
import com.example.core.DatasetSnapshot
import com.example.core.FieldRule
import com.example.core.FormattingTemplate
import com.example.core.MergeColumnsOp
import com.example.core.PlainError
import com.example.core.SharedWorkspaceProject
import com.example.core.SplitColumnOp
import com.example.core.StudioMath
import com.example.core.StudioModule
import com.example.core.StudioPersistence
import com.example.data.SettingsStore
import com.example.feature.allinone.AllInOneEngine
import com.example.feature.allinone.AllInOneOptions
import com.example.feature.allinone.AllInOnePipelineResult
import com.example.feature.earn.ClientOrder
import com.example.feature.filestudio.StudioExportFormat
import com.example.feature.results.ResultExportSelection
import com.example.feature.results.ResultsEngine
import com.example.feature.analysis.AnalysisEngine
import com.example.feature.analysis.AnalysisReport
import com.example.feature.cleaning.CleaningEngine
import com.example.feature.cleaning.RawImportResult
import com.example.feature.dashboard.DashboardConfig
import com.example.feature.dashboard.DashboardEngine
import com.example.feature.dashboard.DashboardKpiSpec
import com.example.feature.dashboard.DashboardModel
import com.example.feature.dashboard.KpiAgg
import com.example.feature.entry.EntryEngine
import com.example.feature.filestudio.FileStudioEngine
import com.example.feature.filestudio.FileStudioOptions
import com.example.feature.filestudio.FileStudioPreviewModel
import com.example.feature.formatting.FormattingEngine
import com.example.feature.ocr.ImagePdfToExcelEngine
import com.example.feature.ocr.OcrExtractionResult
import com.example.feature.powerbi.PowerBiKitBundle
import com.example.feature.powerbi.PowerBiKitEngine
import com.example.feature.powerbi.PowerBiTableSpec
import com.example.feature.powerbi.PowerBiThemePreset
import com.example.feature.scripts.ScriptBundle
import com.example.feature.scripts.ScriptsEngine
import com.example.feature.templatefill.PlaceholderMapping
import com.example.feature.templatefill.TemplateFillEngine
import com.example.feature.templatefill.TemplateFillReport
import com.example.feature.templatefill.TemplateInspection
import com.example.model.AppSettings
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class MainTab { HOME, EARN, SETTINGS }

data class WorkspaceUiState(
    val settings: AppSettings = AppSettings(),
    val mainTab: MainTab = MainTab.HOME,
    val inProjectWorkspace: Boolean = false,
    val projects: List<SharedWorkspaceProject> = emptyList(),
    val activeProjectId: String? = null,
    val activeModule: StudioModule? = null, // null = Workspace Hub or Home
    val activeStep: Int = 1,
    val isBusy: Boolean = false,
    val error: PlainError? = null,
    val templates: List<FormattingTemplate> = emptyList(),
    // Cleaning transient import state
    val importSheets: List<String> = emptyList(),
    val importSelectedSheet: String = "",
    val importRawRows: List<List<String>> = emptyList(),
    val importHeaderRowIdx: Int = 0,
    val cleaningProfile: DatasetProfileReport? = null,
    val cleaningPlan: CleaningPlan = CleaningPlan(),
    val cleaningPreview: ChangePreview? = null,
    // Entry transient state
    val entryDraftRules: List<FieldRule> = emptyList(),
    val entryDraftRows: List<List<String>> = emptyList(),
    val entryPreview: ChangePreview? = null,
    // Formatting transient state
    val formattingSelectedCols: Set<String> = emptySet(),
    val formattingRules: Map<String, ColumnFormatRule> = emptyMap(),
    val formattingRenames: Map<String, String> = emptyMap(),
    val formattingSplit: SplitColumnOp? = null,
    val formattingMerge: MergeColumnsOp? = null,
    val formattingPreview: ChangePreview? = null,
    // Module 4: Analysis transient state
    val analysisValueCol: String = "",
    val analysisCategoryCol: String? = null,
    val analysisPivotCol: String? = null,
    val analysisDateCol: String? = null,
    val analysisSecondMetricCol: String? = null,
    val analysisForecastPeriods: Int = 3,
    val analysisReport: AnalysisReport? = null,
    // Module 5: Dashboard transient state
    val dashboardConfig: DashboardConfig = DashboardConfig(),
    val dashboardModel: DashboardModel? = null,
    val lastExportSummary: String? = null,
    // Module 6: Template Fill transient state
    val templateSourceFilePath: String? = null,
    val templateInspection: TemplateInspection? = null,
    val templateMappings: List<PlaceholderMapping> = emptyList(),
    val templateFillReport: TemplateFillReport? = null,
    // Module 7: Power BI Kit state
    val powerBiCandidateTables: List<PowerBiTableSpec> = emptyList(),
    val powerBiSelectedTableIds: Set<String> = emptySet(),
    val powerBiTheme: PowerBiThemePreset = PowerBiThemePreset.INDIGO_EXEC,
    val powerBiBundle: PowerBiKitBundle? = null,
    // Module 8: File Studio state
    val fileStudioOptions: FileStudioOptions = FileStudioOptions(),
    val fileStudioPreview: FileStudioPreviewModel? = null,
    // Module 9: Image/PDF to Excel state
    val ocrFilePath: String? = null,
    val ocrFileName: String? = null,
    val ocrMimeType: String = "image/jpeg",
    val ocrFileSizeKb: Long = 0L,
    val ocrConsentGranted: Boolean = false,
    val ocrResult: OcrExtractionResult? = null,
    // Module 10: Python/R Scripts state
    val scriptBundle: ScriptBundle? = null,
    // Module 11: All-in-One state
    val allInOneOptions: AllInOneOptions = AllInOneOptions(),
    val allInOneResult: AllInOnePipelineResult? = null,
    // Module 12: Results Vault state
    val resultSelection: ResultExportSelection = ResultExportSelection(),
    // Earn Client Orders state
    val earnOrders: List<ClientOrder> = emptyList()
) {
    val activeProject: SharedWorkspaceProject?
        get() = projects.firstOrNull { it.id == activeProjectId } ?: projects.firstOrNull()
}

class WorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val _state = MutableStateFlow(WorkspaceUiState())
    val state: StateFlow<WorkspaceUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var importJob: Job? = null
    @Volatile private var importCancelFlag = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            settingsStore.settingsFlow.collect { s ->
                _state.update { it.copy(settings = s) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = StudioPersistence.loadAllProjects(application)
            val templates = StudioPersistence.loadFormattingTemplates(application)
            val orders = StudioPersistence.loadEarnOrders(application)
            val initialProjects = if (loaded.isEmpty()) {
                val starter = SharedWorkspaceProject(name = "My First Project", clientName = "Client")
                StudioPersistence.saveProject(application, starter)
                listOf(starter)
            } else loaded
            _state.update {
                it.copy(
                    projects = initialProjects,
                    activeProjectId = initialProjects.firstOrNull()?.id,
                    templates = templates,
                    earnOrders = orders
                )
            }
        }
    }

    // ---- Theme & Language ----
    fun toggleDarkMode() {
        viewModelScope.launch {
            settingsStore.update { it.copy(darkMode = !it.darkMode) }
        }
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            settingsStore.update {
                it.copy(languageCode = if (it.languageCode == "ur") "en" else "ur")
            }
        }
    }

    // ---- Errors & Toast ----
    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    private fun showMessage(text: String) {
        _messages.tryEmit(text)
    }

    fun selectMainTab(tab: MainTab) {
        _state.update { it.copy(mainTab = tab, activeModule = null, inProjectWorkspace = false, error = null) }
    }

    fun exitWorkspaceToHome() {
        importJob?.cancel()
        _state.update { it.copy(inProjectWorkspace = false, activeModule = null, activeStep = 1, error = null) }
    }

    // ---- Projects ----
    fun createProject(name: String, clientName: String) {
        val cleanName = name.trim().ifEmpty { "New Project" }
        val proj = SharedWorkspaceProject(
            name = cleanName,
            clientName = clientName.trim()
        )
        viewModelScope.launch(Dispatchers.IO) {
            StudioPersistence.saveProject(getApplication(), proj)
            _state.update {
                it.copy(
                    projects = listOf(proj) + it.projects,
                    activeProjectId = proj.id,
                    inProjectWorkspace = true,
                    activeModule = null,
                    activeStep = 1,
                    mainTab = MainTab.HOME
                )
            }
            showMessage("Created '$cleanName'. Start by uploading a file in Module 1.")
        }
    }

    fun selectProject(projectId: String) {
        _state.update {
            it.copy(
                activeProjectId = projectId,
                inProjectWorkspace = true,
                activeModule = null,
                activeStep = 1,
                error = null,
                mainTab = MainTab.HOME
            )
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            StudioPersistence.deleteProject(getApplication(), projectId)
            _state.update { st ->
                val remaining = st.projects.filterNot { it.id == projectId }
                val finalList = remaining.ifEmpty {
                    val fresh = SharedWorkspaceProject(name = "My First Project")
                    StudioPersistence.saveProject(getApplication(), fresh)
                    listOf(fresh)
                }
                st.copy(
                    projects = finalList,
                    activeProjectId = if (st.activeProjectId == projectId) finalList.first().id else st.activeProjectId
                )
            }
            showMessage("Project deleted.")
        }
    }

    // ---- Module Navigation ----
    fun openModule(module: StudioModule) {
        if (!module.isLive) {
            showMessage("${module.titleEn} arrives in Stage ${module.stage}. Modules 1–9 are ready now.")
            return
        }
        val proj = _state.value.activeProject ?: return
        val frame = proj.workingFrame
        _state.update { st ->
            when (module) {
                StudioModule.DATA_ENTRY -> {
                    val rules = proj.fieldRules.ifEmpty {
                        frame.columns.map { col ->
                            FieldRule(name = col)
                        }
                    }
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        entryDraftRules = rules,
                        entryDraftRows = frame.rows,
                        entryPreview = null
                    )
                }
                StudioModule.CLEANING -> {
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        importRawRows = if (frame.columns.isNotEmpty()) listOf(frame.columns) + frame.rows else emptyList(),
                        importSheets = if (frame.sheetName.isNotBlank()) listOf(frame.sheetName) else emptyList(),
                        importSelectedSheet = frame.sheetName,
                        importHeaderRowIdx = 0,
                        cleaningProfile = if (frame.columns.isNotEmpty()) CleaningEngine.profile(frame) else null,
                        cleaningPlan = CleaningPlan(),
                        cleaningPreview = null
                    )
                }
                StudioModule.FORMATTING -> {
                    val defaultRules = frame.columns.associateWith { ColumnFormatRule(columnName = it) }
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        formattingSelectedCols = frame.columns.toSet(),
                        formattingRules = defaultRules,
                        formattingRenames = emptyMap(),
                        formattingSplit = null,
                        formattingMerge = null,
                        formattingPreview = null
                    )
                }
                StudioModule.ANALYSIS -> {
                    val types = if (frame.columns.isNotEmpty()) ValueParsers.inferColumnTypes(frame) else emptyMap()
                    val defaultVal = frame.columns.firstOrNull {
                        (types[it] == ColumnType.NUMBER || types[it] == ColumnType.CURRENCY) && !ValueParsers.isIdentifierColumn(it, emptyList())
                    } ?: frame.columns.lastOrNull().orEmpty()
                    val defaultDate = frame.columns.firstOrNull { types[it] == ColumnType.DATE }
                    val defaultCat = frame.columns.firstOrNull { it != defaultVal && it != defaultDate && types[it] == ColumnType.TEXT }
                    val report = if (frame.rows.isNotEmpty() && defaultVal.isNotBlank()) {
                        AnalysisEngine.runAnalysis(frame, defaultVal, defaultCat, null, defaultDate, null, 3)
                    } else null
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        analysisValueCol = defaultVal,
                        analysisCategoryCol = defaultCat,
                        analysisPivotCol = null,
                        analysisDateCol = defaultDate,
                        analysisSecondMetricCol = null,
                        analysisForecastPeriods = 3,
                        analysisReport = report
                    )
                }
                StudioModule.DASHBOARD -> {
                    val types = if (frame.columns.isNotEmpty()) ValueParsers.inferColumnTypes(frame) else emptyMap()
                    val defaultVal = frame.columns.firstOrNull {
                        (types[it] == ColumnType.NUMBER || types[it] == ColumnType.CURRENCY) && !ValueParsers.isIdentifierColumn(it, emptyList())
                    } ?: frame.columns.lastOrNull().orEmpty()
                    val defaultDate = frame.columns.firstOrNull { types[it] == ColumnType.DATE }
                    val defaultCat = frame.columns.firstOrNull { it != defaultVal && it != defaultDate && types[it] == ColumnType.TEXT }
                    val defaultKpis = if (defaultVal.isNotBlank()) {
                        listOf(
                            DashboardKpiSpec(defaultVal, KpiAgg.SUM),
                            DashboardKpiSpec(defaultVal, KpiAgg.AVERAGE),
                            DashboardKpiSpec(defaultVal, KpiAgg.COUNT)
                        )
                    } else emptyList()
                    val cfg = DashboardConfig(
                        title = "${proj.name} Dashboard",
                        selectedKpis = defaultKpis,
                        categoryColumn = defaultCat,
                        dateColumn = defaultDate,
                        chartValueColumn = defaultVal.ifBlank { null }
                    )
                    val model = if (frame.columns.isNotEmpty()) DashboardEngine.buildDashboard(frame, cfg) else null
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        dashboardConfig = cfg,
                        dashboardModel = model,
                        lastExportSummary = null
                    )
                }
                StudioModule.TEMPLATE_FILL -> {
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        templateSourceFilePath = null,
                        templateInspection = null,
                        templateMappings = emptyList(),
                        templateFillReport = null,
                        lastExportSummary = null
                    )
                }
                StudioModule.POWER_BI_KIT -> {
                    val candidates = PowerBiKitEngine.discoverCandidateTables(frame)
                    val defaultIds = candidates.map { it.id }.toSet()
                    val bundle = if (frame.rows.isNotEmpty()) {
                        PowerBiKitEngine.buildKitBundle(proj.name, frame, defaultIds, st.powerBiTheme)
                    } else null
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        powerBiCandidateTables = candidates,
                        powerBiSelectedTableIds = defaultIds,
                        powerBiBundle = bundle,
                        lastExportSummary = null
                    )
                }
                StudioModule.FILE_STUDIO -> {
                    val opts = FileStudioOptions(
                        reportTitle = "${proj.name} Report",
                        clientSubtitle = proj.clientName
                    )
                    val prev = if (frame.columns.isNotEmpty()) FileStudioEngine.buildPreview(frame, opts) else null
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        fileStudioOptions = opts,
                        fileStudioPreview = prev,
                        lastExportSummary = null
                    )
                }
                StudioModule.IMAGE_PDF_TO_EXCEL -> {
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        ocrFilePath = null,
                        ocrFileName = null,
                        ocrFileSizeKb = 0L,
                        ocrConsentGranted = false,
                        ocrResult = null,
                        lastExportSummary = null
                    )
                }
                StudioModule.SCRIPTS -> {
                    val bundle = if (frame.columns.isNotEmpty()) {
                        ScriptsEngine.generateBundle(
                            projectName = proj.name,
                            sourceFileName = proj.originalFile?.fileName ?: "cleaned_data.csv",
                            frame = frame,
                            cleaningPlan = st.cleaningPlan,
                            auditLog = proj.auditLog
                        )
                    } else null
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        scriptBundle = bundle,
                        lastExportSummary = null
                    )
                }
                StudioModule.ALL_IN_ONE -> {
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        allInOneOptions = AllInOneOptions(cleaningPlan = st.cleaningPlan, logoLabel = proj.clientName),
                        allInOneResult = null,
                        lastExportSummary = null
                    )
                }
                StudioModule.RESULTS -> {
                    st.copy(
                        activeModule = module,
                        activeStep = 1,
                        error = null,
                        lastExportSummary = null
                    )
                }
            }
        }
    }

    fun exitToHome() {
        importJob?.cancel()
        _state.update { it.copy(activeModule = null, activeStep = 1, error = null) }
    }

    fun setStep(step: Int) {
        _state.update { it.copy(activeStep = step, error = null) }
    }

    // ---- Shared Dataset Undo ----
    fun undoLastChange() {
        val proj = _state.value.activeProject ?: return
        val lastSnap = proj.undoStack.lastOrNull()
        if (lastSnap == null) {
            showMessage("Nothing to undo yet.")
            return
        }
        val restored = proj.copy(
            workingFrame = lastSnap.frame,
            undoStack = proj.undoStack.dropLast(1),
            updatedAtMs = System.currentTimeMillis(),
            auditLog = proj.auditLog + ChangeAuditEntry(
                module = _state.value.activeModule ?: StudioModule.CLEANING,
                actionTitle = "Undo: ${lastSnap.label}",
                description = "Restored dataset to state before '${lastSnap.label}'.",
                beforeRows = proj.workingFrame.rowCount,
                afterRows = lastSnap.frame.rowCount,
                cellsChanged = 0,
                treatmentNote = "Reverted via Undo stack",
                totalsSummary = StudioMath.computeTotalsLine(lastSnap.frame)
            )
        )
        persistUpdatedProject(restored)
        _state.update { st ->
            st.copy(
                entryDraftRows = lastSnap.frame.rows,
                cleaningProfile = CleaningEngine.profile(lastSnap.frame),
                cleaningPreview = null,
                entryPreview = null,
                formattingPreview = null
            )
        }
        showMessage("Undid '${lastSnap.label}' (${lastSnap.frame.rowCount} rows restored).")
    }

    private fun commitPreview(preview: ChangePreview, fieldRulesOverride: List<FieldRule>? = null) {
        val proj = _state.value.activeProject ?: return
        val snap = DatasetSnapshot(label = preview.actionTitle, frame = proj.workingFrame.deepCopy())
        val totals = StudioMath.computeTotalsLine(preview.candidateFrame)
        val resultItem = ConfirmedResultItem(
            module = preview.module,
            title = preview.actionTitle,
            summary = "${preview.afterStats.rowCount} rows × ${preview.afterStats.colCount} cols · ${preview.cellsChanged} cell(s) changed",
            detailLine = totals,
            rowCount = preview.afterStats.rowCount
        )
        val updated = proj.copy(
            workingFrame = preview.candidateFrame.deepCopy(),
            fieldRules = fieldRulesOverride ?: proj.fieldRules,
            undoStack = (proj.undoStack + snap).takeLast(12),
            updatedAtMs = System.currentTimeMillis(),
            auditLog = proj.auditLog + ChangeAuditEntry(
                module = preview.module,
                actionTitle = preview.actionTitle,
                description = preview.description,
                beforeRows = preview.beforeStats.rowCount,
                afterRows = preview.afterStats.rowCount,
                cellsChanged = preview.cellsChanged,
                treatmentNote = preview.treatmentNote,
                totalsSummary = totals
            ),
            resultsVault = proj.resultsVault + resultItem
        )
        persistUpdatedProject(updated)
        showMessage("Saved & added to Results: ${preview.afterStats.rowCount} rows.")
    }

    private fun recordConfirmedResult(
        module: StudioModule,
        title: String,
        summary: String,
        detailLine: String = "",
        rowCount: Int = 0
    ) {
        val proj = _state.value.activeProject ?: return
        val item = ConfirmedResultItem(
            module = module,
            title = title,
            summary = summary,
            detailLine = detailLine,
            rowCount = rowCount
        )
        persistUpdatedProject(
            proj.copy(
                updatedAtMs = System.currentTimeMillis(),
                resultsVault = proj.resultsVault + item
            )
        )
    }

    private fun persistUpdatedProject(updated: SharedWorkspaceProject) {
        _state.update { st ->
            st.copy(projects = st.projects.map { if (it.id == updated.id) updated else it })
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { StudioPersistence.saveProject(getApplication(), updated) }
        }
    }

    // ---- Module 1: Data Entry Actions ----
    fun updateEntryRules(rules: List<FieldRule>) {
        _state.update { it.copy(entryDraftRules = rules, entryPreview = null) }
    }

    fun updateEntryRows(rows: List<List<String>>) {
        _state.update { it.copy(entryDraftRows = rows, entryPreview = null) }
    }

    fun prepareEntryPreview(removeExactDuplicates: Boolean) {
        val proj = _state.value.activeProject ?: return
        val st = _state.value
        val preview = EntryEngine.buildPreview(
            previousFrame = proj.workingFrame,
            rules = st.entryDraftRules,
            draftRows = st.entryDraftRows,
            removeExactDuplicates = removeExactDuplicates
        )
        _state.update { it.copy(entryPreview = preview, activeStep = 5) }
    }

    fun approveAndApplyEntry() {
        val preview = _state.value.entryPreview ?: return
        commitPreview(preview, fieldRulesOverride = _state.value.entryDraftRules)
        _state.update {
            it.copy(
                entryDraftRows = preview.candidateFrame.rows,
                entryPreview = null
            )
        }
    }

    // ---- Module 2: Cleaning Actions ----
    fun importFileFromUri(uri: Uri) {
        val proj = _state.value.activeProject ?: return
        importJob?.cancel()
        importCancelFlag = false
        _state.update { it.copy(isBusy = true, error = null) }
        importJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val orig = StudioPersistence.copyImmutableOriginal(getApplication(), proj.id, uri)
                if (importCancelFlag) {
                    _state.update { it.copy(isBusy = false) }
                    return@launch
                }
                when (val res = CleaningEngine.inspectAndReadFile(File(orig.absolutePath), isCancelled = { importCancelFlag })) {
                    is RawImportResult.Success -> {
                        val headerFrame = CleaningEngine.buildFrameWithHeader(res.rawRows, 0, res.selectedSheet)
                        val origWithMeta = orig.copy(rowCountAtImport = headerFrame.rowCount, colCountAtImport = headerFrame.colCount)
                        val updatedProj = proj.copy(
                            originalFile = origWithMeta,
                            updatedAtMs = System.currentTimeMillis()
                        )
                        StudioPersistence.saveProject(getApplication(), updatedProj)
                        withContext(Dispatchers.Main) {
                            _state.update { st ->
                                st.copy(
                                    projects = st.projects.map { if (it.id == updatedProj.id) updatedProj else it },
                                    isBusy = false,
                                    importSheets = res.sheets,
                                    importSelectedSheet = res.selectedSheet,
                                    importRawRows = res.rawRows,
                                    importHeaderRowIdx = 0,
                                    cleaningProfile = CleaningEngine.profile(headerFrame),
                                    cleaningPreview = null,
                                    activeStep = 2
                                )
                            }
                            showMessage("Imported '${orig.fileName}' (${headerFrame.rowCount} rows). Original copy locked.")
                        }
                    }
                    is RawImportResult.Cancelled -> {
                        _state.update { it.copy(isBusy = false) }
                        showMessage(res.message)
                    }
                    is RawImportResult.Failure -> {
                        _state.update { it.copy(isBusy = false, error = res.error) }
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Import failed",
                            message = e.message ?: "Could not copy the selected file.",
                            suggestedFix = "Choose a local .xlsx or .csv file and make sure storage isn't full."
                        )
                    )
                }
            }
        }
    }

    fun cancelImport() {
        importCancelFlag = true
        importJob?.cancel()
        _state.update { it.copy(isBusy = false) }
        showMessage("Import cancelled. Original data unchanged.")
    }

    fun selectImportSheet(sheetName: String) {
        val orig = _state.value.activeProject?.originalFile ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = CleaningEngine.inspectAndReadFile(File(orig.absolutePath), requestedSheet = sheetName)) {
                is RawImportResult.Success -> {
                    val frame = CleaningEngine.buildFrameWithHeader(res.rawRows, 0, res.selectedSheet)
                    _state.update {
                        it.copy(
                            isBusy = false,
                            importSelectedSheet = res.selectedSheet,
                            importRawRows = res.rawRows,
                            importHeaderRowIdx = 0,
                            cleaningProfile = CleaningEngine.profile(frame),
                            cleaningPreview = null
                        )
                    }
                }
                is RawImportResult.Failure -> _state.update { it.copy(isBusy = false, error = res.error) }
                is RawImportResult.Cancelled -> _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun setHeaderRowIndex(idx: Int) {
        val st = _state.value
        if (st.importRawRows.isEmpty()) return
        val safeIdx = idx.coerceIn(0, st.importRawRows.lastIndex)
        val frame = CleaningEngine.buildFrameWithHeader(st.importRawRows, safeIdx, st.importSelectedSheet.ifBlank { "SharedData" })
        _state.update {
            it.copy(
                importHeaderRowIdx = safeIdx,
                cleaningProfile = CleaningEngine.profile(frame),
                cleaningPreview = null
            )
        }
    }

    fun loadKnownAnswerSampleIntoCleaning() {
        val proj = _state.value.activeProject ?: return
        val sampleCsv = """
            ID,Date,Region,Amount
            1,2026-01-05,North,100
            2,2026-01-10,South,200
            3,2026-02-01,North,300
            3,2026-02-01,North,300
            4,2026-02-15,"south ",400
            5,2026-03-01,North,1000
            6,2026-03-05,South,
        """.trimIndent()
        val parsed = com.example.data.parsers.CsvParser.parse(sampleCsv, "KnownAnswer")
        val rawRows = listOf(parsed.columns) + parsed.rows
        val updated = proj.copy(
            workingFrame = parsed,
            updatedAtMs = System.currentTimeMillis()
        )
        persistUpdatedProject(updated)
        _state.update {
            it.copy(
                importSheets = listOf("KnownAnswer"),
                importSelectedSheet = "KnownAnswer",
                importRawRows = rawRows,
                importHeaderRowIdx = 0,
                cleaningProfile = CleaningEngine.profile(parsed),
                cleaningPreview = null,
                activeStep = 3
            )
        }
        showMessage("Loaded sample dataset (7 rows with 1 duplicate, 1 trailing space, 1 blank).")
    }

    fun updateCleaningPlan(plan: CleaningPlan) {
        _state.update { it.copy(cleaningPlan = plan, cleaningPreview = null) }
    }

    fun prepareCleaningPreview() {
        val st = _state.value
        val frame = if (st.importRawRows.isNotEmpty()) {
            CleaningEngine.buildFrameWithHeader(st.importRawRows, st.importHeaderRowIdx, st.importSelectedSheet.ifBlank { "SharedData" })
        } else {
            st.activeProject?.workingFrame ?: DataFrame.EMPTY
        }
        if (frame.columns.isEmpty()) {
            _state.update {
                it.copy(
                    error = PlainError(
                        title = "No data loaded",
                        message = "Please import a CSV/XLSX file or load a sample first.",
                        suggestedFix = "Go to Step 1 and pick a file."
                    )
                )
            }
            return
        }
        val preview = CleaningEngine.buildPreview(frame, st.cleaningPlan)
        _state.update {
            it.copy(
                cleaningProfile = CleaningEngine.profile(frame),
                cleaningPreview = preview,
                activeStep = 5
            )
        }
    }

    fun approveAndApplyCleaning() {
        val preview = _state.value.cleaningPreview ?: return
        commitPreview(preview)
        _state.update {
            it.copy(
                cleaningProfile = CleaningEngine.profile(preview.candidateFrame),
                importRawRows = listOf(preview.candidateFrame.columns) + preview.candidateFrame.rows,
                importHeaderRowIdx = 0,
                cleaningPreview = null
            )
        }
    }

    // ---- Module 3: Formatting Actions ----
    fun toggleFormattingColumn(col: String) {
        _state.update { st ->
            val next = st.formattingSelectedCols.toMutableSet()
            if (!next.add(col)) next.remove(col)
            st.copy(formattingSelectedCols = next, formattingPreview = null)
        }
    }

    fun updateFormatRule(rule: ColumnFormatRule) {
        _state.update { st ->
            st.copy(
                formattingRules = st.formattingRules + (rule.columnName to rule),
                formattingPreview = null
            )
        }
    }

    fun updateRename(oldName: String, newName: String) {
        _state.update { st ->
            st.copy(
                formattingRenames = st.formattingRenames + (oldName to newName),
                formattingPreview = null
            )
        }
    }

    fun updateSplitOp(op: SplitColumnOp?) {
        _state.update { it.copy(formattingSplit = op, formattingPreview = null) }
    }

    fun updateMergeOp(op: MergeColumnsOp?) {
        _state.update { it.copy(formattingMerge = op, formattingPreview = null) }
    }

    fun prepareFormattingPreview() {
        val proj = _state.value.activeProject ?: return
        if (proj.workingFrame.columns.isEmpty()) {
            _state.update {
                it.copy(
                    error = PlainError(
                        title = "Dataset is empty",
                        message = "Add records in Data Entry (Module 1) or import a file in Cleaning (Module 2) first.",
                        suggestedFix = "Open Module 1 or Module 2 from Home to load data."
                    )
                )
            }
            return
        }
        val st = _state.value
        val activeRules = st.formattingRules.filterKeys { it in st.formattingSelectedCols }.values.toList()
        val preview = FormattingEngine.buildPreview(
            frame = proj.workingFrame,
            columnRules = activeRules,
            renames = st.formattingRenames,
            splitOp = st.formattingSplit,
            mergeOp = st.formattingMerge
        )
        _state.update { it.copy(formattingPreview = preview, activeStep = 4) }
    }

    fun approveAndApplyFormatting() {
        val preview = _state.value.formattingPreview ?: return
        commitPreview(preview)
        _state.update {
            it.copy(
                formattingSelectedCols = preview.candidateFrame.columns.toSet(),
                formattingRules = preview.candidateFrame.columns.associateWith { ColumnFormatRule(it) },
                formattingRenames = emptyMap(),
                formattingSplit = null,
                formattingMerge = null,
                formattingPreview = null
            )
        }
    }

    fun saveFormattingTemplate(name: String) {
        val st = _state.value
        val cleanName = name.trim().ifEmpty { "Template ${st.templates.size + 1}" }
        val tpl = FormattingTemplate(
            name = cleanName,
            columnRules = st.formattingRules.filterKeys { it in st.formattingSelectedCols }.values.toList(),
            renames = st.formattingRenames.filter { it.value.isNotBlank() && it.value != it.key },
            splitOp = st.formattingSplit,
            mergeOp = st.formattingMerge
        )
        val updated = listOf(tpl) + st.templates
        _state.update { it.copy(templates = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            StudioPersistence.saveFormattingTemplates(getApplication(), updated)
            showMessage("Saved formatting template '$cleanName'.")
        }
    }

    fun loadFormattingTemplate(tpl: FormattingTemplate) {
        val proj = _state.value.activeProject ?: return
        val preview = FormattingEngine.applyTemplate(proj.workingFrame, tpl)
        _state.update {
            it.copy(
                formattingSelectedCols = tpl.columnRules.map { r -> r.columnName }.toSet(),
                formattingRules = tpl.columnRules.associateBy { r -> r.columnName },
                formattingRenames = tpl.renames,
                formattingSplit = tpl.splitOp,
                formattingMerge = tpl.mergeOp,
                formattingPreview = preview,
                activeStep = 4
            )
        }
        showMessage("Loaded template '${tpl.name}' into preview.")
    }

    // ---- Module 4: Analysis Actions ----
    fun updateAnalysisSelection(
        valueCol: String,
        categoryCol: String?,
        pivotCol: String?,
        dateCol: String?,
        secondMetricCol: String?,
        forecastPeriods: Int
    ) {
        _state.update {
            it.copy(
                analysisValueCol = valueCol,
                analysisCategoryCol = categoryCol,
                analysisPivotCol = pivotCol,
                analysisDateCol = dateCol,
                analysisSecondMetricCol = secondMetricCol,
                analysisForecastPeriods = forecastPeriods
            )
        }
    }

    fun runAnalysis() {
        val proj = _state.value.activeProject ?: return
        val st = _state.value
        if (proj.workingFrame.rows.isEmpty() || st.analysisValueCol.isBlank()) {
            _state.update {
                it.copy(
                    error = PlainError(
                        title = "Cannot run analysis",
                        message = "Please load data and pick a numeric column first.",
                        suggestedFix = "Go to Step 1 and select a numeric column."
                    )
                )
            }
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val report = AnalysisEngine.runAnalysis(
                frame = proj.workingFrame,
                valueCol = st.analysisValueCol,
                categoryCol = st.analysisCategoryCol,
                pivotCol = st.analysisPivotCol,
                dateCol = st.analysisDateCol,
                secondMetricCol = st.analysisSecondMetricCol,
                forecastPeriods = st.analysisForecastPeriods
            )
            _state.update { it.copy(analysisReport = report, activeStep = 2, error = null) }
            recordConfirmedResult(
                module = StudioModule.ANALYSIS,
                title = "Analysis: ${report.valueColumn}",
                summary = "${report.validNumericRows} valid rows · ${report.blankRows} blanks excluded",
                detailLine = report.explanations.firstOrNull().orEmpty(),
                rowCount = report.totalRows
            )
            showMessage("Analysis ready & sent to Results (${report.validNumericRows} valid rows).")
        }
    }

    // ---- Module 5: Dashboard Actions ----
    fun updateDashboardConfig(config: DashboardConfig) {
        val proj = _state.value.activeProject
        val model = proj?.workingFrame?.takeIf { it.columns.isNotEmpty() }?.let {
            DashboardEngine.buildDashboard(it, config)
        }
        _state.update { it.copy(dashboardConfig = config, dashboardModel = model, lastExportSummary = null) }
    }

    fun exportDashboardXlsxToUri(uri: Uri) {
        val st = _state.value
        val model = st.dashboardModel ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "dashboard_export_${System.currentTimeMillis()}.xlsx")
                DashboardEngine.exportDashboardXlsxWithFormulas(tmp, st.dashboardConfig, model)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open export destination.")
                val sizeKb = (tmp.length() / 1024L).coerceAtLeast(1L)
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported Dashboard (.xlsx, ${sizeKb} KB) with ${model.kpis.size} live formulas and ${model.filteredFrame.rowCount} data rows."
                    )
                }
                recordConfirmedResult(
                    module = StudioModule.DASHBOARD,
                    title = st.dashboardConfig.title.ifBlank { "Dashboard Workbook" },
                    summary = "XLSX (${sizeKb} KB) · ${model.kpis.size} live formula KPIs · ${model.filteredFrame.rowCount} rows",
                    rowCount = model.filteredFrame.rowCount
                )
                showMessage("Dashboard .xlsx exported & saved to Results!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Export failed",
                            message = e.message ?: "Could not save Excel file.",
                            suggestedFix = "Pick another folder with enough free space and try again."
                        )
                    )
                }
            }
        }
    }

    // ---- Module 6: Template Fill Actions ----
    fun importTemplateFromUri(uri: Uri) {
        val proj = _state.value.activeProject ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val displayName = runCatching {
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull() ?: "template.xlsx"
                val safeName = displayName.replace(Regex("[^\\p{L}\\p{M}\\p{N}._ -]"), "_").trim().ifEmpty { "template.xlsx" }
                val ext = safeName.substringAfterLast('.', "xlsx")
                val tplDir = File(app.filesDir, "abbasi_workspace/${proj.id}/templates").apply { mkdirs() }
                val tplFile = File(tplDir, "tpl_${System.currentTimeMillis()}.$ext")
                app.contentResolver.openInputStream(uri)?.use { inp ->
                    tplFile.outputStream().use { out -> inp.copyTo(out) }
                } ?: error("Could not read selected template file.")

                val inspection = TemplateFillEngine.inspectTemplate(tplFile).copy(templateFileName = safeName)
                if (inspection.error != null) {
                    _state.update { it.copy(isBusy = false, error = inspection.error, templateInspection = null) }
                    return@launch
                }
                val suggested = TemplateFillEngine.suggestMappings(inspection, proj.workingFrame)
                _state.update {
                    it.copy(
                        isBusy = false,
                        templateSourceFilePath = tplFile.absolutePath,
                        templateInspection = inspection,
                        templateMappings = suggested,
                        templateFillReport = null,
                        activeStep = 3
                    )
                }
                showMessage("Inspected '$safeName': ${inspection.placeholders.size} placeholder(s), ${inspection.formulaCount} formula(s).")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Template import failed",
                            message = e.message ?: "Could not copy the template.",
                            suggestedFix = "Select a valid, non-encrypted .xlsx file."
                        )
                    )
                }
            }
        }
    }

    fun updateTemplateMapping(updated: PlaceholderMapping) {
        _state.update { st ->
            st.copy(
                templateMappings = st.templateMappings.map { if (it.token == updated.token) updated else it },
                templateFillReport = null
            )
        }
    }

    fun fillTemplateCopy() {
        val proj = _state.value.activeProject ?: return
        val st = _state.value
        val srcPath = st.templateSourceFilePath ?: return
        val inspection = st.templateInspection ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val outDir = File(app.filesDir, "abbasi_workspace/${proj.id}/exports").apply { mkdirs() }
                val outFile = File(outDir, "filled_${System.currentTimeMillis()}.xlsx")
                val report = TemplateFillEngine.fillTemplateCopy(
                    templateFile = File(srcPath),
                    outputFile = outFile,
                    data = proj.workingFrame,
                    mappings = st.templateMappings,
                    inspection = inspection
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        templateFillReport = report,
                        activeStep = 5,
                        lastExportSummary = null
                    )
                }
                recordConfirmedResult(
                    module = StudioModule.TEMPLATE_FILL,
                    title = "Template Filled: ${inspection.templateFileName}",
                    summary = "${report.replacedTokens.size} placeholder(s) replaced · formulas preserved",
                    rowCount = proj.workingFrame.rowCount
                )
                showMessage("Filled copy ready & logged in Results.")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Could not fill template",
                            message = e.message ?: "Unexpected error while writing template copy.",
                            suggestedFix = "Verify mappings on Step 4 and ensure the template is valid .xlsx."
                        )
                    )
                }
            }
        }
    }

    fun saveFilledTemplateToUri(uri: Uri) {
        val report = _state.value.templateFillReport ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    report.outputFile.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                val sizeKb = (report.outputFile.length() / 1024L).coerceAtLeast(1L)
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Saved filled template copy (${sizeKb} KB). Formulas, styles, charts & pivot XML preserved."
                    )
                }
                showMessage("Saved filled .xlsx copy!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Save failed",
                            message = e.message ?: "Could not save filled copy.",
                            suggestedFix = "Choose a writable location and try again."
                        )
                    )
                }
            }
        }
    }

    // ---- Module 7: Power BI Kit Actions ----
    fun togglePowerBiTable(tableId: String) {
        val proj = _state.value.activeProject ?: return
        _state.update { st ->
            val next = st.powerBiSelectedTableIds.toMutableSet()
            if (!next.add(tableId)) next.remove(tableId)
            val bundle = if (proj.workingFrame.rows.isNotEmpty() && next.isNotEmpty()) {
                PowerBiKitEngine.buildKitBundle(proj.name, proj.workingFrame, next, st.powerBiTheme)
            } else null
            st.copy(powerBiSelectedTableIds = next, powerBiBundle = bundle, lastExportSummary = null)
        }
    }

    fun selectPowerBiTheme(theme: PowerBiThemePreset) {
        val proj = _state.value.activeProject ?: return
        _state.update { st ->
            val bundle = if (proj.workingFrame.rows.isNotEmpty()) {
                PowerBiKitEngine.buildKitBundle(proj.name, proj.workingFrame, st.powerBiSelectedTableIds, theme)
            } else null
            st.copy(powerBiTheme = theme, powerBiBundle = bundle, lastExportSummary = null)
        }
    }

    fun rebuildPowerBiBundle() {
        val proj = _state.value.activeProject ?: return
        val st = _state.value
        val bundle = PowerBiKitEngine.buildKitBundle(proj.name, proj.workingFrame, st.powerBiSelectedTableIds, st.powerBiTheme)
        _state.update { it.copy(powerBiBundle = bundle) }
    }

    fun exportPowerBiZipToUri(uri: Uri) {
        val bundle = _state.value.powerBiBundle ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "powerbi_kit_${System.currentTimeMillis()}.zip")
                PowerBiKitEngine.exportKitZip(tmp, bundle)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                val sizeKb = (tmp.length() / 1024L).coerceAtLeast(1L)
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported Power BI Kit ZIP (${sizeKb} KB): ${bundle.tables.size} CSV(s), ${bundle.measureCount} DAX measures, theme JSON, and build guide."
                    )
                }
                recordConfirmedResult(
                    module = StudioModule.POWER_BI_KIT,
                    title = "Power BI Kit ZIP",
                    summary = "${bundle.tables.size} CSV tables · ${bundle.measureCount} DAX measures (${sizeKb} KB)",
                    rowCount = _state.value.activeProject?.workingFrame?.rowCount ?: 0
                )
                showMessage("Power BI Kit ZIP exported & logged in Results!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Power BI export failed",
                            message = e.message ?: "Could not write ZIP file.",
                            suggestedFix = "Pick another save location and try again."
                        )
                    )
                }
            }
        }
    }

    // ---- Module 8: File Studio Actions ----
    fun updateFileStudioOptions(options: FileStudioOptions) {
        val proj = _state.value.activeProject
        val preview = proj?.workingFrame?.takeIf { it.columns.isNotEmpty() }?.let {
            FileStudioEngine.buildPreview(it, options)
        }
        _state.update { it.copy(fileStudioOptions = options, fileStudioPreview = preview, lastExportSummary = null) }
    }

    fun exportFileStudioToUri(uri: Uri) {
        val proj = _state.value.activeProject ?: return
        val opts = _state.value.fileStudioOptions
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "filestudio_${System.currentTimeMillis()}.${opts.format.extension}")
                val res = FileStudioEngine.export(tmp, proj.workingFrame, opts)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                tmp.delete()
                _state.update { it.copy(isBusy = false, lastExportSummary = res.summaryNote) }
                recordConfirmedResult(
                    module = StudioModule.FILE_STUDIO,
                    title = "${opts.format.label} Export: ${opts.reportTitle}",
                    summary = res.summaryNote,
                    rowCount = proj.workingFrame.rowCount
                )
                showMessage("Exported ${opts.format.label} & logged in Results!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "File Studio export failed",
                            message = e.message ?: "Could not generate export file.",
                            suggestedFix = "Try exporting CSV/XLSX or free device storage and retry."
                        )
                    )
                }
            }
        }
    }

    // ---- Module 9: Image/PDF to Excel Actions ----
    fun pickOcrFileUri(uri: Uri, fallbackMime: String) {
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val mime = app.contentResolver.getType(uri) ?: fallbackMime
                val displayName = runCatching {
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull() ?: if (mime == "application/pdf") "scan.pdf" else "scan.jpg"
                val ext = if (mime == "application/pdf") "pdf" else displayName.substringAfterLast('.', "jpg")
                val ocrDir = File(app.cacheDir, "ocr_imports").apply { mkdirs() }
                val dest = File(ocrDir, "ocr_${System.currentTimeMillis()}.$ext")
                app.contentResolver.openInputStream(uri)?.use { inp ->
                    dest.outputStream().use { out -> inp.copyTo(out) }
                } ?: error("Could not read selected file.")
                val kb = (dest.length() / 1024L).coerceAtLeast(1L)
                _state.update {
                    it.copy(
                        isBusy = false,
                        ocrFilePath = dest.absolutePath,
                        ocrFileName = displayName,
                        ocrMimeType = mime,
                        ocrFileSizeKb = kb,
                        ocrConsentGranted = false,
                        ocrResult = null,
                        lastExportSummary = null
                    )
                }
                showMessage("Loaded '$displayName' ($kb KB). Grant permission on Step 2 to extract.")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError(
                            title = "Could not load file",
                            message = e.message ?: "File read error.",
                            suggestedFix = "Pick a readable image or PDF under 20 MB."
                        )
                    )
                }
            }
        }
    }

    fun setOcrConsent(granted: Boolean) {
        _state.update { it.copy(ocrConsentGranted = granted) }
    }

    fun extractOcrWithGemini() {
        val st = _state.value
        val path = st.ocrFilePath ?: return
        if (!st.ocrConsentGranted) {
            _state.update {
                it.copy(
                    error = PlainError(
                        title = "Permission required",
                        message = "No data was sent to Gemini AI.",
                        suggestedFix = "Return to Step 2 and check the permission box first."
                    )
                )
            }
            return
        }
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bytes = File(path).readBytes()
                val res = ImagePdfToExcelEngine.extractTableWithGemini(
                    fileBytes = bytes,
                    mimeType = st.ocrMimeType,
                    userConsentGranted = true
                )
                _state.update { it.copy(isBusy = false, ocrResult = res, activeStep = 4) }
                showMessage("Extracted ${res.rows.size} rows via ${res.modelUsed}.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WorkspaceViewModel", "Gemini table extraction failed", e)
                val msg = e.localizedMessage ?: "Extraction failed."
                val fix = when {
                    msg.contains("403") || msg.contains("App Check", ignoreCase = true) ->
                        "Check Firebase App Check setup and retry on a provisioned build."
                    msg.contains("20 MB") ->
                        "Split or compress the file below 20 MB and try again."
                    msg.contains("timeout", ignoreCase = true) ->
                        "Check your internet connection and retry with a single page or clearer photo."
                    else ->
                        "Verify internet connection and try again with a clearer image or PDF."
                }
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Gemini extraction failed", msg, fix)
                    )
                }
            }
        }
    }

    fun updateOcrCell(rowIdx: Int, colIdx: Int, newValue: String) {
        _state.update { st ->
            val cur = st.ocrResult ?: return@update st
            val updatedRows = cur.rows.mapIndexed { r, row ->
                if (r != rowIdx) row
                else row.mapIndexed { c, cell -> if (c == colIdx) newValue else cell }
            }
            st.copy(ocrResult = cur.copy(rows = updatedRows))
        }
    }

    fun exportOcrXlsxToUri(uri: Uri) {
        val result = _state.value.ocrResult ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "ocr_export_${System.currentTimeMillis()}.xlsx")
                ImagePdfToExcelEngine.exportExtractedToXlsx(tmp, result)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported ${result.rows.size} rows × ${result.columns.size} cols to Excel (.xlsx)."
                    )
                }
                showMessage("Extracted Excel (.xlsx) saved!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Export failed", e.message ?: "Could not save .xlsx.", "Pick another folder and retry.")
                    )
                }
            }
        }
    }

    fun loadOcrIntoSharedDataset() {
        val result = _state.value.ocrResult ?: return
        val proj = _state.value.activeProject ?: return
        val frame = result.toDataFrame("ExtractedData")
        val snap = DatasetSnapshot(label = "Before OCR import", frame = proj.workingFrame.deepCopy())
        val updated = proj.copy(
            workingFrame = frame,
            undoStack = (proj.undoStack + snap).takeLast(12),
            updatedAtMs = System.currentTimeMillis(),
            auditLog = proj.auditLog + ChangeAuditEntry(
                module = StudioModule.IMAGE_PDF_TO_EXCEL,
                actionTitle = "Imported from Image/PDF (Gemini)",
                description = "Extracted ${frame.rowCount} rows × ${frame.colCount} cols via ${result.modelUsed}.",
                beforeRows = proj.workingFrame.rowCount,
                afterRows = frame.rowCount,
                cellsChanged = frame.rowCount * frame.colCount,
                treatmentNote = "Reviewed by user (${result.flaggedCells.size} flagged cell(s) highlighted)",
                totalsSummary = StudioMath.computeTotalsLine(frame)
            )
        )
        persistUpdatedProject(updated)
        _state.update { it.copy(lastExportSummary = "Loaded ${frame.rowCount} rows into '${proj.name}' shared dataset.") }
        showMessage("Loaded extracted table into active project!")
    }

    // ---- Module 10: Python/R Scripts Actions ----
    fun selectScriptColumns(valueCol: String?, categoryCol: String?, dateCol: String?) {
        val proj = _state.value.activeProject ?: return
        val st = _state.value
        val bundle = ScriptsEngine.generateBundle(
            projectName = proj.name,
            sourceFileName = proj.originalFile?.fileName ?: "cleaned_data.csv",
            frame = proj.workingFrame,
            cleaningPlan = st.cleaningPlan,
            auditLog = proj.auditLog,
            selectedValueCol = valueCol,
            selectedCategoryCol = categoryCol,
            selectedDateCol = dateCol
        )
        _state.update { it.copy(scriptBundle = bundle, lastExportSummary = null) }
    }

    fun exportScriptsZipToUri(uri: Uri) {
        val proj = _state.value.activeProject ?: return
        val bundle = _state.value.scriptBundle ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "scripts_${System.currentTimeMillis()}.zip")
                ScriptsEngine.exportScriptsZip(tmp, bundle, proj.workingFrame)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                val sizeKb = (tmp.length() / 1024L).coerceAtLeast(1L)
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported Python & R Scripts ZIP (${sizeKb} KB): analysis_repro.py, analysis_repro.R, RUN_INSTRUCTIONS.md, and cleaned_data.csv."
                    )
                }
                recordConfirmedResult(
                    module = StudioModule.SCRIPTS,
                    title = "Python & R Scripts ZIP",
                    summary = "analysis_repro.py + analysis_repro.R (${sizeKb} KB)",
                    rowCount = proj.workingFrame.rowCount
                )
                showMessage("Scripts bundle ZIP exported & logged in Results!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Export failed", e.message ?: "Could not save scripts ZIP.", "Pick another folder and retry.")
                    )
                }
            }
        }
    }

    // ---- Module 11: All-in-One Pipeline Actions ----
    fun updateAllInOneOptions(options: AllInOneOptions) {
        _state.update { it.copy(allInOneOptions = options, lastExportSummary = null) }
    }

    fun runAllInOnePipeline() {
        val proj = _state.value.activeProject ?: return
        val opts = _state.value.allInOneOptions
        if (proj.workingFrame.rows.isEmpty()) {
            _state.update {
                it.copy(
                    error = PlainError(
                        title = "Dataset is empty",
                        message = "Import a file in Cleaning (Module 2) or enter records in Data Entry (Module 1) first.",
                        suggestedFix = "Go back to Home and load data into this project."
                    )
                )
            }
            return
        }
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val res = AllInOneEngine.runPipeline(
                    projectName = proj.name,
                    clientName = proj.clientName,
                    sourceFrame = proj.workingFrame,
                    options = opts,
                    auditLog = proj.auditLog
                )
                _state.update { it.copy(isBusy = false, allInOneResult = res, activeStep = 2, lastExportSummary = null) }
                showMessage("Pipeline complete: ${res.cleanedFrame.rowCount} rows reconciled!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Pipeline failed", e.message ?: "Unexpected error.", "Check column formats and try again.")
                    )
                }
            }
        }
    }

    fun exportAllInOneDeliveryZipToUri(uri: Uri) {
        val st = _state.value
        val res = st.allInOneResult ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "delivery_${System.currentTimeMillis()}.zip")
                val files = AllInOneEngine.exportDeliveryZip(tmp, res, st.allInOneOptions)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                val sizeKb = (tmp.length() / 1024L).coerceAtLeast(1L)
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported Client Delivery ZIP (${sizeKb} KB, ${files.size} file(s)) with full row-count & total reconciliation."
                    )
                }
                recordConfirmedResult(
                    module = StudioModule.ALL_IN_ONE,
                    title = "All-in-One Delivery ZIP",
                    summary = "${files.size} files (${sizeKb} KB) · ${res.cleanedFrame.rowCount} rows reconciled",
                    rowCount = res.cleanedFrame.rowCount
                )
                showMessage("Client Delivery ZIP saved & logged in Results!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("ZIP export failed", e.message ?: "Could not save delivery ZIP.", "Free storage or pick another location.")
                    )
                }
            }
        }
    }

    // ---- Direct Upload inside Module 1: Data Entry ----
    fun uploadFileFromEntry(uri: Uri) {
        val proj = _state.value.activeProject ?: return
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val orig = StudioPersistence.copyImmutableOriginal(getApplication(), proj.id, uri)
                when (val res = CleaningEngine.inspectAndReadFile(File(orig.absolutePath))) {
                    is RawImportResult.Success -> {
                        val frame = CleaningEngine.buildFrameWithHeader(res.rawRows, 0, res.selectedSheet)
                        val rules = frame.columns.map { FieldRule(name = it) }
                        val origMeta = orig.copy(rowCountAtImport = frame.rowCount, colCountAtImport = frame.colCount)
                        val updated = proj.copy(
                            originalFile = origMeta,
                            workingFrame = frame,
                            fieldRules = rules,
                            updatedAtMs = System.currentTimeMillis(),
                            auditLog = proj.auditLog + ChangeAuditEntry(
                                module = StudioModule.DATA_ENTRY,
                                actionTitle = "Uploaded File: ${orig.fileName}",
                                description = "Imported ${frame.rowCount} rows × ${frame.colCount} cols directly from Data Entry.",
                                beforeRows = proj.workingFrame.rowCount,
                                afterRows = frame.rowCount,
                                cellsChanged = frame.rowCount * frame.colCount,
                                treatmentNote = "Original copy locked safely (read-only)",
                                totalsSummary = StudioMath.computeTotalsLine(frame)
                            ),
                            resultsVault = proj.resultsVault + ConfirmedResultItem(
                                module = StudioModule.DATA_ENTRY,
                                title = "Uploaded: ${orig.fileName}",
                                summary = "${frame.rowCount} rows × ${frame.colCount} cols (original safe)",
                                rowCount = frame.rowCount
                            )
                        )
                        StudioPersistence.saveProject(getApplication(), updated)
                        withContext(Dispatchers.Main) {
                            _state.update { st ->
                                st.copy(
                                    projects = st.projects.map { if (it.id == updated.id) updated else it },
                                    isBusy = false,
                                    entryDraftRules = rules,
                                    entryDraftRows = frame.rows,
                                    cleaningProfile = CleaningEngine.profile(frame),
                                    importSheets = res.sheets,
                                    importSelectedSheet = res.selectedSheet,
                                    importRawRows = res.rawRows,
                                    importHeaderRowIdx = 0
                                )
                            }
                            showMessage("Uploaded '${orig.fileName}' (${frame.rowCount} rows × ${frame.colCount} cols)!")
                        }
                    }
                    is RawImportResult.Cancelled -> _state.update { it.copy(isBusy = false) }
                    is RawImportResult.Failure -> _state.update { it.copy(isBusy = false, error = res.error) }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Upload failed", e.message ?: "Could not read file.", "Choose a valid CSV, XLSX, PDF, DOCX, or TXT file.")
                    )
                }
            }
        }
    }

    fun confirmDashboardToResults() {
        val st = _state.value
        val model = st.dashboardModel ?: return
        recordConfirmedResult(
            module = StudioModule.DASHBOARD,
            title = st.dashboardConfig.title.ifBlank { "Dashboard Confirmed" },
            summary = "${model.kpis.size} KPIs · ${model.filteredFrame.rowCount} filtered rows",
            rowCount = model.filteredFrame.rowCount
        )
        showMessage("Dashboard confirmed & sent to Results (Module 12)!")
    }

    // ---- Module 12: Results Vault Actions ----
    fun toggleResultItem(itemId: String) {
        val proj = _state.value.activeProject ?: return
        val updated = proj.copy(
            resultsVault = proj.resultsVault.map { if (it.id == itemId) it.copy(selected = !it.selected) else it }
        )
        persistUpdatedProject(updated)
    }

    fun setAllResultItems(selected: Boolean) {
        val proj = _state.value.activeProject ?: return
        val updated = proj.copy(
            resultsVault = proj.resultsVault.map { it.copy(selected = selected) }
        )
        persistUpdatedProject(updated)
    }

    fun removeResultItem(itemId: String) {
        val proj = _state.value.activeProject ?: return
        val updated = proj.copy(
            resultsVault = proj.resultsVault.filterNot { it.id == itemId }
        )
        persistUpdatedProject(updated)
    }

    fun updateResultSelection(selection: ResultExportSelection) {
        _state.update { it.copy(resultSelection = selection, lastExportSummary = null) }
    }

    fun exportResultsZipToUri(uri: Uri) {
        val proj = _state.value.activeProject ?: return
        val st = _state.value
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "results_pkg_${System.currentTimeMillis()}.zip")
                val report = ResultsEngine.exportSelectedZip(
                    outputFile = tmp,
                    projectName = proj.name,
                    clientName = proj.clientName,
                    frame = proj.workingFrame,
                    cleaningPlan = st.cleaningPlan,
                    auditLog = proj.auditLog,
                    confirmedItems = proj.resultsVault,
                    selection = st.resultSelection
                )
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                val sizeKb = (report.sizeBytes / 1024L).coerceAtLeast(1L)
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported Results ZIP (${sizeKb} KB, ${report.includedFiles.size} selected file(s)) · ${report.rowCount} rows."
                    )
                }
                showMessage("Selected Results ZIP exported!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Results export failed", e.message ?: "Could not save ZIP.", "Pick another folder and retry.")
                    )
                }
            }
        }
    }

    fun exportResultsSingleToUri(uri: Uri, format: StudioExportFormat) {
        val proj = _state.value.activeProject ?: return
        val sel = _state.value.resultSelection
        _state.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "result_single_${System.currentTimeMillis()}.${format.extension}")
                val report = ResultsEngine.exportSingleFormat(
                    outputFile = tmp,
                    projectName = proj.name,
                    clientName = proj.clientName,
                    frame = proj.workingFrame,
                    selection = sel,
                    format = format
                )
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not open save destination.")
                val sizeKb = (report.sizeBytes / 1024L).coerceAtLeast(1L)
                tmp.delete()
                _state.update {
                    it.copy(
                        isBusy = false,
                        lastExportSummary = "Exported ${format.label} (${sizeKb} KB, ${report.rowCount} rows) with your ticked sections."
                    )
                }
                showMessage("Exported ${format.label}!")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        error = PlainError("Export failed", e.message ?: "Could not save file.", "Try CSV/XLSX or free space and retry.")
                    )
                }
            }
        }
    }

    // ---- Earn Client Order Actions ----
    fun addEarnOrder(order: ClientOrder) {
        val updated = listOf(order) + _state.value.earnOrders
        _state.update { it.copy(earnOrders = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            StudioPersistence.saveEarnOrders(getApplication(), updated)
        }
        showMessage("Added client order for ${order.clientName}.")
    }

    fun cycleEarnOrderStatus(orderId: String) {
        val updated = _state.value.earnOrders.map {
            if (it.id == orderId) it.copy(status = it.status.next()) else it
        }
        _state.update { it.copy(earnOrders = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            StudioPersistence.saveEarnOrders(getApplication(), updated)
        }
    }

    fun deleteEarnOrder(orderId: String) {
        val updated = _state.value.earnOrders.filterNot { it.id == orderId }
        _state.update { it.copy(earnOrders = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            StudioPersistence.saveEarnOrders(getApplication(), updated)
        }
        showMessage("Order removed.")
    }

    // ---- Settings Actions ----
    fun updateFontScale(scale: Float) {
        viewModelScope.launch {
            settingsStore.update { it.copy(fontScale = scale.coerceIn(0.85f, 1.35f)) }
        }
    }

    fun updateProfileName(name: String) {
        val clean = name.ifBlank { "Abbasi Data Studio" }
        viewModelScope.launch {
            settingsStore.update { it.copy(myName = clean) }
        }
        showMessage("Profile name saved.")
    }

    fun saveOptionalApiKeys(gemini: String, openai: String, deepseek: String, claude: String) {
        viewModelScope.launch {
            settingsStore.update {
                it.copy(
                    geminiKey = gemini,
                    openaiKey = openai,
                    deepseekKey = deepseek,
                    claudeKey = claude
                )
            }
        }
        showMessage(
            if (gemini.isBlank() && openai.isBlank() && deepseek.isBlank() && claude.isBlank()) {
                "Optional API keys cleared from device."
            } else {
                "Optional API keys saved locally on device."
            }
        )
    }
}
