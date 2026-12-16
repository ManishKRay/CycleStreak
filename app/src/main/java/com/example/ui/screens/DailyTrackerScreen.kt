package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.CurrencyFormatter
import com.example.domain.DailyTrackerRow
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.TrackerCalculationResult
import com.example.ui.TrackerFilter
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NumericFontFamily
import kotlinx.coroutines.launch

@Composable
fun DailyTrackerScreen(
    result: TrackerCalculationResult,
    selectedFilter: TrackerFilter,
    selectedCycleFilter: Int?,
    onSelectFilter: (TrackerFilter) -> Unit,
    onSelectCycleFilter: (Int?) -> Unit,
    onLogOutcome: (dayNumber: Int, outcome: DayOutcome) -> Unit,
    onOpenDayDetail: (DailyTrackerRow) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = result.config
    val sym = cfg.currencySymbol
    val activeCycle = result.summary.currentCycleNumber
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val journalCount = remember(result.dailyRows) {
        result.dailyRows.count { it.mood != null || it.tags.isNotEmpty() || !it.note.isNullOrBlank() }
    }

    val filteredRows = remember(result.dailyRows, selectedFilter, selectedCycleFilter, activeCycle) {
        when {
            selectedCycleFilter != null -> result.dailyRows.filter { it.cycleNumber == selectedCycleFilter }
            selectedFilter == TrackerFilter.ACTIVE_CYCLE -> result.dailyRows.filter { it.cycleNumber == activeCycle }
            selectedFilter == TrackerFilter.LOGGED -> result.dailyRows.filter { it.outcome != null }
            selectedFilter == TrackerFilter.JOURNAL -> result.dailyRows.filter {
                it.mood != null || it.tags.isNotEmpty() || !it.note.isNullOrBlank()
            }
            selectedFilter == TrackerFilter.WINS -> result.dailyRows.filter { it.outcome == DayOutcome.WIN }
            selectedFilter == TrackerFilter.BUSTED -> result.dailyRows.filter { it.outcome == DayOutcome.BUSTED }
            selectedFilter == TrackerFilter.PENDING -> result.dailyRows.filter { it.outcome == null }
            else -> result.dailyRows
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Filter Chips Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedCycleFilter != null) {
                FilterChip(
                    selected = true,
                    onClick = { onSelectCycleFilter(null) },
                    label = { Text("Cycle $selectedCycleFilter ✕") },
                    modifier = Modifier.testTag("clear_cycle_filter_chip")
                )
            }

            val filterItems = listOf(
                TrackerFilter.ACTIVE_CYCLE to "Cycle $activeCycle",
                TrackerFilter.ALL to "All ${cfg.totalDays}",
                TrackerFilter.LOGGED to "Logged (${result.summary.loggedDaysCount})",
                TrackerFilter.JOURNAL to "Journal ($journalCount)",
                TrackerFilter.WINS to "Wins (${result.summary.winsCount})",
                TrackerFilter.BUSTED to "Busted (${result.summary.bustedCount})",
                TrackerFilter.PENDING to "Pending"
            )

            filterItems.forEach { (filter, label) ->
                FilterChip(
                    selected = selectedCycleFilter == null && selectedFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                )
            }

            val activeIndex = filteredRows.indexOfFirst { it.isNextActiveDay }
            if (activeIndex >= 0) {
                AssistChip(
                    onClick = { scope.launch { listState.animateScrollToItem(activeIndex) } },
                    label = { Text(stringResource(R.string.tracker_jump_active)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("jump_active_day_chip")
                )
            }
        }

        if (filteredRows.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No days match this filter yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Log Win or Busted outcomes to populate your streak ledger.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = filteredRows, key = { it.dayNumber }) { row ->
                    DayTrackerCard(
                        row = row,
                        currencySymbol = sym,
                        playPct = cfg.playBalancePct,
                        targetPct = cfg.dailyTargetPct,
                        cycleDays = cfg.cycleDays,
                        showCompletionDate = cfg.completionDateEnabled,
                        onLogOutcome = { outcome -> onLogOutcome(row.dayNumber, outcome) },
                        onOpenDetail = { onOpenDayDetail(row) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayTrackerCard(
    row: DailyTrackerRow,
    currencySymbol: String,
    playPct: Double,
    targetPct: Double,
    cycleDays: Int,
    showCompletionDate: Boolean,
    onLogOutcome: (DayOutcome) -> Unit,
    onOpenDetail: () -> Unit
) {
    val borderColor = when {
        row.isNextActiveDay -> MaterialTheme.colorScheme.secondary
        row.outcome == DayOutcome.WIN -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        row.outcome == DayOutcome.BUSTED -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail)
            .testTag("day_card_${row.dayNumber}"),
        shape = MaterialTheme.shapes.medium,
        color = if (row.isNextActiveDay) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(if (row.isNextActiveDay) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: Day #, Cycle Label, Badges, Note Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (row.isNextActiveDay) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        Text(
                            text = "D${row.dayNumber}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                            color = if (row.isNextActiveDay) {
                                MaterialTheme.colorScheme.onSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Column {
                        val displayDateMillis = if (showCompletionDate && row.completedDateMillis != null) {
                            row.completedDateMillis
                        } else {
                            row.scheduledDateMillis
                        }
                        Text(
                            text = "${row.cycleDayLabel} · ${DateFormatter.formatCompact(displayDateMillis)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val completedText = if (showCompletionDate && row.completedDateMillis != null) {
                            val sameDayTag = if (row.sameDaySessionCount > 1 && row.sameDaySessionIndex != null) {
                                " (#${row.sameDaySessionIndex}/${row.sameDaySessionCount})"
                            } else ""
                            "Done ${DateFormatter.formatCompact(row.completedDateMillis)}$sameDayTag · "
                        } else ""
                        Text(
                            text = "${completedText}Target: ${CurrencyFormatter.format(row.cycleAchieveTarget, currencySymbol)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showCompletionDate && row.completedDateMillis != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (row.winStreak != null && row.winStreak > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocalFireDepartment,
                                    contentDescription = stringResource(R.string.cd_streak_flame),
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${row.winStreak}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    if (row.dayCatchUpExtra > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "+${CurrencyFormatter.formatCompact(row.dayCatchUpExtra, currencySymbol)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenDetail,
                        modifier = Modifier.size(40.dp)
                    ) {
                        val hasJournal = row.note != null || row.mood != null || row.tags.isNotEmpty()
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = stringResource(R.string.cd_note_icon),
                            tint = if (hasJournal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Metrics Strip: Actual or Steady Play / Target / Balance / Gap
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val playLabel = if (row.actualPlay != null) "Actual Play" else "Steady Play"
                val playVal = row.actualPlay ?: row.steadyPlay
                val targetLabel = if (row.actualTarget != null) "Actual Target" else "Steady Target"
                val targetVal = row.actualTarget ?: row.steadyTarget

                val effectivePlayPct = if (row.outcome == DayOutcome.BUSTED && row.customPct != null) row.customPct else playPct
                val effectiveTargetPct = if (row.outcome == DayOutcome.WIN && row.customPct != null) row.customPct else targetPct

                MiniStatCol(
                    label = "$playLabel (${CurrencyFormatter.formatPercent(effectivePlayPct)})",
                    value = CurrencyFormatter.format(playVal, currencySymbol)
                )
                MiniStatCol(
                    label = "$targetLabel (${CurrencyFormatter.formatPercent(effectiveTargetPct)})",
                    value = CurrencyFormatter.format(targetVal, currencySymbol),
                    valueColor = MaterialTheme.colorScheme.primary
                )
                if (row.actualBalance != null) {
                    MiniStatCol(
                        label = "Balance",
                        value = CurrencyFormatter.format(row.actualBalance, currencySymbol),
                        valueColor = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    MiniStatCol(
                        label = "Cycle Base",
                        value = CurrencyFormatter.format(row.cycleBase, currencySymbol),
                        valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val cardPlay = row.actualPlay ?: row.steadyPlay
            val cardTarget = row.actualTarget ?: row.steadyTarget
            val cardPlayTargetTotal = cardPlay + cardTarget
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Play ${CurrencyFormatter.format(cardPlay, currencySymbol)} + Target ${CurrencyFormatter.format(cardTarget, currencySymbol)}",
                    style = MaterialTheme.typography.labelSmall.copy(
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
                    text = "Total ${CurrencyFormatter.format(cardPlayTargetTotal, currencySymbol)}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = NumericFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }

            // Gap & Achieved Status if logged
            if (row.actualBalance != null && row.gapToAchieveTarget != null) {
                val achieved = row.targetAchieved == true
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val overrideTag = buildList {
                        if (row.recoveryAdd > 0.004 && row.recoveryDayIndex != null && row.recoveryTotalDays != null) {
                            add("Rec +${CurrencyFormatter.format(row.recoveryAdd, currencySymbol)} (${row.recoveryDayIndex}/${row.recoveryTotalDays})")
                        }
                        if (row.customPct != null) add("Custom ${CurrencyFormatter.formatPercent(row.customPct)}")
                        if (row.customBalance != null) add("Edited Bal")
                    }.joinToString(" · ")
                    Text(
                        text = buildString {
                            append(
                                if (achieved) {
                                    "Cycle target achieved!"
                                } else {
                                    "Gap to C${row.cycleNumber} Target: ${CurrencyFormatter.format(row.gapToAchieveTarget, currencySymbol, signed = true)}"
                                }
                            )
                            if (overrideTag.isNotEmpty()) append(" · $overrideTag")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (achieved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (row.recoveryAdd > 0.004 && row.recoveryDayIndex != null && row.recoveryTotalDays != null) {
                Text(
                    text = "Split Recovery (${row.recoveryDayIndex}/${row.recoveryTotalDays}): +${CurrencyFormatter.format(row.recoveryAdd, currencySymbol)} added to daily target",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            } else if (row.dayCatchUpExtra > 0.0) {
                Text(
                    text = "Day $cycleDays Catch-Up Extra: +${CurrencyFormatter.format(row.dayCatchUpExtra, currencySymbol)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            // Mood, Strategy Tags & Session Note Preview
            if (row.mood != null || row.tags.isNotEmpty() || !row.note.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (row.mood != null || row.tags.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (row.mood != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = "Mood: ${row.mood.label}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            row.tags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (!row.note.isNullOrBlank()) {
                        Text(
                            text = row.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Win / Busted Quick Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isWin = row.outcome == DayOutcome.WIN
                val isBusted = row.outcome == DayOutcome.BUSTED

                if (isWin) {
                    FilledTonalButton(
                        onClick = onOpenDetail,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("day_${row.dayNumber}_win_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Win", fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onLogOutcome(DayOutcome.WIN) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("day_${row.dayNumber}_win_button")
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Win", color = MaterialTheme.colorScheme.primary)
                    }
                }

                if (isBusted) {
                    FilledTonalButton(
                        onClick = onOpenDetail,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("day_${row.dayNumber}_busted_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Busted", fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onLogOutcome(DayOutcome.BUSTED) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("day_${row.dayNumber}_busted_button")
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Busted", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStatCol(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = NumericFontFamily,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor,
            maxLines = 1
        )
    }
}
