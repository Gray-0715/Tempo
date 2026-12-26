package com.azhan.tempo.ui

import com.azhan.tempo.timer.RestTimer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the full-screen timer / stopwatch takeover is showing.
 *
 * This used to be a `remember` inside TodayScreen, which meant the bottom bar (owned by the
 * NavHost) and the screen could disagree: the handle collapsed the timer and the dashboard
 * came back, but the bottom bar stayed hidden — and after leaving and re-entering the app it
 * never came back at all. Both places read this object now.
 *
 * It is also the hook the notifications use: tapping "Resting" or "Rest complete" expands
 * the takeover so the user always lands somewhere they can stop the alarm.
 */
object FocusMode {

    const val TIMER = 0
    const val STOPWATCH = 1

    /** The handle was tapped: show the dashboard even though the timer is running. */
    private val _collapsed = MutableStateFlow(false)
    val collapsed: StateFlow<Boolean> = _collapsed.asStateFlow()

    /** The user opened the takeover by hand, with or without a rest running. */
    private val _pinned = MutableStateFlow(false)
    val pinned: StateFlow<Boolean> = _pinned.asStateFlow()

    /** Synchronous read for callers that cannot collect, e.g. `onUserLeaveHint`. */
    val pinnedNow: Boolean get() = _pinned.value

    /** Which half of the takeover is selected. */
    private val _mode = MutableStateFlow(TIMER)
    val mode: StateFlow<Int> = _mode.asStateFlow()

    /** Bumped every time something asks to be taken back to the timer. */
    private val _openRequests = MutableStateFlow(0)
    val openRequests: StateFlow<Int> = _openRequests.asStateFlow()

    /** Show the takeover in [mode]. */
    fun open(mode: Int = _mode.value) {
        _mode.value = mode
        _pinned.value = true
        _collapsed.value = false
    }

    /** Leave the takeover — the timer keeps running in the service. */
    fun collapse() {
        _pinned.value = false
        _collapsed.value = true
    }

    /**
     * "Show me the timer." Expands the takeover and asks the nav host to return to the
     * dashboard, wherever the user happens to be. Wired to the notification taps.
     */
    fun requestOpen() {
        open()
        _openRequests.value += 1
    }

    /**
     * Keeps the flags honest as the timer moves through its states. A finished rest always
     * surfaces the takeover, because that is where the "I'm back" button lives.
     */
    fun sync(state: RestTimer.State) {
        if (state.finished) {
            _pinned.value = true
            _collapsed.value = false
        }
    }

    internal fun resetForTest() {
        _collapsed.value = false
        _pinned.value = false
        _mode.value = TIMER
        _openRequests.value = 0
    }
}

/**
 * The single rule for "is the timer screen showing", shared by the screen and the bottom bar.
 *
 * Note there is no `state.active` term: a running rest no longer hijacks the app. The
 * dashboard shows it as RUNNING and the user taps Timer when they want it — which is also
 * what stops a resume from a file picker (or a cold start) dumping them on the timer screen.
 * A finished rest is different: that one asks for attention because the alarm needs an
 * answer.
 *
 * It takes plain values rather than reading the flows, so callers keep using `collectAsState`
 * — which is what makes this recomposition-correct. A `derivedStateOf` around a StateFlow's
 * `.value` would never see a change, and that mismatch is how the bottom bar went missing.
 */
fun shouldShowFocus(
    state: RestTimer.State,
    collapsed: Boolean,
    pinned: Boolean
): Boolean = !collapsed && (pinned || state.finished)
