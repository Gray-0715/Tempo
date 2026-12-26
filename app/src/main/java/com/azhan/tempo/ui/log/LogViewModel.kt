package com.azhan.tempo.ui.log

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.azhan.tempo.TempoApp
import com.azhan.tempo.data.MonthData
import com.azhan.tempo.data.TempoPrefs
import com.azhan.tempo.data.WorkoutRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

const val MIN_LOG_YEAR = 2024
const val MAX_LOG_YEAR = 2030

/**
 * Backs both the year calendar and the month detail screen.
 *
 * The calendar is derived entirely from the sessions table — there is nothing to "mark as
 * done". Blank days are simply blank. Rest days are never counted as failures and the word
 * "missed" does not appear anywhere in this app.
 */
class LogViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as TempoApp).container
    private val repo: WorkoutRepository = container.repository

    val settings: StateFlow<TempoPrefs> = container.prefs.flow
        .stateIn(viewModelScope, SharingStarted.Eagerly, TempoPrefs())

    private val _year = MutableStateFlow(YearMonth.now().year.coerceIn(MIN_LOG_YEAR, MAX_LOG_YEAR))
    val year: StateFlow<Int> = _year.asStateFlow()

    private val _yearWorkouts = MutableStateFlow(0)
    val yearWorkouts: StateFlow<Int> = _yearWorkouts.asStateFlow()

    /** Set-bearing days keyed by [java.time.LocalDate.toEpochDay]. */
    private val _heat = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val heat: StateFlow<Map<Long, Int>> = _heat.asStateFlow()

    private val _weeksOnTarget = MutableStateFlow(0)
    val weeksOnTarget: StateFlow<Int> = _weeksOnTarget.asStateFlow()

    private val _monthDetail = MutableStateFlow<MonthData?>(null)
    val monthDetail: StateFlow<MonthData?> = _monthDetail.asStateFlow()

    private val _plannedDays = MutableStateFlow(0)
    val plannedDays: StateFlow<Int> = _plannedDays.asStateFlow()

    init {
        viewModelScope.launch { refreshYear() }
    }

    fun shiftYear(delta: Int) {
        setYear(_year.value + delta)
    }

    fun setYear(value: Int) {
        val clamped = value.coerceIn(MIN_LOG_YEAR, MAX_LOG_YEAR)
        if (clamped == _year.value) return
        _year.value = clamped
        viewModelScope.launch { refreshYear() }
    }

    fun refreshYear() {
        viewModelScope.launch {
            val y = _year.value
            val goal = settings.value.weeklyGoal
            val heat = withContext(Dispatchers.IO) { repo.yearHeat(y) }
            val count = withContext(Dispatchers.IO) { repo.yearWorkoutCount(y) }
            val streak = withContext(Dispatchers.IO) { repo.weeksOnTarget(goal) }
            _heat.value = heat
            _yearWorkouts.value = count
            _weeksOnTarget.value = streak
        }
    }

    // ------------------------------------------------------------ month detail

    fun loadMonth(year: Int, month: Int) {
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) { repo.monthData(year, month) }
            _monthDetail.value = data
            _plannedDays.value = withContext(Dispatchers.IO) {
                repo.plannedDaysInMonth(year, month, settings.value)
            }
        }
    }

    /**
     * Adds a workout by hand. Sets are no longer part of the logged data — the calendar
     * only cares that a workout happened, so a manual entry carries no set count at all.
     */
    fun addManualWorkout(year: Int, month: Int, startMs: Long, endMs: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.addManualWorkout(startMs, endMs, 0) }
            loadMonth(year, month)
            refreshYear()
        }
    }

    /** Moves a workout in time. The sets that were logged stay exactly as they are. */
    fun moveWorkout(year: Int, month: Int, sessionId: Long, startMs: Long, endMs: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.rescheduleWorkout(sessionId, startMs, endMs) }
            loadMonth(year, month)
            refreshYear()
        }
    }

    fun deleteWorkout(year: Int, month: Int, sessionId: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.deleteWorkout(sessionId) }
            loadMonth(year, month)
            refreshYear()
        }
    }
}
