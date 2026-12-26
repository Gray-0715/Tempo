package com.azhan.tempo.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A workout session. Created automatically the moment the first set is logged, closed
 * automatically on "Finish workout" or by [WorkoutRepository.reconcileStaleSessions]
 * after the app has been away for a while.
 *
 * There is no "start workout" button anywhere in Tempo — that is deliberate.
 */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startTime: Long,
    val endTime: Long? = null,
    /** True when the user added this workout by hand from the calendar. */
    val manual: Boolean = false
)

/** One logged set. Belongs to exactly one session. */
@Entity(
    tableName = "set_logs",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class SetLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestamp: Long
)

/** A saved exercise with a video clip, kept in the tucked-away Library. */
@Entity(tableName = "exercises")
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val videoUri: String,
    val createdAt: Long
)

/**
 * Projection used by the calendar and month detail. Room fills [setCount] from a
 * correlated sub-select so we never have to run N+1 queries.
 */
data class SessionWithCount(
    @Embedded val session: SessionEntity,
    val setCount: Int
)

/** Wall-clock length of a session. Zero for a session that was never closed. */
val SessionEntity.durationMs: Long
    get() = ((endTime ?: startTime) - startTime).coerceAtLeast(0L)

val SessionEntity.isOpen: Boolean
    get() = endTime == null

/**
 * True when the session counts as a real workout for the calendar and stats.
 *
 * **Only a finished session counts.** A workout that is still running — including one that
 * only exists because a rest timer was started — has no end time and never reaches the log,
 * the calendar or the monthly figure. That is deliberate: the log is a record of workouts
 * the user declared done, not of timers they happened to tap.
 *
 * Once closed: a manual entry counts, a session with logged sets counts, and a session the
 * user finished by hand counts even with no sets on it (it is floored to a minute, which is
 * what the duration clause catches).
 */
val SessionWithCount.countsAsWorkout: Boolean
    get() = session.endTime != null &&
        (session.manual || setCount > 0 || session.durationMs >= 60_000L)
