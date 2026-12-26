package com.azhan.tempo.ui.today

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.azhan.tempo.TempoApp
import com.azhan.tempo.core.Haptics
import com.azhan.tempo.data.Prefs
import com.azhan.tempo.data.TempoPrefs
import com.azhan.tempo.data.WorkoutRepository
import com.azhan.tempo.timer.RestTimer
import com.azhan.tempo.timer.RestTimerService
import com.azhan.tempo.ui.FocusMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

/**
 * Drives the home screen.
 *
 * Sets are counted by the timer, not by a button: when a rest finishes the service records
 * the set, and this counter follows the database. "+1 set" and "-1 set" exist only to fix
 * mistakes, and "reset to 0" starts a fresh exercise without deleting anything.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as TempoApp).container
    private val repo: WorkoutRepository = container.repository
    private val prefs: Prefs = container.prefs

    val settings: StateFlow<TempoPrefs> = prefs.flow
        .stateIn(viewModelScope, SharingStarted.Eagerly, TempoPrefs())

    private val _sessionId = MutableStateFlow(-1L)

    private val _sessionStartedAt = MutableStateFlow(0L)
    val sessionStartedAt: StateFlow<Long> = _sessionStartedAt.asStateFlow()

    /** Sets already on the clock when the current exercise started. */
    private val _baseline = MutableStateFlow(0)

    /** How many sets are in the database for the open session. */
    private val dbSetCount: StateFlow<Int> = _sessionId
        .flatMapLatest { id -> repo.observeSetCount(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Sets done in the exercise in progress: everything logged, minus the earlier exercises. */
    val setCount: StateFlow<Int> = combine(dbSetCount, _baseline) { total, base ->
        (total - base).coerceAtLeast(0)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Current calendar month, refreshed on resume so midnight rollovers never go stale. */
    private val currentMonth = MutableStateFlow(YearMonth.now())

    /**
     * Workouts this month, straight from the database. It is a live query, not a snapshot,
     * so deleting or moving a session in the log updates the dashboard immediately.
     */
    val monthWorkouts: StateFlow<Int> = currentMonth
        .flatMapLatest { ym -> repo.observeMonthWorkoutCount(ym.year, ym.monthValue) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Read straight from the service-owned singleton; no copying, no drift. */
    val restState: StateFlow<RestTimer.State> = RestTimer.state

    init {
        viewModelScope.launch {
            // Closes anything abandoned for over half an hour before we look at it.
            repo.reconcileStaleSessions()
            val open = repo.openSession()
            if (open != null) {
                _sessionId.value = open.id
                _sessionStartedAt.value = open.startTime
            }

            refreshMonth()
        }

        // Keep an eye on the clock while the app is open so a workout finishes itself.
        viewModelScope.launch {
            while (true) {
                delay(IDLE_SWEEP_MS)
                checkIdle()
            }
        }

        // When the timer counts a set by itself it may have had to open a session first.
        // Follow the service so the counter and "finish workout" appear here too.
        viewModelScope.launch {
            RestTimer.state.collect { s ->
                val id = s.sessionId
                if (id > 0L && id != _sessionId.value) {
                    val session = withContext(Dispatchers.IO) { repo.session(id) }
                    if (session != null) {
                        _sessionId.value = session.id
                        _sessionStartedAt.value = session.startTime
                        refreshMonth()
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ actions

    /**
     * Manual +1. The timer counts sets for you now, so this is only for the ones it missed.
     * It deliberately does not start a rest.
     */
    fun logSet() {
        Haptics.tick()
        viewModelScope.launch {
            ensureSession()
            repo.addSet(_sessionId.value)
            refreshMonth()
        }
    }

    /** Manual -1, for a set the timer counted that you did not actually do. */
    fun undo() {
        Haptics.tick()
        viewModelScope.launch {
            val sessionId = _sessionId.value
            if (sessionId <= 0L) return@launch
            val remaining = repo.undoSet(sessionId)
            if (remaining == 0) {
                _sessionId.value = -1L
                _sessionStartedAt.value = 0L
                _baseline.value = 0
            }
            refreshMonth()
        }
    }

    /**
     * Zeroes the counter for the next exercise. One tap between exercises — no keyboard, no
     * dialog, and nothing is deleted: the sets already logged stay in the session.
     */
    fun resetSets() {
        Haptics.tick()
        _baseline.value = dbSetCount.value
    }

    /**
     * Manual finish. The 30-minute idle sweep does this on its own when you forget.
     *
     * The session is kept even when the timer never counted a set: pressing finish is the
     * user saying "log this workout", so it has to turn up in the log.
     */
    fun finishWorkout() {
        Haptics.press()
        RestTimerService.silence(getApplication())
        viewModelScope.launch {
            // The service knows which session its countdown has been feeding, so fall back to
            // it: a workout must never be lost because this screen lost track of the id.
            val sessionId = _sessionId.value.takeIf { it > 0L } ?: RestTimer.current.sessionId
            if (sessionId > 0L) repo.closeSession(sessionId, keepEvenIfEmpty = true)
            _sessionId.value = -1L
            _sessionStartedAt.value = 0L
            _baseline.value = 0
            FocusMode.collapse()
            refreshMonth()
        }
    }

    /**
     * Starts a fresh workout. Offered by the dashboard the moment one has been finished, so
     * a second session in the same day is a single tap away.
     */
    fun newSession() {
        Haptics.press()
        viewModelScope.launch {
            ensureSession()
            FocusMode.open(FocusMode.TIMER)
        }
    }

    /**
     * Tapping a preset starts the timer immediately, with or without an active session —
     * and always brings the timer screen up, so the tap never looks like it did nothing.
     */
    fun startRest(seconds: Int, announce: Boolean = true) {
        val clamped = seconds.coerceIn(5, 60 * 30)
        if (announce) Haptics.press()
        viewModelScope.launch {
            prefs.setRestSeconds(clamped)
            // A running rest is a workout in progress, so the session exists from the first
            // play — that is what keeps "finish workout" on screen where it belongs.
            ensureSession()
            launchTimer(clamped * 1000L)
            FocusMode.open(FocusMode.TIMER)
        }
    }

    /** Starts the foreground countdown with whatever session is currently open. */
    private fun launchTimer(durationMs: Long) {
        RestTimerService.start(
            context = getApplication(),
            sessionId = _sessionId.value,
            durationMs = durationMs,
            sessionStartedAt = _sessionStartedAt.value
        )
    }

    /**
     * Loads [seconds] into the timer and holds it there, paused, ready for play.
     *
     * Nothing is running to begin with, so the service has to be brought up first — then it
     * is immediately armed, which keeps the same "nothing starts until play" rule.
     */
    fun armRest(seconds: Int) {
        val clamped = seconds.coerceIn(5, 60 * 30)
        Haptics.tick()
        viewModelScope.launch {
            prefs.setRestSeconds(clamped)
            if (!RestTimer.current.active) launchTimer(clamped * 1000L)
            RestTimerService.arm(getApplication(), clamped * 1000L)
            FocusMode.open(FocusMode.TIMER)
        }
    }

    /** Dashboard shortcuts into the takeover. */
    fun openTimer() {
        Haptics.tick()
        FocusMode.open(FocusMode.TIMER)
    }

    fun openStopwatch() {
        Haptics.tick()
        FocusMode.open(FocusMode.STOPWATCH)
    }

    /**
     * Called once a minute.
     *
     * This is what makes the log automatic: a session that has gone quiet long enough is closed
     * where it stopped, so a normal workout never needs anyone to press anything. Finishing by
     * hand still works and still wins — this only picks up the sessions nobody came back to. A
     * session that never became a workout is still thrown away rather than logged, so the
     * calendar cannot fill up with phantoms.
     */
    fun checkIdle() {
        val ym = YearMonth.now()
        if (currentMonth.value != ym) currentMonth.value = ym

        viewModelScope.launch {
            val sessionId = _sessionId.value
            if (sessionId <= 0L) return@launch
            val resolved = withContext(Dispatchers.IO) { repo.autoCloseIfIdle(sessionId) }
            if (resolved) {
                RestTimerService.silence(getApplication())
                _sessionId.value = -1L
                _sessionStartedAt.value = 0L
                _baseline.value = 0
                FocusMode.collapse()
                refreshMonth()
            }
        }
    }

    // ------------------------------------------------------------ schedule image

    /**
     * Persists read access to the picked document. Without takePersistableUriPermission the
     * URI dies with the process — this call is what makes the image survive a reboot.
     */
    fun setScheduleImage(uri: Uri) {
        val context = getApplication<Application>()
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        viewModelScope.launch { prefs.setScheduleImageUri(uri.toString()) }
    }

    fun clearScheduleImage() {
        viewModelScope.launch { prefs.setScheduleImageUri(null) }
    }

    // ------------------------------------------------------------------ helpers

    private suspend fun ensureSession(): Long {
        val existing = _sessionId.value
        if (existing > 0L) return existing
        val now = System.currentTimeMillis()
        val id = withContext(Dispatchers.IO) { repo.startSession(now) }
        _sessionId.value = id
        _sessionStartedAt.value = now
        return id
    }
    private suspend fun refreshMonth() {
        // Nothing to do: [monthWorkouts] is a live query now.
    }

    private companion object {
        /** How often the app re-checks whether the workout has gone quiet. */
        const val IDLE_SWEEP_MS = 60_000L
    }
}
