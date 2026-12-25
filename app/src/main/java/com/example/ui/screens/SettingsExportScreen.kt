package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExportTarget
import com.example.domain.CompoundingEngine
import com.example.domain.CurrencyFormatter
import com.example.domain.DateFormatter
import com.example.domain.PlanConfig
import com.example.domain.TrackerCalculationResult
import com.example.notifications.ReminderScheduler
import com.example.ui.components.AutoBackupSettingsCard
import com.example.ui.components.CycleDatePickerDialog
import com.example.ui.components.CycleDialogCard
import com.example.ui.components.CycleTimePickerDialog
import com.example.ui.theme.NumericFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsExportScreen(
    result: TrackerCalculationResult,
    isSaving: Boolean,
    onImportCsv: () -> Unit,
    onPreviewPdf: () -> Unit,
    onSaveExport: (ExportTarget) -> Unit,
    onShareExport: (ExportTarget) -> Unit,
    onSavePlan: (PlanConfig) -> Unit,
    onUpdateCurrentBalance: (Double) -> Unit,
    onResetDefaults: () -> Unit,
    onClearAllLogs: () -> Unit,
    onSendTestReminder: () -> Unit = {},
    onShowMessage: (String, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = result.config
    val summary = result.summary

    var planName by remember(cfg) { mutableStateOf(cfg.name) }
    var currencySymbol by remember(cfg) { mutableStateOf(cfg.currencySymbol) }
    var startingBalanceText by remember(cfg) { mutableStateOf(CurrencyFormatter.formatEditableNumber(cfg.startingBalance)) }
    var currentBalanceText by remember(summary.currentActualBalance) {
        mutableStateOf(CurrencyFormatter.formatEditableNumber(summary.currentActualBalance))
    }
    var dailyTargetText by remember(cfg) { mutableStateOf(CurrencyFormatter.formatEditableNumber(cfg.dailyTargetPct)) }
    var playBalanceText by remember(cfg) { mutableStateOf(CurrencyFormatter.formatEditableNumber(cfg.playBalancePct)) }
    var cycleDaysText by remember(cfg) { mutableStateOf(cfg.cycleDays.toString()) }
    var totalDaysText by remember(cfg) { mutableStateOf(cfg.totalDays.toString()) }
    var bustRecoveryEnabled by remember(cfg) { mutableStateOf(cfg.bustRecoveryEnabled) }
    var bustRecoveryDaysText by remember(cfg) { mutableStateOf(cfg.bustRecoveryDays.toString()) }
    var startDateMillis by remember(cfg) { mutableStateOf(cfg.startDateMillis) }
    var completionDateEnabled by remember(cfg) { mutableStateOf(cfg.completionDateEnabled) }
    var tiltGuardrailEnabled by remember(cfg) { mutableStateOf(cfg.tiltGuardrailEnabled) }
    var dailyReminderEnabled by remember(cfg) { mutableStateOf(cfg.dailyReminderEnabled) }
    var streakSaverEnabled by remember(cfg) { mutableStateOf(cfg.streakSaverEnabled) }
    var showStartDatePicker by remember { mutableStateOf(false) }
    var showReminderTimePicker by remember { mutableStateOf(false) }
    var pendingNotificationAction by remember { mutableStateOf<String?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingNotificationAction
        pendingNotificationAction = null
        if (granted) {
            when (action) {
                "enable_reminder" -> {
                    dailyReminderEnabled = true
                    onSavePlan(cfg.copy(dailyReminderEnabled = true))
                }
                "test_reminder" -> onSendTestReminder()
            }
        } else {
            dailyReminderEnabled = false
            onShowMessage("Notification permission denied. Enable notifications in Android settings for reminders.", true)
        }
    }

    LaunchedEffect(cfg) {
        validationError = null
    }

    val previewConfig = remember(
        planName, currencySymbol, startingBalanceText, dailyTargetText,
        playBalanceText, cycleDaysText, totalDaysText, bustRecoveryEnabled, bustRecoveryDaysText
    ) {
        val sb = startingBalanceText.toDoubleOrNull()
        val dt = dailyTargetText.toDoubleOrNull()
        val pb = playBalanceText.toDoubleOrNull()
        val cd = cycleDaysText.toIntOrNull()
        val td = totalDaysText.toIntOrNull()
        val rd = bustRecoveryDaysText.toIntOrNull() ?: cfg.bustRecoveryDays
        if (sb != null && sb >= 0.01 && dt != null && dt in 0.01..500.0 &&
            pb != null && pb in 0.01..100.0 && cd != null && cd in 1..365 &&
            td != null && td in 1..1000 && rd in 2..30
        ) {
            PlanConfig(
                name = planName.trim().ifBlank { "My Bankroll Plan" },
                currencySymbol = currencySymbol.trim().ifBlank { "₹" },
                startingBalance = sb,
                dailyTargetPct = dt,
                playBalancePct = pb,
                cycleDays = cd,
                totalDays = td,
                bustRecoveryEnabled = bustRecoveryEnabled,
                bustRecoveryDays = rd
            )
        } else null
    }

    val previewCycle1 = remember(previewConfig) {
        previewConfig?.let {
            CompoundingEngine.calculate(it, emptyMap()).cyclePlanRows.firstOrNull()
        }
    }

    if (showStartDatePicker) {
        CycleDatePickerDialog(
            title = stringResource(R.string.label_starting_date),
            subtitle = "Day 1 begins on this date — all cycle ranges & finish date update automatically",
            initialDateMillis = startDateMillis,
            confirmTestTag = "confirm_start_date_button",
            onDismiss = { showStartDatePicker = false },
            onConfirmDate = { normalized ->
                startDateMillis = normalized
                onSavePlan(cfg.copy(startDateMillis = normalized))
                showStartDatePicker = false
            }
        )
    }

    if (showReminderTimePicker) {
        CycleTimePickerDialog(
            title = stringResource(R.string.label_reminder_time),
            subtitle = "Choose when CycleStreak sends your offline daily session reminder",
            initialHour = cfg.reminderHour,
            initialMinute = cfg.reminderMinute,
            confirmTestTag = "confirm_reminder_time_button",
            onDismiss = { showReminderTimePicker = false },
            onConfirmTime = { hour, minute ->
                showReminderTimePicker = false
                onSavePlan(
                    cfg.copy(
                        dailyReminderEnabled = dailyReminderEnabled,
                        reminderHour = hour,
                        reminderMinute = minute
                    )
                )
            }
        )
    }

    if (showClearConfirm) {
        CycleDialogCard(
            title = stringResource(R.string.confirm_clear_title),
            subtitle = "This action resets all logged daily sessions on this device",
            confirmText = "Clear All",
            confirmContainerColor = MaterialTheme.colorScheme.error,
            confirmContentColor = MaterialTheme.colorScheme.onError,
            confirmTestTag = "confirm_clear_logs_button",
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                showClearConfirm = false
                onClearAllLogs()
            }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
            ) {
                Text(
                    text = stringResource(R.string.confirm_clear_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Bankroll, Play % & Target % Editor
        item(key = "parameters_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_parameters),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Live Current Bankroll editor when days are logged
                    if (summary.loggedDaysCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = currentBalanceText,
                                onValueChange = { currentBalanceText = it },
                                label = { Text("Current Live Bankroll (${cfg.currencySymbol})") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.AccountBalanceWallet,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("param_current_balance_input")
                            )
                            FilledTonalButton(
                                onClick = {
                                    val v = currentBalanceText.toDoubleOrNull()
                                    if (v != null && v >= 0.0) {
                                        validationError = null
                                        onUpdateCurrentBalance(v)
                                    } else {
                                        validationError = "Current bankroll must be 0 or greater."
                                    }
                                },
                                enabled = !isSaving,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("param_set_current_balance_button")
                            ) {
                                Text("Set", fontWeight = FontWeight.Bold)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = planName,
                            onValueChange = { if (it.length <= 60) planName = it },
                            label = { Text(stringResource(R.string.param_plan_name)) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(2.2f)
                                .testTag("param_plan_name_input")
                        )
                        OutlinedTextField(
                            value = currencySymbol,
                            onValueChange = { if (it.length <= 5) currencySymbol = it },
                            label = { Text("Symbol") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("param_currency_input")
                        )
                    }

                    OutlinedTextField(
                        value = startingBalanceText,
                        onValueChange = { startingBalanceText = it },
                        label = { Text(stringResource(R.string.param_starting_balance)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("param_starting_balance_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = playBalanceText,
                            onValueChange = { playBalanceText = it },
                            label = { Text(stringResource(R.string.param_play_balance_pct)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("param_play_balance_input")
                        )
                        OutlinedTextField(
                            value = dailyTargetText,
                            onValueChange = { dailyTargetText = it },
                            label = { Text(stringResource(R.string.param_daily_target_pct)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("param_daily_target_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = cycleDaysText,
                            onValueChange = { cycleDaysText = it },
                            label = { Text(stringResource(R.string.param_cycle_days)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("param_cycle_days_input")
                        )
                        OutlinedTextField(
                            value = totalDaysText,
                            onValueChange = { totalDaysText = it },
                            label = { Text(stringResource(R.string.param_total_days)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("param_total_days_input")
                        )
                    }

                    if (previewCycle1 != null && previewConfig != null) {
                        val sym = previewConfig.currencySymbol
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Live Cycle 1 Formula Preview",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Steady Play: ${CurrencyFormatter.format(previewCycle1.steadyPlay, sym)}  ·  Daily Target: ${CurrencyFormatter.format(previewCycle1.steadyDailyTarget, sym)}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = NumericFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Day ${previewConfig.cycleDays} Extra: +${CurrencyFormatter.format(previewCycle1.catchUpExtra, sym)}  ·  C1 Target: ${CurrencyFormatter.format(previewCycle1.cycleAchieveTarget, sym)}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = NumericFontFamily,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }

                    if (validationError != null) {
                        Text(
                            text = validationError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = {
                            val sb = startingBalanceText.toDoubleOrNull()
                            val dt = dailyTargetText.toDoubleOrNull()
                            val pb = playBalanceText.toDoubleOrNull()
                            val cd = cycleDaysText.toIntOrNull()
                            val td = totalDaysText.toIntOrNull()
                            val rd = bustRecoveryDaysText.toIntOrNull() ?: cfg.bustRecoveryDays
                            when {
                                planName.trim().isEmpty() -> validationError = "Enter a plan name (1–60 chars)."
                                currencySymbol.trim().isEmpty() -> validationError = "Enter a currency symbol (e.g. ₹)."
                                sb == null || sb < 0.01 || sb > 1_000_000_000_000.0 -> validationError = "Starting bankroll must be > 0."
                                dt == null || dt !in 0.01..500.0 -> validationError = "Target % must be 0.01–500."
                                pb == null || pb !in 0.01..100.0 -> validationError = "Play % must be 0.01–100."
                                cd == null || cd !in 1..365 -> validationError = "Cycle days must be 1–365."
                                td == null || td !in 1..1000 -> validationError = "Total days must be 1–1000."
                                rd !in 2..30 -> validationError = "Recovery split days must be 2–30."
                                else -> {
                                    validationError = null
                                    onSavePlan(
                                        cfg.copy(
                                            name = planName.trim(),
                                            currencySymbol = currencySymbol.trim(),
                                            startingBalance = sb,
                                            dailyTargetPct = dt,
                                            playBalancePct = pb,
                                            cycleDays = cd,
                                            totalDays = td,
                                            bustRecoveryEnabled = bustRecoveryEnabled,
                                            bustRecoveryDays = rd,
                                            startDateMillis = startDateMillis,
                                            completionDateEnabled = completionDateEnabled
                                        )
                                    )
                                }
                            }
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_parameters_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_save_parameters), fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onResetDefaults,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reset_defaults_button")
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_reset_defaults))
                    }
                }
            }
        }

        // 2. Starting Date & Session Completion Date Settings
        item(key = "schedule_dates_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_schedule_dates),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Starting Date Picker Row
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarMonth,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.label_starting_date),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = DateFormatter.formatShort(startDateMillis),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = NumericFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Ends ${DateFormatter.formatShort(summary.challengeEndDateMillis)} · ${summary.sessionsRemaining} sessions left",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = { showStartDatePicker = true },
                                enabled = !isSaving,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("change_start_date_button")
                            ) {
                                Text("Change")
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Session Completion Date Enable/Disable Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (completionDateEnabled) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.EventAvailable,
                                    contentDescription = null,
                                    tint = if (completionDateEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.label_completion_date_toggle),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (completionDateEnabled) "Enabled · Tracks completion date per session"
                                    else "Disabled · Hides session completion dates",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (completionDateEnabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = completionDateEnabled,
                            onCheckedChange = { enabled ->
                                completionDateEnabled = enabled
                                onSavePlan(cfg.copy(completionDateEnabled = enabled))
                            },
                            modifier = Modifier.testTag("completion_date_switch")
                        )
                    }
                    Text(
                        text = stringResource(R.string.completion_date_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 3. Split Bust Recovery Toggle & Days Card
        item(key = "bust_recovery_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    if (bustRecoveryEnabled) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (bustRecoveryEnabled) MaterialTheme.colorScheme.tertiaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Healing,
                                    contentDescription = null,
                                    tint = if (bustRecoveryEnabled) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.section_bust_recovery),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (bustRecoveryEnabled) {
                                        "Enabled · Divides bust loss across ${cfg.bustRecoveryDays} days"
                                    } else {
                                        "Disabled · Standard compounding after bust"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (bustRecoveryEnabled) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = bustRecoveryEnabled,
                            onCheckedChange = { enabled ->
                                bustRecoveryEnabled = enabled
                                val validDays = bustRecoveryDaysText.toIntOrNull()?.coerceIn(2, 30) ?: cfg.bustRecoveryDays
                                onSavePlan(
                                    cfg.copy(
                                        bustRecoveryEnabled = enabled,
                                        bustRecoveryDays = validDays
                                    )
                                )
                            },
                            modifier = Modifier.testTag("bust_recovery_switch")
                        )
                    }

                    Text(
                        text = stringResource(R.string.bust_recovery_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (bustRecoveryEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = bustRecoveryDaysText,
                                    onValueChange = { bustRecoveryDaysText = it },
                                    label = { Text(stringResource(R.string.bust_recovery_days_label)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("bust_recovery_days_input")
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val days = bustRecoveryDaysText.toIntOrNull()
                                        if (days != null && days in 2..30) {
                                            validationError = null
                                            onSavePlan(
                                                cfg.copy(
                                                    bustRecoveryEnabled = true,
                                                    bustRecoveryDays = days
                                                )
                                            )
                                        } else {
                                            validationError = "Recovery split days must be between 2 and 30."
                                        }
                                    },
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("bust_recovery_days_save_button")
                                ) {
                                    Text("Apply", fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(5, 7, 10, 14).forEach { daysPreset ->
                                    FilterChip(
                                        selected = cfg.bustRecoveryDays == daysPreset,
                                        onClick = {
                                            bustRecoveryDaysText = daysPreset.toString()
                                            onSavePlan(
                                                cfg.copy(
                                                    bustRecoveryEnabled = true,
                                                    bustRecoveryDays = daysPreset
                                                )
                                            )
                                        },
                                        label = { Text("${daysPreset} Days") },
                                        modifier = Modifier.testTag("bust_recovery_preset_${daysPreset}d")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3B. Tilt Guardrail (Daily Bust Cooldown Warning)
        item(key = "tilt_guardrail_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (tiltGuardrailEnabled) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (tiltGuardrailEnabled) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = stringResource(R.string.cd_tilt_guardrail),
                                    tint = if (tiltGuardrailEnabled) MaterialTheme.colorScheme.onErrorContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.section_tilt_guardrail),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (tiltGuardrailEnabled) {
                                        "Active · Warns after ${cfg.maxDailyBusts} bust(s)/day (${summary.bustedTodayCount} today)"
                                    } else {
                                        "Disabled · No daily bust cooldown warning"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (tiltGuardrailEnabled) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = tiltGuardrailEnabled,
                            onCheckedChange = { enabled ->
                                tiltGuardrailEnabled = enabled
                                onSavePlan(cfg.copy(tiltGuardrailEnabled = enabled))
                            },
                            modifier = Modifier.testTag("tilt_guardrail_switch")
                        )
                    }

                    Text(
                        text = stringResource(R.string.tilt_guardrail_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (tiltGuardrailEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Trigger Cooldown After",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(1, 2, 3, 4).forEach { limit ->
                                    FilterChip(
                                        selected = cfg.maxDailyBusts == limit,
                                        onClick = {
                                            onSavePlan(
                                                cfg.copy(
                                                    tiltGuardrailEnabled = true,
                                                    maxDailyBusts = limit
                                                )
                                            )
                                        },
                                        label = { Text(if (limit == 1) "1 Bust" else "$limit Busts") },
                                        modifier = Modifier.testTag("tilt_limit_${limit}_chip")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3C. Daily Reminder & Streak Saver Alerts (100% Offline)
        item(key = "daily_reminder_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (dailyReminderEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (dailyReminderEnabled) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (dailyReminderEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.section_daily_reminder),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (dailyReminderEnabled) {
                                        "On · Daily at ${ReminderScheduler.formatTime12Hour(cfg.reminderHour, cfg.reminderMinute)}"
                                    } else {
                                        "Off · Tap to schedule offline reminders"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (dailyReminderEnabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = dailyReminderEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    if (ReminderScheduler.hasNotificationPermission(context)) {
                                        dailyReminderEnabled = true
                                        onSavePlan(cfg.copy(dailyReminderEnabled = true))
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        pendingNotificationAction = "enable_reminder"
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        dailyReminderEnabled = true
                                        onSavePlan(cfg.copy(dailyReminderEnabled = true))
                                    }
                                } else {
                                    dailyReminderEnabled = false
                                    onSavePlan(cfg.copy(dailyReminderEnabled = false))
                                }
                            },
                            modifier = Modifier.testTag("daily_reminder_switch")
                        )
                    }

                    Text(
                        text = stringResource(R.string.daily_reminder_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (dailyReminderEnabled) {
                        // Reminder Time Picker Row
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.label_reminder_time),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = ReminderScheduler.formatTime12Hour(cfg.reminderHour, cfg.reminderMinute),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = NumericFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { showReminderTimePicker = true },
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("change_reminder_time_button")
                                ) {
                                    Text("Pick Time")
                                }
                            }
                        }

                        // Quick Time Presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple(9, 0, "9:00 AM"),
                                Triple(13, 0, "1:00 PM"),
                                Triple(18, 0, "6:00 PM"),
                                Triple(20, 0, "8:00 PM"),
                                Triple(22, 0, "10:00 PM")
                            ).forEach { (h, m, label) ->
                                FilterChip(
                                    selected = cfg.reminderHour == h && cfg.reminderMinute == m,
                                    onClick = {
                                        onSavePlan(
                                            cfg.copy(
                                                dailyReminderEnabled = true,
                                                reminderHour = h,
                                                reminderMinute = m
                                            )
                                        )
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("reminder_preset_${h}")
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Streak Saver Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = if (streakSaverEnabled) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.label_streak_saver_toggle),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.streak_saver_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = streakSaverEnabled,
                                onCheckedChange = { enabled ->
                                    streakSaverEnabled = enabled
                                    onSavePlan(cfg.copy(streakSaverEnabled = enabled))
                                },
                                modifier = Modifier.testTag("streak_saver_switch")
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (ReminderScheduler.hasNotificationPermission(context)) {
                                    onSendTestReminder()
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    pendingNotificationAction = "test_reminder"
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onSendTestReminder()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("send_test_reminder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_test_reminder), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 3D. Schedule Auto Backups (Daily / Weekly timer in changeable MyFolder/AppBackups/CycleStreak/)
        item(key = "auto_backup_section") {
            AutoBackupSettingsCard(
                result = result,
                onShowMessage = onShowMessage
            )
        }

        // 4. Offline CSV Import & CSV / PDF Export Center
        item(key = "export_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.section_export_center),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                // Import CSV Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.UploadFile,
                                    contentDescription = stringResource(R.string.cd_import_icon),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.import_csv_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.import_csv_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onImportCsv,
                            enabled = !isSaving,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("import_csv_button")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_choose_csv), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                ExportOptionCard(
                    title = stringResource(R.string.export_tracker_csv_title),
                    description = stringResource(R.string.export_tracker_csv_desc),
                    icon = Icons.Filled.TableChart,
                    saveTag = "save_tracker_csv_button",
                    shareTag = "share_tracker_csv_button",
                    onSave = { onSaveExport(ExportTarget.TRACKER_CSV) },
                    onShare = { onShareExport(ExportTarget.TRACKER_CSV) }
                )

                ExportOptionCard(
                    title = stringResource(R.string.export_plan_csv_title),
                    description = stringResource(R.string.export_plan_csv_desc),
                    icon = Icons.Filled.TableChart,
                    saveTag = "save_plan_csv_button",
                    shareTag = "share_plan_csv_button",
                    onSave = { onSaveExport(ExportTarget.CYCLE_PLAN_CSV) },
                    onShare = { onShareExport(ExportTarget.CYCLE_PLAN_CSV) }
                )

                ExportOptionCard(
                    title = stringResource(R.string.export_report_pdf_title),
                    description = stringResource(R.string.export_report_pdf_desc),
                    icon = Icons.Filled.PictureAsPdf,
                    saveTag = "save_report_pdf_button",
                    shareTag = "share_report_pdf_button",
                    highlighted = true,
                    previewTag = "preview_report_pdf_button",
                    onPreview = onPreviewPdf,
                    onSave = { onSaveExport(ExportTarget.FULL_REPORT_PDF) },
                    onShare = { onShareExport(ExportTarget.FULL_REPORT_PDF) }
                )
            }
        }

        // 4. Local Offline Storage Management
        item(key = "storage_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_local_storage),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.local_storage_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("clear_all_logs_button")
                    ) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_clear_all_logs), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // 5. Author Credit & Social Links Footer
        item(key = "developer_credit_footer") {
            fun openUrl(url: String) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "App built by ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "@ManishKRay",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = " with ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "love",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SocialLogoButton(
                            label = "GitHub",
                            iconRes = R.drawable.ic_social_github,
                            contentDesc = stringResource(R.string.cd_social_github),
                            tint = MaterialTheme.colorScheme.onSurface,
                            tag = "social_github_button",
                            onClick = { openUrl("https://github.com/ManishKRay") },
                            modifier = Modifier.weight(1f)
                        )
                        SocialLogoButton(
                            label = "Instagram",
                            iconRes = R.drawable.ic_social_instagram,
                            contentDesc = stringResource(R.string.cd_social_instagram),
                            tint = Color(0xFFE1306C),
                            tag = "social_instagram_button",
                            onClick = { openUrl("https://instagram.com/imanishkray") },
                            modifier = Modifier.weight(1f)
                        )
                        SocialLogoButton(
                            label = "Facebook",
                            iconRes = R.drawable.ic_social_facebook,
                            contentDesc = stringResource(R.string.cd_social_facebook),
                            tint = Color(0xFF1877F2),
                            tag = "social_facebook_button",
                            onClick = { openUrl("https://facebook.com/imanishkray") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialLogoButton(
    label: String,
    iconRes: Int,
    contentDesc: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = contentDesc,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ExportOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    saveTag: String,
    shareTag: String,
    highlighted: Boolean = false,
    previewTag: String? = null,
    onPreview: (() -> Unit)? = null,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onPreview != null) {
                    Modifier
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(onClick = onPreview)
                } else {
                    Modifier
                }
            ),
        shape = MaterialTheme.shapes.medium,
        color = if (highlighted) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(R.string.cd_export_icon),
                        tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onPreview != null) {
                FilledTonalButton(
                    onClick = onPreview,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag(previewTag ?: "preview_pdf_button")
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_view_pdf), fontWeight = FontWeight.Bold)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSave,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(saveTag)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_save_file))
                }
                OutlinedButton(
                    onClick = onShare,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(shareTag)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_share))
                }
            }
        }
    }
}
