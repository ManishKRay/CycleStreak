package com.example.domain

enum class DayOutcome(val wireValue: String) {
    WIN("WIN"),
    BUSTED("BUSTED");

    companion object {
        fun fromRaw(raw: String?): DayOutcome? =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) }
    }
}

enum class SessionMood(val wireValue: String, val label: String) {
    CALM("CALM", "Calm"),
    FOCUSED("FOCUSED", "Focused"),
    CONFIDENT("CONFIDENT", "Confident"),
    TIRED("TIRED", "Tired"),
    RUSHED("RUSHED", "Rushed"),
    TILTED("TILTED", "Tilted");

    companion object {
        fun fromRaw(raw: String?): SessionMood? =
            entries.firstOrNull {
                it.wireValue.equals(raw?.trim(), ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            }
    }
}

object SessionTagPresets {
    val all: List<String> = listOf(
        "Disciplined",
        "A+ Setup",
        "Steady Plan",
        "Recovery",
        "Overplayed",
        "Chased Loss",
        "FOMO",
        "High Volatility"
    )

    fun parseCsvTags(raw: String?): List<String> =
        raw?.split("|", ",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(6)
            ?: emptyList()

    fun encodeTags(tags: List<String>): String? =
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(6)
            .takeIf { it.isNotEmpty() }
            ?.joinToString("|")
}

data class PlanConfig(
    val name: String = "500 INR Bankroll",
    val currencySymbol: String = "₹",
    val startingBalance: Double = 500.0,
    val dailyTargetPct: Double = 3.0,
    val playBalancePct: Double = 6.0,
    val cycleDays: Int = 7,
    val totalDays: Int = 365,
    val bustRecoveryEnabled: Boolean = true,
    val bustRecoveryDays: Int = 7,
    val startDateMillis: Long = DateFormatter.todayUtcMidnightMillis(),
    val completionDateEnabled: Boolean = true,
    val tiltGuardrailEnabled: Boolean = true,
    val maxDailyBusts: Int = 2,
    val dailyReminderEnabled: Boolean = false,
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0,
    val streakSaverEnabled: Boolean = true
)

data class CyclePlanRow(
    val cycleNumber: Int,
    val startDay: Int,
    val endDay: Int,
    val startDateMillis: Long,
    val endDateMillis: Long,
    val cycleBaseBalance: Double,
    val steadyPlay: Double,
    val steadyDailyTarget: Double,
    val catchUpExtra: Double,
    val finalDayTotalTarget: Double,
    val cycleAchieveTarget: Double,
    val loggedDaysInCycle: Int,
    val winsInCycle: Int,
    val bustedInCycle: Int,
    val cycleEndBalance: Double?,
    val isCycleAchieved: Boolean
)

data class DailyTrackerRow(
    val dayNumber: Int,
    val cycleNumber: Int,
    val dayInCycle: Int,
    val cycleDayLabel: String,
    val scheduledDateMillis: Long,
    val completedDateMillis: Long? = null,
    val sameDaySessionIndex: Int? = null,
    val sameDaySessionCount: Int = 0,
    val cycleBase: Double,
    val steadyPlay: Double,
    val steadyTarget: Double,
    val dayCatchUpExtra: Double,
    val cycleAchieveTarget: Double,
    val outcome: DayOutcome?,
    val note: String?,
    val mood: SessionMood? = null,
    val tags: List<String> = emptyList(),
    val customPct: Double? = null,
    val customBalance: Double? = null,
    val recoveryAdd: Double = 0.0,
    val recoveryDayIndex: Int? = null,
    val recoveryTotalDays: Int? = null,
    val actualPlay: Double?,
    val actualTarget: Double?,
    val actualBalance: Double?,
    val gapToAchieveTarget: Double?,
    val targetAchieved: Boolean?,
    val winStreak: Int?,
    val isNextActiveDay: Boolean
)

data class TrackerSummary(
    val currentActualBalance: Double,
    val currentCycleNumber: Int,
    val currentCycleBase: Double,
    val currentCycleAchieveTarget: Double,
    val nextDayNumber: Int?,
    val nextCycleDayLabel: String,
    val nextScheduledDateMillis: Long,
    val challengeEndDateMillis: Long,
    val nextDayInCycle: Int,
    val nextDayCatchUpExtra: Double,
    val nextPlayBalance: Double,
    val nextBaseDailyTarget: Double,
    val nextRecoveryAdd: Double,
    val nextDailyTarget: Double,
    val activeRecoveryPool: Double,
    val recoveryDaysRemaining: Int,
    val recoveryDaysTotal: Int,
    val remainingToCycleTarget: Double,
    val cycleTargetAchieved: Boolean,
    val daysAchievedCount: Int,
    val winsCount: Int,
    val bustedCount: Int,
    val loggedDaysCount: Int,
    val sessionsCompletedToday: Int = 0,
    val bustedTodayCount: Int = 0,
    val isTiltGuardrailTriggered: Boolean = false,
    val sessionsRemaining: Int,
    val cycleSessionsRemaining: Int,
    val lastLoggedDayNumber: Int?,
    val currentWinStreak: Int,
    val bestWinStreak: Int,
    val winRatePct: Double,
    val netProfit: Double,
    val netProfitPct: Double,
    val cycleProgressFraction: Float,
    val yearEndTarget: Double
)

data class TrackerCalculationResult(
    val config: PlanConfig,
    val summary: TrackerSummary,
    val dailyRows: List<DailyTrackerRow>,
    val cyclePlanRows: List<CyclePlanRow>
)
