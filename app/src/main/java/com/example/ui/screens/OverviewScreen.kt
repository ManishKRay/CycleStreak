package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExportTarget
import com.example.domain.CompoundingEngine
import com.example.domain.CurrencyFormatter
import com.example.domain.DailyTrackerRow
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.PlanConfig
import com.example.domain.TrackerCalculationResult
import com.example.ui.components.ActiveCycleDayStrip
import com.example.ui.components.AnimatedCycleProgressBar
import com.example.ui.components.CompoundingGrowthChart
import com.example.ui.components.CycleDialogCard
import com.example.ui.components.DialogPresetChip
import com.example.ui.components.DialogSegmentedSelector
import com.example.ui.components.MetricCard
import com.example.ui.components.StreakFlameBadge
import com.example.ui.components.dialogOutlinedTextFieldColors
import com.example.ui.theme.NumericFontFamily

private enum class HomeFieldDialog {
    BANKROLL,
    PLAY_PCT,
    TARGET_PCT
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(
    result: TrackerCalculationResult,
    onLogOutcome: (dayNumber: Int, outcome: DayOutcome) -> Unit,
    onUndoLastLogged: (dayNumber: Int) -> Unit,
    onDaySelected: (DailyTrackerRow) -> Unit,
    onQuickExport: (ExportTarget) -> Unit,
    onImportCsv: () -> Unit,
    onSavePlan: (PlanConfig) -> Unit,
    onUpdateCurrentBalance: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = result.config
    val summary = result.summary
    val sym = cfg.currencySymbol
    val activeCycleRows = result.dailyRows.filter { it.cycleNumber == summary.currentCycleNumber }

    var activeDialog by remember { mutableStateOf<HomeFieldDialog?>(null) }

    // Focused single-field dialogs when tapping Bankroll, Play %, or Target % directly
    activeDialog?.let { field ->
        SingleFieldEditDialog(
            field = field,
            config = cfg,
            hasLoggedDays = summary.loggedDaysCount > 0,
            currentLiveBalance = summary.currentActualBalance,
            onDismiss = { activeDialog = null },
            onSaveBankroll = { newVal, applyToStarting ->
                if (applyToStarting || summary.loggedDaysCount == 0) {
                    onSavePlan(cfg.copy(startingBalance = newVal))
                } else {
                    onUpdateCurrentBalance(newVal)
                }
                activeDialog = null
            },
            onSavePlayPct = { newPct ->
                onSavePlan(cfg.copy(playBalancePct = newPct))
                activeDialog = null
            },
            onSaveTargetPct = { newPct ->
                onSavePlan(cfg.copy(dailyTargetPct = newPct))
                activeDialog = null
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Hero Bankroll & Win Streak Card (tap bankroll to edit)
        item(key = "hero_balance") {
            val heroBrush = Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .background(heroBrush)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeDialog = HomeFieldDialog.BANKROLL }
                                .testTag("hero_bankroll_tap"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.label_current_balance),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = CurrencyFormatter.format(summary.currentActualBalance, sym),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFamily = NumericFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val netColor = if (summary.netProfit >= 0.0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                            Text(
                                text = "${CurrencyFormatter.format(summary.netProfit, sym, signed = true)} (${CurrencyFormatter.formatPercent(summary.netProfitPct, signed = true)}) · ${summary.winsCount}W / ${summary.bustedCount}B",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = netColor
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StreakFlameBadge(
                            streak = summary.currentWinStreak,
                            bestStreak = summary.bestWinStreak
                        )
                    }

                    // Active Cycle Progress Bar
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cycle ${summary.currentCycleNumber} Target · ${CurrencyFormatter.format(summary.currentCycleAchieveTarget, sym)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (summary.cycleTargetAchieved) {
                                    stringResource(R.string.status_achieved)
                                } else {
                                    "Need ${CurrencyFormatter.format(summary.remainingToCycleTarget, sym)}"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (summary.cycleTargetAchieved) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                }
                            )
                        }
                        AnimatedCycleProgressBar(progress = summary.cycleProgressFraction)
                    }
                }
            }
        }

