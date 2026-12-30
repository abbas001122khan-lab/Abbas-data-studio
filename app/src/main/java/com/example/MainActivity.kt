package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.core.StudioModule
import com.example.feature.allinone.AllInOneModuleScreen
import com.example.feature.analysis.AnalysisModuleScreen
import com.example.feature.cleaning.CleaningModuleScreen
import com.example.feature.dashboard.DashboardModuleScreen
import com.example.feature.earn.EarnScreen
import com.example.feature.entry.DataEntryModuleScreen
import com.example.feature.filestudio.FileStudioModuleScreen
import com.example.feature.formatting.FormattingModuleScreen
import com.example.feature.home.HomeHubScreen
import com.example.feature.home.ProjectWorkspaceScreen
import com.example.feature.ocr.ImagePdfToExcelModuleScreen
import com.example.feature.powerbi.PowerBiKitModuleScreen
import com.example.feature.results.ResultsModuleScreen
import com.example.feature.scripts.ScriptsModuleScreen
import com.example.feature.settings.SettingsScreen
import com.example.feature.templatefill.TemplateFillModuleScreen
import com.example.i18n.AppLanguage
import com.example.ui.theme.AbbasDataStudioTheme
import com.example.ui.workspace.MainTab
import com.example.ui.workspace.WorkspaceViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check prior to Firebase AI Logic usage
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val vm: WorkspaceViewModel = viewModel()
            AbbasiWorkspaceRoot(vm)
        }
    }
}

