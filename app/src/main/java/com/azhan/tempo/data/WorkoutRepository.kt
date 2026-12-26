package com.azhan.tempo.data

import com.azhan.tempo.core.Fmt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.max

/** Everything the Month Detail screen needs, computed in one pass. */
data class MonthStats(
    val workouts: Int = 0,
    val sets: Int = 0,
    val totalMs: Long = 0L,
    val longestMs: Long = 0L,
    val mostActiveDay: LocalDate? = null,
    val mostActiveDayCount: Int = 0
)

/** A month's rows plus its aggregates. */
data class MonthData(
    val year: Int,
    val month: Int,
    val sessions: List<SessionWithCount> = emptyList(),
    val stats: MonthStats = MonthStats()
)

/**
 * The single source of truth for workout data. No screen talks to the DAO directly.
 *
 * Session lifecycle is fully automatic:
 *  - a session is created the moment a set is logged,
 *  - it is closed by "Finish workout",
 *  - and [reconcileStaleSessions] cleans up sessions abandoned mid-workout.
 */
class WorkoutRepository(private val dao: WorkoutDao) {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    // ------------------------------------------------------------ session flow

    /** The session a set should be attached to right now, if any. */
    suspend fun openSession(): SessionEntity? = dao.openSessions().firstOrNull()

    suspend fun session(sessionId: Long): SessionEntity? =
        if (sessionId <= 0L) null else dao.sessionById(sessionId)

    suspend fun openSessionId(): Long = openSession()?.id ?: -1L

    suspend fun startSession(now: Long = System.currentTimeMillis()): Long =
        dao.insertSession(SessionEntity(startTime = now))

    /**
     * Adds a set to [sessionId] and returns the new total set count.
     */
    suspend fun addSet(sessionId: Long): Int {
        dao.insertSet(SetLogEntity(sessionId = sessionId, timestamp = System.currentTimeMillis()))
        return dao.setCount(sessionId)
    }

    /**
     * Removes the most recent set. Returns the new total.
     * If that was the last set of an open session, the session is closed and removed so
     * an accidental tap never leaves a phantom workout in the calendar.
     */
    suspend fun undoSet(sessionId: Long): Int {
        if (sessionId <= 0L) return 0
        dao.deleteLastSets(sessionId, 1)
        val remaining = dao.setCount(sessionId)
        if (remaining == 0) {
            val session = dao.sessionById(sessionId)
            if (session != null && session.isOpen && !session.manual) {
                dao.deleteSetsForSession(sessionId)
                dao.deleteSessionById(sessionId)
            }
        }
        return remaining
    }

    suspend fun setCount(sessionId: Long): Int =
        if (sessionId <= 0L) 0 else dao.setCount(sessionId)

    /** Live set count for a session, or a flat zero when there is no session yet. */
    fun observeSetCount(sessionId: Long): Flow<Int> =
        if (sessionId <= 0L) flowOf(0) else dao.observeSetCount(sessionId)

    /**
     * Records a set because a rest finished. A finished rest *is* a completed set — the user
     * never has to press anything.
     *
     * This lives here rather than in a screen because the service keeps the countdown
     * running (and finishing) even when the app has been killed behind it.
     */
    suspend fun recordCompletedSet(
        sessionId: Long,
        now: Long = System.currentTimeMillis()
    ): Long {
        val existing = if (sessionId > 0L) dao.sessionById(sessionId) else null
        val id = if (existing != null && existing.isOpen) {
            sessionId
        } else {
            dao.insertSession(SessionEntity(startTime = now))
        }
        dao.insertSet(SetLogEntity(sessionId = id, timestamp = now))
        return id
    }

    /** Puts a finished workout back on the clock. Null when it no longer exists. */
    suspend fun reopenSession(sessionId: Long): SessionEntity? {
        if (sessionId <= 0L) return null
        val session = dao.sessionById(sessionId) ?: return null
        val reopened = session.copy(endTime = null)
        dao.updateSession(reopened)
        return reopened
    }

