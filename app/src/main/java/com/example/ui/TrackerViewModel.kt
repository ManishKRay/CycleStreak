package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ImportedTrackerData
import com.example.data.TrackerRepository
import com.example.domain.CompoundingEngine
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.LoggedDayInput
import com.example.domain.PlanConfig
import com.example.domain.SessionMood
import com.example.domain.TrackerCalculationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TrackerFilter {
    ACTIVE_CYCLE,
    ALL,
    LOGGED,
    JOURNAL,
    WINS,
    BUSTED,
    PENDING
}

sealed interface TrackerUiState {
    data object Loading : TrackerUiState
    data class Ready(
        val calculation: TrackerCalculationResult
    ) : TrackerUiState
    data class Error(val message: String) : TrackerUiState
}

data class FeedbackMessage(
    val text: String,
    val isError: Boolean = false
)

class TrackerViewModel(
    private val repository: TrackerRepository,
    private val onWidgetRefresh: () -> Unit = {},
    private val onReminderSync: (PlanConfig) -> Unit = {}
) : ViewModel() {

    private val _selectedFilter = MutableStateFlow(TrackerFilter.ACTIVE_CYCLE)
    val selectedFilter: StateFlow<TrackerFilter> = _selectedFilter.asStateFlow()

    private val _selectedCycleFilter = MutableStateFlow<Int?>(null)
    val selectedCycleFilter: StateFlow<Int?> = _selectedCycleFilter.asStateFlow()

    private val _feedback = MutableStateFlow<FeedbackMessage?>(null)
    val feedback: StateFlow<FeedbackMessage?> = _feedback.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    val uiState: StateFlow<TrackerUiState> = combine(
        repository.observePlan(),
        repository.observeDayEntries()
    ) { config: PlanConfig, entries: List<LoggedDayInput> ->
        val loggedMap = entries.associateBy { it.dayNumber }
        val calculation = CompoundingEngine.calculate(config, loggedMap)
        TrackerUiState.Ready(calculation = calculation) as TrackerUiState
    }
        .flowOn(Dispatchers.Default)
        .catch { error ->
            if (error is CancellationException) throw error
            emit(TrackerUiState.Error(error.localizedMessage ?: "Failed to load local tracker data."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = TrackerUiState.Loading
        )

    fun setFilter(filter: TrackerFilter) {
        _selectedFilter.value = filter
        if (filter != TrackerFilter.ALL) {
            _selectedCycleFilter.value = null
        }
    }

    fun setCycleFilter(cycleNumber: Int?) {
        _selectedCycleFilter.value = cycleNumber
        if (cycleNumber != null) {
            _selectedFilter.value = TrackerFilter.ALL
        }
    }

    fun dismissFeedback() {
        _feedback.value = null
    }

    fun notifyMessage(text: String, isError: Boolean = false) {
        _feedback.value = FeedbackMessage(text, isError)
    }

    fun logDayOutcome(dayNumber: Int, outcome: DayOutcome, note: String? = null) {
        val ready = uiState.value as? TrackerUiState.Ready
        val existing = ready?.calculation?.dailyRows?.firstOrNull { it.dayNumber == dayNumber }
        val finalNote = note ?: existing?.note
        val completedDate = existing?.completedDateMillis ?: DateFormatter.todayUtcMidnightMillis()

        viewModelScope.launch {
            val result = repository.setDayOutcome(
                dayNumber = dayNumber,
                outcome = outcome,
                note = finalNote,
                mood = existing?.mood,
                tags = existing?.tags.orEmpty(),
                customPct = existing?.customPct,
                customBalance = existing?.customBalance,
                completedDateMillis = completedDate
            )
            result.onSuccess {
                onWidgetRefresh()
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "Could not save Day $dayNumber outcome.",
                    isError = true
                )
            }
        }
    }

    fun updateDayDetails(
        dayNumber: Int,
        outcome: DayOutcome,
        note: String?,
        mood: SessionMood? = null,
        tags: List<String> = emptyList(),
        customPct: Double? = null,
        customBalance: Double? = null,
        completedDateMillis: Long? = null
    ) {
        viewModelScope.launch {
            val result = repository.setDayOutcome(
                dayNumber = dayNumber,
                outcome = outcome,
                note = note,
                mood = mood,
                tags = tags,
                customPct = customPct,
                customBalance = customBalance,
                completedDateMillis = completedDateMillis ?: DateFormatter.todayUtcMidnightMillis()
            )
            result.onSuccess {
                onWidgetRefresh()
                _feedback.value = FeedbackMessage("Day $dayNumber updated.")
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "Could not save Day $dayNumber.",
                    isError = true
                )
            }
        }
    }

    fun updateCurrentBalanceDirect(newBalance: Double) {
        val ready = uiState.value as? TrackerUiState.Ready ?: return
        val lastDayNum = ready.calculation.summary.lastLoggedDayNumber
        if (lastDayNum == null) {
            savePlanConfig(ready.calculation.config.copy(startingBalance = newBalance))
            return
        }
        val lastRow = ready.calculation.dailyRows.firstOrNull { it.dayNumber == lastDayNum } ?: return
        val outcome = lastRow.outcome ?: DayOutcome.WIN
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.setDayOutcome(
                dayNumber = lastDayNum,
                outcome = outcome,
                note = lastRow.note,
                mood = lastRow.mood,
                tags = lastRow.tags,
                customPct = lastRow.customPct,
                customBalance = newBalance,
                completedDateMillis = lastRow.completedDateMillis
            )
            _isSaving.value = false
            res.onSuccess {
                onWidgetRefresh()
                _feedback.value = FeedbackMessage("Current bankroll updated on Day $lastDayNum.")
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "Could not update bankroll.",
                    isError = true
                )
            }
        }
    }

    fun clearDayOutcome(dayNumber: Int) {
        viewModelScope.launch {
            val result = repository.clearDayOutcome(dayNumber)
            result.onSuccess {
                onWidgetRefresh()
                _feedback.value = FeedbackMessage("Cleared Day $dayNumber.")
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "Could not clear Day $dayNumber.",
                    isError = true
                )
            }
        }
    }

    fun savePlanConfig(config: PlanConfig, message: String = "Settings saved offline.") {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.savePlan(config)
            _isSaving.value = false
            result.onSuccess {
                onWidgetRefresh()
                onReminderSync(config)
                _feedback.value = FeedbackMessage(message)
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "Invalid parameters or save failed.",
                    isError = true
                )
            }
        }
    }

    fun resetPlanToDefaults() {
        savePlanConfig(PlanConfig(), message = "Plan reset to defaults.")
    }

    fun clearAllLoggedDays() {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.clearAllDayEntries()
            _isSaving.value = false
            result.onSuccess {
                onWidgetRefresh()
                _feedback.value = FeedbackMessage("All logged days cleared.")
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "Failed to clear logged days.",
                    isError = true
                )
            }
        }
    }

    fun importTrackerData(imported: ImportedTrackerData) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.importData(imported.planConfig, imported.entries)
            _isSaving.value = false
            result.onSuccess {
                onWidgetRefresh()
                imported.planConfig?.let { onReminderSync(it) }
                val parts = buildList {
                    if (imported.planConfig != null) add("plan parameters")
                    add("${imported.entries.size} logged day(s)")
                }
                _feedback.value = FeedbackMessage("Imported ${parts.joinToString(" & ")} from CSV.")
            }.onFailure { err ->
                _feedback.value = FeedbackMessage(
                    err.localizedMessage ?: "CSV import failed.",
                    isError = true
                )
            }
        }
    }
}
