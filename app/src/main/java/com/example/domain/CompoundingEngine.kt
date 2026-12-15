package com.example.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round

data class LoggedDayInput(
    val dayNumber: Int,
    val outcome: DayOutcome,
    val note: String? = null,
    val mood: SessionMood? = null,
    val tags: List<String> = emptyList(),
    val customPct: Double? = null,
    val customBalance: Double? = null,
    val completedDateMillis: Long? = null
)

object DateFormatter {
    private const val ONE_DAY_MILLIS = 86_400_000L
    private val utcZone: TimeZone = TimeZone.getTimeZone("UTC")

    fun todayUtcMidnightMillis(): Long {
        val local = Calendar.getInstance()
        val year = local.get(Calendar.YEAR)
        val month = local.get(Calendar.MONTH)
        val day = local.get(Calendar.DAY_OF_MONTH)
        return utcMidnightMillis(year, month, day)
    }

    fun utcMidnightMillis(year: Int, monthZeroBased: Int, dayOfMonth: Int): Long {
        val utc = Calendar.getInstance(utcZone)
        utc.clear()
        utc.set(year, monthZeroBased, dayOfMonth, 0, 0, 0)
        return utc.timeInMillis
    }

    fun normalizeToUtcMidnight(millis: Long): Long {
        val utc = Calendar.getInstance(utcZone)
        utc.timeInMillis = millis
        return utcMidnightMillis(
            utc.get(Calendar.YEAR),
            utc.get(Calendar.MONTH),
            utc.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun addDays(baseUtcMidnightMillis: Long, daysOffset: Int): Long =
        baseUtcMidnightMillis + (daysOffset.toLong() * ONE_DAY_MILLIS)

    fun formatShort(utcMillis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", Locale.US).apply { timeZone = utcZone }
        return sdf.format(Date(utcMillis))
    }

    fun formatCompact(utcMillis: Long): String {
        val sdf = SimpleDateFormat("dd MMM", Locale.US).apply { timeZone = utcZone }
        return sdf.format(Date(utcMillis))
    }

    fun formatIso(utcMillis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utcZone }
        return sdf.format(Date(utcMillis))
    }

    fun parseDateMillis(raw: String?): Long? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd", "dd MMM yyyy", "dd/MM/yyyy", "MM/dd/yyyy")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = utcZone
                    isLenient = false
                }
                val parsed = sdf.parse(trimmed)
                if (parsed != null) return normalizeToUtcMidnight(parsed.time)
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }
}

object CompoundingEngine {

    private const val MAX_DISPLAYABLE_VALUE = 1e15

    private fun safeCompound(start: Double, dailyRate: Double, exponentDays: Int): Double {
        val raw = start * (1.0 + dailyRate).pow(exponentDays.toDouble())
        return if (raw.isFinite()) raw.coerceAtMost(MAX_DISPLAYABLE_VALUE) else MAX_DISPLAYABLE_VALUE
    }

