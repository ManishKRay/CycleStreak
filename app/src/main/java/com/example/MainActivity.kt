package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ExportManager
import com.example.data.ExportTarget
import com.example.data.TrackerDatabase
import com.example.data.TrackerRepository
import com.example.domain.CurrencyFormatter
import com.example.domain.DayOutcome
import com.example.domain.PlanConfig
import com.example.backup.AutoBackupScheduler
import com.example.notifications.ReminderScheduler
import com.example.ui.TrackerUiState
import com.example.ui.TrackerViewModel
import com.example.ui.components.DayDetailDialog
import com.example.ui.components.PdfReaderDialog
import com.example.ui.components.TiltGuardrailDialog
import com.example.ui.screens.CyclePlanScreen
import com.example.ui.screens.DailyTrackerScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SettingsExportScreen
import com.example.ui.theme.CycleStreakTheme
import com.example.widget.CycleStreakWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    OVERVIEW(R.string.nav_overview, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_overview"),
    TRACKER(R.string.nav_tracker, Icons.Filled.FormatListNumbered, Icons.Outlined.FormatListNumbered, "nav_tracker"),
    PLAN(R.string.nav_plan, Icons.Filled.CalendarViewWeek, Icons.Outlined.CalendarViewWeek, "nav_plan"),
    EXPORT(R.string.nav_export_settings, Icons.Filled.FileDownload, Icons.Outlined.FileDownload, "nav_export")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReminderScheduler.ensureNotificationChannel(this)
        AutoBackupScheduler.syncSchedule(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            CycleStreakTheme(darkTheme = true) {
                OfflineTrackerShell()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineTrackerShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: TrackerViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dao = TrackerDatabase.getInstance(app).trackerDao()
                TrackerViewModel(
                    repository = TrackerRepository(dao),
                    onWidgetRefresh = { CycleStreakWidgetProvider.requestUpdate(app) },
                    onReminderSync = { cfg -> ReminderScheduler.syncSchedule(app, cfg) }
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedCycleFilter by viewModel.selectedCycleFilter.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(AppTab.OVERVIEW) }
    var editingDayNumber by rememberSaveable { mutableStateOf<Int?>(null) }
    var showPdfReaderDialog by rememberSaveable { mutableStateOf(false) }
    var pendingSaveTarget by remember { mutableStateOf<ExportTarget?>(null) }
    var pendingGuardedLog by remember { mutableStateOf<Pair<Int, DayOutcome>?>(null) }

    // SAF OpenDocument launcher for CSV import (zero storage permission required)
    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val currentConfig = (uiState as? TrackerUiState.Ready)?.calculation?.config ?: PlanConfig()
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    ExportManager.importBackupFromUri(context, uri, currentConfig)
                }
                parsed.onSuccess { imported ->
                    viewModel.importTrackerData(imported)
                }.onFailure { err ->
                    viewModel.notifyMessage(
                        err.localizedMessage ?: "Could not read CSV or PDF backup file.",
                        isError = true
                    )
                }
            }
        }
    }

    // SAF CreateDocument launchers for CSV & PDF export (zero storage permission required)
    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val target = pendingSaveTarget ?: return@rememberLauncherForActivityResult
        pendingSaveTarget = null
        val ready = uiState as? TrackerUiState.Ready ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    ExportManager.writeToUri(context, uri, target, ready.calculation)
                }
                res.onSuccess {
                    viewModel.notifyMessage("CSV saved to device successfully.")
                }.onFailure { err ->
                    viewModel.notifyMessage(err.localizedMessage ?: "CSV export failed.", isError = true)
                }
            }
        }
    }

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val target = pendingSaveTarget ?: return@rememberLauncherForActivityResult
        pendingSaveTarget = null
        val ready = uiState as? TrackerUiState.Ready ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    ExportManager.writeToUri(context, uri, target, ready.calculation)
                }
                res.onSuccess {
                    viewModel.notifyMessage("PDF report saved to device successfully.")
                }.onFailure { err ->
                    viewModel.notifyMessage(err.localizedMessage ?: "PDF export failed.", isError = true)
                }
            }
        }
    }

    fun launchImportCsv() {
        importCsvLauncher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "application/csv",
                "application/pdf",
                "text/plain",
                "*/*"
            )
        )
    }

    fun launchSaveExport(target: ExportTarget) {
        pendingSaveTarget = target
        val suggested = ExportManager.suggestedFileName(target)
        when (target) {
            ExportTarget.TRACKER_CSV, ExportTarget.CYCLE_PLAN_CSV -> createCsvLauncher.launch(suggested)
            ExportTarget.FULL_REPORT_PDF -> createPdfLauncher.launch(suggested)
        }
    }

    fun launchShareExport(target: ExportTarget) {
        val ready = uiState as? TrackerUiState.Ready ?: return
        scope.launch {
            val intentRes = withContext(Dispatchers.IO) {
                ExportManager.createShareIntent(context, target, ready.calculation)
            }
            intentRes.onSuccess { shareIntent ->
                context.startActivity(Intent.createChooser(shareIntent, "Share CycleStreak Export"))
            }.onFailure { err ->
                viewModel.notifyMessage(err.localizedMessage ?: "Could not prepare share file.", isError = true)
            }
        }
    }

    val readyState = uiState as? TrackerUiState.Ready

    fun handleGuardedOutcomeLog(dayNumber: Int, outcome: DayOutcome) {
        val summary = readyState?.calculation?.summary
        if (summary != null && summary.isTiltGuardrailTriggered) {
            pendingGuardedLog = dayNumber to outcome
        } else {
            viewModel.logDayOutcome(dayNumber, outcome)
        }
    }

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg.text)
        viewModel.dismissFeedback()
    }

    BackHandler(enabled = selectedTab != AppTab.OVERVIEW) {
        selectedTab = AppTab.OVERVIEW
    }

    val activeEditingRow = remember(editingDayNumber, readyState) {
        val day = editingDayNumber ?: return@remember null
        readyState?.calculation?.dailyRows?.firstOrNull { it.dayNumber == day }
    }

    if (activeEditingRow != null && readyState != null) {
        DayDetailDialog(
            row = activeEditingRow,
            config = readyState.calculation.config,
            onDismiss = { editingDayNumber = null },
            onSave = { outcome, note, mood, tags, customPct, customBalance, completedDateMillis ->
                viewModel.updateDayDetails(
                    dayNumber = activeEditingRow.dayNumber,
                    outcome = outcome,
                    note = note,
                    mood = mood,
                    tags = tags,
                    customPct = customPct,
                    customBalance = customBalance,
                    completedDateMillis = completedDateMillis
                )
                editingDayNumber = null
            },
            onClear = {
                viewModel.clearDayOutcome(activeEditingRow.dayNumber)
                editingDayNumber = null
            }
        )
    }

    val guardedPending = pendingGuardedLog
    if (guardedPending != null && readyState != null) {
        TiltGuardrailDialog(
            summary = readyState.calculation.summary,
            config = readyState.calculation.config,
            pendingDayNumber = guardedPending.first,
            pendingOutcome = guardedPending.second,
            onTakeBreak = {
                pendingGuardedLog = null
                viewModel.notifyMessage("Smart choice — cooldown active to protect your bankroll.")
            },
            onProceedAnyway = {
                val (dayNum, out) = guardedPending
                pendingGuardedLog = null
                viewModel.logDayOutcome(dayNum, out)
            }
        )
    }

    if (showPdfReaderDialog && readyState != null) {
        PdfReaderDialog(
            result = readyState.calculation,
            onDismiss = { showPdfReaderDialog = false },
            onSavePdf = { launchSaveExport(ExportTarget.FULL_REPORT_PDF) },
            onSharePdf = { launchShareExport(ExportTarget.FULL_REPORT_PDF) }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Column {
                            Text(
                                text = readyState?.calculation?.config?.name
                                    ?: stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1
                            )
                            if (readyState != null) {
                                val c = readyState.calculation.config
                                Text(
                                    text = "${c.cycleDays}D Cycle · ${CurrencyFormatter.formatPercent(c.dailyTargetPct)} Target · ${CurrencyFormatter.formatPercent(c.playBalancePct)} Play",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        AppTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(tab.tag)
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
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        AppTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationRailItem(
                                selected = isSelected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxSize()
                    ) {
                        when (val state = uiState) {
                            is TrackerUiState.Loading -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }

                            is TrackerUiState.Error -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            is TrackerUiState.Ready -> {
                                when (selectedTab) {
                                    AppTab.OVERVIEW -> OverviewScreen(
                                        result = state.calculation,
                                        onLogOutcome = ::handleGuardedOutcomeLog,
                                        onUndoLastLogged = { day ->
                                            viewModel.clearDayOutcome(day)
                                        },
                                        onDaySelected = { row ->
                                            editingDayNumber = row.dayNumber
                                        },
                                        onQuickExport = { target ->
                                            if (target == ExportTarget.FULL_REPORT_PDF) {
                                                showPdfReaderDialog = true
                                            } else {
                                                launchSaveExport(target)
                                            }
                                        },
                                        onImportCsv = ::launchImportCsv,
                                        onSavePlan = viewModel::savePlanConfig,
                                        onUpdateCurrentBalance = viewModel::updateCurrentBalanceDirect
                                    )

                                    AppTab.TRACKER -> DailyTrackerScreen(
                                        result = state.calculation,
                                        selectedFilter = selectedFilter,
                                        selectedCycleFilter = selectedCycleFilter,
                                        onSelectFilter = viewModel::setFilter,
                                        onSelectCycleFilter = viewModel::setCycleFilter,
                                        onLogOutcome = ::handleGuardedOutcomeLog,
                                        onOpenDayDetail = { row ->
                                            editingDayNumber = row.dayNumber
                                        }
                                    )

                                    AppTab.PLAN -> CyclePlanScreen(
                                        result = state.calculation,
                                        onOpenCycleDays = { cycleNum ->
                                            viewModel.setCycleFilter(cycleNum)
                                            selectedTab = AppTab.TRACKER
                                        }
                                    )

                                    AppTab.EXPORT -> SettingsExportScreen(
                                        result = state.calculation,
                                        isSaving = isSaving,
                                        onImportCsv = ::launchImportCsv,
                                        onPreviewPdf = { showPdfReaderDialog = true },
                                        onSaveExport = ::launchSaveExport,
                                        onShareExport = ::launchShareExport,
                                        onSavePlan = viewModel::savePlanConfig,
                                        onUpdateCurrentBalance = viewModel::updateCurrentBalanceDirect,
                                        onResetDefaults = viewModel::resetPlanToDefaults,
                                        onClearAllLogs = viewModel::clearAllLoggedDays,
                                        onSendTestReminder = {
                                            val sent = ReminderScheduler.showReminderNotification(
                                                context = context,
                                                result = state.calculation,
                                                isTest = true
                                            )
                                            if (sent) {
                                                viewModel.notifyMessage("Test reminder alert sent!")
                                            } else {
                                                viewModel.notifyMessage(
                                                    "Enable notification permission to receive alerts.",
                                                    isError = true
                                                )
                                            }
                                        },
                                        onShowMessage = { msg, isErr ->
                                            viewModel.notifyMessage(msg, isError = isErr)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