        // 2. One-Tap Next Session Action Card
        item(key = "quick_log_card") {
            val nextDay = summary.nextDayNumber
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
                    val sessionTotalBalance = summary.nextPlayBalance + summary.nextDailyTarget
                    val bankrollAfterWin = summary.currentActualBalance + summary.nextDailyTarget

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            FlowRow(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (nextDay != null) {
                                        "Day $nextDay · ${summary.nextCycleDayLabel}"
                                    } else {
                                        "Challenge Completed!"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                if (nextDay != null) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                        ),
                                        modifier = Modifier
                                            .align(Alignment.CenterVertically)
                                            .testTag("home_day_total_badge")
                                    ) {
                                        Text(
                                            text = "Total Balance ${CurrencyFormatter.format(bankrollAfterWin, sym)}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = NumericFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = if (nextDay != null) {
                                    val todayPrefix = if (cfg.completionDateEnabled && summary.sessionsCompletedToday > 0) {
                                        "${summary.sessionsCompletedToday} done today · "
                                    } else ""
                                    "${todayPrefix}${DateFormatter.formatCompact(summary.nextScheduledDateMillis)} · ${summary.sessionsRemaining} remaining"
                                } else {
                                    "All ${cfg.totalDays} sessions completed!"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (summary.lastLoggedDayNumber != null) {
                            TextButton(
                                onClick = { onUndoLastLogged(summary.lastLoggedDayNumber) },
                                modifier = Modifier.testTag("undo_last_day_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Undo D${summary.lastLoggedDayNumber}")
                            }
                        }
                    }

                    // Next Play & Target Strip (tap Play or Target box to edit percentage directly)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { activeDialog = HomeFieldDialog.PLAY_PCT }
                                .padding(12.dp)
                                .testTag("home_play_pct_box")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Play (${CurrencyFormatter.formatPercent(cfg.playBalancePct)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = CurrencyFormatter.format(summary.nextPlayBalance, sym),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = NumericFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { activeDialog = HomeFieldDialog.TARGET_PCT }
                                .padding(12.dp)
                                .testTag("home_target_pct_box")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Target (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "+${CurrencyFormatter.format(summary.nextDailyTarget, sym)}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = NumericFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (summary.nextRecoveryAdd > 0.004) {
                                    Text(
                                        text = "Base ${CurrencyFormatter.format(summary.nextBaseDailyTarget, sym)} + Rec ${CurrencyFormatter.format(summary.nextRecoveryAdd, sym)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.tertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Play + Target & Total Balance Line
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_play_target_total_line"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Play ${CurrencyFormatter.format(summary.nextPlayBalance, sym)} + Target ${CurrencyFormatter.format(summary.nextDailyTarget, sym)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = NumericFontFamily,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "= ${CurrencyFormatter.format(sessionTotalBalance, sym)}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = NumericFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Total Balance (After Win)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = CurrencyFormatter.format(bankrollAfterWin, sym),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = NumericFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Tilt Guardrail Cooldown Banner (shown when today's bust limit is reached)
                    if (summary.isTiltGuardrailTriggered) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overview_tilt_guardrail_banner"),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = stringResource(R.string.cd_tilt_guardrail),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Tilt Guardrail Active · ${summary.bustedTodayCount}/${cfg.maxDailyBusts} Busts Today",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = "Daily cooldown recommended — step away and let Split Recovery work calmly tomorrow.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.92f)
                                    )
                                }
                            }
                        }
                    }

                    // Calm 7-Day Split Bust Recovery Callout (shown only when recovering after a bust)
                    if (summary.activeRecoveryPool > 0.004 && summary.recoveryDaysRemaining > 0) {
                        val stepIndex = (summary.recoveryDaysTotal - summary.recoveryDaysRemaining) + 1
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Healing,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Split Bust Recovery · Day $stepIndex of ${summary.recoveryDaysTotal}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = "${CurrencyFormatter.format(summary.activeRecoveryPool, sym)} left ÷ ${summary.recoveryDaysRemaining} day(s) = +${CurrencyFormatter.format(summary.nextRecoveryAdd, sym)}/day (no pressure to recover at once)",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    }

                    // Day N Catch-Up Extra Callout
                    if (summary.nextDayCatchUpExtra > 0.0) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Day ${cfg.cycleDays} Catch-Up Extra: +${CurrencyFormatter.format(summary.nextDayCatchUpExtra, sym)} (Plan Total: ${CurrencyFormatter.format(summary.nextDailyTarget + summary.nextDayCatchUpExtra, sym)})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    if (nextDay != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onLogOutcome(nextDay, DayOutcome.WIN) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(52.dp)
                                    .testTag("log_next_win_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Win  +${CurrencyFormatter.formatCompact(summary.nextDailyTarget, sym)}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = NumericFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }

                            FilledTonalButton(
                                onClick = { onLogOutcome(nextDay, DayOutcome.BUSTED) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("log_next_busted_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Busted",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Active Cycle Visual Strip
        if (activeCycleRows.isNotEmpty()) {
            item(key = "active_cycle_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stringResource(R.string.label_current_cycle_strip)} (Cycle ${summary.currentCycleNumber})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${summary.cycleSessionsRemaining} left in cycle · Tap day",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ActiveCycleDayStrip(
                        cycleDays = activeCycleRows.take(10),
                        onDayClick = onDaySelected
                    )
                }
            }
        }

        // 4. 2x2 Spreadsheet KPI Grid (includes Sessions Remaining & Finish Date)
        item(key = "kpi_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricCard(
                        label = stringResource(R.string.label_sessions_remaining),
                        value = "${summary.sessionsRemaining}",
                        subtitle = "${summary.loggedDaysCount} done · ${summary.cycleSessionsRemaining} left in C${summary.currentCycleNumber}",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = stringResource(R.string.label_remaining_cycle),
                        value = CurrencyFormatter.format(summary.remainingToCycleTarget, sym),
                        subtitle = if (summary.cycleTargetAchieved) {
                            "Cycle ${summary.currentCycleNumber} Achieved"
                        } else {
                            "End of Cycle ${summary.currentCycleNumber}"
                        },
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricCard(
                        label = "Win Rate",
                        value = CurrencyFormatter.formatPercent(summary.winRatePct),
                        subtitle = "${summary.daysAchievedCount} day(s) achieved",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "Final Target",
                        value = CurrencyFormatter.formatCompact(summary.yearEndTarget, sym),
                        subtitle = "Ends ${DateFormatter.formatCompact(summary.challengeEndDateMillis)}",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. Growth Curve Chart
        item(key = "growth_chart") {
            CompoundingGrowthChart(result = result)
        }

        // 6. Offline Quick Export & Import Strip (CSV Import, CSV Export, PDF Export)
        item(key = "quick_export_strip") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.label_quick_export),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onQuickExport(ExportTarget.TRACKER_CSV) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overview_export_csv_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TableChart,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.label_export_csv))
                        }
                        FilledTonalButton(
                            onClick = { onQuickExport(ExportTarget.FULL_REPORT_PDF) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overview_export_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.label_export_pdf))
                        }
                    }
                    OutlinedButton(
                        onClick = onImportCsv,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("overview_import_csv_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.label_import_csv))
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleFieldEditDialog(
    field: HomeFieldDialog,
    config: PlanConfig,
    hasLoggedDays: Boolean,
    currentLiveBalance: Double,
    onDismiss: () -> Unit,
    onSaveBankroll: (amount: Double, applyToStarting: Boolean) -> Unit,
    onSavePlayPct: (Double) -> Unit,
    onSaveTargetPct: (Double) -> Unit
) {
    val sym = config.currencySymbol
    val initialText = when (field) {
        HomeFieldDialog.BANKROLL -> CurrencyFormatter.formatEditableNumber(
            if (hasLoggedDays) currentLiveBalance else config.startingBalance
        )
        HomeFieldDialog.PLAY_PCT -> CurrencyFormatter.formatEditableNumber(config.playBalancePct)
        HomeFieldDialog.TARGET_PCT -> CurrencyFormatter.formatEditableNumber(config.dailyTargetPct)
    }
    var inputText by remember(field) { mutableStateOf(initialText) }
    var applyToStarting by remember(field) { mutableStateOf(!hasLoggedDays) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val title = when (field) {
        HomeFieldDialog.BANKROLL -> "Edit Bankroll"
        HomeFieldDialog.PLAY_PCT -> "Edit Play Percentage"
        HomeFieldDialog.TARGET_PCT -> "Edit Target Percentage"
    }
    val subtitle = when (field) {
        HomeFieldDialog.BANKROLL -> "Update your bankroll balance — next play & daily targets adjust instantly"
        HomeFieldDialog.PLAY_PCT -> "Percentage of your live bankroll allocated per session (0.01%–100%)"
        HomeFieldDialog.TARGET_PCT -> "Daily compounding target percentage applied across every cycle"
    }
    val inputLabel = when (field) {
        HomeFieldDialog.BANKROLL -> if (applyToStarting) "Starting Bankroll ($sym)" else "Current Live Bankroll ($sym)"
        HomeFieldDialog.PLAY_PCT -> "Play Percentage (%)"
        HomeFieldDialog.TARGET_PCT -> "Daily Target Percentage (%)"
    }
    val confirmLabel = when (field) {
        HomeFieldDialog.BANKROLL -> "Save Balance"
        HomeFieldDialog.PLAY_PCT -> "Save Play %"
        HomeFieldDialog.TARGET_PCT -> "Save Target %"
    }
    val presets: List<Pair<String, Double>> = when (field) {
        HomeFieldDialog.BANKROLL -> listOf(
            "${sym}500" to 500.0,
            "${sym}1,000" to 1000.0,
            "${sym}2,500" to 2500.0,
            "${sym}5,000" to 5000.0
        )
        HomeFieldDialog.PLAY_PCT -> listOf(
            "3%" to 3.0,
            "5%" to 5.0,
            "6%" to 6.0,
            "10%" to 10.0
        )
        HomeFieldDialog.TARGET_PCT -> listOf(
            "2%" to 2.0,
            "3%" to 3.0,
            "5%" to 5.0,
            "10%" to 10.0
        )
    }

    val parsedInput = inputText.trim().toDoubleOrNull()
    val previewBalance = when {
        field == HomeFieldDialog.BANKROLL && parsedInput != null && parsedInput >= 0.0 -> parsedInput
        else -> currentLiveBalance
    }
    val previewPlayPct = when {
        field == HomeFieldDialog.PLAY_PCT && parsedInput != null && parsedInput in 0.01..100.0 -> parsedInput
        else -> config.playBalancePct
    }
    val previewTargetPct = when {
        field == HomeFieldDialog.TARGET_PCT && parsedInput != null && parsedInput in 0.01..500.0 -> parsedInput
        else -> config.dailyTargetPct
    }
    val previewPlayAmount = previewBalance * (previewPlayPct / 100.0)
    val previewTargetAmount = previewBalance * (previewTargetPct / 100.0)
    val previewCycleAchieve = remember(previewBalance, previewTargetPct, config.cycleDays) {
        if (previewBalance > 0.0) {
            CompoundingEngine.calculate(
                config.copy(
                    startingBalance = previewBalance,
                    dailyTargetPct = previewTargetPct,
                    playBalancePct = previewPlayPct
                ),
                emptyMap()
            ).cyclePlanRows.firstOrNull()?.cycleAchieveTarget ?: previewBalance
        } else 0.0
    }

    CycleDialogCard(
        title = title,
        subtitle = subtitle,
        confirmText = confirmLabel,
        confirmTestTag = "dialog_single_field_save",
        onDismiss = onDismiss,
        onConfirm = {
            val value = inputText.trim().toDoubleOrNull()
            when (field) {
                HomeFieldDialog.BANKROLL -> {
                    val minVal = if (applyToStarting) 0.01 else 0.0
                    if (value == null || value < minVal || value > 1_000_000_000_000.0) {
                        errorText = "Enter a valid bankroll amount."
                    } else {
                        onSaveBankroll(value, applyToStarting)
                    }
                }
                HomeFieldDialog.PLAY_PCT -> {
                    if (value == null || value !in 0.01..100.0) {
                        errorText = "Play % must be between 0.01 and 100."
                    } else {
                        onSavePlayPct(value)
                    }
                }
                HomeFieldDialog.TARGET_PCT -> {
                    if (value == null || value !in 0.01..500.0) {
                        errorText = "Target % must be between 0.01 and 500."
                    } else {
                        onSaveTargetPct(value)
                    }
                }
            }
        }
    ) {
        // Segmented selector for Live vs Starting Bankroll (when logs exist)
        if (field == HomeFieldDialog.BANKROLL && hasLoggedDays) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Balance Type",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                DialogSegmentedSelector(
                    options = listOf("Live Balance", "Start Balance"),
                    selectedIndex = if (applyToStarting) 1 else 0,
                    onSelect = { idx ->
                        applyToStarting = (idx == 1)
                        inputText = CurrencyFormatter.formatEditableNumber(
                            if (applyToStarting) config.startingBalance else currentLiveBalance
                        )
                        errorText = null
                    }
                )
            }
        }

        // Quick Preset Chips Row
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Quick Presets",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (chipLabel, presetVal) ->
                    val isSelected = parsedInput != null && kotlin.math.abs(parsedInput - presetVal) < 0.001
                    DialogPresetChip(
                        label = chipLabel,
                        selected = isSelected,
                        onClick = {
                            inputText = CurrencyFormatter.formatEditableNumber(presetVal)
                            errorText = null
                        }
                    )
                }
            }
        }

        // Main Outlined Input Field
        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it; errorText = null },
            label = { Text(inputLabel) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = dialogOutlinedTextFieldColors(),
            textStyle = MaterialTheme.typography.titleMedium.copy(
                fontFamily = NumericFontFamily,
                fontFeatureSettings = "tnum"
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dialog_single_field_input")
        )

        if (errorText != null) {
            Text(
                text = errorText!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        // Live Plan Impact Card (bordered dark card matching reference bottom preview card)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Percent,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Live Plan Impact",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "${config.cycleDays}-Day Cycle",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DialogImpactPill(
                        label = "Play (${CurrencyFormatter.formatPercent(previewPlayPct)})",
                        value = CurrencyFormatter.formatCompact(previewPlayAmount, sym),
                        modifier = Modifier.weight(1f)
                    )
                    DialogImpactPill(
                        label = "Target (${CurrencyFormatter.formatPercent(previewTargetPct)})",
                        value = CurrencyFormatter.formatCompact(previewTargetAmount, sym),
                        modifier = Modifier.weight(1f)
                    )
                    DialogImpactPill(
                        label = "Play + Target",
                        value = CurrencyFormatter.formatCompact(previewPlayAmount + previewTargetAmount, sym),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "Cycle Goal: ${CurrencyFormatter.format(previewCycleAchieve, sym)} · After Win: ${CurrencyFormatter.format(previewBalance + previewTargetAmount, sym)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = NumericFontFamily,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DialogImpactPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = NumericFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
