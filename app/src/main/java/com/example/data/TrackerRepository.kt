package com.example.data

import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.LoggedDayInput
import com.example.domain.PlanConfig
import com.example.domain.SessionMood
import com.example.domain.SessionTagPresets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TrackerRepository(
    private val dao: TrackerDao
) {
    fun observePlan(): Flow<PlanConfig> =
        dao.observePlan().map { entity -> entity?.toPlanConfig() ?: PlanConfig() }

    fun observeDayEntries(): Flow<List<LoggedDayInput>> =
        dao.observeDayEntries().map { list -> list.mapNotNull { it.toLoggedDayInput() } }

    suspend fun savePlan(config: PlanConfig): Result<Unit> = try {
        val trimmedName = config.name.trim()
        val trimmedSymbol = config.currencySymbol.trim()
        require(trimmedName.length in 1..60) { "Plan name must be 1–60 characters." }
        require(trimmedSymbol.length in 1..5) { "Currency symbol must be 1–5 characters." }
        require(config.startingBalance >= 0.01 && config.startingBalance <= 1_000_000_000_000.0) {
            "Starting balance must be greater than 0."
        }
        require(config.dailyTargetPct in 0.01..500.0) { "Daily target % must be 0.01–500." }
        require(config.playBalancePct in 0.01..100.0) { "Play balance % must be 0.01–100." }
        require(config.cycleDays in 1..365) { "Cycle days must be between 1 and 365." }
        require(config.totalDays in 1..1000) { "Total days must be between 1 and 1000." }
        require(config.bustRecoveryDays in 2..30) { "Bust recovery split days must be between 2 and 30." }
        require(config.maxDailyBusts in 1..5) { "Tilt guardrail daily bust limit must be 1–5." }
        require(config.reminderHour in 0..23 && config.reminderMinute in 0..59) {
            "Reminder time is invalid."
        }

        dao.upsertPlan(PlanEntity.fromConfig(config))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun setDayOutcome(
        dayNumber: Int,
        outcome: DayOutcome,
        note: String?,
        mood: SessionMood? = null,
        tags: List<String> = emptyList(),
        customPct: Double? = null,
        customBalance: Double? = null,
        completedDateMillis: Long? = null
    ): Result<Unit> = try {
        require(dayNumber in 1..1000) { "Day number must be between 1 and 1000." }
        if (customPct != null) {
            val maxPct = if (outcome == DayOutcome.WIN) 500.0 else 100.0
            require(customPct in 0.0..maxPct) { "Custom percentage must be 0–$maxPct%." }
        }
        if (customBalance != null) {
            require(customBalance >= 0.0 && customBalance <= 1_000_000_000_000.0) {
                "Custom balance must be 0 or greater."
            }
        }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
        val encodedTags = SessionTagPresets.encodeTags(tags)
        val normalizedCompleted = completedDateMillis?.let { DateFormatter.normalizeToUtcMidnight(it) }
        dao.upsertDayEntry(
            DayEntryEntity(
                dayNumber = dayNumber,
                outcome = outcome.wireValue,
                note = cleanNote,
                mood = mood?.wireValue,
                tags = encodedTags,
                customPct = customPct,
                customBalance = customBalance,
                completedDateMillis = normalizedCompleted,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun clearDayOutcome(dayNumber: Int): Result<Unit> = try {
        require(dayNumber in 1..1000) { "Day number must be between 1 and 1000." }
        dao.deleteDayEntry(dayNumber)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun clearAllDayEntries(): Result<Unit> = try {
        dao.deleteAllDayEntries()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun importData(
        plan: PlanConfig?,
        entries: List<LoggedDayInput>
    ): Result<Unit> = try {
        val now = System.currentTimeMillis()
        val planEntity = plan?.let { PlanEntity.fromConfig(it) }
        val entryEntities = entries
            .filter { it.dayNumber in 1..1000 }
            .map { input ->
                DayEntryEntity(
                    dayNumber = input.dayNumber,
                    outcome = input.outcome.wireValue,
                    note = input.note?.trim()?.takeIf { it.isNotEmpty() }?.take(200),
                    mood = input.mood?.wireValue,
                    tags = SessionTagPresets.encodeTags(input.tags),
                    customPct = input.customPct,
                    customBalance = input.customBalance,
                    completedDateMillis = input.completedDateMillis?.let {
                        DateFormatter.normalizeToUtcMidnight(it)
                    },
                    updatedAtMillis = now
                )
            }
        dao.replaceFromImport(planEntity, entryEntities)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