    fun calculate(
        config: PlanConfig,
        loggedByDay: Map<Int, LoggedDayInput>
    ): TrackerCalculationResult {
        val safeCycleDays = config.cycleDays.coerceIn(1, 365)
        val safeTotalDays = config.totalDays.coerceIn(1, 1000)
        val safeStart = config.startingBalance.coerceIn(0.01, 1_000_000_000_000.0)
        val safeDailyPct = config.dailyTargetPct.coerceIn(0.01, 500.0)
        val safePlayPct = config.playBalancePct.coerceIn(0.01, 100.0)
        val safeRecoveryDays = config.bustRecoveryDays.coerceIn(2, 30)
        val recoveryEnabled = config.bustRecoveryEnabled
        val safeStartDateMillis = if (config.startDateMillis > 0L) {
            DateFormatter.normalizeToUtcMidnight(config.startDateMillis)
        } else {
            DateFormatter.todayUtcMidnightMillis()
        }
        val dailyRate = safeDailyPct / 100.0
        val playRate = safePlayPct / 100.0
        val totalCycles = ceil(safeTotalDays.toDouble() / safeCycleDays.toDouble()).toInt()

        // 1. Precompute every cycle's compounded base, steady targets, and Day-N catch-up extra
        val cycleBaseByIndex = DoubleArray(totalCycles + 1)
        val cycleAchieveByIndex = DoubleArray(totalCycles + 1)
        val cycleSteadyPlay = DoubleArray(totalCycles + 1)
        val cycleSteadyTarget = DoubleArray(totalCycles + 1)
        val cycleCatchUpExtra = DoubleArray(totalCycles + 1)

        for (c in 1..totalCycles) {
            val base = safeCompound(safeStart, dailyRate, (c - 1) * safeCycleDays)
            val achieve = safeCompound(safeStart, dailyRate, c * safeCycleDays)
            val steadyPlay = (base * playRate).coerceAtMost(MAX_DISPLAYABLE_VALUE)
            val steadyTarget = (base * dailyRate).coerceAtMost(MAX_DISPLAYABLE_VALUE)
            val extra = max(0.0, (achieve - base) - (safeCycleDays * steadyTarget))

            cycleBaseByIndex[c] = base
            cycleAchieveByIndex[c] = achieve
            cycleSteadyPlay[c] = steadyPlay
            cycleSteadyTarget[c] = steadyTarget
            cycleCatchUpExtra[c] = extra
        }

        val highestLoggedDay = loggedByDay.keys.filter { it in 1..safeTotalDays }.maxOrNull() ?: 0
        val nextActiveDay = (1..safeTotalDays).firstOrNull { !loggedByDay.containsKey(it) }
        val completionDateEnabled = config.completionDateEnabled

        // Pre-count sessions & busts per completion date (for same-day counters & Tilt Guardrail)
        val completedCountsByDate = mutableMapOf<Long, Int>()
        val bustedCountsByDate = mutableMapOf<Long, Int>()
        for (day in 1..safeTotalDays) {
            val entry = loggedByDay[day] ?: continue
            val rawDate = entry.completedDateMillis ?: continue
            val norm = DateFormatter.normalizeToUtcMidnight(rawDate)
            completedCountsByDate[norm] = (completedCountsByDate[norm] ?: 0) + 1
            if (entry.outcome == DayOutcome.BUSTED) {
                bustedCountsByDate[norm] = (bustedCountsByDate[norm] ?: 0) + 1
            }
        }
        val seenCountByDate = mutableMapOf<Long, Int>()

        // 2. Walk Day 1..totalDays tracking live balance, split bust recovery, dates, gaps, and win streak
        var runningBalance = safeStart
        var runningStreak = 0
        var bestStreak = 0
        var winsCount = 0
        var bustedCount = 0
        var daysAchievedCount = 0
        var lastCompletedAnchorMillis: Long? = null
        var unloggedDaysAfterAnchor = 0

        // Split bust recovery state (spreads busted loss evenly across next N days)
        var recoveryPoolRemaining = 0.0
        var recoveryDaysLeft = 0
        var recoveryDailySlice = 0.0

        var previewRecoveryRemaining = 0.0
        var previewRecoveryDaysLeft = 0
        var previewRecoverySlice = 0.0
        var previewCaptured = false

        val dailyRows = ArrayList<DailyTrackerRow>(safeTotalDays)

        for (day in 1..safeTotalDays) {
            val cycleNum = ((day - 1) / safeCycleDays) + 1
            val dayInCycle = ((day - 1) % safeCycleDays) + 1
            val base = cycleBaseByIndex[cycleNum]
            val steadyPlay = cycleSteadyPlay[cycleNum]
            val steadyTarget = cycleSteadyTarget[cycleNum]
            val extra = if (dayInCycle == safeCycleDays) cycleCatchUpExtra[cycleNum] else 0.0
            val achieveTarget = cycleAchieveByIndex[cycleNum]
            val label = "C$cycleNum - D$dayInCycle"

            val logged = loggedByDay[day]
            val isNextDay = (day == nextActiveDay)

            val normalizedCompletedDate = if (logged?.completedDateMillis != null) {
                DateFormatter.normalizeToUtcMidnight(logged.completedDateMillis)
            } else {
                null
            }

            val scheduledDate = when {
                completionDateEnabled && logged != null && normalizedCompletedDate != null -> {
                    lastCompletedAnchorMillis = maxOf(
                        lastCompletedAnchorMillis ?: normalizedCompletedDate,
                        normalizedCompletedDate
                    )
                    unloggedDaysAfterAnchor = 0
                    normalizedCompletedDate
                }
                completionDateEnabled && logged == null && lastCompletedAnchorMillis != null -> {
                    unloggedDaysAfterAnchor++
                    DateFormatter.addDays(lastCompletedAnchorMillis, unloggedDaysAfterAnchor)
                }
                else -> DateFormatter.addDays(safeStartDateMillis, day - 1)
            }

            val sameDayIndex: Int?
            val sameDayTotal: Int
            if (completionDateEnabled && normalizedCompletedDate != null) {
                val nextIdx = (seenCountByDate[normalizedCompletedDate] ?: 0) + 1
                seenCountByDate[normalizedCompletedDate] = nextIdx
                sameDayIndex = nextIdx
                sameDayTotal = completedCountsByDate[normalizedCompletedDate] ?: 1
            } else {
                sameDayIndex = null
                sameDayTotal = 0
            }

            if (logged != null) {
                val effectivePlayRate = if (logged.outcome == DayOutcome.BUSTED && logged.customPct != null) {
                    logged.customPct.coerceIn(0.0, 100.0) / 100.0
                } else {
                    playRate
                }
                val effectiveTargetRate = if (logged.outcome == DayOutcome.WIN && logged.customPct != null) {
                    logged.customPct.coerceIn(0.0, 500.0) / 100.0
                } else {
                    dailyRate
                }

                val balanceBefore = runningBalance
                val actualPlay = balanceBefore * effectivePlayRate
                val baseTarget = balanceBefore * effectiveTargetRate

                val appliedRecovery: Double
                val recoveryIdx: Int?
                val recoveryTot: Int?
                if (recoveryEnabled && logged.outcome == DayOutcome.WIN && recoveryDaysLeft > 0 && recoveryPoolRemaining > 0.001) {
                    appliedRecovery = minOf(recoveryDailySlice, recoveryPoolRemaining)
                    recoveryIdx = (safeRecoveryDays - recoveryDaysLeft) + 1
                    recoveryTot = safeRecoveryDays
                } else {
                    appliedRecovery = 0.0
                    recoveryIdx = null
                    recoveryTot = null
                }

                val actualTarget = baseTarget + appliedRecovery

                val computedBalance = when (logged.outcome) {
                    DayOutcome.WIN -> {
                        winsCount++
                        runningStreak++
                        if (runningStreak > bestStreak) bestStreak = runningStreak
                        balanceBefore + actualTarget
                    }
                    DayOutcome.BUSTED -> {
                        bustedCount++
                        runningStreak = 0
                        max(0.0, balanceBefore - actualPlay)
                    }
                }

                runningBalance = logged.customBalance?.coerceAtLeast(0.0) ?: computedBalance
                if (!runningBalance.isFinite()) runningBalance = MAX_DISPLAYABLE_VALUE

                if (recoveryEnabled) {
                    when (logged.outcome) {
                        DayOutcome.WIN -> {
                            if (appliedRecovery > 0.0) {
                                recoveryPoolRemaining = max(0.0, recoveryPoolRemaining - appliedRecovery)
                                recoveryDaysLeft = max(0, recoveryDaysLeft - 1)
                                if (recoveryDaysLeft == 0 || recoveryPoolRemaining < 0.005) {
                                    recoveryPoolRemaining = 0.0
                                    recoveryDaysLeft = 0
                                    recoveryDailySlice = 0.0
                                }
                            }
                        }
                        DayOutcome.BUSTED -> {
                            val actualLoss = max(0.0, balanceBefore - runningBalance)
                            if (actualLoss > 0.001) {
                                recoveryPoolRemaining += actualLoss
                                recoveryDaysLeft = safeRecoveryDays
                                recoveryDailySlice = recoveryPoolRemaining / safeRecoveryDays.toDouble()
                            }
                        }
                    }
                }

                val gap = achieveTarget - runningBalance
                val achieved = runningBalance >= achieveTarget - 0.005
                if (achieved) daysAchievedCount++

                dailyRows.add(
                    DailyTrackerRow(
                        dayNumber = day,
                        cycleNumber = cycleNum,
                        dayInCycle = dayInCycle,
                        cycleDayLabel = label,
                        scheduledDateMillis = scheduledDate,
                        completedDateMillis = normalizedCompletedDate,
                        sameDaySessionIndex = sameDayIndex,
                        sameDaySessionCount = sameDayTotal,
                        cycleBase = base,
                        steadyPlay = steadyPlay,
                        steadyTarget = steadyTarget,
                        dayCatchUpExtra = extra,
                        cycleAchieveTarget = achieveTarget,
                        outcome = logged.outcome,
                        note = logged.note,
                        mood = logged.mood,
                        tags = logged.tags,
                        customPct = logged.customPct,
                        customBalance = logged.customBalance,
                        recoveryAdd = appliedRecovery,
                        recoveryDayIndex = recoveryIdx,
                        recoveryTotalDays = recoveryTot,
                        actualPlay = actualPlay,
                        actualTarget = actualTarget,
                        actualBalance = runningBalance,
                        gapToAchieveTarget = gap,
                        targetAchieved = achieved,
                        winStreak = runningStreak,
                        isNextActiveDay = false
                    )
                )
            } else {
                if (!previewCaptured && day >= (nextActiveDay ?: 1)) {
                    previewCaptured = true
                    previewRecoveryRemaining = if (recoveryEnabled) recoveryPoolRemaining else 0.0
                    previewRecoveryDaysLeft = if (recoveryEnabled) recoveryDaysLeft else 0
                    previewRecoverySlice = if (recoveryEnabled) recoveryDailySlice else 0.0
                }

                val scheduledRecovery: Double
                val scheduledIdx: Int?
                val scheduledTot: Int?
                if (recoveryEnabled && previewRecoveryDaysLeft > 0 && previewRecoveryRemaining > 0.001) {
                    scheduledRecovery = minOf(previewRecoverySlice, previewRecoveryRemaining)
                    scheduledIdx = (safeRecoveryDays - previewRecoveryDaysLeft) + 1
                    scheduledTot = safeRecoveryDays
                    previewRecoveryRemaining = max(0.0, previewRecoveryRemaining - scheduledRecovery)
                    previewRecoveryDaysLeft = max(0, previewRecoveryDaysLeft - 1)
                } else {
                    scheduledRecovery = 0.0
                    scheduledIdx = null
                    scheduledTot = null
                }

                if (isNextDay) {
                    val previewPlay = runningBalance * playRate
                    val previewTarget = (runningBalance * dailyRate) + scheduledRecovery
                    dailyRows.add(
                        DailyTrackerRow(
                            dayNumber = day,
                            cycleNumber = cycleNum,
                            dayInCycle = dayInCycle,
                            cycleDayLabel = label,
                            scheduledDateMillis = scheduledDate,
                            completedDateMillis = null,
                            cycleBase = base,
                            steadyPlay = steadyPlay,
                            steadyTarget = steadyTarget,
                            dayCatchUpExtra = extra,
                            cycleAchieveTarget = achieveTarget,
                            outcome = null,
                            note = null,
                            customPct = null,
                            customBalance = null,
                            recoveryAdd = scheduledRecovery,
                            recoveryDayIndex = scheduledIdx,
                            recoveryTotalDays = scheduledTot,
                            actualPlay = previewPlay,
                            actualTarget = previewTarget,
                            actualBalance = null,
                            gapToAchieveTarget = null,
                            targetAchieved = null,
                            winStreak = null,
                            isNextActiveDay = true
                        )
                    )
                } else {
                    dailyRows.add(
                        DailyTrackerRow(
                            dayNumber = day,
                            cycleNumber = cycleNum,
                            dayInCycle = dayInCycle,
                            cycleDayLabel = label,
                            scheduledDateMillis = scheduledDate,
                            completedDateMillis = null,
                            cycleBase = base,
                            steadyPlay = steadyPlay,
                            steadyTarget = steadyTarget,
                            dayCatchUpExtra = extra,
                            cycleAchieveTarget = achieveTarget,
                            outcome = null,
                            note = null,
                            customPct = null,
                            customBalance = null,
                            recoveryAdd = scheduledRecovery,
                            recoveryDayIndex = scheduledIdx,
                            recoveryTotalDays = scheduledTot,
                            actualPlay = null,
                            actualTarget = null,
                            actualBalance = null,
                            gapToAchieveTarget = null,
                            targetAchieved = null,
                            winStreak = null,
                            isNextActiveDay = false
                        )
                    )
                }
            }
        }

        // 3. Build Cycle Plan summary rows (Cycles 1..totalCycles)
        val cyclePlanRows = ArrayList<CyclePlanRow>(totalCycles)
        for (c in 1..totalCycles) {
            val startDay = (c - 1) * safeCycleDays + 1
            val endDay = minOf(c * safeCycleDays, safeTotalDays)
            val rowsInCycle = dailyRows.subList(startDay - 1, endDay)
            val loggedInCycle = rowsInCycle.count { it.outcome != null }
            val cycleWins = rowsInCycle.count { it.outcome == DayOutcome.WIN }
            val cycleBusted = rowsInCycle.count { it.outcome == DayOutcome.BUSTED }
            val lastLoggedBalance = rowsInCycle.lastOrNull { it.actualBalance != null }?.actualBalance
            val achieve = cycleAchieveByIndex[c]
            val achieved = lastLoggedBalance != null && lastLoggedBalance >= achieve - 0.005

            cyclePlanRows.add(
                CyclePlanRow(
                    cycleNumber = c,
                    startDay = startDay,
                    endDay = endDay,
                    startDateMillis = rowsInCycle.first().scheduledDateMillis,
                    endDateMillis = rowsInCycle.last().scheduledDateMillis,
                    cycleBaseBalance = cycleBaseByIndex[c],
                    steadyPlay = cycleSteadyPlay[c],
                    steadyDailyTarget = cycleSteadyTarget[c],
                    catchUpExtra = cycleCatchUpExtra[c],
                    finalDayTotalTarget = cycleSteadyTarget[c] + cycleCatchUpExtra[c],
                    cycleAchieveTarget = achieve,
                    loggedDaysInCycle = loggedInCycle,
                    winsInCycle = cycleWins,
                    bustedInCycle = cycleBusted,
                    cycleEndBalance = lastLoggedBalance,
                    isCycleAchieved = achieved
                )
            )
        }

        // 4. Compute top-level KPI summary
        val activeDayRef = nextActiveDay ?: safeTotalDays
        val activeCycleNum = ((activeDayRef - 1) / safeCycleDays) + 1
        val activeDayInCycle = ((activeDayRef - 1) % safeCycleDays) + 1
        val currentCycleBase = cycleBaseByIndex[activeCycleNum]
        val currentCycleTarget = cycleAchieveByIndex[activeCycleNum]
        val remaining = max(0.0, currentCycleTarget - runningBalance)
        val cycleAchieved = runningBalance >= currentCycleTarget - 0.005
        val loggedCount = winsCount + bustedCount
        val winRate = if (loggedCount > 0) (winsCount.toDouble() / loggedCount.toDouble()) * 100.0 else 0.0
        val netProfit = runningBalance - safeStart
        val netProfitPct = if (safeStart > 0.0) (netProfit / safeStart) * 100.0 else 0.0
        val cycleSpan = currentCycleTarget - currentCycleBase
        val progress = if (cycleSpan > 0.0) {
            ((runningBalance - currentCycleBase) / cycleSpan).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        val nextBaseTarget = runningBalance * dailyRate
        val nextRecAdd = if (recoveryEnabled && recoveryDaysLeft > 0 && recoveryPoolRemaining > 0.001) {
            minOf(recoveryDailySlice, recoveryPoolRemaining)
        } else {
            0.0
        }

        val activeCycleRow = cyclePlanRows.getOrNull(activeCycleNum - 1)
        val activeCycleTotalDays = activeCycleRow?.let { (it.endDay - it.startDay) + 1 } ?: safeCycleDays
        val activeCycleLogged = activeCycleRow?.loggedDaysInCycle ?: 0
        val cycleRemainingSessions = max(0, activeCycleTotalDays - activeCycleLogged)
        val totalSessionsRemaining = max(0, safeTotalDays - loggedCount)
        val todayMillis = DateFormatter.todayUtcMidnightMillis()
        val sessionsCompletedToday = completedCountsByDate[todayMillis] ?: 0
        val bustedTodayCount = bustedCountsByDate[todayMillis] ?: 0
        val safeMaxDailyBusts = config.maxDailyBusts.coerceIn(1, 5)
        val tiltTriggered = config.tiltGuardrailEnabled && bustedTodayCount >= safeMaxDailyBusts
        val nextScheduledMillis = dailyRows.getOrNull(activeDayRef - 1)?.scheduledDateMillis
            ?: DateFormatter.addDays(safeStartDateMillis, activeDayRef - 1)
        val challengeEndMillis = dailyRows.lastOrNull()?.scheduledDateMillis
            ?: DateFormatter.addDays(safeStartDateMillis, safeTotalDays - 1)

        val summary = TrackerSummary(
            currentActualBalance = runningBalance,
            currentCycleNumber = activeCycleNum,
            currentCycleBase = currentCycleBase,
            currentCycleAchieveTarget = currentCycleTarget,
            nextDayNumber = nextActiveDay,
            nextCycleDayLabel = "C$activeCycleNum - D$activeDayInCycle",
            nextScheduledDateMillis = nextScheduledMillis,
            challengeEndDateMillis = challengeEndMillis,
            nextDayInCycle = activeDayInCycle,
            nextDayCatchUpExtra = if (activeDayInCycle == safeCycleDays) cycleCatchUpExtra[activeCycleNum] else 0.0,
            nextPlayBalance = runningBalance * playRate,
            nextBaseDailyTarget = nextBaseTarget,
            nextRecoveryAdd = nextRecAdd,
            nextDailyTarget = nextBaseTarget + nextRecAdd,
            activeRecoveryPool = if (recoveryEnabled) recoveryPoolRemaining else 0.0,
            recoveryDaysRemaining = if (recoveryEnabled) recoveryDaysLeft else 0,
            recoveryDaysTotal = safeRecoveryDays,
            remainingToCycleTarget = remaining,
            cycleTargetAchieved = cycleAchieved,
            daysAchievedCount = daysAchievedCount,
            winsCount = winsCount,
            bustedCount = bustedCount,
            loggedDaysCount = loggedCount,
            sessionsCompletedToday = sessionsCompletedToday,
            bustedTodayCount = bustedTodayCount,
            isTiltGuardrailTriggered = tiltTriggered,
            sessionsRemaining = totalSessionsRemaining,
            cycleSessionsRemaining = cycleRemainingSessions,
            lastLoggedDayNumber = if (highestLoggedDay > 0) highestLoggedDay else null,
            currentWinStreak = runningStreak,
            bestWinStreak = bestStreak,
            winRatePct = winRate,
            netProfit = netProfit,
            netProfitPct = netProfitPct,
            cycleProgressFraction = progress,
            yearEndTarget = cycleAchieveByIndex[totalCycles]
        )

        return TrackerCalculationResult(
            config = config.copy(
                startingBalance = safeStart,
                dailyTargetPct = safeDailyPct,
                playBalancePct = safePlayPct,
                cycleDays = safeCycleDays,
                totalDays = safeTotalDays,
                bustRecoveryEnabled = recoveryEnabled,
                bustRecoveryDays = safeRecoveryDays,
                startDateMillis = safeStartDateMillis,
                maxDailyBusts = safeMaxDailyBusts,
                reminderHour = config.reminderHour.coerceIn(0, 23),
                reminderMinute = config.reminderMinute.coerceIn(0, 59)
            ),
            summary = summary,
            dailyRows = dailyRows,
            cyclePlanRows = cyclePlanRows
        )
    }
}

object CurrencyFormatter {
    private val standardSymbols = DecimalFormatSymbols(Locale.US)