    /**
     * Closes a workout.
     *
     * [keepEvenIfEmpty] is true only when the user pressed "finish workout": whatever they
     * just did is a workout they asked to log, so the row is kept even if the timer never
     * managed to count a set. The automatic paths still drop empty shells so an accidental
     * tap can never leave a phantom day on the calendar.
     */
    suspend fun closeSession(
        sessionId: Long,
        endAt: Long = System.currentTimeMillis(),
        keepEvenIfEmpty: Boolean = false
    ) {
        if (sessionId <= 0L) return
        val session = dao.sessionById(sessionId) ?: return
        val empty = !session.manual && dao.setCount(sessionId) == 0
        // Nothing logged and not a manual entry — do not keep an empty shell around.
        if (empty && !keepEvenIfEmpty) {
            dao.deleteSessionById(sessionId)
            return
        }
        // Only a session that sat idle for HOURS is stamped at its last set. A workout with a
        // long break in the middle (a chat, a shared rack) still ends when the user says it
        // ends — that is the whole point of pressing finish.
        val lastSet = dao.lastSetTimestamp(sessionId)
        val stamped = if (lastSet != null && endAt - lastSet > ABSURD_GAP_MS) lastSet else endAt
        // A workout the user finished by hand gets a minute on the clock even if they hit
        // finish seconds after starting, so the log never shows a 0m workout.
        val floor = if (empty) session.startTime + 60_000L else session.startTime
        dao.updateSession(
            session.copy(
                startTime = minOf(session.startTime, stamped),
                endTime = max(stamped, floor)
            )
        )
    }

    // -------------------------------------------------------- manual editing

