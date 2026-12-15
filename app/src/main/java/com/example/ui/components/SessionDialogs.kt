package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.CurrencyFormatter
import com.example.domain.DailyTrackerRow
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.PlanConfig
import com.example.domain.SessionMood
import com.example.domain.SessionTagPresets
import com.example.domain.TrackerSummary
import com.example.ui.theme.NumericFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayDetailDialog(
    row: DailyTrackerRow,
    config: PlanConfig,
    onDismiss: () -> Unit,
    onSave: (
        outcome: DayOutcome,
        note: String?,
        mood: SessionMood?,
        tags: List<String>,
        customPct: Double?,
        customBalance: Double?,
        completedDateMillis: Long?
    ) -> Unit,
    onClear: () -> Unit
) {
    var selectedOutcome by remember(row.dayNumber, row.outcome) {
        mutableStateOf(row.outcome ?: DayOutcome.WIN)
    }
    var selectedMood by remember(row.dayNumber, row.mood) {
        mutableStateOf(row.mood)
    }
    var selectedTags by remember(row.dayNumber, row.tags) {
        mutableStateOf(row.tags.toSet())
    }
    var customPctText by remember(row.dayNumber, row.customPct) {
        mutableStateOf(row.customPct?.let { CurrencyFormatter.formatEditableNumber(it) } ?: "")
    }
    var customBalanceText by remember(row.dayNumber, row.customBalance) {
        mutableStateOf(row.customBalance?.let { CurrencyFormatter.formatEditableNumber(it) } ?: "")
    }
    var completedDateMillis by remember(row.dayNumber, row.completedDateMillis) {
        mutableStateOf(row.completedDateMillis ?: DateFormatter.todayUtcMidnightMillis())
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
            initialDateMillis = completedDateMillis,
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
                        selectedMood,
                        SessionTagPresets.all.filter { it in selectedTags },
                        parsedPct,
                        parsedBal,
                        completedDateMillis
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
                                text = DateFormatter.formatShort(completedDateMillis),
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

        // Session Mood Selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.label_session_mood),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (selectedMood != null) {
                    Text(
                        text = selectedMood!!.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SessionMood.entries.forEach { mood ->
                    val isSelected = selectedMood == mood
                    DialogPresetChip(
                        label = mood.label,
                        selected = isSelected,
                        onClick = {
                            selectedMood = if (isSelected) null else mood
                        },
                        modifier = Modifier.testTag("mood_chip_${mood.wireValue.lowercase()}")
                    )
                }
            }
        }

        // Strategy / Execution Tags (Multi-Select)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.label_session_tags),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (selectedTags.isNotEmpty()) {
                    Text(
                        text = "${selectedTags.size} selected",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SessionTagPresets.all.forEach { tag ->
                    val isSelected = tag in selectedTags
                    DialogPresetChip(
                        label = tag,
                        selected = isSelected,
                        onClick = {
                            selectedTags = if (isSelected) {
                                selectedTags - tag
                            } else if (selectedTags.size < 6) {
                                selectedTags + tag
                            } else {
                                selectedTags
                            }
                        },
                        modifier = Modifier.testTag("tag_chip_${tag.lowercase().replace(" ", "_")}")
                    )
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

@Composable
fun TiltGuardrailDialog(
    summary: TrackerSummary,
    config: PlanConfig,
    pendingDayNumber: Int,
    pendingOutcome: DayOutcome,
    onTakeBreak: () -> Unit,
    onProceedAnyway: () -> Unit
) {
    val sym = config.currencySymbol
    CycleDialogCard(
        title = stringResource(R.string.tilt_dialog_title),
        subtitle = "${summary.bustedTodayCount} of ${config.maxDailyBusts} daily bust limit reached today",
        confirmText = stringResource(R.string.tilt_dialog_proceed),
        cancelText = stringResource(R.string.tilt_dialog_break),
        confirmContainerColor = MaterialTheme.colorScheme.error,
        confirmContentColor = MaterialTheme.colorScheme.onError,
        confirmTestTag = "tilt_guardrail_proceed_button",
        dismissTestTag = "tilt_guardrail_break_button",
        onDismiss = onTakeBreak,
        onConfirm = onProceedAnyway
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tilt_dialog_headline),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "You've logged ${summary.bustedTodayCount} busted session(s) today. Chasing losses is the #1 bankroll killer — consider stepping away until tomorrow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Current Bankroll: ${CurrencyFormatter.format(summary.currentActualBalance, sym)}",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = NumericFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val recoveryLine = if (summary.activeRecoveryPool > 0.004 && summary.recoveryDaysRemaining > 0) {
                    "Split Recovery is calmly dividing ${CurrencyFormatter.format(summary.activeRecoveryPool, sym)} across ${summary.recoveryDaysRemaining} day(s)."
                } else {
                    "Pending action: Log Day $pendingDayNumber as ${if (pendingOutcome == DayOutcome.WIN) "Win" else "Busted"}."
                }
                Text(
                    text = recoveryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