@Composable
fun AbbasiWorkspaceRoot(vm: WorkspaceViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val isUrdu = state.settings.languageCode == "ur"
    val language = if (isUrdu) AppLanguage.UR else AppLanguage.EN
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    AbbasDataStudioTheme(
        darkTheme = state.settings.darkMode,
        language = language,
        fontScale = state.settings.fontScale
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = state.mainTab == MainTab.HOME || state.inProjectWorkspace || state.activeModule != null,
                        onClick = { vm.selectMainTab(MainTab.HOME) },
                        icon = { Icon(Icons.Outlined.Home, contentDescription = "Home") },
                        label = { Text(if (isUrdu) "ہوم" else "Home") },
                        modifier = Modifier.testTag("nav_tab_home")
                    )
                    NavigationBarItem(
                        selected = state.mainTab == MainTab.EARN && state.activeModule == null && !state.inProjectWorkspace,
                        onClick = { vm.selectMainTab(MainTab.EARN) },
                        icon = { Icon(Icons.Outlined.Payments, contentDescription = "Earn") },
                        label = { Text(if (isUrdu) "کمائی" else "Earn") },
                        modifier = Modifier.testTag("nav_tab_earn")
                    )
                    NavigationBarItem(
                        selected = state.mainTab == MainTab.SETTINGS && state.activeModule == null && !state.inProjectWorkspace,
                        onClick = { vm.selectMainTab(MainTab.SETTINGS) },
                        icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                        label = { Text(if (isUrdu) "سیٹنگز" else "Settings") },
                        modifier = Modifier.testTag("nav_tab_settings")
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    state.activeModule == StudioModule.DATA_ENTRY -> DataEntryModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onUpdateRules = vm::updateEntryRules,
                        onUpdateRows = vm::updateEntryRows,
                        onPreparePreview = vm::prepareEntryPreview,
                        onApproveApply = vm::approveAndApplyEntry,
                        onUndo = vm::undoLastChange,
                        onUploadFileUri = vm::uploadFileFromEntry
                    )

                    state.activeModule == StudioModule.CLEANING -> CleaningModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onImportUri = vm::importFileFromUri,
                        onCancelImport = vm::cancelImport,
                        onLoadSample = vm::loadKnownAnswerSampleIntoCleaning,
                        onSelectSheet = vm::selectImportSheet,
                        onSetHeaderRow = vm::setHeaderRowIndex,
                        onUpdatePlan = vm::updateCleaningPlan,
                        onPreparePreview = vm::prepareCleaningPreview,
                        onApproveApply = vm::approveAndApplyCleaning,
                        onUndo = vm::undoLastChange
                    )

                    state.activeModule == StudioModule.FORMATTING -> FormattingModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onToggleColumn = vm::toggleFormattingColumn,
                        onUpdateRule = vm::updateFormatRule,
                        onUpdateRename = vm::updateRename,
                        onUpdateSplit = vm::updateSplitOp,
                        onUpdateMerge = vm::updateMergeOp,
                        onPreparePreview = vm::prepareFormattingPreview,
                        onApproveApply = vm::approveAndApplyFormatting,
                        onUndo = vm::undoLastChange,
                        onSaveTemplate = vm::saveFormattingTemplate,
                        onLoadTemplate = vm::loadFormattingTemplate
                    )

                    state.activeModule == StudioModule.ANALYSIS -> AnalysisModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onSelectColumns = vm::updateAnalysisSelection,
                        onRunAnalysis = vm::runAnalysis
                    )

                    state.activeModule == StudioModule.DASHBOARD -> DashboardModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onUpdateConfig = vm::updateDashboardConfig,
                        onExportXlsxToUri = vm::exportDashboardXlsxToUri,
                        onOpenTemplateImport = { vm.openModule(StudioModule.TEMPLATE_FILL) },
                        onConfirmToResults = vm::confirmDashboardToResults
                    )

                    state.activeModule == StudioModule.TEMPLATE_FILL -> TemplateFillModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onImportTemplateUri = vm::importTemplateFromUri,
                        onUpdateMapping = vm::updateTemplateMapping,
                        onFillTemplateCopy = vm::fillTemplateCopy,
                        onSaveFilledCopyToUri = vm::saveFilledTemplateToUri
                    )

                    state.activeModule == StudioModule.POWER_BI_KIT -> PowerBiKitModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onToggleTable = vm::togglePowerBiTable,
                        onSelectTheme = vm::selectPowerBiTheme,
                        onRebuildBundle = vm::rebuildPowerBiBundle,
                        onExportZipToUri = vm::exportPowerBiZipToUri
                    )

                    state.activeModule == StudioModule.FILE_STUDIO -> FileStudioModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onUpdateOptions = vm::updateFileStudioOptions,
                        onExportToUri = vm::exportFileStudioToUri
                    )

                    state.activeModule == StudioModule.IMAGE_PDF_TO_EXCEL -> ImagePdfToExcelModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onPickFileUri = vm::pickOcrFileUri,
                        onSetConsent = vm::setOcrConsent,
                        onExtractWithGemini = vm::extractOcrWithGemini,
                        onUpdateCell = vm::updateOcrCell,
                        onExportXlsxToUri = vm::exportOcrXlsxToUri,
                        onSaveToSharedDataset = vm::loadOcrIntoSharedDataset
                    )

                    state.activeModule == StudioModule.SCRIPTS -> ScriptsModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onSelectScriptCols = vm::selectScriptColumns,
                        onExportZipToUri = vm::exportScriptsZipToUri
                    )

                    state.activeModule == StudioModule.ALL_IN_ONE -> AllInOneModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitHome = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onUpdateOptions = vm::updateAllInOneOptions,
                        onRunPipeline = vm::runAllInOnePipeline,
                        onExportDeliveryZipToUri = vm::exportAllInOneDeliveryZipToUri
                    )

                    state.activeModule == StudioModule.RESULTS -> ResultsModuleScreen(
                        state = state,
                        onStepChange = vm::setStep,
                        onExitWorkspace = vm::exitToHome,
                        onDismissError = vm::clearError,
                        onToggleItem = vm::toggleResultItem,
                        onSetAllItems = vm::setAllResultItems,
                        onRemoveItem = vm::removeResultItem,
                        onUpdateSelection = vm::updateResultSelection,
                        onExportZipToUri = vm::exportResultsZipToUri,
                        onExportSingleToUri = vm::exportResultsSingleToUri
                    )

                    state.inProjectWorkspace -> ProjectWorkspaceScreen(
                        state = state,
                        onBackToHome = vm::exitWorkspaceToHome,
                        onOpenModule = vm::openModule
                    )

                    state.mainTab == MainTab.EARN -> EarnScreen(
                        orders = state.earnOrders,
                        isUrdu = isUrdu,
                        onAddOrder = vm::addEarnOrder,
                        onCycleStatus = vm::cycleEarnOrderStatus,
                        onDeleteOrder = vm::deleteEarnOrder
                    )

                    state.mainTab == MainTab.SETTINGS -> SettingsScreen(
                        settings = state.settings,
                        onToggleTheme = vm::toggleDarkMode,
                        onToggleLanguage = vm::toggleLanguage,
                        onUpdateFontScale = vm::updateFontScale,
                        onUpdateProfileName = vm::updateProfileName,
                        onSaveApiKeys = vm::saveOptionalApiKeys
                    )

                    else -> HomeHubScreen(
                        state = state,
                        onToggleTheme = vm::toggleDarkMode,
                        onToggleLanguage = vm::toggleLanguage,
                        onCreateProject = vm::createProject,
                        onSelectProject = vm::selectProject,
                        onDeleteProject = vm::deleteProject,
                        onOpenModule = vm::openModule
                    )
                }
            }
        }
    }
}
