package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EventAvailable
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
import com.example.domain.DailyTrackerRow
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.PlanConfig
import com.example.ui.TrackerUiState
import com.example.ui.TrackerViewModel
import com.example.ui.components.CycleDatePickerDialog
import com.example.ui.components.CycleDialogCard
import com.example.ui.components.DialogSegmentedSelector
import com.example.ui.components.PdfReaderDialog
import com.example.ui.components.dialogOutlinedTextFieldColors
import com.example.ui.screens.CyclePlanScreen
import com.example.ui.screens.DailyTrackerScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SettingsExportScreen
import com.example.ui.theme.CycleStreakTheme
import com.example.ui.theme.NumericFontFamily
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
        enableEdgeToEdge()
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
                TrackerViewModel(repository = TrackerRepository(dao))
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

    // SAF OpenDocument launcher for CSV import (zero storage permission required)
    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val currentConfig = (uiState as? TrackerUiState.Ready)?.calculation?.config ?: PlanConfig()
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    ExportManager.importCsvFromUri(context, uri, currentConfig)
                }
                parsed.onSuccess { imported ->
                    viewModel.importTrackerData(imported)
                }.onFailure { err ->
                    viewModel.notifyMessage(
                        err.localizedMessage ?: "Could not read CSV file.",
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
            arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/plain", "*/*")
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

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg.text)
        viewModel.dismissFeedback()
    }

    BackHandler(enabled = selectedTab != AppTab.OVERVIEW) {
        selectedTab = AppTab.OVERVIEW
    }

    val readyState = uiState as? TrackerUiState.Ready
    val activeEditingRow = remember(editingDayNumber, readyState) {
        val day = editingDayNumber ?: return@remember null
        readyState?.calculation?.dailyRows?.firstOrNull { it.dayNumber == day }
    }

    if (activeEditingRow != null && readyState != null) {
        DayDetailBottomSheet(
            row = activeEditingRow,
            config = readyState.calculation.config,
            onDismiss = { editingDayNumber = null },
            onSave = { outcome, note, customPct, customBalance, completedDateMillis ->
                viewModel.updateDayDetails(
                    dayNumber = activeEditingRow.dayNumber,
                    outcome = outcome,
                    note = note,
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
                                        onLogOutcome = { day, outcome ->
                                            viewModel.logDayOutcome(day, outcome)
                                        },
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
                                        onLogOutcome = { day, outcome ->
                                            viewModel.logDayOutcome(day, outcome)
                                        },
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
                                        onClearAllLogs = viewModel::clearAllLoggedDays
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

@Composable
private fun DayDetailBottomSheet(
    row: DailyTrackerRow,
    config: PlanConfig,
    onDismiss: () -> Unit,
    onSave: (DayOutcome, String?, Double?, Double?, Long?) -> Unit,
    onClear: () -> Unit
) {
    var selectedOutcome by remember(row.dayNumber, row.outcome) {
        mutableStateOf(row.outcome ?: DayOutcome.WIN)
    }
    var customPctText by remember(row.dayNumber, row.customPct) {
        mutableStateOf(row.customPct?.let { CurrencyFormatter.formatEditableNumber(it) } ?: "")
    }
    var customBalanceText by remember(row.dayNumber, row.customBalance) {
        mutableStateOf(row.customBalance?.let { CurrencyFormatter.formatEditableNumber(it) } ?: "")
    }
    var completedDateMillis by remember(row.dayNumber, row.completedDateMillis) {
        mutableStateOf(
            row.completedDateMillis
                ?: if (config.completionDateEnabled) DateFormatter.todayUtcMidnightMillis() else null
        )
    }
    var showCompletionPicker by remember { mutableStateOf(false) }
    var noteText by remember(row.dayNumber, row.note) {
        mutableStateOf(row.note ?: "")
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val defaultPct = if (selectedOutcome == DayOutcome.WIN) config.dailyTargetPct else config.playBalancePct

    if (showCompletionPicker) {
        CycleDatePickerDialog(
            title = "Session Completion Date",
            subtitle = "Day ${row.dayNumber} · ${row.cycleDayLabel}",
            initialDateMillis = completedDateMillis ?: DateFormatter.todayUtcMidnightMillis(),
            confirmTestTag = "confirm_completion_date_button",
            onDismiss = { showCompletionPicker = false },
            onConfirmDate = { normalized ->
                completedDateMillis = normalized
                showCompletionPicker = false
            }
        )
    }

    CycleDialogCard(
        title = "Day ${row.dayNumber} · ${row.cycleDayLabel}",
        subtitle = "Scheduled: ${DateFormatter.formatShort(row.scheduledDateMillis)} · Target: ${CurrencyFormatter.format(row.cycleAchieveTarget, config.currencySymbol)}",
        confirmText = "Save Session",
        confirmTestTag = "sheet_save_day_button",
        onDismiss = onDismiss,
        onConfirm = {
            val trimmedPct = customPctText.trim()
            val parsedPct = if (trimmedPct.isEmpty()) null else trimmedPct.toDoubleOrNull()
            val trimmedBal = customBalanceText.trim()
            val parsedBal = if (trimmedBal.isEmpty()) null else trimmedBal.toDoubleOrNull()
            val maxPct = if (selectedOutcome == DayOutcome.WIN) 500.0 else 100.0

            when {
                trimmedPct.isNotEmpty() && (parsedPct == null || parsedPct !in 0.0..maxPct) ->
                    errorText = "Custom % must be between 0 and $maxPct."
                trimmedBal.isNotEmpty() && (parsedBal == null || parsedBal < 0.0) ->
                    errorText = "Custom bankroll must be 0 or greater."
                else -> {
                    onSave(
                        selectedOutcome,
                        noteText.trim().ifBlank { null },
                        parsedPct,
                        parsedBal,
                        if (config.completionDateEnabled) {
                            completedDateMillis ?: DateFormatter.todayUtcMidnightMillis()
                        } else null
                    )
                }
            }
        }
    ) {
        // Outcome Segmented Selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Session Outcome",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            DialogSegmentedSelector(
                options = listOf(
                    stringResource(R.string.outcome_win),
                    stringResource(R.string.outcome_busted)
                ),
                selectedIndex = if (selectedOutcome == DayOutcome.WIN) 0 else 1,
                accentColors = listOf(
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.error
                ),
                onSelect = { idx ->
                    selectedOutcome = if (idx == 0) DayOutcome.WIN else DayOutcome.BUSTED
                    errorText = null
                }
            )
        }

        // Session Completion Date row (when enabled in Settings)
        if (config.completionDateEnabled) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EventAvailable,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.label_completion_date_toggle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = completedDateMillis?.let { DateFormatter.formatShort(it) } ?: "Not set",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = NumericFontFamily,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    TextButton(
                        onClick = { showCompletionPicker = true },
                        modifier = Modifier.testTag("sheet_pick_completion_date_button")
                    ) {
                        Text("Pick Date", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Optional Per-Day Custom % & Custom Closing Balance (side-by-side)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = customPctText,
                onValueChange = { customPctText = it; errorText = null },
                label = {
                    Text(if (selectedOutcome == DayOutcome.WIN) "Custom Win %" else "Custom Loss %")
                },
                placeholder = { Text("Auto ${CurrencyFormatter.formatPercent(defaultPct)}") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = dialogOutlinedTextFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("sheet_custom_pct_input")
            )
            OutlinedTextField(
                value = customBalanceText,
                onValueChange = { customBalanceText = it; errorText = null },
                label = { Text("Bankroll (${config.currencySymbol})") },
                placeholder = { Text("Auto") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = dialogOutlinedTextFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("sheet_custom_balance_input")
            )
        }
        Text(
            text = "Leave blank to use your plan's automatic ${CurrencyFormatter.formatPercent(defaultPct)} formula.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = noteText,
            onValueChange = { if (it.length <= 200) noteText = it },
            label = { Text(stringResource(R.string.day_note_placeholder)) },
            supportingText = { Text("${noteText.length}/200") },
            maxLines = 3,
            shape = RoundedCornerShape(14.dp),
            colors = dialogOutlinedTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sheet_day_note_input")
        )

        if (errorText != null) {
            Text(
                text = errorText!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (row.outcome != null) {
            OutlinedButton(
                onClick = onClear,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sheet_clear_day_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Clear Logged Outcome",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
