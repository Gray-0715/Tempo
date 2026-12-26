package com.azhan.tempo.timer

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide rest timer state.
 *
 * [RestTimerService] is the only writer. The UI is a pure reader of [state], which means
 * the countdown survives the app being backgrounded, the screen going off, the task
 * switcher, or Spotify being brought to the front — all of which destroy the Compose tree.
 *
 * The source of truth for time is always [SystemClock.elapsedRealtime], never an
 * accumulation of coroutine delays.
 */
object RestTimer {

    data class State(
        val active: Boolean = false,
        val paused: Boolean = false,
        val finished: Boolean = false,
        val totalMs: Long = 0L,
        val remainingMs: Long = 0L,
        val sessionId: Long = -1L,
        val sessionStartedAt: Long = 0L
    ) {
        /** Counting down right now. */
        val running: Boolean get() = active && !paused && !finished

        /** Progress through the rest, 0f at the start, 1f at the end. */
        val progress: Float
            get() = if (totalMs <= 0L) 0f
            else (1f - (remainingMs.toFloat() / totalMs.toFloat())).coerceIn(0f, 1f)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val current: State get() = _state.value

    internal fun set(value: State) {
        _state.value = value
    }

    internal fun clear() {
        _state.value = State()
    }

    /** The focus screen takes over the Today tab whenever any of these are true. */
    fun isFocused(state: State): Boolean = state.active || state.finished
}

/**
 * A plain stopwatch that lives on the focus screen next to the rest timer.
 *
 * Like the rest timer it derives elapsed time from [SystemClock.elapsedRealtime], so it
 * stays accurate even though nothing is ticking while the app is backgrounded.
 */
object Stopwatch {

    data class State(
        val running: Boolean = false,
        val startedAtElapsed: Long = 0L,
        val accumulatedMs: Long = 0L
    ) {
        fun elapsed(nowElapsed: Long): Long = accumulatedMs +
            if (running) (nowElapsed - startedAtElapsed).coerceAtLeast(0L) else 0L
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val current: State get() = _state.value

    fun start() {
        val s = current
        if (s.running) return
        _state.value = s.copy(running = true, startedAtElapsed = SystemClock.elapsedRealtime())
    }

    fun pause() {
        val s = current
        if (!s.running) return
        _state.value = State(
            running = false,
            startedAtElapsed = 0L,
            accumulatedMs = s.elapsed(SystemClock.elapsedRealtime())
        )
    }

    fun toggle() {
        if (current.running) pause() else start()
    }

    fun reset() {
        _state.value = State()
    }

    fun elapsedNow(): Long = current.elapsed(SystemClock.elapsedRealtime())
}