    /** Adds a forgot-to-log workout. Returns the new session id. */
    suspend fun addManualWorkout(startMs: Long, endMs: Long, sets: Int): Long {
        val start = minOf(startMs, endMs)
        val end = max(startMs, endMs)
        val id = dao.insertSession(
            SessionEntity(
                startTime = start,
                endTime = max(end, start + 60_000L),
                manual = true
            )
        )
        dao.deleteSetsForSession(id)
        repeat(sets.coerceAtLeast(0)) {
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = start))
        }
        return id
    }

    /** Rewrites an existing session's window and set count. */
    suspend fun updateWorkout(sessionId: Long, startMs: Long, endMs: Long, sets: Int) {
        val session = dao.sessionById(sessionId) ?: return
        val start = minOf(startMs, endMs)
        val end = max(startMs, endMs)
        dao.updateSession(
            session.copy(
                startTime = start,
                endTime = max(end, start + 60_000L)
            )
        )
        setSetCount(sessionId, sets)
    }

    /**
     * Moves a workout in the calendar without touching its logged sets.
     *
     * Editing a real workout used to run it through [setSetCount], which emptied the set
     * list and therefore made the session stop counting as a workout.
     */
    suspend fun rescheduleWorkout(sessionId: Long, startMs: Long, endMs: Long) {
        val session = dao.sessionById(sessionId) ?: return
        val start = minOf(startMs, endMs)
        val end = max(startMs, endMs)
        dao.updateSession(
            session.copy(
                startTime = start,
                endTime = max(end, start + 60_000L)
            )
        )
    }

    /** Grows or shrinks the set list for a session until it holds exactly [target] rows. */
    suspend fun setSetCount(sessionId: Long, target: Int) {
        val wanted = target.coerceAtLeast(0)
        val current = dao.setCount(sessionId)
        when {
            wanted > current -> {
                val anchor = dao.lastSetTimestamp(sessionId) ?: System.currentTimeMillis()
                repeat(wanted - current) {
                    dao.insertSet(SetLogEntity(sessionId = sessionId, timestamp = anchor))
                }
            }
            wanted < current -> dao.deleteLastSets(sessionId, current - wanted)
        }
    }

    suspend fun deleteWorkout(sessionId: Long) {
        dao.deleteSetsForSession(sessionId)
        dao.deleteSessionById(sessionId)
    }

    // ------------------------------------------------------------- reconciler

    /**
     * Anything left untouched for this long is treated as a finished workout. The user
     * does not have to remember to press "finish workout" — but they still can.
     */
    val idleTimeoutMs: Long = 30L * 60L * 1000L

    /** A rest that finished thirty seconds into a session is not a workout. */
    private val MIN_TRAINING_SPAN_MS: Long = 10L * 60L * 1000L

    /** No single workout runs longer than this; beyond it the session is split. */
    private val MAX_SESSION_MS: Long = 6L * 60L * 60L * 1000L

    /**
     * A session idle for longer than this before being finished is stamped at its last set.
     * Anything shorter is a break in the middle of a workout, and the user's finish time wins.
     */
    private val ABSURD_GAP_MS: Long = 3L * 60L * 60L * 1000L

    /**
     * Runs on every app launch. Anything still open that has gone quiet is resolved — written
     * to the log if it was training, discarded if it never was.
     *
     * Three things make a session abandoned, and the third is the day boundary: a workout that
     * started yesterday is over however quiet it looks, because tonight's training must never
     * be merged into this morning's start time.
     */
    suspend fun reconcileStaleSessions(now: Long = System.currentTimeMillis()) {
        val today = dayOf(now)
        dao.openSessions().forEach { session ->
            val lastActivity = dao.lastSetTimestamp(session.id) ?: session.startTime
            val span = (lastActivity - session.startTime).coerceAtLeast(0L)

            val quiet = now - lastActivity > idleTimeoutMs
            // A session stretching over most of a day was never a single workout.
            val tooLong = span > MAX_SESSION_MS
            val anotherDay = dayOf(session.startTime) != today
            if (!quiet && !tooLong && !anotherDay) return@forEach

            resolveAbandoned(session, lastActivity)
        }
    }

    /**
     * Called once a minute while the app is open.
     *
     * The point of this app is the workout, not the bookkeeping, so the log fills itself in: a
     * session that has gone quiet for [idleMs] is treated as finished and written to the log
     * ending at its last recorded set — the last moment the user actually did something.
     *
     * "Finish workout" is still there for the times they want to say so themselves; this is the
     * path for the times they simply walk away.
     *
     * @return true when this call resolved the session, so the caller's UI state is now stale.
     */
    suspend fun autoCloseIfIdle(
        sessionId: Long,
        idleMs: Long = idleTimeoutMs,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (sessionId <= 0L) return false
        val session = dao.sessionById(sessionId) ?: return false
        if (!session.isOpen) return false

        val lastActivity = dao.lastSetTimestamp(sessionId) ?: session.startTime
        if (now - lastActivity < idleMs) return false

        resolveAbandoned(session, lastActivity)
        return true
    }

    /**
     * Ends an abandoned session the way it would have ended on its own.
     *
     * Either it becomes a workout that finishes at its last recorded activity, or it was never
     * a workout and it disappears. One rule, shared by the launch reconciler and the in-app
     * sweep, so the two can never disagree about what a workout is.
     */
    private suspend fun resolveAbandoned(session: SessionEntity, lastActivity: Long) {
        val span = (lastActivity - session.startTime).coerceAtLeast(0L)
        if (looksLikeTraining(dao.setCount(session.id), span)) {
            closeSession(session.id, lastActivity)
        } else {
            dao.deleteSetsForSession(session.id)
            dao.deleteSessionById(session.id)
        }
    }

    /** The calendar day a moment falls on, in the user's own zone. */
    private fun dayOf(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /**
     * Is this abandoned session real training or a timer that got tapped and forgotten?
     *
     * Two completed sets is training. One set is training if the session ran for a decent
     * stretch — a thirty-second rest that happened to finish is not.
     */
    private fun looksLikeTraining(setCount: Int, spanMs: Long): Boolean =
        setCount >= 2 || (setCount >= 1 && spanMs >= MIN_TRAINING_SPAN_MS)

    // ------------------------------------------------------------------ stats

    private fun monthBounds(year: Int, month: Int): Pair<Long, Long> {
        val ym = YearMonth.of(year, month)
        val from = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from to to
    }

    suspend fun monthData(year: Int, month: Int): MonthData {
        val (from, to) = monthBounds(year, month)
        val rows = dao.sessionsWithCount(from, to).filter { it.countsAsWorkout }
        return MonthData(
            year = year,
            month = month,
            sessions = rows,
            stats = statsOf(rows)
        )
    }

    private fun statsOf(rows: List<SessionWithCount>): MonthStats {
        if (rows.isEmpty()) return MonthStats()
        val byDay = rows.groupBy { Fmt.date(it.session.startTime) }
        val busiest = byDay.maxByOrNull { it.value.size }
        return MonthStats(
            workouts = rows.size,
            sets = rows.sumOf { it.setCount },
            totalMs = rows.sumOf { it.session.durationMs },
            longestMs = rows.maxOf { it.session.durationMs },
            mostActiveDay = busiest?.key,
            mostActiveDayCount = busiest?.value?.size ?: 0
        )
    }

    /** Set counts keyed by [LocalDate.toEpochDay] for the whole year. */
    suspend fun yearHeat(year: Int): Map<Long, Int> {
        val from = Fmt.startOfDay(LocalDate.of(year, 1, 1))
        val to = Fmt.startOfDay(LocalDate.of(year + 1, 1, 1))
        return dao.workoutStartTimes(from, to)
            .groupingBy { Fmt.date(it).toEpochDay() }
            .eachCount()
    }

    suspend fun yearWorkoutCount(year: Int): Int {
        val from = Fmt.startOfDay(LocalDate.of(year, 1, 1))
        val to = Fmt.startOfDay(LocalDate.of(year + 1, 1, 1))
        return dao.workoutStartTimes(from, to).size
    }

    suspend fun monthWorkoutCount(year: Int, month: Int): Int {
        val (from, to) = monthBounds(year, month)
        return dao.workoutStartTimes(from, to).size
    }

    /**
     * Live count of this month's workouts. The dashboard reads this rather than a snapshot,
     * so a workout deleted (or moved) in the log disappears from the number straight away.
     */
    fun observeMonthWorkoutCount(year: Int, month: Int): Flow<Int> {
        val (from, to) = monthBounds(year, month)
        return dao.observeSessionsWithCount(from, to)
            .map { rows -> rows.count { it.countsAsWorkout } }
    }

    /**
     * Consecutive weeks in which the user hit their weekly goal — the only streak Tempo
     * shows, because it is the only one that respects rest days.
     *
     * The current (incomplete) week only counts once it is already on target.
     */
    suspend fun weeksOnTarget(weeklyGoal: Int, today: LocalDate = LocalDate.now()): Int {
        val goal = weeklyGoal.coerceAtLeast(1)
        var cursor = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var streak = 0

        val currentWeekStart = Fmt.startOfDay(cursor)
        val currentWeekEnd = Fmt.startOfDay(cursor.plusWeeks(1))
        if (dao.workoutStartTimes(currentWeekStart, currentWeekEnd).size >= goal) {
            streak++
        }

        // Walk back through completed weeks.
        cursor = cursor.minusWeeks(1)
        repeat(104) {
            if (cursor.isBefore(LocalDate.of(2000, 1, 1))) return streak
            val from = Fmt.startOfDay(cursor)
            val to = Fmt.startOfDay(cursor.plusWeeks(1))
            if (dao.workoutStartTimes(from, to).size >= goal) {
                streak++
                cursor = cursor.minusWeeks(1)
            } else {
                return streak
            }
        }
        return streak
    }

    /** How many non-rest days this month has — the honest denominator for "planned". */
    fun plannedDaysInMonth(year: Int, month: Int, prefs: TempoPrefs, upTo: LocalDate? = null): Int {
        val ym = YearMonth.of(year, month)
        val last = if (upTo != null && YearMonth.from(upTo) == ym) upTo.dayOfMonth else ym.lengthOfMonth()
        var count = 0
        for (day in 1..last) {
            val date = ym.atDay(day)
            if (!prefs.isRestDay(date.dayOfWeek)) count++
        }
        return count
    }

    // -------------------------------------------------------------- exercises

    fun observeExercises(): Flow<List<ExerciseEntity>> = dao.observeExercises()

    suspend fun addExercise(name: String, videoUri: String) {
        dao.insertExercise(
            ExerciseEntity(
                name = name.trim(),
                videoUri = videoUri,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteExercise(id: Long) = dao.deleteExercise(id)

    /** Renames an exercise and/or swaps its clip. The id and creation time are kept. */
    suspend fun updateExercise(exercise: ExerciseEntity, name: String, videoUri: String) {
        if (name.isBlank()) return
        dao.updateExercise(
            exercise.copy(name = name.trim(), videoUri = videoUri)
        )
    }
}