    fun format(amount: Double, symbol: String = "₹", signed: Boolean = false): String {
        if (!amount.isFinite()) return "${symbol}Max"
        val formatter = DecimalFormat("#,##0.00", standardSymbols)
        val absFormatted = formatter.format(abs(amount))
        return when {
            amount < -0.004 -> "-$symbol$absFormatted"
            signed && amount > 0.004 -> "+$symbol$absFormatted"
            else -> "$symbol$absFormatted"
        }
    }

    fun formatCompact(amount: Double, symbol: String = "₹"): String {
        if (!amount.isFinite()) return "${symbol}Max"
        val absVal = abs(amount)
        val prefix = if (amount < -0.004) "-$symbol" else symbol
        return when {
            absVal >= 1_000_000_000_000.0 -> String.format(Locale.US, "%s%.2fT", prefix, absVal / 1_000_000_000_000.0)
            absVal >= 1_000_000_000.0 -> String.format(Locale.US, "%s%.2fB", prefix, absVal / 1_000_000_000.0)
            absVal >= 10_000_000.0 -> String.format(Locale.US, "%s%.2fCr", prefix, absVal / 10_000_000.0)
            absVal >= 100_000.0 -> String.format(Locale.US, "%s%.2fL", prefix, absVal / 100_000.0)
            absVal >= 10_000.0 -> String.format(Locale.US, "%s%.1fK", prefix, absVal / 1_000.0)
            else -> format(amount, symbol)
        }
    }

    fun formatPercent(pct: Double, signed: Boolean = false): String {
        if (!pct.isFinite()) return "0.0%"
        val needsTwoDecimals = abs(abs(pct * 10.0) - round(abs(pct * 10.0))) >= 0.005
        val pattern = if (needsTwoDecimals) "%.2f%%" else "%.1f%%"
        return if (signed && pct > 0.0) {
            String.format(Locale.US, "+$pattern", pct)
        } else {
            String.format(Locale.US, pattern, pct)
        }
    }

    fun formatEditableNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        val isWhole = abs(value - round(value)) < 0.0001
        return if (isWhole) {
            round(value).toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }
}
