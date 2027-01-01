package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.i18n.AppLanguage
import com.example.model.WorkflowStep
import com.example.ui.components.StudioResponsiveContainer
import com.example.ui.components.StudioWindowSize
import com.example.ui.components.classifyWindowWidth
import com.example.ui.screens.AiAssistantSheet
import com.example.ui.screens.CustomizationScreen
import com.example.ui.screens.EarningsScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NewProjectFlowScreen
import com.example.ui.screens.ProcessScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.AbbasDataStudioTheme
import com.example.ui.theme.StudioTheme
import com.example.viewmodel.MainTab
import com.example.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val vm: StudioViewModel = viewModel()
            AbbasDataStudioRoot(vm)
        }
    }
}

@Composable
private fun AbbasDataStudioRoot(vm: StudioViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val showSplash by vm.showSplash.collectAsStateWithLifecycle()
    val activeTab by vm.activeTab.collectAsStateWithLifecycle()
    val workflowStep by vm.workflowStep.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val activeProject by vm.activeProject.collectAsStateWithLifecycle()
    val intakeResult by vm.intakeResult.collectAsStateWithLifecycle()
    val dataSummary by vm.dataSummary.collectAsStateWithLifecycle()
    val returningMemory by vm.returningMemory.collectAsStateWithLifecycle()
    val prompts by vm.prompts.collectAsStateWithLifecycle()
    val smartMemory by vm.smartMemory.collectAsStateWithLifecycle()
    val errorLogs by vm.errorLogs.collectAsStateWithLifecycle()
    val aiSuggestions by vm.aiSuggestions.collectAsStateWithLifecycle()
    val processState by vm.processState.collectAsStateWithLifecycle()
    val pipelineOutput by vm.pipelineOutput.collectAsStateWithLifecycle()
    val activeChanges by vm.activeChanges.collectAsStateWithLifecycle()
    val activeWarnings by vm.activeWarnings.collectAsStateWithLifecycle()
    val exportedFiles by vm.exportedFiles.collectAsStateWithLifecycle()
    val exportConfig by vm.exportConfig.collectAsStateWithLifecycle()
    val showExportSetupDialog by vm.showExportSetupDialog.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val testingProvider by vm.testingProvider.collectAsStateWithLifecycle()
    val providerTestMessage by vm.providerTestMessage.collectAsStateWithLifecycle()
    val showAssistantSheet by vm.showAssistantSheet.collectAsStateWithLifecycle()
    val assistantMessages by vm.assistantMessages.collectAsStateWithLifecycle()
    val assistantGenerating by vm.assistantGenerating.collectAsStateWithLifecycle()
    val dataScientistReport by vm.dataScientistReport.collectAsStateWithLifecycle()
    val aiRepairRunning by vm.aiRepairRunning.collectAsStateWithLifecycle()
    val dashboardMatchState by vm.dashboardMatchState.collectAsStateWithLifecycle()
    val currentError by vm.currentError.collectAsStateWithLifecycle()

    val language = if (settings.languageCode == "ur") AppLanguage.UR else AppLanguage.EN
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    AbbasDataStudioTheme(
        darkTheme = settings.darkMode,
        language = language,
        fontScale = settings.fontScale
    ) {
        val strings = StudioTheme.strings

        if (showSplash) {
            SplashScreen(onFinished = vm::dismissSplash)
            return@AbbasDataStudioTheme
        }

        val showMainNav = workflowStep == WorkflowStep.NONE

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = classifyWindowWidth(maxWidth) != StudioWindowSize.COMPACT

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (showMainNav && !useRail) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                NavigationBarItem(
                                    selected = activeTab == MainTab.HOME,
                                    onClick = { vm.selectTab(MainTab.HOME) },
                                    icon = {
                                        Icon(
                                            if (activeTab == MainTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                            contentDescription = strings.navHome
                                        )
                                    },
                                    label = { Text(strings.navHome) },
                                    colors = navColors,
                                    modifier = Modifier.testTag("nav_home")
                                )
                                NavigationBarItem(
                                    selected = activeTab == MainTab.PROJECTS,
                                    onClick = { vm.selectTab(MainTab.PROJECTS) },
                                    icon = {
                                        Icon(
                                            if (activeTab == MainTab.PROJECTS) Icons.Filled.FolderCopy else Icons.Outlined.FolderCopy,
                                            contentDescription = strings.navProjects
                                        )
                                    },
                                    label = { Text(strings.navProjects) },
                                    colors = navColors,
                                    modifier = Modifier.testTag("nav_projects")
                                )
                                NavigationBarItem(
                                    selected = activeTab == MainTab.EARNINGS,
                                    onClick = { vm.selectTab(MainTab.EARNINGS) },
                                    icon = {
                                        Icon(
                                            if (activeTab == MainTab.EARNINGS) Icons.Filled.AttachMoney else Icons.Outlined.AttachMoney,
                                            contentDescription = strings.navEarnings
                                        )
                                    },
                                    label = { Text(strings.navEarnings) },
                                    colors = navColors,
                                    modifier = Modifier.testTag("nav_earnings")
                                )
                                NavigationBarItem(
                                    selected = activeTab == MainTab.SETTINGS,
                                    onClick = { vm.selectTab(MainTab.SETTINGS) },
                                    icon = {
                                        Icon(
                                            if (activeTab == MainTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                            contentDescription = strings.navSettings
                                        )
                                    },
                                    label = { Text(strings.navSettings) },
                                    colors = navColors,
                                    modifier = Modifier.testTag("nav_settings")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showMainNav && useRail) {
                        val railColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            header = {
                                Spacer(Modifier.height(8.dp))
                                FloatingActionButton(
                                    onClick = vm::startNewProject,
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("rail_new_project")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = strings.newProject)
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        ) {
                            NavigationRailItem(
                                selected = activeTab == MainTab.HOME,
                                onClick = { vm.selectTab(MainTab.HOME) },
                                icon = {
                                    Icon(
                                        if (activeTab == MainTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                        contentDescription = strings.navHome
                                    )
                                },
                                label = { Text(strings.navHome) },
                                colors = railColors,
                                modifier = Modifier.testTag("nav_home")
                            )
                            NavigationRailItem(
                                selected = activeTab == MainTab.PROJECTS,
                                onClick = { vm.selectTab(MainTab.PROJECTS) },
                                icon = {
                                    Icon(
                                        if (activeTab == MainTab.PROJECTS) Icons.Filled.FolderCopy else Icons.Outlined.FolderCopy,
                                        contentDescription = strings.navProjects
                                    )
                                },
                                label = { Text(strings.navProjects) },
                                colors = railColors,
                                modifier = Modifier.testTag("nav_projects")
                            )
                            NavigationRailItem(
                                selected = activeTab == MainTab.EARNINGS,
                                onClick = { vm.selectTab(MainTab.EARNINGS) },
                                icon = {
                                    Icon(
                                        if (activeTab == MainTab.EARNINGS) Icons.Filled.AttachMoney else Icons.Outlined.AttachMoney,
                                        contentDescription = strings.navEarnings
                                    )
                                },
                                label = { Text(strings.navEarnings) },
                                colors = railColors,
                                modifier = Modifier.testTag("nav_earnings")
                            )
                            NavigationRailItem(
                                selected = activeTab == MainTab.SETTINGS,
                                onClick = { vm.selectTab(MainTab.SETTINGS) },
                                icon = {
                                    Icon(
                                        if (activeTab == MainTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                        contentDescription = strings.navSettings
                                    )
                                },
                                label = { Text(strings.navSettings) },
                                colors = railColors,
                                modifier = Modifier.testTag("nav_settings")
                            )
                        }
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        StudioResponsiveContainer(maxContentWidth = 1280.dp) { _, _ ->
                            when (workflowStep) {
                    WorkflowStep.NEW_CLIENT,
                    WorkflowStep.NEW_UPLOAD,
                    WorkflowStep.NEW_SUMMARY,
                    WorkflowStep.NEW_INSTRUCTIONS -> {
                        val proj = activeProject
                        if (proj != null) {
                            NewProjectFlowScreen(
                                step = workflowStep,
                                project = proj,
                                intakeResult = intakeResult,
                                summary = dataSummary,
                                returningMemory = returningMemory,
                                prompts = prompts,
                                isBusy = isBusy,
                                onBack = {
                                    when (workflowStep) {
                                        WorkflowStep.NEW_CLIENT -> vm.closeWorkflow()
                                        WorkflowStep.NEW_UPLOAD -> vm.goToStep(WorkflowStep.NEW_CLIENT)
                                        WorkflowStep.NEW_SUMMARY -> vm.goToStep(WorkflowStep.NEW_UPLOAD)
                                        WorkflowStep.NEW_INSTRUCTIONS -> vm.goToStep(WorkflowStep.NEW_SUMMARY)
                                        else -> vm.closeWorkflow()
                                    }
                                },
                                onCheckClient = vm::checkReturningClient,
                                onSaveClientDetails = vm::updateClientDetails,
                                onFilePicked = vm::handleUploadedFile,
                                onSelectSheet = vm::selectExcelSheet,
                                onApplySuggestedPrice = vm::applySuggestedPrice,
                                onUpdateInstructions = vm::updateInstructions,
                                onGoToStep = vm::goToStep
                            )
                        }
                    }

                    WorkflowStep.CUSTOMIZE -> {
                        val proj = activeProject
                        if (proj != null) {
                            CustomizationScreen(
                                project = proj,
                                suggestions = aiSuggestions,
                                onBack = { vm.goToStep(WorkflowStep.NEW_INSTRUCTIONS) },
                                onSelectWorkMode = vm::setWorkMode,
                                onApplyQuickOrder = vm::applyQuickOrder,
                                onToggleSuggestion = vm::toggleSuggestion,
                                onToggleWorker = vm::toggleWorker,
                                onSelectAiProvider = vm::setProjectAiProvider,
                                onSelectReportLanguage = vm::setReportLanguage,
                                onUpdateBranding = vm::updateBranding,
                                onToggleFormat = vm::toggleOutputFormat,
                                onSetIncludeMlLab = vm::setIncludeMlLab,
                                onSetIncludeAiAutoFix = vm::setIncludeAiAutoFix,
                                onSetIncludeAiSummary = vm::setIncludeAiSummary,
                                onSetIncludeDataPreviewInPdf = vm::setIncludeDataPreviewInPdf,
                                onStartWork = vm::startProcessing
                            )
                        }
                    }

                    WorkflowStep.PROCESSING -> {
                        ProcessScreen(
                            state = processState,
                            onCancel = vm::cancelProcessing
                        )
                    }

                    WorkflowStep.REVIEW -> {
                        val proj = activeProject
                        val out = pipelineOutput
                        if (proj != null && out != null) {
                            ReviewScreen(
                                project = proj,
                                output = out,
                                changes = activeChanges,
                                warnings = activeWarnings,
                                dataScientistReport = dataScientistReport,
                                aiRepairRunning = aiRepairRunning,
                                onRunAiAutoFix = vm::runAiDataScientistFix,
                                onBack = vm::closeWorkflow,
                                onToggleChange = vm::toggleChangeReverted,
                                onFixWarning = vm::applyWarningFix,
                                onAddColumn = vm::addManualColumn,
                                onRenameColumn = vm::renameManualColumn,
                                onReplaceValue = vm::replaceManualValue,
                                onSelectPalette = vm::setChartPalette,
                                onSelectDashboardTemplate = vm::setDashboardTemplate,
                                dashboardMatchState = dashboardMatchState,
                                onUploadTemplateImage = vm::applyDashboardTemplateImage,
                                onRegenerateNarrative = vm::regenerateNarrative,
                                onFinalizeExport = vm::finalizeToExport
                            )
                        }
                    }

                    WorkflowStep.EXPORT -> {
                        val proj = activeProject
                        if (proj != null) {
                            ExportScreen(
                                project = proj,
                                exportedFiles = exportedFiles,
                                exportConfig = exportConfig,
                                showSetupDialog = showExportSetupDialog,
                                tickedChangesCount = activeChanges.count { !it.reverted },
                                isBusy = isBusy,
                                onBack = { vm.goToStep(WorkflowStep.REVIEW) },
                                onDoneHome = vm::closeWorkflow,
                                onOpenSetup = vm::openExportSetupDialog,
                                onDismissSetup = vm::dismissExportSetupDialog,
                                onConfirmExport = vm::confirmAndGenerateExports,
                                onRegenerate = vm::generateExportFiles,
                                onSaveFileToUri = vm::saveExportToUri,
                                onShareFile = vm::shareExportFile,
                                onDownloadOriginal = { vm.shareOriginalFile(proj) },
                                onShareDeliveryMessage = vm::shareDeliveryMessage,
                                onStartRevision = { vm.startRevision(proj) },
                                accuracyReport = pipelineOutput?.accuracyReport
                            )
                        }
                    }

                    WorkflowStep.NONE -> {
                        when (activeTab) {
                            MainTab.HOME -> HomeScreen(
                                settings = settings,
                                projects = projects,
                                onToggleTheme = vm::toggleDarkMode,
                                onToggleLanguage = vm::toggleLanguage,
                                onNewProject = vm::startNewProject,
                                onOpenProject = vm::openExistingProject,
                                onDeleteProject = vm::deleteProject,
                                onArchiveProject = vm::archiveProject,
                                onDownloadOriginal = vm::shareOriginalFile,
                                onRepeatProject = vm::repeatProject,
                                onStartRevision = vm::startRevision,
                                onOpenAiAssistant = vm::openAssistant
                            )

                            MainTab.PROJECTS -> ProjectsScreen(
                                projects = projects,
                                onNewProject = vm::startNewProject,
                                onOpenProject = vm::openExistingProject,
                                onDeleteProject = vm::deleteProject,
                                onArchiveProject = vm::archiveProject,
                                onDownloadOriginal = vm::shareOriginalFile,
                                onRepeatProject = vm::repeatProject
                            )

                            MainTab.EARNINGS -> EarningsScreen(
                                projects = projects,
                                onUpdateAmount = vm::updateProjectAmount
                            )

                            MainTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                testingProvider = testingProvider,
                                testMessages = providerTestMessage,
                                prompts = prompts,
                                errorLogs = errorLogs,
                                memoryCount = smartMemory.size,
                                onSetDarkMode = vm::setDarkMode,
                                onSetLanguage = vm::setLanguage,
                                onSetFontScale = vm::setFontScale,
                                onSetAiMode = vm::setAiProviderMode,
                                onSetAutoFallback = vm::setAutoFallback,
                                onUpdateKey = vm::updateApiKey,
                                onTestConnection = vm::testProviderConnection,
                                onOpenAiAssistant = vm::openAssistant,
                                onUpdateMyName = vm::updateMyName,
                                onUpdateLogoUri = vm::updateMyLogoUri,
                                onUpdatePictureUri = vm::updateMyPictureUri,
                                onResetMemory = vm::resetSmartMemory,
                                onSavePrompt = vm::savePrompt,
                                onDeletePrompt = vm::deletePrompt,
                                onClearErrorLogs = vm::clearErrorLogs
                            )
                        }
                    }
                }
                        }
                    }
                }
            }
        }

        if (showAssistantSheet) {
            AiAssistantSheet(
                messages = assistantMessages,
                isGenerating = assistantGenerating,
                hasActiveProject = activeProject != null,
                activeProject = activeProject,
                projects = projects,
                onSelectProject = vm::selectAssistantProject,
                onRenameFile = vm::renameProjectFile,
                onSendPrompt = vm::askAiAssistant,
                onClearChat = vm::clearAssistantChat,
                onDismiss = vm::closeAssistant
            )
        }

        currentError?.let { err ->
            AlertDialog(
                onDismissRequest = vm::clearError,
                title = { Text(err.where) },
                text = { Text("${err.whatHappened}\n\n${err.whatToDo}") },
                confirmButton = {
                    TextButton(onClick = vm::clearError) {
                        Text("OK")
                    }
                }
            )
        }
    }
}
